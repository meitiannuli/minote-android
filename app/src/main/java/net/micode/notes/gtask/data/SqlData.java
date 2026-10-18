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

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.DataConstants;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.data.NotesDatabaseHelper.TABLE;
import net.micode.notes.gtask.exception.ActionFailureException;

import org.json.JSONException;
import org.json.JSONObject;


/**
 * 类名：SqlData
 * 功能：GTask 同步中“数据”（Data）表的数据库操作封装，负责把一条数据记录在本地数据库与同步 JSON 之间转换并落库
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class SqlData {
    /** 日志标签：输出日志时标识本类，便于按类过滤排查 */
    private static final String TAG = SqlData.class.getSimpleName();

    /** 无效 id 占位值，表示该记录尚未在数据库中创建 */
    private static final int INVALID_ID = -99999;

    /** 查询便签数据表时需要的列集合，顺序与下方列下标常量一一对应 */
    public static final String[] PROJECTION_DATA = new String[] {
            DataColumns.ID, DataColumns.MIME_TYPE, DataColumns.CONTENT, DataColumns.DATA1,
            DataColumns.DATA3
    };

    /** 数据 id 在查询结果中的列下标 */
    public static final int DATA_ID_COLUMN = 0;

    /** MIME 类型列的列下标 */
    public static final int DATA_MIME_TYPE_COLUMN = 1;

    /** 数据内容列的列下标 */
    public static final int DATA_CONTENT_COLUMN = 2;

    /** 附加字段 data1 的列下标（如通话记录号码等） */
    public static final int DATA_CONTENT_DATA_1_COLUMN = 3;

    /** 附加字段 data3 的列下标 */
    public static final int DATA_CONTENT_DATA_3_COLUMN = 4;

    /** 内容解析器：所有对本地数据库的读写都通过它进行 */
    private ContentResolver mContentResolver;

    /** 状态标记：true 表示这是一条尚未写入数据库的新记录 */
    private boolean mIsCreate;

    /** 数据记录在本地数据库中的 id */
    private long mDataId;

    /** 数据记录的 MIME 类型（便签文本、图片、音频等） */
    private String mDataMimeType;

    /** 数据记录的内容主体 */
    private String mDataContent;

    /** 数据记录的附加字段 data1 */
    private long mDataContentData1;

    /** 数据记录的附加字段 data3 */
    private String mDataContentData3;

    /** 变更集合：只记录与数据库不一致的字段，commit 时仅更新这些字段 */
    private ContentValues mDiffDataValues;

    /**
     * 功能说明：构造一条全新的数据记录，各字段初始化为默认值，等待 setContent 填充内容
     * @param context 上下文对象，用于取得内容解析器
     */
    public SqlData(Context context) {
        mContentResolver = context.getContentResolver();
        // 新记录处于“待创建”状态，commit 时会走插入流程
        mIsCreate = true;
        // 无效 id 表示尚未在数据库中分配主键
        mDataId = INVALID_ID;
        // MIME 类型缺省按普通便签文本处理
        mDataMimeType = DataConstants.NOTE;
        mDataContent = "";
        mDataContentData1 = 0;
        mDataContentData3 = "";
        // 变更集合用于收集与数据库不一致的字段
        mDiffDataValues = new ContentValues();
    }

    /**
     * 功能说明：从数据库游标构造数据记录，读取游标当前行填充各字段
     * @param context 上下文对象，用于取得内容解析器
     * @param c 已定位到目标行的游标
     */
    public SqlData(Context context, Cursor c) {
        mContentResolver = context.getContentResolver();
        // 来自数据库的记录按“已存在”处理，commit 时走更新流程
        mIsCreate = false;
        loadFromCursor(c);
        mDiffDataValues = new ContentValues();
    }

    /**
     * 功能说明：按列下标依次从游标当前行读取各字段值
     * @param c 已定位到目标行的游标
     */
    private void loadFromCursor(Cursor c) {
        // 列下标与 PROJECTION_DATA 中的声明顺序保持一致
        mDataId = c.getLong(DATA_ID_COLUMN);
        mDataMimeType = c.getString(DATA_MIME_TYPE_COLUMN);
        mDataContent = c.getString(DATA_CONTENT_COLUMN);
        mDataContentData1 = c.getLong(DATA_CONTENT_DATA_1_COLUMN);
        mDataContentData3 = c.getString(DATA_CONTENT_DATA_3_COLUMN);
    }

    /**
     * 功能说明：解析同步 JSON 中的字段更新本记录，并把发生变化（或新建）的字段记入变更集合
     * @param js 待解析的同步 JSON 对象
     * @throws JSONException JSON 字段类型与预期不符时抛出
     */
    public void setContent(JSONObject js) throws JSONException {
        // 下面各字段采用同一模式：JSON 中缺少该字段时使用默认值；
        // 新建记录或字段值发生变化时才记入变更集合，避免无谓的数据库写操作
        // 解析记录 id：缺省为无效 id，插入时由数据库自动分配
        long dataId = js.has(DataColumns.ID) ? js.getLong(DataColumns.ID) : INVALID_ID;
        if (mIsCreate || mDataId != dataId) {
            mDiffDataValues.put(DataColumns.ID, dataId);
        }
        mDataId = dataId;

        // 解析 MIME 类型：缺省按普通便签文本处理
        String dataMimeType = js.has(DataColumns.MIME_TYPE) ? js.getString(DataColumns.MIME_TYPE)
                : DataConstants.NOTE;
        if (mIsCreate || !mDataMimeType.equals(dataMimeType)) {
            mDiffDataValues.put(DataColumns.MIME_TYPE, dataMimeType);
        }
        mDataMimeType = dataMimeType;

        // 解析内容主体：缺省为空串
        String dataContent = js.has(DataColumns.CONTENT) ? js.getString(DataColumns.CONTENT) : "";
        if (mIsCreate || !mDataContent.equals(dataContent)) {
            mDiffDataValues.put(DataColumns.CONTENT, dataContent);
        }
        mDataContent = dataContent;

        // 解析附加字段 data1：缺省为 0
        long dataContentData1 = js.has(DataColumns.DATA1) ? js.getLong(DataColumns.DATA1) : 0;
        if (mIsCreate || mDataContentData1 != dataContentData1) {
            mDiffDataValues.put(DataColumns.DATA1, dataContentData1);
        }
        mDataContentData1 = dataContentData1;

        // 解析附加字段 data3：缺省为空串
        String dataContentData3 = js.has(DataColumns.DATA3) ? js.getString(DataColumns.DATA3) : "";
        if (mIsCreate || !mDataContentData3.equals(dataContentData3)) {
            mDiffDataValues.put(DataColumns.DATA3, dataContentData3);
        }
        mDataContentData3 = dataContentData3;
    }

    /**
     * 功能说明：把本记录的内容打包成同步 JSON 对象
     * @return 记录内容 JSON；记录尚未写入数据库时返回 null
     * @throws JSONException JSON 构造失败时抛出
     */
    public JSONObject getContent() throws JSONException {
        // 尚未落库的记录没有有效 id，无法参与同步
        if (mIsCreate) {
            Log.e(TAG, "it seems that we haven't created this in database yet");
            return null;
        }
        // 按约定的字段名依次写入 id、类型、内容与附加字段
        JSONObject js = new JSONObject();
        js.put(DataColumns.ID, mDataId);
        js.put(DataColumns.MIME_TYPE, mDataMimeType);
        js.put(DataColumns.CONTENT, mDataContent);
        js.put(DataColumns.DATA1, mDataContentData1);
        js.put(DataColumns.DATA3, mDataContentData3);
        return js;
    }

    /**
     * 功能说明：把本记录的变更写入本地数据库：新建记录执行插入，已有记录执行更新（可选版本校验）
     * @param noteId 本记录所属便签的 id
     * @param validateVersion 更新时是否需要校验便签版本号，防止覆盖同步期间用户的新修改
     * @param version 校验用的便签版本号；不校验时该参数被忽略
     */
    public void commit(long noteId, boolean validateVersion, long version) {

        if (mIsCreate) {
            // 无效 id 交给数据库自动生成，先从变更集合中移除该无效值
            if (mDataId == INVALID_ID && mDiffDataValues.containsKey(DataColumns.ID)) {
                mDiffDataValues.remove(DataColumns.ID);
            }

            // 记录所属便签的 id，然后插入数据记录
            mDiffDataValues.put(DataColumns.NOTE_ID, noteId);
            Uri uri = mContentResolver.insert(Notes.CONTENT_DATA_URI, mDiffDataValues);
            try {
                // 从返回 uri 的最后一段解析出数据库新分配的主键
                mDataId = Long.valueOf(uri.getPathSegments().get(1));
            } catch (NumberFormatException e) {
                Log.e(TAG, "Get note id error :" + e.toString());
                // id 解析失败说明插入未成功，抛出异常中止本次同步操作
                throw new ActionFailureException("create note failed");
            }
        } else {
            // 有字段变更才执行更新，避免无谓的数据库写操作
            if (mDiffDataValues.size() > 0) {
                int result = 0;
                if (!validateVersion) {
                    // 普通更新：只按记录 id 定位目标行
                    result = mContentResolver.update(ContentUris.withAppendedId(
                            Notes.CONTENT_DATA_URI, mDataId), mDiffDataValues, null, null);
                } else {
                    // 带版本校验的更新：仅当所属便签的版本号与传入值一致时才更新，
                    // 防止同步进行中用户又修改了便签导致覆盖新内容
                    result = mContentResolver.update(ContentUris.withAppendedId(
                            Notes.CONTENT_DATA_URI, mDataId), mDiffDataValues,
                            " ? in (SELECT " + NoteColumns.ID + " FROM " + TABLE.NOTE
                                    + " WHERE " + NoteColumns.VERSION + "=?)", new String[] {
                                    String.valueOf(noteId), String.valueOf(version)
                            });
                }
                // 影响行数为 0 说明更新未生效（可能数据已被并发修改），记录日志即可
                if (result == 0) {
                    Log.w(TAG, "there is no update. maybe user updates note when syncing");
                }
            }
        }

        // 变更已落库，清空变更集合；此后按“已存在”记录处理
        mDiffDataValues.clear();
        mIsCreate = false;
    }

    /**
     * 功能说明：获取数据记录在本地数据库中的 id
     * @return 记录 id；尚未落库时为 INVALID_ID
     */
    public long getId() {
        return mDataId;
    }
}
