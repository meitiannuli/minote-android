/*
 * Copyright (c) 2010-2011, The MiCode Open Source Community (www.micode.net)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.micode.notes.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.util.Log;

import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.DataConstants;
import net.micode.notes.data.Notes.NoteColumns;


/**
 * 类名：NotesDatabaseHelper
 * 功能：负责便签 SQLite 数据库的创建、note/data 两张表的建表与触发器维护，以及跨版本的数据迁移
 * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NotesDatabaseHelper extends SQLiteOpenHelper {
    /** 数据库文件名 */
    private static final String DB_NAME = "note.db";

    /** 当前数据库版本号，表结构变更时递增该值以触发 onUpgrade 升级逻辑 */
    private static final int DB_VERSION = 4;

    /**
     * 接口名：TABLE
     * 功能：定义 note 与 data 两张表的表名常量，供建表 SQL 与增删改查语句统一引用
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     * 来源：小米便签（MiCode/Notes）开源项目
     */
    public interface TABLE {
        /** 便签/文件夹表名 */
        public static final String NOTE = "note";

        /** 便签数据表名，存放便签正文等具体数据 */
        public static final String DATA = "data";
    }

    /** 日志标签，便于在 Logcat 中过滤本类日志 */
    private static final String TAG = "NotesDatabaseHelper";

    /** 单例实例，保证整个应用共用同一个数据库辅助对象 */
    private static NotesDatabaseHelper mInstance;

    /** 创建 note 表的建表 SQL：逐列定义类型与默认值，时间列默认取当前毫秒时间戳，ID 为主键 */
    private static final String CREATE_NOTE_TABLE_SQL =
        "CREATE TABLE " + TABLE.NOTE + "(" +
            NoteColumns.ID + " INTEGER PRIMARY KEY," +
            NoteColumns.PARENT_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.ALERTED_DATE + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.BG_COLOR_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.CREATED_DATE + " INTEGER NOT NULL DEFAULT (strftime('%s','now') * 1000)," +
            NoteColumns.HAS_ATTACHMENT + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.MODIFIED_DATE + " INTEGER NOT NULL DEFAULT (strftime('%s','now') * 1000)," +
            NoteColumns.NOTES_COUNT + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.SNIPPET + " TEXT NOT NULL DEFAULT ''," +
            NoteColumns.TYPE + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.WIDGET_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.WIDGET_TYPE + " INTEGER NOT NULL DEFAULT -1," +
            NoteColumns.SYNC_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.LOCAL_MODIFIED + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.ORIGIN_PARENT_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.GTASK_ID + " TEXT NOT NULL DEFAULT ''," +
            NoteColumns.VERSION + " INTEGER NOT NULL DEFAULT 0" +
        ")";

    /** 创建 data 表的建表 SQL：DATA1~DATA5 为通用列，具体含义由 mime_type 决定，NOTE_ID 关联所属便签 */
    private static final String CREATE_DATA_TABLE_SQL =
        "CREATE TABLE " + TABLE.DATA + "(" +
            DataColumns.ID + " INTEGER PRIMARY KEY," +
            DataColumns.MIME_TYPE + " TEXT NOT NULL," +
            DataColumns.NOTE_ID + " INTEGER NOT NULL DEFAULT 0," +
            NoteColumns.CREATED_DATE + " INTEGER NOT NULL DEFAULT (strftime('%s','now') * 1000)," +
            NoteColumns.MODIFIED_DATE + " INTEGER NOT NULL DEFAULT (strftime('%s','now') * 1000)," +
            DataColumns.CONTENT + " TEXT NOT NULL DEFAULT ''," +
            DataColumns.DATA1 + " INTEGER," +
            DataColumns.DATA2 + " INTEGER," +
            DataColumns.DATA3 + " TEXT NOT NULL DEFAULT ''," +
            DataColumns.DATA4 + " TEXT NOT NULL DEFAULT ''," +
            DataColumns.DATA5 + " TEXT NOT NULL DEFAULT ''" +
        ")";

    /** 为 data 表的 note_id 列建立索引，加快按便签 ID 查询其数据的效率 */
    private static final String CREATE_DATA_NOTE_ID_INDEX_SQL =
        "CREATE INDEX IF NOT EXISTS note_id_index ON " +
        TABLE.DATA + "(" + DataColumns.NOTE_ID + ");";

    /**
     * Increase folder's note count when move note to the folder
     * 将便签移入某文件夹时，令目标文件夹的便签计数加 1
     */
    private static final String NOTE_INCREASE_FOLDER_COUNT_ON_UPDATE_TRIGGER =
        "CREATE TRIGGER increase_folder_count_on_update "+
        " AFTER UPDATE OF " + NoteColumns.PARENT_ID + " ON " + TABLE.NOTE +
        " BEGIN " +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.NOTES_COUNT + "=" + NoteColumns.NOTES_COUNT + " + 1" +
        "  WHERE " + NoteColumns.ID + "=new." + NoteColumns.PARENT_ID + ";" +
        " END";

    /**
     * Decrease folder's note count when move note from folder
     * 将便签移出某文件夹时，令原文件夹的便签计数减 1
     */
    private static final String NOTE_DECREASE_FOLDER_COUNT_ON_UPDATE_TRIGGER =
        "CREATE TRIGGER decrease_folder_count_on_update " +
        " AFTER UPDATE OF " + NoteColumns.PARENT_ID + " ON " + TABLE.NOTE +
        " BEGIN " +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.NOTES_COUNT + "=" + NoteColumns.NOTES_COUNT + "-1" +
        "  WHERE " + NoteColumns.ID + "=old." + NoteColumns.PARENT_ID +
        "  AND " + NoteColumns.NOTES_COUNT + ">0" + ";" +
        " END";

    /**
     * Increase folder's note count when insert new note to the folder
     * 向文件夹插入新便签时，令该文件夹的便签计数加 1
     */
    private static final String NOTE_INCREASE_FOLDER_COUNT_ON_INSERT_TRIGGER =
        "CREATE TRIGGER increase_folder_count_on_insert " +
        " AFTER INSERT ON " + TABLE.NOTE +
        " BEGIN " +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.NOTES_COUNT + "=" + NoteColumns.NOTES_COUNT + " + 1" +
        "  WHERE " + NoteColumns.ID + "=new." + NoteColumns.PARENT_ID + ";" +
        " END";

    /**
     * Decrease folder's note count when delete note from the folder
     * 从文件夹删除便签时，令该文件夹的便签计数减 1
     */
    private static final String NOTE_DECREASE_FOLDER_COUNT_ON_DELETE_TRIGGER =
        "CREATE TRIGGER decrease_folder_count_on_delete " +
        " AFTER DELETE ON " + TABLE.NOTE +
        " BEGIN " +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.NOTES_COUNT + "=" + NoteColumns.NOTES_COUNT + "-1" +
        "  WHERE " + NoteColumns.ID + "=old." + NoteColumns.PARENT_ID +
        "  AND " + NoteColumns.NOTES_COUNT + ">0;" +
        " END";

    /**
     * Update note's content when insert data with type {@link DataConstants#NOTE}
     * 插入文本便签数据后，把内容同步到 note 表的摘要列，供列表直接展示
     */
    private static final String DATA_UPDATE_NOTE_CONTENT_ON_INSERT_TRIGGER =
        "CREATE TRIGGER update_note_content_on_insert " +
        " AFTER INSERT ON " + TABLE.DATA +
        " WHEN new." + DataColumns.MIME_TYPE + "='" + DataConstants.NOTE + "'" +
        " BEGIN" +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.SNIPPET + "=new." + DataColumns.CONTENT +
        "  WHERE " + NoteColumns.ID + "=new." + DataColumns.NOTE_ID + ";" +
        " END";

    /**
     * Update note's content when data with {@link DataConstants#NOTE} type has changed
     * 文本便签数据被修改后，同步更新对应便签的摘要列
     */
    private static final String DATA_UPDATE_NOTE_CONTENT_ON_UPDATE_TRIGGER =
        "CREATE TRIGGER update_note_content_on_update " +
        " AFTER UPDATE ON " + TABLE.DATA +
        " WHEN old." + DataColumns.MIME_TYPE + "='" + DataConstants.NOTE + "'" +
        " BEGIN" +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.SNIPPET + "=new." + DataColumns.CONTENT +
        "  WHERE " + NoteColumns.ID + "=new." + DataColumns.NOTE_ID + ";" +
        " END";

    /**
     * Update note's content when data with {@link DataConstants#NOTE} type has deleted
     * 文本便签数据被删除后，把对应便签的摘要清空
     */
    private static final String DATA_UPDATE_NOTE_CONTENT_ON_DELETE_TRIGGER =
        "CREATE TRIGGER update_note_content_on_delete " +
        " AFTER delete ON " + TABLE.DATA +
        " WHEN old." + DataColumns.MIME_TYPE + "='" + DataConstants.NOTE + "'" +
        " BEGIN" +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.SNIPPET + "=''" +
        "  WHERE " + NoteColumns.ID + "=old." + DataColumns.NOTE_ID + ";" +
        " END";

    /**
     * Delete datas belong to note which has been deleted
     * 删除便签时级联删除属于它的所有数据行，避免留下孤儿数据
     */
    private static final String NOTE_DELETE_DATA_ON_DELETE_TRIGGER =
        "CREATE TRIGGER delete_data_on_delete " +
        " AFTER DELETE ON " + TABLE.NOTE +
        " BEGIN" +
        "  DELETE FROM " + TABLE.DATA +
        "   WHERE " + DataColumns.NOTE_ID + "=old." + NoteColumns.ID + ";" +
        " END";

    /**
     * Delete notes belong to folder which has been deleted
     * 删除文件夹时级联删除其下的便签行（子文件夹内的便签由该触发器递归处理）
     */
    private static final String FOLDER_DELETE_NOTES_ON_DELETE_TRIGGER =
        "CREATE TRIGGER folder_delete_notes_on_delete " +
        " AFTER DELETE ON " + TABLE.NOTE +
        " BEGIN" +
        "  DELETE FROM " + TABLE.NOTE +
        "   WHERE " + NoteColumns.PARENT_ID + "=old." + NoteColumns.ID + ";" +
        " END";

    /**
     * Move notes belong to folder which has been moved to trash folder
     * 文件夹被移入回收站时，把其下便签也一并移入回收站
     */
    private static final String FOLDER_MOVE_NOTES_ON_TRASH_TRIGGER =
        "CREATE TRIGGER folder_move_notes_on_trash " +
        " AFTER UPDATE ON " + TABLE.NOTE +
        " WHEN new." + NoteColumns.PARENT_ID + "=" + Notes.ID_TRASH_FOLER +
        " BEGIN" +
        "  UPDATE " + TABLE.NOTE +
        "   SET " + NoteColumns.PARENT_ID + "=" + Notes.ID_TRASH_FOLER +
        "  WHERE " + NoteColumns.PARENT_ID + "=old." + NoteColumns.ID + ";" +
        " END";

    /**
     * 功能说明：构造数据库辅助对象，把数据库名与版本号交给 SQLiteOpenHelper 管理
     * @param context 应用上下文，用于定位数据库文件所在目录
     */
    public NotesDatabaseHelper(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    /**
     * 功能说明：创建 note 表，随后重建相关触发器并初始化系统文件夹
     * @param db 目标 SQLite 数据库对象
     */
    public void createNoteTable(SQLiteDatabase db) {
        // 执行建表 SQL，创建 note 表及其全部列
        db.execSQL(CREATE_NOTE_TABLE_SQL);
        // 重建 note 表的触发器，保证触发器逻辑与表结构一致
        reCreateNoteTableTriggers(db);
        // 插入根目录、通话记录、临时、回收站四个系统文件夹
        createSystemFolder(db);
        Log.d(TAG, "note table has been created");
    }

    /**
     * 功能说明：先删除再重新创建 note 表的全部触发器，避免旧触发器残留或重复定义
     * @param db 目标 SQLite 数据库对象
     */
    private void reCreateNoteTableTriggers(SQLiteDatabase db) {
        // 先删除可能存在的旧触发器，防止重复创建时报错
        db.execSQL("DROP TRIGGER IF EXISTS increase_folder_count_on_update");
        db.execSQL("DROP TRIGGER IF EXISTS decrease_folder_count_on_update");
        db.execSQL("DROP TRIGGER IF EXISTS decrease_folder_count_on_delete");
        db.execSQL("DROP TRIGGER IF EXISTS delete_data_on_delete");
        db.execSQL("DROP TRIGGER IF EXISTS increase_folder_count_on_insert");
        db.execSQL("DROP TRIGGER IF EXISTS folder_delete_notes_on_delete");
        db.execSQL("DROP TRIGGER IF EXISTS folder_move_notes_on_trash");

        // 按声明顺序重新创建全部触发器
        db.execSQL(NOTE_INCREASE_FOLDER_COUNT_ON_UPDATE_TRIGGER);
        db.execSQL(NOTE_DECREASE_FOLDER_COUNT_ON_UPDATE_TRIGGER);
        db.execSQL(NOTE_DECREASE_FOLDER_COUNT_ON_DELETE_TRIGGER);
        db.execSQL(NOTE_DELETE_DATA_ON_DELETE_TRIGGER);
        db.execSQL(NOTE_INCREASE_FOLDER_COUNT_ON_INSERT_TRIGGER);
        db.execSQL(FOLDER_DELETE_NOTES_ON_DELETE_TRIGGER);
        db.execSQL(FOLDER_MOVE_NOTES_ON_TRASH_TRIGGER);
    }

    /**
     * 功能说明：向 note 表插入四个系统文件夹记录，作为便签默认归属与回收站
     * @param db 目标 SQLite 数据库对象
     */
    private void createSystemFolder(SQLiteDatabase db) {
        // ContentValues 用于按列名组织待插入的数据
        ContentValues values = new ContentValues();

        /**
         * call record foler for call notes
         * 通话记录文件夹，用于存放通话便签
         */
        values.put(NoteColumns.ID, Notes.ID_CALL_RECORD_FOLDER);
        values.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
        db.insert(TABLE.NOTE, null, values);

        /**
         * root folder which is default folder
         * 根文件夹，即默认文件夹
         */
        values.clear();
        values.put(NoteColumns.ID, Notes.ID_ROOT_FOLDER);
        values.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
        db.insert(TABLE.NOTE, null, values);

        /**
         * temporary folder which is used for moving note
         * 临时文件夹，用于暂存移动中的便签
         */
        values.clear();
        values.put(NoteColumns.ID, Notes.ID_TEMPARAY_FOLDER);
        values.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
        db.insert(TABLE.NOTE, null, values);

        /**
         * create trash folder
         * 回收站文件夹，删除的便签先移入此处
         */
        values.clear();
        values.put(NoteColumns.ID, Notes.ID_TRASH_FOLER);
        values.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
        db.insert(TABLE.NOTE, null, values);
    }

    /**
     * 功能说明：创建 data 表，重建相关触发器并建立 note_id 索引以加速查询
     * @param db 目标 SQLite 数据库对象
     */
    public void createDataTable(SQLiteDatabase db) {
        // 执行建表 SQL，创建 data 表
        db.execSQL(CREATE_DATA_TABLE_SQL);
        // 重建 data 表的内容同步触发器
        reCreateDataTableTriggers(db);
        // 为 note_id 列建立索引，加快按便签 ID 查询数据的速度
        db.execSQL(CREATE_DATA_NOTE_ID_INDEX_SQL);
        Log.d(TAG, "data table has been created");
    }

    /**
     * 功能说明：先删除再重新创建 data 表的内容同步触发器
     * @param db 目标 SQLite 数据库对象
     */
    private void reCreateDataTableTriggers(SQLiteDatabase db) {
        // 先删除旧触发器，防止重复创建时报错
        db.execSQL("DROP TRIGGER IF EXISTS update_note_content_on_insert");
        db.execSQL("DROP TRIGGER IF EXISTS update_note_content_on_update");
        db.execSQL("DROP TRIGGER IF EXISTS update_note_content_on_delete");

        // 重新创建三个内容同步触发器
        db.execSQL(DATA_UPDATE_NOTE_CONTENT_ON_INSERT_TRIGGER);
        db.execSQL(DATA_UPDATE_NOTE_CONTENT_ON_UPDATE_TRIGGER);
        db.execSQL(DATA_UPDATE_NOTE_CONTENT_ON_DELETE_TRIGGER);
    }

    /**
     * 功能说明：获取数据库辅助对象的单例，首次调用时创建；同步方法保证多线程下的创建安全
     * @param context 应用上下文，用于构造数据库辅助对象
     * @return 全局唯一的 NotesDatabaseHelper 实例
     */
    static synchronized NotesDatabaseHelper getInstance(Context context) {
        // 实例为空时才创建，保证整个应用只有一个数据库辅助对象
        if (mInstance == null) {
            mInstance = new NotesDatabaseHelper(context);
        }
        return mInstance;
    }

    /**
     * 功能说明：数据库首次创建时回调，依次创建 note 表与 data 表
     * @param db 新建的 SQLite 数据库对象
     */
    @Override
    public void onCreate(SQLiteDatabase db) {
        createNoteTable(db);
        createDataTable(db);
    }

    /**
     * 功能说明：数据库版本升级时回调，按版本逐级迁移（1→2→3→4），并在表结构变化后重建触发器
     * @param db 待升级的 SQLite 数据库对象
     * @param oldVersion 升级前的数据库版本号
     * @param newVersion 目标数据库版本号
     */
    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // 标记升级过程中是否需要重建触发器
        boolean reCreateTriggers = false;
        // 标记是否跳过 v2 到 v3 的升级步骤（v1 直升 v2 时该步骤已包含）
        boolean skipV2 = false;

        // 版本 1 升级：直接重建表结构，同时完成 v2 到 v3 的内容
        if (oldVersion == 1) {
            upgradeToV2(db);
            skipV2 = true; // this upgrade including the upgrade from v2 to v3
            oldVersion++;
        }

        // 版本 2 且未被跳过时升级到 v3，并标记需要重建触发器
        if (oldVersion == 2 && !skipV2) {
            upgradeToV3(db);
            reCreateTriggers = true;
            oldVersion++;
        }

        // 版本 3 升级到 v4，为 note 表新增 version 列
        if (oldVersion == 3) {
            upgradeToV4(db);
            oldVersion++;
        }

        // 表结构变化过则重建两张表的触发器，保证触发器逻辑与新结构一致
        if (reCreateTriggers) {
            reCreateNoteTableTriggers(db);
            reCreateDataTableTriggers(db);
        }

        // 升级完成后版本号仍不匹配，说明存在未覆盖的迁移路径，抛出异常暴露问题
        if (oldVersion != newVersion) {
            throw new IllegalStateException("Upgrade notes database to version " + newVersion
                    + "fails");
        }
    }

    /**
     * 功能说明：从 v1 升级到 v2：直接删除旧表并按新结构重建（该版本不保留旧数据）
     * @param db 待升级的 SQLite 数据库对象
     */
    private void upgradeToV2(SQLiteDatabase db) {
        // 删除旧表后按最新结构重建，v1 到 v2 的升级不保留旧数据
        db.execSQL("DROP TABLE IF EXISTS " + TABLE.NOTE);
        db.execSQL("DROP TABLE IF EXISTS " + TABLE.DATA);
        // 按当前结构重新建表、建触发器与系统文件夹
        createNoteTable(db);
        createDataTable(db);
    }

    /**
     * 功能说明：从 v2 升级到 v3：清理废弃触发器、为 note 表增加 gtask_id 列、插入回收站系统文件夹
     * @param db 待升级的 SQLite 数据库对象
     */
    private void upgradeToV3(SQLiteDatabase db) {
        // 删除已废弃的修改时间触发器，避免其残留干扰后续操作
        // drop unused triggers
        db.execSQL("DROP TRIGGER IF EXISTS update_note_modified_date_on_insert");
        db.execSQL("DROP TRIGGER IF EXISTS update_note_modified_date_on_delete");
        db.execSQL("DROP TRIGGER IF EXISTS update_note_modified_date_on_update");
        // 为 note 表新增 gtask_id 列，默认空字符串
        // add a column for gtask id
        db.execSQL("ALTER TABLE " + TABLE.NOTE + " ADD COLUMN " + NoteColumns.GTASK_ID
                + " TEXT NOT NULL DEFAULT ''");
        // 插入回收站系统文件夹记录
        // add a trash system folder
        ContentValues values = new ContentValues();
        values.put(NoteColumns.ID, Notes.ID_TRASH_FOLER);
        values.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
        db.insert(TABLE.NOTE, null, values);
    }

    /**
     * 功能说明：从 v3 升级到 v4：为 note 表新增 version 列，用于数据同步时的版本控制
     * @param db 待升级的 SQLite 数据库对象
     */
    private void upgradeToV4(SQLiteDatabase db) {
        // 新增 version 列，初始值为 0，之后每次修改便签时版本号自增
        db.execSQL("ALTER TABLE " + TABLE.NOTE + " ADD COLUMN " + NoteColumns.VERSION
                + " INTEGER NOT NULL DEFAULT 0");
    }
}
