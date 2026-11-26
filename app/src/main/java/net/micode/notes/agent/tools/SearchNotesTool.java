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

package net.micode.notes.agent.tools;

import android.content.Context;
import android.database.Cursor;

import net.micode.notes.agent.Tool;
import net.micode.notes.agent.ToolResult;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.tool.DataUtils;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 类名：SearchNotesTool
 * 功能：按关键词搜索便签，返回 id 与摘要；结果排除私密空间
 * 所属模块：net.micode.notes.agent.tools（Agent 工具）
 */
public class SearchNotesTool implements Tool {
    /** 单次最多返回的便签数 */
    private static final int LIMIT = 10;

    /** 应用上下文 */
    private final Context mContext;

    /**
     * 功能说明：构造工具
     * @param context 上下文
     */
    public SearchNotesTool(Context context) {
        mContext = context.getApplicationContext();
    }

    public String name() {
        return "search_notes";
    }

    public String description() {
        return "按关键词搜索便签正文，返回便签 id 与摘要，最多 10 条";
    }

    public String parametersJson() {
        return "{\"type\":\"object\",\"properties\":{\"query\":{\"type\":\"string\","
                + "\"description\":\"搜索关键词\"}},\"required\":[\"query\"]}";
    }

    public ToolResult execute(String argumentsJson) throws Exception {
        JSONObject args = new JSONObject(argumentsJson == null ? "{}" : argumentsJson);
        String query = args.optString("query", "").trim();
        if (query.length() == 0) {
            throw new IllegalArgumentException("query 不能为空");
        }
        long privateFolderId = Notes.getPrivateFolderId(mContext);
        String selection = NoteColumns.SNIPPET + " LIKE ? AND " + NoteColumns.PARENT_ID
                + "<>" + Notes.ID_TRASH_FOLER + " AND " + NoteColumns.TYPE + "="
                + Notes.TYPE_NOTE;
        if (privateFolderId > 0) {
            selection += " AND " + NoteColumns.PARENT_ID + "<>" + privateFolderId;
        }
        Cursor cursor = mContext.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID, NoteColumns.SNIPPET
                }, selection, new String[] {
                    "%" + query + "%"
                }, NoteColumns.MODIFIED_DATE + " DESC");
        JSONArray notes = new JSONArray();
        int count = 0;
        if (cursor != null) {
            try {
                while (cursor.moveToNext() && count < LIMIT) {
                    try {
                        JSONObject note = new JSONObject();
                        note.put("id", cursor.getLong(0));
                        note.put("snippet",
                                DataUtils.stripImagePlaceholders(cursor.getString(1)));
                        notes.put(note);
                        count++;
                    } catch (Exception e) {
                        // 单条拼装失败不影响其它结果
                    }
                }
            } finally {
                cursor.close();
            }
        }
        return new ToolResult("搜索到 " + count + " 条便签", notes.toString());
    }
}
