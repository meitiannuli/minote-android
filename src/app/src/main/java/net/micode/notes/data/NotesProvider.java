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


import android.app.SearchManager;
import android.content.ContentProvider;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Intent;
import android.content.UriMatcher;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.Uri;
import android.text.TextUtils;
import android.util.Log;

import net.micode.notes.R;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.data.NotesDatabaseHelper.TABLE;


/**
 * 类名：NotesProvider
 * 功能：对外提供便签与便签数据的增删改查入口，封装底层 SQLite 操作，并支持全文搜索与搜索建议
 * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
 */
public class NotesProvider extends ContentProvider {
    /** URI 匹配器：把不同格式的 URI 映射为对应操作码，在静态块中一次性注册 */
    private static final UriMatcher mMatcher;

    /** 数据库辅助对象，在 onCreate 中通过单例获取，用于读写数据库 */
    private NotesDatabaseHelper mHelper;

    /** 日志标签，便于在 Logcat 中过滤本类日志 */
    private static final String TAG = "NotesProvider";

    /** URI 匹配码：note 集合（全部便签/文件夹） */
    private static final int URI_NOTE            = 1;
    /** URI 匹配码：单条 note（按 ID 定位） */
    private static final int URI_NOTE_ITEM       = 2;
    /** URI 匹配码：data 集合（全部便签数据） */
    private static final int URI_DATA            = 3;
    /** URI 匹配码：单条 data（按 ID 定位） */
    private static final int URI_DATA_ITEM       = 4;

    /** URI 匹配码：便签内容搜索 */
    private static final int URI_SEARCH          = 5;
    /** URI 匹配码：搜索建议（供系统全局搜索自动补全） */
    private static final int URI_SEARCH_SUGGEST  = 6;

    static {
        // 静态初始化：注册本 Provider 支持的全部 URI 格式与对应匹配码
        mMatcher = new UriMatcher(UriMatcher.NO_MATCH);
        // 匹配全部便签/文件夹的集合 URI
        mMatcher.addURI(Notes.AUTHORITY, "note", URI_NOTE);
        // "note/#" 中的 # 为数字通配符，匹配单条便签 URI
        mMatcher.addURI(Notes.AUTHORITY, "note/#", URI_NOTE_ITEM);
        // 匹配全部便签数据的集合 URI
        mMatcher.addURI(Notes.AUTHORITY, "data", URI_DATA);
        // 匹配单条便签数据 URI
        mMatcher.addURI(Notes.AUTHORITY, "data/#", URI_DATA_ITEM);
        // 匹配便签搜索 URI
        mMatcher.addURI(Notes.AUTHORITY, "search", URI_SEARCH);
        // 匹配搜索建议 URI（带与不带通配符两种格式都映射到同一个匹配码）
        mMatcher.addURI(Notes.AUTHORITY, SearchManager.SUGGEST_URI_PATH_QUERY, URI_SEARCH_SUGGEST);
        mMatcher.addURI(Notes.AUTHORITY, SearchManager.SUGGEST_URI_PATH_QUERY + "/*", URI_SEARCH_SUGGEST);
    }

    /**
     * x'0A' represents the '\n' character in sqlite. For title and content in the search result,
     * we will trim '\n' and white space in order to show more information.
     * 搜索结果的投影列：去掉摘要中的换行与空白以便展示更多内容，并按搜索建议格式输出各列
     */
    private static final String NOTES_SEARCH_PROJECTION = NoteColumns.ID + ","
        + NoteColumns.ID + " AS " + SearchManager.SUGGEST_COLUMN_INTENT_EXTRA_DATA + ","
        + "TRIM(REPLACE(" + NoteColumns.SNIPPET + ", x'0A','')) AS " + SearchManager.SUGGEST_COLUMN_TEXT_1 + ","
        + "TRIM(REPLACE(" + NoteColumns.SNIPPET + ", x'0A','')) AS " + SearchManager.SUGGEST_COLUMN_TEXT_2 + ","
        + R.drawable.search_result + " AS " + SearchManager.SUGGEST_COLUMN_ICON_1 + ","
        + "'" + Intent.ACTION_VIEW + "' AS " + SearchManager.SUGGEST_COLUMN_INTENT_ACTION + ","
        + "'" + Notes.TextNote.CONTENT_TYPE + "' AS " + SearchManager.SUGGEST_COLUMN_INTENT_DATA;

    /** 便签摘要模糊搜索 SQL：按关键字 LIKE 匹配，排除回收站与文件夹，只搜索便签类型 */
    private static String NOTES_SNIPPET_SEARCH_QUERY = "SELECT " + NOTES_SEARCH_PROJECTION
        + " FROM " + TABLE.NOTE
        + " WHERE " + NoteColumns.SNIPPET + " LIKE ?"
        + " AND " + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER
        + " AND " + NoteColumns.TYPE + "=" + Notes.TYPE_NOTE;

