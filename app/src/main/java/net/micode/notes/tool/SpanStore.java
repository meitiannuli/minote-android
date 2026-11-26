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

import android.content.ContentResolver;
import android.content.ContentValues;
import android.database.Cursor;
import android.text.TextUtils;

import net.micode.notes.data.Notes;

/**
 * 类名：SpanStore
 * 功能：正文富文本样式的读写：一条便签对应 data 表里一行 JSON，
 * 保存时整体覆盖，读取不到则返回 null
 * 所属模块：net.micode.notes.tool（工具层）
 */
public final class SpanStore {
    /** 工具类不允许实例化 */
    private SpanStore() {
    }

    /**
     * 功能说明：保存某条便签的样式 JSON；空内容时只清理旧行
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @param json 样式 JSON 数组
     */
    public static void save(ContentResolver resolver, long noteId, String json) {
        if (noteId <= 0) {
            return;
        }
        // 先删旧行，保证一条便签只有一份样式
        resolver.delete(Notes.CONTENT_DATA_URI,
                Notes.DataColumns.NOTE_ID + "=? AND " + Notes.DataColumns.MIME_TYPE + "=?",
                new String[] {
                        String.valueOf(noteId), Notes.SpanNote.CONTENT_ITEM_TYPE
                });
        if (TextUtils.isEmpty(json) || "[]".equals(json)) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put(Notes.DataColumns.NOTE_ID, noteId);
        values.put(Notes.DataColumns.MIME_TYPE, Notes.SpanNote.CONTENT_ITEM_TYPE);
        values.put(Notes.DataColumns.CONTENT, "");
        values.put(Notes.SpanNote.SPANS, json);
        resolver.insert(Notes.CONTENT_DATA_URI, values);
    }

    /**
     * 功能说明：读取某条便签的样式 JSON
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return JSON 字符串；没有样式时返回 null
     */
    public static String load(ContentResolver resolver, long noteId) {
        if (noteId <= 0) {
            return null;
        }
        Cursor cursor = resolver.query(Notes.CONTENT_DATA_URI,
                new String[] {
                    Notes.SpanNote.SPANS
                },
                Notes.DataColumns.NOTE_ID + "=? AND " + Notes.DataColumns.MIME_TYPE + "=?",
                new String[] {
                        String.valueOf(noteId), Notes.SpanNote.CONTENT_ITEM_TYPE
                }, null);
        if (cursor != null) {
            try {
                if (cursor.moveToFirst()) {
                    return cursor.getString(0);
                }
            } finally {
                cursor.close();
            }
        }
        return null;
    }
}
