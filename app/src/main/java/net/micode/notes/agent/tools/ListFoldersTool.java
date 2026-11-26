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

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * 类名：ListFoldersTool
 * 功能：列出用户文件夹（排除回收站与私密空间）
 * 所属模块：net.micode.notes.agent.tools（Agent 工具）
 */
public class ListFoldersTool implements Tool {
    /** 应用上下文 */
    private final Context mContext;

    /**
     * 功能说明：构造工具
     * @param context 上下文
     */
    public ListFoldersTool(Context context) {
        mContext = context.getApplicationContext();
    }

    public String name() {
        return "list_folders";
    }

    public String description() {
        return "列出用户的便签文件夹（不含回收站和私密空间），返回 id 与名称";
    }

    public String parametersJson() {
        return "{\"type\":\"object\",\"properties\":{}}";
    }

    public ToolResult execute(String argumentsJson) {
        long privateFolderId = Notes.getPrivateFolderId(mContext);
        String selection = NoteColumns.TYPE + "=" + Notes.TYPE_FOLDER
                + " AND " + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER;
        if (privateFolderId > 0) {
            selection += " AND " + NoteColumns.ID + "<>" + privateFolderId;
        }
        Cursor cursor = mContext.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID, NoteColumns.SNIPPET
                }, selection, null, NoteColumns.MODIFIED_DATE + " DESC");
        JSONArray folders = new JSONArray();
        int count = 0;
        if (cursor != null) {
            try {
                while (cursor.moveToNext()) {
                    try {
                        JSONObject folder = new JSONObject();
                        folder.put("id", cursor.getLong(0));
                        folder.put("name", cursor.getString(1));
                        folders.put(folder);
                        count++;
                    } catch (Exception e) {
                        // 单条拼装失败不影响其它结果
                    }
                }
            } finally {
                cursor.close();
            }
        }
        return new ToolResult("找到 " + count + " 个文件夹", folders.toString());
    }
}