    /**
     * 功能说明：Provider 创建时初始化数据库辅助对象，完成数据库准备
     * @return 初始化成功返回 true
     */
    @Override
    public boolean onCreate() {
        // 获取数据库辅助单例，后续增删改查都通过它访问数据库
        mHelper = NotesDatabaseHelper.getInstance(getContext());
        return true;
    }

    /**
     * 功能说明：根据 URI 匹配结果查询 note 表或 data 表，并特殊处理搜索与搜索建议请求
     * @param uri 查询目标 URI，决定查哪张表、按什么条件查询
     * @param projection 需要返回的列，为 null 时返回全部列
     * @param selection 查询条件（不含 WHERE 关键字）
     * @param selectionArgs selection 中占位符对应的参数值
     * @param sortOrder 排序方式
     * @return 查询结果游标；搜索请求缺少关键字时返回 null
     */
    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        Cursor c = null;
        SQLiteDatabase db = mHelper.getReadableDatabase();
        String id = null;
        // 根据 URI 匹配结果分派到不同的查询分支
        switch (mMatcher.match(uri)) {
            // 查询 note 集合，条件与排序直接透传给数据库
            case URI_NOTE:
                c = db.query(TABLE.NOTE, projection, selection, selectionArgs, null, null,
                        sortOrder);
                break;
            case URI_NOTE_ITEM:
                // 路径第二段即记录 ID（如 note/12 中的 12），作为主查询条件
                id = uri.getPathSegments().get(1);
                // 按 ID 定位单条记录，并拼接调用方附加的查询条件
                c = db.query(TABLE.NOTE, projection, NoteColumns.ID + "=" + id
                        + parseSelection(selection), selectionArgs, null, null, sortOrder);
                break;
            // 查询 data 集合，条件与排序直接透传给数据库
            case URI_DATA:
                c = db.query(TABLE.DATA, projection, selection, selectionArgs, null, null,
                        sortOrder);
                break;
            case URI_DATA_ITEM:
                // 取路径中的记录 ID，按 ID 定位单条便签数据
                id = uri.getPathSegments().get(1);
                c = db.query(TABLE.DATA, projection, DataColumns.ID + "=" + id
                        + parseSelection(selection), selectionArgs, null, null, sortOrder);
                break;
            // 搜索与搜索建议共用同一套查询逻辑
            case URI_SEARCH:
            case URI_SEARCH_SUGGEST:
                // 搜索接口使用固定投影与排序，禁止调用方另行指定，避免结果格式错乱
                if (sortOrder != null || projection != null) {
                    throw new IllegalArgumentException(
                            "do not specify sortOrder, selection, selectionArgs, or projection" + "with this query");
                }

                String searchString = null;
                // 搜索建议的关键字取自 URI 路径第二段，普通搜索则取自 query 参数
                if (mMatcher.match(uri) == URI_SEARCH_SUGGEST) {
                    // 路径段数大于 1 才表示携带了关键字，否则按无关键字处理
                    if (uri.getPathSegments().size() > 1) {
                        searchString = uri.getPathSegments().get(1);
                    }
                } else {
                    searchString = uri.getQueryParameter("pattern");
                }

                // 关键字为空时直接返回 null，不执行无效的搜索
                if (TextUtils.isEmpty(searchString)) {
                    return null;
                }

                try {
                    // 把关键字包成 LIKE 通配形式，实现"包含即匹配"的模糊搜索
                    searchString = String.format("%%%s%%", searchString);
                    // 搜索时排除私密空间里的便签，避免未解锁就能从搜索结果看到私密内容
                    String searchQuery = NOTES_SNIPPET_SEARCH_QUERY;
                    long privateFolderId = Notes.getPrivateFolderId(getContext());
                    if (privateFolderId > 0) {
                        searchQuery = searchQuery + " AND " + NoteColumns.PARENT_ID + "<>"
                                + privateFolderId;
                    }
                    // 以参数绑定方式执行搜索 SQL，防止 SQL 注入
                    c = db.rawQuery(searchQuery,
                            new String[] { searchString });
                } catch (IllegalStateException ex) {
                    // 搜索失败仅记录日志，让调用方拿到 null 游标自行处理
                    Log.e(TAG, "got exception: " + ex.toString());
                }
                break;
            default:
                // 未注册的 URI 一律拒绝，防止越权访问
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
        if (c != null) {
            // 为游标注册内容观察者，数据变化时系统会通知监听方刷新界面
            c.setNotificationUri(getContext().getContentResolver(), uri);
        }
        return c;
    }

