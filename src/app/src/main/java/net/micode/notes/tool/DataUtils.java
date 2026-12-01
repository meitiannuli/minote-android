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

package net.micode.notes.tool;

import android.content.ContentProviderOperation;
import android.content.ContentProviderResult;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.OperationApplicationException;
import android.database.Cursor;
import android.os.RemoteException;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.CallNote;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.ui.NotesListAdapter.AppWidgetAttribute;

import java.util.ArrayList;
import java.util.HashSet;


/**
 * 类名：DataUtils
 * 功能：数据处理工具类，提供便签的批量删除、移动以及各类数据库查询的静态操作方法
 * 所属模块：net.micode.notes.tool（工具层）
 */
public class DataUtils {
    /** 日志标签，供 Log 输出使用 */
    public static final String TAG = "DataUtils";

    /**
     * 功能说明：通过批量事务删除一组便签记录
     * @param resolver 内容解析器，用于访问便签数据库
     * @param ids 待删除的便签 ID 集合
     * @return 全部删除成功返回 true，否则返回 false
     */
    public static boolean batchDeleteNotes(ContentResolver resolver, HashSet<Long> ids) {
        // 集合为 null 视为无可删除内容，直接返回成功
        if (ids == null) {
            Log.d(TAG, "the ids is null");
            return true;
        }
        // 空集合同样无需执行批量操作
        if (ids.size() == 0) {
            Log.d(TAG, "no id is in the hashset");
            return true;
        }

        ArrayList<ContentProviderOperation> operationList = new ArrayList<ContentProviderOperation>();
        // 遍历 ID 集合，为每条便签构造删除操作并入批
        for (long id : ids) {
            if(id == Notes.ID_ROOT_FOLDER) {
                // 根目录是系统保留文件夹，绝不允许删除
                Log.e(TAG, "Don't delete system folder root");
                continue;
            }
            ContentProviderOperation.Builder builder = ContentProviderOperation
                    .newDelete(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, id));
            operationList.add(builder.build());
        }
        try {
            // 将删除操作打包成一次事务提交，保证原子性
            ContentProviderResult[] results = resolver.applyBatch(Notes.AUTHORITY, operationList);
            if (results == null || results.length == 0 || results[0] == null) {
                // 返回结果为空说明事务未成功执行
                Log.d(TAG, "delete notes failed, ids:" + ids.toString());
                return false;
            }
            return true;
        } catch (RemoteException e) {
            // 进程间通信或事务应用异常时记录日志并返回失败
            Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
        } catch (OperationApplicationException e) {
            Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
        }
        return false;
    }

    /**
     * 功能说明：将单条便签移动到目标文件夹
     * @param resolver 内容解析器
     * @param id 便签 ID
     * @param srcFolderId 原文件夹 ID（记录到 ORIGIN_PARENT_ID 列，供 GTask 同步时识别便签是否被移动）
     * @param desFolderId 目标文件夹 ID
     */
    public static void moveNoteToFoler(ContentResolver resolver, long id, long srcFolderId, long desFolderId) {
        ContentValues values = new ContentValues();
        values.put(NoteColumns.PARENT_ID, desFolderId);
        // 同时保存原文件夹 ID，供 GTask 同步时识别便签是否被移动
        values.put(NoteColumns.ORIGIN_PARENT_ID, srcFolderId);
        // 标记本地已修改，触发后续同步
        values.put(NoteColumns.LOCAL_MODIFIED, 1);
        resolver.update(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, id), values, null, null);
    }

    /**
     * 功能说明：将一组便签批量移动到指定文件夹
     * @param resolver 内容解析器
     * @param ids 待移动的便签 ID 集合
     * @param folderId 目标文件夹 ID
     * @return 移动成功返回 true，失败返回 false
     */
    public static boolean batchMoveToFolder(ContentResolver resolver, HashSet<Long> ids,
            long folderId) {
        if (ids == null) {
            Log.d(TAG, "the ids is null");
            return true;
        }

        ArrayList<ContentProviderOperation> operationList = new ArrayList<ContentProviderOperation>();
        // 为每条便签构造"更新父文件夹"操作并入批
        for (long id : ids) {
            ContentProviderOperation.Builder builder = ContentProviderOperation
                    .newUpdate(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, id));
            builder.withValue(NoteColumns.PARENT_ID, folderId);
            // 移动属于本地修改，需打标记以便后台同步
            builder.withValue(NoteColumns.LOCAL_MODIFIED, 1);
            operationList.add(builder.build());
        }

        try {
            ContentProviderResult[] results = resolver.applyBatch(Notes.AUTHORITY, operationList);
            if (results == null || results.length == 0 || results[0] == null) {
                Log.d(TAG, "delete notes failed, ids:" + ids.toString());
                return false;
            }
            return true;
        } catch (RemoteException e) {
            Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
        } catch (OperationApplicationException e) {
            Log.e(TAG, String.format("%s: %s", e.toString(), e.getMessage()));
        }
        return false;
    }

    /**
     * 功能说明：把一组便签移入回收站，同时刷新修改时间，便于回收站按删除时间排序与 30 天清理
     * @param resolver 内容解析器
     * @param ids 待移入回收站的便签 ID 集合
     * @return 成功返回 true
     */
    public static boolean batchMoveToTrash(ContentResolver resolver, HashSet<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return true;
        }
        ArrayList<ContentProviderOperation> operationList =
                new ArrayList<ContentProviderOperation>();
        long now = System.currentTimeMillis();
        for (long id : ids) {
            // 先记下便签原来的文件夹，恢复时才能回到原处（私密空间也在其中）
            long origin = Notes.ID_ROOT_FOLDER;
            Cursor cursor = resolver.query(
                    ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, id),
                    new String[] {
                            NoteColumns.PARENT_ID
                    }, null, null, null);
            if (cursor != null) {
                if (cursor.moveToFirst()) {
                    origin = cursor.getLong(0);
                }
                cursor.close();
            }
            ContentProviderOperation.Builder builder = ContentProviderOperation
                    .newUpdate(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, id));
            builder.withValue(NoteColumns.PARENT_ID, Notes.ID_TRASH_FOLER);
            builder.withValue(NoteColumns.ORIGIN_PARENT_ID, origin);
            builder.withValue(NoteColumns.MODIFIED_DATE, now);
            builder.withValue(NoteColumns.LOCAL_MODIFIED, 1);
            operationList.add(builder.build());
        }
        try {
            ContentProviderResult[] results = resolver.applyBatch(Notes.AUTHORITY, operationList);
            return results != null && results.length > 0 && results[0] != null;
        } catch (Exception e) {
            Log.e(TAG, "move to trash failed: " + e.getMessage());
        }
        return false;
    }

    /**
     * Get the all folder count except system folders {@link Notes#TYPE_SYSTEM}}
     * 功能说明：统计用户可见（排除回收站）的文件夹总数
     * @param resolver 内容解析器
     * @return 文件夹数量，查询失败返回 0
     */
    public static int getUserFolderCount(ContentResolver resolver) {
        // 使用 COUNT(*) 聚合查询统计文件夹个数
        Cursor cursor =resolver.query(Notes.CONTENT_NOTE_URI,
                new String[] { "COUNT(*)" },
                // 只统计类型为文件夹且不在回收站中的记录
                NoteColumns.TYPE + "=? AND " + NoteColumns.PARENT_ID + "<>?",
                new String[] { String.valueOf(Notes.TYPE_FOLDER), String.valueOf(Notes.ID_TRASH_FOLER)},
                null);

        int count = 0;
        if(cursor != null) {
            if(cursor.moveToFirst()) {
                try {
                    count = cursor.getInt(0);
                } catch (IndexOutOfBoundsException e) {
                    // 结果集为空导致取值越界时，按 0 处理
                    Log.e(TAG, "get folder count failed:" + e.toString());
                } finally {
                    // 无论成功与否都确保关闭游标，避免资源泄漏
                    cursor.close();
                }
            }
        }
        return count;
    }

    /**
     * 功能说明：判断指定 ID 且指定类型的便签是否可见（存在且不在回收站中）
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @param type 便签类型
     * @return 存在且可见返回 true
     */
    public static boolean visibleInNoteDatabase(ContentResolver resolver, long noteId, int type) {
        // 回收站中的便签对用户不可见，查询条件中予以排除
        Cursor cursor = resolver.query(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId),
                null,
                NoteColumns.TYPE + "=? AND " + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER,
                new String [] {String.valueOf(type)},
                null);

        boolean exist = false;
        if (cursor != null) {
            // 有结果行即视为可见
            if (cursor.getCount() > 0) {
                exist = true;
            }
            cursor.close();
        }
        return exist;
    }

    /**
     * 功能说明：判断指定 ID 的便签是否存在于数据库中
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return 存在返回 true
     */
    public static boolean existInNoteDatabase(ContentResolver resolver, long noteId) {
        Cursor cursor = resolver.query(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId),
                null, null, null, null);

        boolean exist = false;
        if (cursor != null) {
            if (cursor.getCount() > 0) {
                exist = true;
            }
            cursor.close();
        }
        return exist;
    }

    /**
     * 功能说明：判断指定 ID 的数据记录是否存在于数据库中
     * @param resolver 内容解析器
     * @param dataId 数据记录 ID
     * @return 存在返回 true
     */
    public static boolean existInDataDatabase(ContentResolver resolver, long dataId) {
        Cursor cursor = resolver.query(ContentUris.withAppendedId(Notes.CONTENT_DATA_URI, dataId),
                null, null, null, null);

        boolean exist = false;
        if (cursor != null) {
            if (cursor.getCount() > 0) {
                exist = true;
            }
            cursor.close();
        }
        return exist;
    }

    /**
     * 功能说明：检查是否存在同名且可见（非回收站）的文件夹
     * @param resolver 内容解析器
     * @param name 文件夹名称
     * @return 已存在同名文件夹返回 true
     */
    public static boolean checkVisibleFolderName(ContentResolver resolver, String name) {
        // 文件夹名称保存在摘要（SNIPPET）字段，按名称精确匹配且排除回收站
        Cursor cursor = resolver.query(Notes.CONTENT_NOTE_URI, null,
                NoteColumns.TYPE + "=" + Notes.TYPE_FOLDER +
                " AND " + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER +
                " AND " + NoteColumns.SNIPPET + "=?",
                new String[] { name }, null);
        boolean exist = false;
        if(cursor != null) {
            if(cursor.getCount() > 0) {
                exist = true;
            }
            cursor.close();
        }
        return exist;
    }

    /**
     * 功能说明：获取指定文件夹下所有便签关联的桌面小部件信息
     * @param resolver 内容解析器
     * @param folderId 文件夹 ID
     * @return 小部件信息集合（自动去重），无结果返回 null
     */
    public static HashSet<AppWidgetAttribute> getFolderNoteWidget(ContentResolver resolver, long folderId) {
        // 查询该文件夹下便签的小部件 ID 与类型
        Cursor c = resolver.query(Notes.CONTENT_NOTE_URI,
                new String[] { NoteColumns.WIDGET_ID, NoteColumns.WIDGET_TYPE },
                NoteColumns.PARENT_ID + "=?",
                new String[] { String.valueOf(folderId) },
                null);

        HashSet<AppWidgetAttribute> set = null;
        if (c != null) {
            if (c.moveToFirst()) {
                set = new HashSet<AppWidgetAttribute>();
                do {
                    try {
                        // 解析每行结果并放入 HashSet，自动去除重复小部件
                        AppWidgetAttribute widget = new AppWidgetAttribute();
                        widget.widgetId = c.getInt(0);
                        widget.widgetType = c.getInt(1);
                        set.add(widget);
                    } catch (IndexOutOfBoundsException e) {
                        // 个别行解析失败不影响其他行，记录日志后继续
                        Log.e(TAG, e.toString());
                    }
                } while (c.moveToNext());
            }
            c.close();
        }
        return set;
    }

    /**
     * 功能说明：根据便签 ID 查询通话记录中的电话号码
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return 电话号码，未找到返回空字符串
     */
    public static String getCallNumberByNoteId(ContentResolver resolver, long noteId) {
        // 按便签 ID 与通话数据 MIME 类型精确查询
        Cursor cursor = resolver.query(Notes.CONTENT_DATA_URI,
                new String [] { CallNote.PHONE_NUMBER },
                CallNote.NOTE_ID + "=? AND " + CallNote.MIME_TYPE + "=?",
                new String [] { String.valueOf(noteId), CallNote.CONTENT_ITEM_TYPE },
                null);

        if (cursor != null && cursor.moveToFirst()) {
            try {
                return cursor.getString(0);
            } catch (IndexOutOfBoundsException e) {
                // 取值越界时记录日志，返回空字符串表示未找到
                Log.e(TAG, "Get call number fails " + e.toString());
            } finally {
                cursor.close();
            }
        }
        return "";
    }

    /**
     * 功能说明：根据电话号码与通话时间反查对应的通话便签 ID
     * @param resolver 内容解析器
     * @param phoneNumber 电话号码
     * @param callDate 通话时间（毫秒时间戳）
     * @return 便签 ID，未找到返回 0
     */
    public static long getNoteIdByPhoneNumberAndCallDate(ContentResolver resolver, String phoneNumber, long callDate) {
        // 使用数据库内置函数 PHONE_NUMBERS_EQUAL 做号码匹配，可忽略号码格式差异
        Cursor cursor = resolver.query(Notes.CONTENT_DATA_URI,
                new String [] { CallNote.NOTE_ID },
                CallNote.CALL_DATE + "=? AND " + CallNote.MIME_TYPE + "=? AND PHONE_NUMBERS_EQUAL("
                + CallNote.PHONE_NUMBER + ",?)",
                new String [] { String.valueOf(callDate), CallNote.CONTENT_ITEM_TYPE, phoneNumber },
                null);

        if (cursor != null) {
            if (cursor.moveToFirst()) {
                try {
                    return cursor.getLong(0);
                } catch (IndexOutOfBoundsException e) {
                    Log.e(TAG, "Get call note id fails " + e.toString());
                }
            }
            cursor.close();
        }
        return 0;
    }

    /**
     * 功能说明：获取指定便签的摘要内容
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return 摘要文本；便签不存在时返回空字符串，查询失败（cursor 为 null）时抛出异常
     */
    public static String getSnippetById(ContentResolver resolver, long noteId) {
        Cursor cursor = resolver.query(Notes.CONTENT_NOTE_URI,
                new String [] { NoteColumns.SNIPPET },
                NoteColumns.ID + "=?",
                new String [] { String.valueOf(noteId)},
                null);

        if (cursor != null) {
            String snippet = "";
            if (cursor.moveToFirst()) {
                snippet = cursor.getString(0);
            }
            cursor.close();
            return snippet;
        }
        // 游标为 null 说明查询失败，抛出异常提示调用方（便签不存在时上面已返回空字符串）
        throw new IllegalArgumentException("Note is not found with id: " + noteId);
    }

    /**
     * 功能说明：将摘要格式化为单行文本（去掉首尾空白并截断到第一个换行符）
     * @param snippet 原始摘要
     * @return 格式化后的摘要
     */
    public static String getFormattedSnippet(String snippet) {
        if (snippet != null) {
            // 先把图片占位符换成可读文字，再去掉首尾空白
            snippet = stripImagePlaceholders(snippet).trim();
            int index = snippet.indexOf('\n');
            if (index != -1) {
                // 摘要只显示第一行，截断到第一个换行符
                snippet = snippet.substring(0, index);
            }
        }
        return snippet;
    }

    /**
     * 功能说明：把正文里的图片占位符替换成可读文字，供列表、导出、分享、小部件等纯文本出口使用
     * @param text 原始文本，可能包含图片占位字符 U+FFFC
     * @return 替换后的文本；入参为空时返回原值
     */
    public static String stripImagePlaceholders(String text) {
        if (text == null) {
            return null;
        }
        return text.replace(Notes.ImageNote.PLACEHOLDER_STRING, Notes.ImageNote.TEXT_PLACEHOLDER);
    }
}
