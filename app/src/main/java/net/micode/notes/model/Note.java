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

package net.micode.notes.model;
import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.OperationApplicationException;
import android.net.Uri;
import android.os.RemoteException;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.CallNote;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.data.Notes.TextNote;

import java.util.ArrayList;


/**
 * 类名：Note
 * 功能：便签数据模型，缓存单条便签的修改值与文本/通话数据，负责把本地修改同步到数据库中
 * 所属模块：net.micode.notes.model（数据模型层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class Note {
    /** 便签本体待写入数据库的变更字段缓存（键值对形式） */
    private ContentValues mNoteDiffValues;
    /** 便签附带的文本数据与通话记录数据模型 */
    private NoteData mNoteData;
    /** 日志标签，用于标识日志来源 */
    private static final String TAG = "Note";
    /**
     * Create a new note id for adding a new note to databases
     * 功能说明：在指定文件夹下插入一条新便签，并返回系统分配的便签 ID
     * @param context 应用上下文，用于获取 ContentResolver
     * @param folderId 新便签所属的文件夹 ID
     * @return 新便签的 ID
     */
    public static synchronized long getNewNoteId(Context context, long folderId) {
        // Create a new note in the database
        // 先在数据库中插入一条新便签，借助数据库自增机制生成便签 ID
        ContentValues values = new ContentValues();
        long createdTime = System.currentTimeMillis();
        // 创建时间与修改时间均初始化为当前时间
        values.put(NoteColumns.CREATED_DATE, createdTime);
        values.put(NoteColumns.MODIFIED_DATE, createdTime);
        values.put(NoteColumns.TYPE, Notes.TYPE_NOTE);
        // 标记为本地修改，待后台同步上传
        values.put(NoteColumns.LOCAL_MODIFIED, 1);
        values.put(NoteColumns.PARENT_ID, folderId);
        Uri uri = context.getContentResolver().insert(Notes.CONTENT_NOTE_URI, values);

        long noteId = 0;
        try {
            // 返回的 Uri 形如 content://.../note/id，取最后一段即为新记录 ID
            noteId = Long.valueOf(uri.getPathSegments().get(1));
        } catch (NumberFormatException e) {
            // 解析 ID 失败时记录错误日志并把 ID 归零，避免携带非法值
            Log.e(TAG, "Get note id error :" + e.toString());
            noteId = 0;
        }
        // ID 为 -1 说明插入未成功，抛出异常让调用方知晓
        if (noteId == -1) {
            throw new IllegalStateException("Wrong note id:" + noteId);
        }
        return noteId;
    }

    /**
     * 功能说明：构造方法，初始化便签变更值集合与便签数据对象
     */
    public Note() {
        mNoteDiffValues = new ContentValues();
        mNoteData = new NoteData();
    }

    /**
     * 功能说明：设置便签的某个属性值，并自动标记该便签已被本地修改
     * @param key 属性对应的数据库列名
     * @param value 属性值
     */
    public void setNoteValue(String key, String value) {
        mNoteDiffValues.put(key, value);
        // 每次修改属性都同步更新"本地已修改"标记与修改时间，供后台同步判断
        mNoteDiffValues.put(NoteColumns.LOCAL_MODIFIED, 1);
        mNoteDiffValues.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
    }

    /**
     * 功能说明：设置文本数据的字段值
     * @param key 文本数据字段名
     * @param value 字段值
     */
    public void setTextData(String key, String value) {
        mNoteData.setTextData(key, value);
    }

    /**
     * 功能说明：设置文本数据记录的 ID
     * @param id 文本数据 ID
     */
    public void setTextDataId(long id) {
        mNoteData.setTextDataId(id);
    }

    /**
     * 功能说明：获取文本数据记录的 ID
     * @return 文本数据 ID
     */
    public long getTextDataId() {
        return mNoteData.mTextDataId;
    }

    /**
     * 功能说明：设置通话数据记录的 ID
     * @param id 通话数据 ID
     */
    public void setCallDataId(long id) {
        mNoteData.setCallDataId(id);
    }

    /**
     * 功能说明：设置通话记录的字段值
     * @param key 通话记录字段名
     * @param value 字段值
     */
    public void setCallData(String key, String value) {
        mNoteData.setCallData(key, value);
    }

    /**
     * 功能说明：判断便签是否有本地未同步的修改（属性或数据任一发生变化即为 true）
     * @return true 表示有本地修改待同步，false 表示无
     */
    public boolean isLocalModified() {
        return mNoteDiffValues.size() > 0 || mNoteData.isLocalModified();
    }

    /**
     * 功能说明：把便签缓存的本地修改同步到数据库（先更新便签本体，再写入数据记录）
     * @param context 应用上下文，用于获取 ContentResolver
     * @param noteId 要同步的便签 ID
     * @return 同步成功返回 true，失败返回 false
     */
    public boolean syncNote(Context context, long noteId) {
        // 便签 ID 非法时拒绝同步，防止误更新其他记录
        if (noteId <= 0) {
            throw new IllegalArgumentException("Wrong note id:" + noteId);
        }

        // 没有本地修改则无需同步，直接视为成功
        if (!isLocalModified()) {
            return true;
        }

        /**
         * In theory, once data changed, the note should be updated on {@link NoteColumns#LOCAL_MODIFIED} and
         * {@link NoteColumns#MODIFIED_DATE}. For data safety, though update note fails, we also update the
         * note data info
         * 理论上数据一旦变化，本地修改标记与修改时间都应更新；出于数据安全考虑，
         * 即使便签本体更新失败，仍会继续尝试更新便签的数据内容。
         */
        if (context.getContentResolver().update(
                ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId), mNoteDiffValues, null,
                null) == 0) {
            // 受影响行数为 0 表示本体更新失败，仅记录日志，继续同步数据部分
            Log.e(TAG, "Update note error, should not happen");
            // Do not return, fall through
        }
        // 清空已提交的属性缓存，避免下次重复写入
        mNoteDiffValues.clear();

        if (mNoteData.isLocalModified()
                && (mNoteData.pushIntoContentResolver(context, noteId) == null)) {
            // 数据部分写入失败，整体同步判为失败
            return false;
        }

        return true;
    }

    /**
     * 内部类 NoteData：封装便签的文本数据与通话记录数据，并负责把它们写入数据库
     */
    private class NoteData {
        /** 文本数据在 data 表中的记录 ID */
        private long mTextDataId;

        /** 文本数据待写入数据库的字段值缓存 */
        private ContentValues mTextDataValues;

        /** 通话记录数据在 data 表中的记录 ID */
        private long mCallDataId;

        /** 通话数据待写入数据库的字段值缓存 */
        private ContentValues mCallDataValues;

        /** 日志标签 */
        private static final String TAG = "NoteData";

        /**
         * 功能说明：构造方法，初始化文本数据与通话数据的值集合
         */
        public NoteData() {
            mTextDataValues = new ContentValues();
            mCallDataValues = new ContentValues();
            mTextDataId = 0;
            mCallDataId = 0;
        }

        /**
         * 功能说明：判断文本数据或通话数据是否有待写入的本地修改
         * @return 有修改返回 true
         */
        boolean isLocalModified() {
            return mTextDataValues.size() > 0 || mCallDataValues.size() > 0;
        }

        /**
         * 功能说明：设置文本数据记录的 ID，ID 必须大于 0
         * @param id 文本数据 ID
         */
        void setTextDataId(long id) {
            // 非法 ID 直接抛出异常，防止脏数据入库
            if(id <= 0) {
                throw new IllegalArgumentException("Text data id should larger than 0");
            }
            mTextDataId = id;
        }

        /**
         * 功能说明：设置通话数据记录的 ID，ID 必须大于 0
         * @param id 通话数据 ID
         */
        void setCallDataId(long id) {
            if (id <= 0) {
                throw new IllegalArgumentException("Call data id should larger than 0");
            }
            mCallDataId = id;
        }

        /**
         * 功能说明：设置通话记录的字段值，并同步更新便签的本地修改标记与修改时间
         * @param key 通话记录字段名
         * @param value 字段值
         */
        void setCallData(String key, String value) {
            mCallDataValues.put(key, value);
            // 数据变化后把便签标记为本地已修改，供同步流程识别
            mNoteDiffValues.put(NoteColumns.LOCAL_MODIFIED, 1);
            mNoteDiffValues.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
        }

        /**
         * 功能说明：设置文本数据的字段值，并同步更新便签的本地修改标记与修改时间
         * @param key 文本数据字段名
         * @param value 字段值
         */
        void setTextData(String key, String value) {
            mTextDataValues.put(key, value);
            mNoteDiffValues.put(NoteColumns.LOCAL_MODIFIED, 1);
            mNoteDiffValues.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
        }

        /**
         * 功能说明：将缓存的数据变更写入 ContentResolver；数据记录尚不存在则先插入，已存在则并入批量更新
         * @param context 应用上下文，用于获取 ContentResolver
         * @param noteId 数据所属便签的 ID
         * @return 写入成功返回对应便签的 Uri，失败返回 null
         */
        Uri pushIntoContentResolver(Context context, long noteId) {
            /**
             * Check for safety
             * 先做安全性校验：便签 ID 非法时拒绝写入
             */
            if (noteId <= 0) {
                throw new IllegalArgumentException("Wrong note id:" + noteId);
            }

            // 操作列表用于把多条更新操作打包成一次批量事务执行，保证原子性
            ArrayList<ContentProviderOperation> operationList = new ArrayList<ContentProviderOperation>();
            ContentProviderOperation.Builder builder = null;

            if(mTextDataValues.size() > 0) {
                // 把数据关联到所属便签
                mTextDataValues.put(DataColumns.NOTE_ID, noteId);
                if (mTextDataId == 0) {
                    // ID 为 0 表示该数据记录尚未入库，需要执行插入操作
                    mTextDataValues.put(DataColumns.MIME_TYPE, TextNote.CONTENT_ITEM_TYPE);
                    Uri uri = context.getContentResolver().insert(Notes.CONTENT_DATA_URI,
                            mTextDataValues);
                    try {
                        // 从插入返回的 Uri 中解析出新记录 ID
                        setTextDataId(Long.valueOf(uri.getPathSegments().get(1)));
                    } catch (NumberFormatException e) {
                        // 解析失败说明插入未成功，清空缓存并放弃本次同步
                        Log.e(TAG, "Insert new text data fail with noteId" + noteId);
                        mTextDataValues.clear();
                        return null;
                    }
                } else {
                    // 记录已存在，构造更新操作加入批量列表，稍后统一提交
                    builder = ContentProviderOperation.newUpdate(ContentUris.withAppendedId(
                            Notes.CONTENT_DATA_URI, mTextDataId));
                    builder.withValues(mTextDataValues);
                    operationList.add(builder.build());
                }
                // 提交后清空缓存，防止重复写入
                mTextDataValues.clear();
            }

            if(mCallDataValues.size() > 0) {
                mCallDataValues.put(DataColumns.NOTE_ID, noteId);
                if (mCallDataId == 0) {
                    // 通话数据尚未入库，先插入并指定 MIME 类型
                    mCallDataValues.put(DataColumns.MIME_TYPE, CallNote.CONTENT_ITEM_TYPE);
                    Uri uri = context.getContentResolver().insert(Notes.CONTENT_DATA_URI,
                            mCallDataValues);
                    try {
                        setCallDataId(Long.valueOf(uri.getPathSegments().get(1)));
                    } catch (NumberFormatException e) {
                        Log.e(TAG, "Insert new call data fail with noteId" + noteId);
                        mCallDataValues.clear();
                        return null;
                    }
                } else {
                    // 通话数据已存在，构造更新操作加入批量列表
                    builder = ContentProviderOperation.newUpdate(ContentUris.withAppendedId(
                            Notes.CONTENT_DATA_URI, mCallDataId));
                    builder.withValues(mCallDataValues);
                    operationList.add(builder.build());
                }
                mCallDataValues.clear();
            }

            if (operationList.size() > 0) {
                try {
                    // 有批量操作时一次性提交，避免多次进程间通信
                    ContentProviderResult[] results = context.getContentResolver().applyBatch(
                            Notes.AUTHORITY, operationList);
                    return (results == null || results.length == 0 || results[0] == null) ? null
                            : ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId);
                } catch (RemoteException e) {
                    // 事务提交异常时记录日志并返回 null，由调用方判为同步失败
                    Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
                    return null;
                } catch (OperationApplicationException e) {
                    Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
                    return null;
                }
            }
            return null;
        }
    }
}