    /**
     * 功能说明：向 note 表或 data 表插入一条记录，插入成功后通知相关 URI 的观察者
     * @param uri 插入目标 URI，决定插入哪张表
     * @param values 待插入的列名与值
     * @return 携带新记录 ID 的 URI
     */
    @Override
    public Uri insert(Uri uri, ContentValues values) {
        SQLiteDatabase db = mHelper.getWritableDatabase();
        // 分别记录 data 表、note 表及最终插入的记录 ID，用于插入成功后的通知
        long dataId = 0, noteId = 0, insertedId = 0;
        // 根据 URI 匹配结果决定插入哪张表
        switch (mMatcher.match(uri)) {
            // 向 note 表插入新便签/文件夹，记录插入 ID 用于后续通知
            case URI_NOTE:
                insertedId = noteId = db.insert(TABLE.NOTE, null, values);
                break;
            case URI_DATA:
                // data 记录必须携带所属便签 ID，否则无法定位它属于哪条便签
                if (values.containsKey(DataColumns.NOTE_ID)) {
                    noteId = values.getAsLong(DataColumns.NOTE_ID);
                } else {
                    // 缺少 note_id 的数据格式非法，仅记录日志便于排查
                    Log.d(TAG, "Wrong data format without note id:" + values.toString());
                }
                insertedId = dataId = db.insert(TABLE.DATA, null, values);
                break;
            default:
                // 未注册的 URI 不允许插入
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
        // Notify the note uri
        // noteId 大于 0 才是有效便签记录，此时通知便签 URI 的观察者刷新
        if (noteId > 0) {
            getContext().getContentResolver().notifyChange(
                    ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId), null);
        }

        // Notify the data uri
        // dataId 大于 0 表示数据插入成功，通知数据 URI 的观察者
        if (dataId > 0) {
            getContext().getContentResolver().notifyChange(
                    ContentUris.withAppendedId(Notes.CONTENT_DATA_URI, dataId), null);
        }

        return ContentUris.withAppendedId(uri, insertedId);
    }

