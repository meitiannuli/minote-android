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

package net.micode.notes.gtask.data;

import android.appwidget.AppWidgetManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.exception.ActionFailureException;
import net.micode.notes.tool.GTaskStringUtils;
import net.micode.notes.tool.ResourceParser;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;


/**
 * 类名：SqlNote
 * 功能：GTask 同步中“便签”（Note）表的数据库操作封装，负责便签及其数据记录在本地数据库与同步 JSON 之间的转换、提交与版本校验
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class SqlNote {
    /** 日志标签：输出日志时标识本类，便于按类过滤排查 */
    private static final String TAG = SqlNote.class.getSimpleName();

    /** 无效 id 占位值，表示便签尚未在数据库中创建 */
    private static final int INVALID_ID = -99999;

    /** 查询便签表所需的列集合，顺序与下方列下标常量一一对应 */
    public static final String[] PROJECTION_NOTE = new String[] {
            NoteColumns.ID, NoteColumns.ALERTED_DATE, NoteColumns.BG_COLOR_ID,
            NoteColumns.CREATED_DATE, NoteColumns.HAS_ATTACHMENT, NoteColumns.MODIFIED_DATE,
            NoteColumns.NOTES_COUNT, NoteColumns.PARENT_ID, NoteColumns.SNIPPET, NoteColumns.TYPE,
            NoteColumns.WIDGET_ID, NoteColumns.WIDGET_TYPE, NoteColumns.SYNC_ID,
            NoteColumns.LOCAL_MODIFIED, NoteColumns.ORIGIN_PARENT_ID, NoteColumns.GTASK_ID,
            NoteColumns.VERSION
    };

    /** 便签 id 的列下标 */
    public static final int ID_COLUMN = 0;

    /** 提醒时间的列下标 */
    public static final int ALERTED_DATE_COLUMN = 1;

    /** 背景颜色 id 的列下标 */
    public static final int BG_COLOR_ID_COLUMN = 2;

    /** 创建时间的列下标 */
    public static final int CREATED_DATE_COLUMN = 3;

    /** 是否有附件的列下标 */
    public static final int HAS_ATTACHMENT_COLUMN = 4;

    /** 修改时间的列下标 */
    public static final int MODIFIED_DATE_COLUMN = 5;

    /** 子便签数量的列下标 */
    public static final int NOTES_COUNT_COLUMN = 6;

    /** 父文件夹 id 的列下标 */
    public static final int PARENT_ID_COLUMN = 7;

    /** 摘要的列下标 */
    public static final int SNIPPET_COLUMN = 8;

    /** 类型（系统文件夹/普通文件夹/便签）的列下标 */
    public static final int TYPE_COLUMN = 9;

    /** 桌面小部件 id 的列下标 */
    public static final int WIDGET_ID_COLUMN = 10;

    /** 桌面小部件类型的列下标 */
    public static final int WIDGET_TYPE_COLUMN = 11;

    /** 同步 id（上次同步时服务器的最后修改时间）的列下标 */
    public static final int SYNC_ID_COLUMN = 12;

    /** 本地修改标记的列下标（0 表示未修改） */
    public static final int LOCAL_MODIFIED_COLUMN = 13;

    /** 原始父文件夹 id 的列下标 */
    public static final int ORIGIN_PARENT_ID_COLUMN = 14;

    /** GTask id 的列下标 */
    public static final int GTASK_ID_COLUMN = 15;

    /** 版本号的列下标（用于更新时的并发校验） */
    public static final int VERSION_COLUMN = 16;

    /** 上下文对象，用于查询资源与系统服务 */
    private Context mContext;

    /** 内容解析器：所有对本地数据库的读写都通过它进行 */
    private ContentResolver mContentResolver;

    /** 状态标记：true 表示这是一条尚未写入数据库的新便签 */
    private boolean mIsCreate;

    /** 便签在本地数据库中的 id */
    private long mId;

    /** 提醒时间（毫秒时间戳） */
    private long mAlertDate;

    /** 背景颜色资源 id */
    private int mBgColorId;

    /** 创建时间（毫秒时间戳） */
    private long mCreatedDate;

    /** 附件标记：1 表示有附件 */
    private int mHasAttachment;

    /** 修改时间（毫秒时间戳） */
    private long mModifiedDate;

    /** 父文件夹 id */
    private long mParentId;

    /** 便签摘要文本 */
    private String mSnippet;

    /** 类型：系统文件夹 / 普通文件夹 / 普通便签 */
    private int mType;

    /** 绑定桌面小部件的 id */
    private int mWidgetId;

    /** 桌面小部件类型 */
    private int mWidgetType;

    /** 原始父文件夹 id（从系统文件夹还原时使用） */
    private long mOriginParent;

    /** 本地版本号：每次提交修改前自增，用作更新时的乐观锁 */
    private long mVersion;

    /** 便签字段变更集合：只记录与数据库不一致的字段 */
    private ContentValues mDiffNoteValues;

    /** 该便签下的全部数据记录（SqlData） */
    private ArrayList<SqlData> mDataList;

    /**
     * 功能说明：构造一条全新的便签，各字段按“新建便签”的默认值初始化
     * @param context 上下文对象
     */
    public SqlNote(Context context) {
        mContext = context;
        mContentResolver = context.getContentResolver();
        // 新便签处于“待创建”状态，commit 时走插入流程
        mIsCreate = true;
        // 无效 id 表示尚未分配数据库主键
        mId = INVALID_ID;
        mAlertDate = 0;
        // 背景颜色使用系统默认值
        mBgColorId = ResourceParser.getDefaultBgId(context);
        // 创建时间与修改时间都取当前时刻
        mCreatedDate = System.currentTimeMillis();
        mHasAttachment = 0;
        mModifiedDate = System.currentTimeMillis();
        mParentId = 0;
        mSnippet = "";
        // 新便签默认是普通便签类型
        mType = Notes.TYPE_NOTE;
        // 尚未绑定桌面小部件，使用无效小部件 id
        mWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;
        mWidgetType = Notes.TYPE_WIDGET_INVALIDE;
        mOriginParent = 0;
        mVersion = 0;
        mDiffNoteValues = new ContentValues();
        mDataList = new ArrayList<SqlData>();
    }

    /**
     * 功能说明：从数据库游标构造便签对象，并加载其全部数据记录
     * @param context 上下文对象
     * @param c 已定位到目标行的游标
     */
    public SqlNote(Context context, Cursor c) {
        mContext = context;
        mContentResolver = context.getContentResolver();
        // 来自数据库的记录按“已存在”处理，commit 时走更新流程
        mIsCreate = false;
        loadFromCursor(c);
        mDataList = new ArrayList<SqlData>();
        // 只有普通便签才携带数据记录，文件夹不需要
        if (mType == Notes.TYPE_NOTE)
            loadDataContent();
        mDiffNoteValues = new ContentValues();
    }

    /**
     * 功能说明：按数据库 id 查询并构造便签对象，同时加载其数据记录
     * @param context 上下文对象
     * @param id 便签在数据库中的 id
     */
    public SqlNote(Context context, long id) {
        mContext = context;
        mContentResolver = context.getContentResolver();
        // 按 id 查询出的记录属于“已存在”状态
        mIsCreate = false;
        loadFromCursor(id);
        mDataList = new ArrayList<SqlData>();
        // 只有普通便签才携带数据记录
        if (mType == Notes.TYPE_NOTE)
            loadDataContent();
        mDiffNoteValues = new ContentValues();

    }

    /**
     * 功能说明：按 id 查询便签记录，并把查询结果交给重载方法 loadFromCursor(Cursor) 填充字段
     * @param id 便签的数据库 id
     */
    private void loadFromCursor(long id) {
        Cursor c = null;
        try {
            // 按主键查询指定 id 的便签
            c = mContentResolver.query(Notes.CONTENT_NOTE_URI, PROJECTION_NOTE, "(_id=?)",
                    new String[] {
                        String.valueOf(id)
                    }, null);
            if (c != null) {
                // 游标可用时移动到第一行并逐列读取
                c.moveToNext();
                loadFromCursor(c);
            } else {
                Log.w(TAG, "loadFromCursor: cursor = null");
            }
        } finally {
            // 无论是否发生异常都要关闭游标，避免资源泄漏
            if (c != null)
                c.close();
        }
    }

    /**
     * 功能说明：按列下标从游标当前行读取便签各字段
     * @param c 已定位到目标行的游标
     */
    private void loadFromCursor(Cursor c) {
        // 列下标与 PROJECTION_NOTE 的声明顺序保持一致
        mId = c.getLong(ID_COLUMN);
        mAlertDate = c.getLong(ALERTED_DATE_COLUMN);
        mBgColorId = c.getInt(BG_COLOR_ID_COLUMN);
        mCreatedDate = c.getLong(CREATED_DATE_COLUMN);
        mHasAttachment = c.getInt(HAS_ATTACHMENT_COLUMN);
        mModifiedDate = c.getLong(MODIFIED_DATE_COLUMN);
        mParentId = c.getLong(PARENT_ID_COLUMN);
        mSnippet = c.getString(SNIPPET_COLUMN);
        mType = c.getInt(TYPE_COLUMN);
        mWidgetId = c.getInt(WIDGET_ID_COLUMN);
        mWidgetType = c.getInt(WIDGET_TYPE_COLUMN);
        mVersion = c.getLong(VERSION_COLUMN);
    }

    /**
     * 功能说明：查询该便签名下的全部数据记录，逐个包装成 SqlData 加入列表
     */
    private void loadDataContent() {
        Cursor c = null;
        // 重新加载前先清空旧列表，避免重复
        mDataList.clear();
        try {
            // 按所属便签 id 查询数据表
            c = mContentResolver.query(Notes.CONTENT_DATA_URI, SqlData.PROJECTION_DATA,
                    "(note_id=?)", new String[] {
                        String.valueOf(mId)
                    }, null);
            if (c != null) {
                // 没有数据记录属正常情况（如新建的空便签），记录日志后返回
                if (c.getCount() == 0) {
                    Log.w(TAG, "it seems that the note has not data");
                    return;
                }
                // 遍历所有数据记录，逐条加载
                while (c.moveToNext()) {
                    SqlData data = new SqlData(mContext, c);
                    mDataList.add(data);
                }
            } else {
                Log.w(TAG, "loadDataContent: cursor = null");
            }
        } finally {
            // 使用完关闭游标，避免资源泄漏
            if (c != null)
                c.close();
        }
    }

    /**
     * 功能说明：用同步 JSON 的内容更新本便签：按类型解析便签字段，并同步其全部数据记录
     * @param js 服务器返回或本地打包的同步 JSON 对象
     * @return 解析并应用成功返回 true；JSON 解析失败返回 false
     */
    public boolean setContent(JSONObject js) {
        try {
            // 先取出便签主体部分
            JSONObject note = js.getJSONObject(GTaskStringUtils.META_HEAD_NOTE);
            if (note.getInt(NoteColumns.TYPE) == Notes.TYPE_SYSTEM) {
                // 系统文件夹由系统维护，不允许从同步数据修改
                Log.w(TAG, "cannot set system folder");
            } else if (note.getInt(NoteColumns.TYPE) == Notes.TYPE_FOLDER) {
                // for folder we can only update the snnipet and type
                // 文件夹只需同步摘要（即文件夹名）和类型两个字段
                String snippet = note.has(NoteColumns.SNIPPET) ? note
                        .getString(NoteColumns.SNIPPET) : "";
                if (mIsCreate || !mSnippet.equals(snippet)) {
                    mDiffNoteValues.put(NoteColumns.SNIPPET, snippet);
                }
                mSnippet = snippet;

                int type = note.has(NoteColumns.TYPE) ? note.getInt(NoteColumns.TYPE)
                        : Notes.TYPE_NOTE;
                if (mIsCreate || mType != type) {
                    mDiffNoteValues.put(NoteColumns.TYPE, type);
                }
                mType = type;
            } else if (note.getInt(NoteColumns.TYPE) == Notes.TYPE_NOTE) {
                // 取出数据记录数组，稍后逐条应用
                JSONArray dataArray = js.getJSONArray(GTaskStringUtils.META_HEAD_DATA);
                // 以下每个字段采用同一模式：JSON 中缺少该字段时使用默认值；
                // 新建便签或字段值发生变化时才记入变更集合，避免无谓的数据库写操作
                // 解析便签 id
                long id = note.has(NoteColumns.ID) ? note.getLong(NoteColumns.ID) : INVALID_ID;
                if (mIsCreate || mId != id) {
                    mDiffNoteValues.put(NoteColumns.ID, id);
                }
                mId = id;

                // 解析提醒时间
                long alertDate = note.has(NoteColumns.ALERTED_DATE) ? note
                        .getLong(NoteColumns.ALERTED_DATE) : 0;
                if (mIsCreate || mAlertDate != alertDate) {
                    mDiffNoteValues.put(NoteColumns.ALERTED_DATE, alertDate);
                }
                mAlertDate = alertDate;

                // 解析背景颜色，缺省使用系统默认背景
                int bgColorId = note.has(NoteColumns.BG_COLOR_ID) ? note
                        .getInt(NoteColumns.BG_COLOR_ID) : ResourceParser.getDefaultBgId(mContext);
                if (mIsCreate || mBgColorId != bgColorId) {
                    mDiffNoteValues.put(NoteColumns.BG_COLOR_ID, bgColorId);
                }
                mBgColorId = bgColorId;

                // 解析创建时间，缺省取当前时刻
                long createDate = note.has(NoteColumns.CREATED_DATE) ? note
                        .getLong(NoteColumns.CREATED_DATE) : System.currentTimeMillis();
                if (mIsCreate || mCreatedDate != createDate) {
                    mDiffNoteValues.put(NoteColumns.CREATED_DATE, createDate);
                }
                mCreatedDate = createDate;

                // 解析附件标记，缺省为无附件
                int hasAttachment = note.has(NoteColumns.HAS_ATTACHMENT) ? note
                        .getInt(NoteColumns.HAS_ATTACHMENT) : 0;
                if (mIsCreate || mHasAttachment != hasAttachment) {
                    mDiffNoteValues.put(NoteColumns.HAS_ATTACHMENT, hasAttachment);
                }
                mHasAttachment = hasAttachment;

                // 解析修改时间，缺省取当前时刻
                long modifiedDate = note.has(NoteColumns.MODIFIED_DATE) ? note
                        .getLong(NoteColumns.MODIFIED_DATE) : System.currentTimeMillis();
                if (mIsCreate || mModifiedDate != modifiedDate) {
                    mDiffNoteValues.put(NoteColumns.MODIFIED_DATE, modifiedDate);
                }
                mModifiedDate = modifiedDate;

                // 解析父文件夹 id，缺省为根
                long parentId = note.has(NoteColumns.PARENT_ID) ? note
                        .getLong(NoteColumns.PARENT_ID) : 0;
                if (mIsCreate || mParentId != parentId) {
                    mDiffNoteValues.put(NoteColumns.PARENT_ID, parentId);
                }
                mParentId = parentId;

                // 解析摘要，缺省为空串
                String snippet = note.has(NoteColumns.SNIPPET) ? note
                        .getString(NoteColumns.SNIPPET) : "";
                if (mIsCreate || !mSnippet.equals(snippet)) {
                    mDiffNoteValues.put(NoteColumns.SNIPPET, snippet);
                }
                mSnippet = snippet;

                // 解析类型，缺省按普通便签处理
                int type = note.has(NoteColumns.TYPE) ? note.getInt(NoteColumns.TYPE)
                        : Notes.TYPE_NOTE;
                if (mIsCreate || mType != type) {
                    mDiffNoteValues.put(NoteColumns.TYPE, type);
                }
                mType = type;

                // 解析桌面小部件 id，缺省为无效 id
                int widgetId = note.has(NoteColumns.WIDGET_ID) ? note.getInt(NoteColumns.WIDGET_ID)
                        : AppWidgetManager.INVALID_APPWIDGET_ID;
                if (mIsCreate || mWidgetId != widgetId) {
                    mDiffNoteValues.put(NoteColumns.WIDGET_ID, widgetId);
                }
                mWidgetId = widgetId;

                // 解析桌面小部件类型
                int widgetType = note.has(NoteColumns.WIDGET_TYPE) ? note
                        .getInt(NoteColumns.WIDGET_TYPE) : Notes.TYPE_WIDGET_INVALIDE;
                if (mIsCreate || mWidgetType != widgetType) {
                    mDiffNoteValues.put(NoteColumns.WIDGET_TYPE, widgetType);
                }
                mWidgetType = widgetType;

                // 解析原始父文件夹 id，缺省为 0
                long originParent = note.has(NoteColumns.ORIGIN_PARENT_ID) ? note
                        .getLong(NoteColumns.ORIGIN_PARENT_ID) : 0;
                if (mIsCreate || mOriginParent != originParent) {
                    mDiffNoteValues.put(NoteColumns.ORIGIN_PARENT_ID, originParent);
                }
                mOriginParent = originParent;

                // 遍历数据记录数组，按 id 与本地已有记录配对后逐条更新
                for (int i = 0; i < dataArray.length(); i++) {
                    JSONObject data = dataArray.getJSONObject(i);
                    SqlData sqlData = null;
                    // 数据记录携带 id 时，尝试在本地已有记录中找到匹配项进行更新
                    if (data.has(DataColumns.ID)) {
                        long dataId = data.getLong(DataColumns.ID);
                        for (SqlData temp : mDataList) {
                            if (dataId == temp.getId()) {
                                sqlData = temp;
                            }
                        }
                    }

                    // 本地没有对应记录，说明是新增的数据记录，创建并加入列表
                    if (sqlData == null) {
                        sqlData = new SqlData(mContext);
                        mDataList.add(sqlData);
                    }

                    // 交给 SqlData 自行解析字段并记录变更
                    sqlData.setContent(data);
                }
            }
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            // 解析失败时整体放弃本次更新，返回失败供上层处理
            return false;
        }
        return true;
    }

    /**
     * 功能说明：把本便签及其全部数据记录打包成同步 JSON
     * @return 同步 JSON 对象；便签未落库或构造失败时返回 null
     */
    public JSONObject getContent() {
        try {
            JSONObject js = new JSONObject();

            // 尚未落库的便签没有有效 id，不能参与同步
            if (mIsCreate) {
                Log.e(TAG, "it seems that we haven't created this in database yet");
                return null;
            }

            JSONObject note = new JSONObject();
            if (mType == Notes.TYPE_NOTE) {
                // 普通便签打包全部字段
                note.put(NoteColumns.ID, mId);
                note.put(NoteColumns.ALERTED_DATE, mAlertDate);
                note.put(NoteColumns.BG_COLOR_ID, mBgColorId);
                note.put(NoteColumns.CREATED_DATE, mCreatedDate);
                note.put(NoteColumns.HAS_ATTACHMENT, mHasAttachment);
                note.put(NoteColumns.MODIFIED_DATE, mModifiedDate);
                note.put(NoteColumns.PARENT_ID, mParentId);
                note.put(NoteColumns.SNIPPET, mSnippet);
                note.put(NoteColumns.TYPE, mType);
                note.put(NoteColumns.WIDGET_ID, mWidgetId);
                note.put(NoteColumns.WIDGET_TYPE, mWidgetType);
                note.put(NoteColumns.ORIGIN_PARENT_ID, mOriginParent);
                js.put(GTaskStringUtils.META_HEAD_NOTE, note);

                // 逐个收集数据记录内容，尚未落库的空记录跳过
                JSONArray dataArray = new JSONArray();
                for (SqlData sqlData : mDataList) {
                    JSONObject data = sqlData.getContent();
                    if (data != null) {
                        dataArray.put(data);
                    }
                }
                js.put(GTaskStringUtils.META_HEAD_DATA, dataArray);
            } else if (mType == Notes.TYPE_FOLDER || mType == Notes.TYPE_SYSTEM) {
                // 文件夹与系统文件夹只同步 id、类型与摘要
                note.put(NoteColumns.ID, mId);
                note.put(NoteColumns.TYPE, mType);
                note.put(NoteColumns.SNIPPET, mSnippet);
                js.put(GTaskStringUtils.META_HEAD_NOTE, note);
            }

            return js;
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
        }
        return null;
    }

    /**
     * 功能说明：设置父文件夹 id，并记入变更集合
     * @param id 父文件夹的数据库 id
     */
    public void setParentId(long id) {
        mParentId = id;
        mDiffNoteValues.put(NoteColumns.PARENT_ID, id);
    }

    /**
     * 功能说明：记录便签对应的 GTask id（同步成功后回填）
     * @param gid GTask 服务器侧 id
     */
    public void setGtaskId(String gid) {
        mDiffNoteValues.put(NoteColumns.GTASK_ID, gid);
    }

    /**
     * 功能说明：记录本次同步时服务器的最后修改时间，作为下次比较的基准
     * @param syncId 服务器最后修改时间戳
     */
    public void setSyncId(long syncId) {
        mDiffNoteValues.put(NoteColumns.SYNC_ID, syncId);
    }

    /**
     * 功能说明：清除本地修改标记（同步完成后调用，表示本地与服务器已一致）
     */
    public void resetLocalModified() {
        mDiffNoteValues.put(NoteColumns.LOCAL_MODIFIED, 0);
    }

    /**
     * 功能说明：获取便签在数据库中的 id
     * @return 便签 id
     */
    public long getId() {
        return mId;
    }

    /**
     * 功能说明：获取父文件夹 id
     * @return 父文件夹 id
     */
    public long getParentId() {
        return mParentId;
    }

    /**
     * 功能说明：获取便签摘要
     * @return 摘要文本
     */
    public String getSnippet() {
        return mSnippet;
    }

    /**
     * 功能说明：判断本对象是否为普通便签（而非文件夹）
     * @return 是普通便签返回 true
     */
    public boolean isNoteType() {
        return mType == Notes.TYPE_NOTE;
    }

    /**
     * 功能说明：把本便签的变更写入数据库：新建执行插入，已有执行更新（可选版本校验），并递归提交其全部数据记录
     * @param validateVersion 更新时是否校验版本号，防止覆盖同步期间用户的新修改
     */
    public void commit(boolean validateVersion) {
        if (mIsCreate) {
            // 无效 id 交给数据库自动生成，先从变更集合中移除该无效值
            if (mId == INVALID_ID && mDiffNoteValues.containsKey(NoteColumns.ID)) {
                mDiffNoteValues.remove(NoteColumns.ID);
            }

            // 插入便签记录
            Uri uri = mContentResolver.insert(Notes.CONTENT_NOTE_URI, mDiffNoteValues);
            try {
                // 从返回 uri 的最后一段解析出数据库新分配的主键
                mId = Long.valueOf(uri.getPathSegments().get(1));
            } catch (NumberFormatException e) {
                Log.e(TAG, "Get note id error :" + e.toString());
                // 解析失败说明插入未成功，抛出异常中止本次同步
                throw new ActionFailureException("create note failed");
            }
            // id 为 0 说明创建失败（0 为系统保留值）
            if (mId == 0) {
                throw new IllegalStateException("Create thread id failed");
            }

            // 便签创建成功后，逐条提交其数据记录
            if (mType == Notes.TYPE_NOTE) {
                for (SqlData sqlData : mDataList) {
                    sqlData.commit(mId, false, -1);
                }
            }
        } else {
            // 更新必须针对有效 id（根文件夹与通话记录文件夹除外）
            if (mId <= 0 && mId != Notes.ID_ROOT_FOLDER && mId != Notes.ID_CALL_RECORD_FOLDER) {
                Log.e(TAG, "No such note");
                throw new IllegalStateException("Try to update note with invalid id");
            }
            if (mDiffNoteValues.size() > 0) {
                // 每次提交前先递增版本号，作为本次更新的乐观锁依据
                mVersion ++;
                int result = 0;
                if (!validateVersion) {
                    // 不校验版本：直接按 id 更新
                    result = mContentResolver.update(Notes.CONTENT_NOTE_URI, mDiffNoteValues, "("
                            + NoteColumns.ID + "=?)", new String[] {
                        String.valueOf(mId)
                    });
                } else {
                    // 校验版本：仅当数据库版本号不大于本地版本号时才更新，防止覆盖他人修改
                    result = mContentResolver.update(Notes.CONTENT_NOTE_URI, mDiffNoteValues, "("
                            + NoteColumns.ID + "=?) AND (" + NoteColumns.VERSION + "<=?)",
                            new String[] {
                                    String.valueOf(mId), String.valueOf(mVersion)
                            });
                }
                // 影响行数为 0 说明更新未生效，可能用户正在同步期间修改了便签
                if (result == 0) {
                    Log.w(TAG, "there is no update. maybe user updates note when syncing");
                }
            }

            // 数据记录随便签一起提交，版本校验参数原样传递
            if (mType == Notes.TYPE_NOTE) {
                for (SqlData sqlData : mDataList) {
                    sqlData.commit(mId, validateVersion, mVersion);
                }
            }
        }

        // refresh local info
        // 提交后重新从数据库读取，保证内存状态与数据库一致
        loadFromCursor(mId);
        if (mType == Notes.TYPE_NOTE)
            loadDataContent();

        // 变更已落库，清空变更集合；此后按“已存在”记录处理
        mDiffNoteValues.clear();
        mIsCreate = false;
    }
}