    /**
     * 功能说明：按 URI 删除 note 或 data 记录；系统文件夹（ID<=0）禁止删除，删除成功时通知观察者
     * @param uri 删除目标 URI
     * @param selection 删除条件（不含 WHERE 关键字）
     * @param selectionArgs 删除条件中占位符的参数值
     * @return 实际删除的记录数
     */
    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        int count = 0;
        String id = null;
        SQLiteDatabase db = mHelper.getWritableDatabase();
        boolean deleteData = false;
        // 根据 URI 匹配结果决定删除哪张表、采用何种条件
        switch (mMatcher.match(uri)) {
            case URI_NOTE:
                // 用括号包裹原条件避免运算优先级问题，并强制追加 ID>0 防止误删系统文件夹
                selection = "(" + selection + ") AND " + NoteColumns.ID + ">0 ";
                count = db.delete(TABLE.NOTE, selection, selectionArgs);
                break;
            case URI_NOTE_ITEM:
                id = uri.getPathSegments().get(1);

                 //ID 小于等于 0 的是系统文件夹，不允许删除
                long noteId = Long.valueOf(id);
                // 系统文件夹受保护，直接跳过删除
                if (noteId <= 0) {
                    break;
                }
                // 按 ID 定位单条便签并拼接附加条件执行删除
                count = db.delete(TABLE.NOTE,
                        NoteColumns.ID + "=" + id + parseSelection(selection), selectionArgs);
                break;
            // 删除 data 记录会影响便签内容展示，因此标记 deleteData，稍后通知便签 URI
            case URI_DATA:
                count = db.delete(TABLE.DATA, selection, selectionArgs);
                deleteData = true;
                break;
            case URI_DATA_ITEM:
                // 取路径中的记录 ID，按 ID 定位单条数据并拼接附加条件
                id = uri.getPathSegments().get(1);
                count = db.delete(TABLE.DATA,
                        DataColumns.ID + "=" + id + parseSelection(selection), selectionArgs);
                deleteData = true;
                break;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }
        // 确有记录被删除时才发送通知，避免无意义的刷新
        if (count > 0) {
            if (deleteData) {
                // data 变化会影响所属便签的摘要等内容，需同时通知便签 URI
                getContext().getContentResolver().notifyChange(Notes.CONTENT_NOTE_URI, null);
            }
            getContext().getContentResolver().notifyChange(uri, null);
        }
        return count;
    }

    /**
     * 功能说明：按 URI 更新 note 或 data 记录；更新便签前先递增其 version 用于同步判定，更新成功时通知观察者
     * @param uri 更新目标 URI
     * @param values 新的列值
     * @param selection 更新条件（不含 WHERE 关键字）
     * @param selectionArgs 更新条件中占位符的参数值
     * @return 实际更新的记录数
     */
    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        int count = 0;
        String id = null;
        SQLiteDatabase db = mHelper.getWritableDatabase();
        boolean updateData = false;
        // 根据 URI 匹配结果决定更新哪张表
        switch (mMatcher.match(uri)) {
            case URI_NOTE:
                // 更新前先把受影响便签的版本号加 1，供同步模块判断数据是否变化；-1 表示不按 ID 限定
                increaseNoteVersion(-1, selection, selectionArgs);
                count = db.update(TABLE.NOTE, values, selection, selectionArgs);
                break;
            case URI_NOTE_ITEM:
                // 取路径中的记录 ID，单条更新时按 ID 提升该条记录的版本号
                id = uri.getPathSegments().get(1);
                increaseNoteVersion(Long.valueOf(id), selection, selectionArgs);
                // 按 ID 定位单条便签并拼接附加条件执行更新
                count = db.update(TABLE.NOTE, values, NoteColumns.ID + "=" + id
                        + parseSelection(selection), selectionArgs);
                break;
            // 更新 data 记录会影响便签内容展示，标记 updateData 以便通知便签 URI
            case URI_DATA:
                count = db.update(TABLE.DATA, values, selection, selectionArgs);
                updateData = true;
                break;
            case URI_DATA_ITEM:
                // 取路径中的记录 ID，按 ID 定位单条数据并拼接附加条件
                id = uri.getPathSegments().get(1);
                count = db.update(TABLE.DATA, values, DataColumns.ID + "=" + id
                        + parseSelection(selection), selectionArgs);
                updateData = true;
                break;
            default:
                throw new IllegalArgumentException("Unknown URI " + uri);
        }

        // 确有记录被更新时才发送通知，避免无意义的刷新
        if (count > 0) {
            if (updateData) {
                // data 变化会影响所属便签的摘要等内容，需同时通知便签 URI
                getContext().getContentResolver().notifyChange(Notes.CONTENT_NOTE_URI, null);
            }
            getContext().getContentResolver().notifyChange(uri, null);
        }
        return count;
    }

    /**
     * 功能说明：把附加条件拼成 " AND (…)" 形式，用于和按 ID 定位的主条件组合
     * @param selection 附加的查询条件
     * @return 拼接后的条件字符串；selection 为空时返回空串
     */
    private String parseSelection(String selection) {
        // 空条件返回空串；非空条件用括号包裹，避免改变调用方条件的运算优先级
        return (!TextUtils.isEmpty(selection) ? " AND (" + selection + ')' : "");
    }

    /**
     * 功能说明：拼装并执行 UPDATE SQL，把符合条件的便签 version 字段加 1，用于同步版本控制
     * @param id 便签 ID，大于 0 时按 ID 定位，否则忽略 ID 条件
     * @param selection 附加条件，其中 ? 占位符将被 selectionArgs 依次替换
     * @param selectionArgs 附加条件中 ? 占位符的参数值
     */
    private void increaseNoteVersion(long id, String selection, String[] selectionArgs) {
        // 用 StringBuilder 拼装 SQL，120 是预估容量，减少扩容开销
        StringBuilder sql = new StringBuilder(120);
        sql.append("UPDATE ");
        sql.append(TABLE.NOTE);
        sql.append(" SET ");
        sql.append(NoteColumns.VERSION);
        sql.append("=" + NoteColumns.VERSION + "+1 ");

        // 存在任一条件时才追加 WHERE 子句
        if (id > 0 || !TextUtils.isEmpty(selection)) {
            sql.append(" WHERE ");
        }
        // ID 条件：只提升指定便签的版本号
        if (id > 0) {
            sql.append(NoteColumns.ID + "=" + String.valueOf(id));
        }
        if (!TextUtils.isEmpty(selection)) {
            // id 存在时用 AND 连接附加条件，否则把附加条件直接作为 WHERE 主体
            String selectString = id > 0 ? parseSelection(selection) : selection;
            // 手动把 ? 占位符替换为实际值（仅用于内部版本自增 SQL）
            for (String args : selectionArgs) {
                // replaceFirst 保证每次只替换第一个未处理的占位符
                selectString = selectString.replaceFirst("\\?", args);
            }
            sql.append(selectString);
        }

        // 执行拼装好的 SQL，完成符合条件的便签版本号自增
        mHelper.getWritableDatabase().execSQL(sql.toString());
    }

    /**
     * 功能说明：返回给定 URI 对应的 MIME 类型（本项目未实现，留待扩展）
     * @param uri 待判定的 URI
     * @return 目前固定返回 null
     */
    @Override
    public String getType(Uri uri) {
        // 尚未实现具体 MIME 类型返回逻辑，暂留空
        // TODO Auto-generated method stub
        return null;
    }

}
