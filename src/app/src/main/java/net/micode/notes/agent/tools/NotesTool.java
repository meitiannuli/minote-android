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

import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;

import net.micode.notes.agent.Tool;
import net.micode.notes.agent.ToolResult;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 类名：NotesTool
 * 功能：便签资源型工具：用 action 区分“列文件夹 / 搜索 / 读取 / 修改”，
 * 修改只允许 bg_color、pinned 两个白名单字段，避免一个功能一个工具类
 * 所属模块：net.micode.notes.agent.tools（Agent 工具）
 */
public class NotesTool implements Tool {
    /** search 单次最多返回条数 */
    private static final int SEARCH_LIMIT = 10;

    /** 应用上下文 */
    private final Context mContext;

    /**
     * 功能说明：构造工具
     * @param context 上下文
     */
    public NotesTool(Context context) {
        mContext = context.getApplicationContext();
    }

    public String name() {
        return "notes";
    }

    public String description() {
        return "便签操作。action=list_folders 列出文件夹；action=search 按关键词搜索（query）；\n"
                + "action=get 读取一条便签（id）；action=update 修改便签（id + fields），\n"
                + "fields 仅支持 bg_color（黄色/蓝色/白色/绿色/红色）与 pinned（true/false）。\n"
                + "修改前必须先用 search 或 get 确认便签 id。";
    }

    public String parametersJson() {
        return "{\"type\":\"object\",\"properties\":{"
                + "\"action\":{\"type\":\"string\","
                + "\"enum\":[\"list_folders\",\"search\",\"get\",\"update\"],"
                + "\"description\":\"要执行的操作\"},"
                + "\"query\":{\"type\":\"string\",\"description\":\"search 的搜索关键词\"},"
                + "\"id\":{\"type\":\"integer\",\"description\":\"get/update 的便签 id\"},"
                + "\"fields\":{\"type\":\"object\",\"description\":\"update 要修改的字段\","
                + "\"properties\":{"
                + "\"bg_color\":{\"type\":\"string\",\"enum\":[\"黄色\",\"蓝色\",\"白色\",\"绿色\",\"红色\"]},"
                + "\"pinned\":{\"type\":\"boolean\"}},"
                + "\"additionalProperties\":false}},"
                + "\"required\":[\"action\"]}";
    }

    /**
     * 功能说明：按 action 分发到具体处理逻辑
     * @param argumentsJson 模型参数
     * @return 执行结果
     * @throws Exception 参数不合法或操作失败
     */
    public ToolResult execute(String argumentsJson) throws Exception {
        JSONObject args = new JSONObject(argumentsJson == null ? "{}" : argumentsJson);
        String action = args.optString("action", "").trim();
        if ("list_folders".equals(action)) {
            return listFolders();
        }
        if ("search".equals(action)) {
            return search(args.optString("query", "").trim());
        }
        if ("get".equals(action)) {
            return get(args.optLong("id", -1));
        }
        if ("update".equals(action)) {
            return update(args.optLong("id", -1), args.optJSONObject("fields"));
        }
        throw new IllegalArgumentException("不支持的动作：" + action);
    }

    /**
     * 功能说明：列出用户文件夹（排除回收站与私密空间）
     * @return 工具结果
     */
    private ToolResult listFolders() {
        long privateFolderId = Notes.getPrivateFolderId(mContext);
        String selection = NoteColumns.TYPE + "=" + Notes.TYPE_FOLDER
                + " AND " + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER;
        if (privateFolderId > 0) {
            selection += " AND " + NoteColumns.ID + "<>" + privateFolderId;
        }
        Cursor cursor = null;
        JSONArray folders = new JSONArray();
        int count = 0;
        try {
            cursor = mContext.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                    new String[] {
                            NoteColumns.ID, NoteColumns.SNIPPET
                    }, selection, null, NoteColumns.MODIFIED_DATE + " DESC");
            while (cursor != null && cursor.moveToNext()) {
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
            if (cursor != null) {
                cursor.close();
            }
        }
        return new ToolResult("找到 " + count + " 个文件夹", folders.toString());
    }

    /**
     * 功能说明：按关键词搜索便签正文，最多返回 10 条，排除回收站与私密空间
     * @param query 关键词
     * @return 工具结果
     */
    private ToolResult search(String query) {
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
        Cursor cursor = null;
        JSONArray notes = new JSONArray();
        int count = 0;
        try {
            cursor = mContext.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                    new String[] {
                            NoteColumns.ID, NoteColumns.SNIPPET
                    }, selection, new String[] {
                        "%" + query + "%"
                    }, NoteColumns.MODIFIED_DATE + " DESC");
            while (cursor != null && cursor.moveToNext() && count < SEARCH_LIMIT) {
                try {
                    JSONObject note = new JSONObject();
                    note.put("id", cursor.getLong(0));
                    note.put("snippet", DataUtils.stripImagePlaceholders(cursor.getString(1)));
                    notes.put(note);
                    count++;
                } catch (Exception e) {
                    // 单条拼装失败不影响其它结果
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return new ToolResult("搜索到 " + count + " 条便签", notes.toString());
    }

    /**
     * 功能说明：读取一条便签的摘要、颜色与置顶状态
     * @param noteId 便签 id
     * @return 工具结果
     */
    private ToolResult get(long noteId) throws Exception {
        JSONObject note = queryNote(noteId);
        return new ToolResult("读取便签《" + note.optString("snippet") + "》", note.toString());
    }

    /**
     * 功能说明：修改便签白名单字段（bg_color / pinned）
     * @param noteId 便签 id
     * @param fields 待修改字段
     * @return 工具结果
     * @throws Exception 字段不合法
     */
    private ToolResult update(long noteId, JSONObject fields) throws Exception {
        if (fields == null || fields.length() == 0) {
            throw new IllegalArgumentException("fields 不能为空");
        }
        JSONObject note = queryNote(noteId);
        ContentValues values = new ContentValues();
        StringBuilder summary = new StringBuilder("已将《")
                .append(note.optString("snippet")).append("》");
        Iterator<String> keys = fields.keys();
        boolean first = true;
        while (keys.hasNext()) {
            String key = keys.next();
            if ("bg_color".equals(key)) {
                int colorId = colorIdOf(fields.optString(key));
                if (colorId < 0) {
                    throw new IllegalArgumentException("不支持的颜色：" + fields.optString(key));
                }
                values.put(NoteColumns.BG_COLOR_ID, colorId);
                if (!first) {
                    summary.append("、");
                }
                summary.append("背景改为").append(fields.optString(key));
                first = false;
            } else if ("pinned".equals(key)) {
                boolean pinned = fields.optBoolean(key);
                values.put(NoteColumns.IS_PINNED, pinned ? 1 : 0);
                if (!first) {
                    summary.append("、");
                }
                summary.append(pinned ? "设为置顶" : "取消置顶");
                first = false;
            } else {
                throw new IllegalArgumentException("不支持修改字段：" + key);
            }
        }
        values.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
        values.put(NoteColumns.LOCAL_MODIFIED, 1);
        int rows = mContext.getContentResolver().update(
                ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId), values, null, null);
        if (rows <= 0) {
            throw new IllegalStateException("更新便签失败");
        }
        JSONObject content = new JSONObject();
        content.put("id", noteId);
        content.put("fields", fields);
        return new ToolResult(summary.toString(), content.toString());
    }

    /**
     * 功能说明：查询一条可访问的便签，校验类型、回收站与私密空间
     * @param noteId 便签 id
     * @return 便签信息
     * @throws Exception 便签不存在或不可访问
     */
    private JSONObject queryNote(long noteId) throws Exception {
        if (noteId <= 0) {
            throw new IllegalArgumentException("id 不合法");
        }
        long privateFolderId = Notes.getPrivateFolderId(mContext);
        Cursor cursor = null;
        try {
            cursor = mContext.getContentResolver().query(
                    ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, noteId),
                    new String[] {
                            NoteColumns.ID, NoteColumns.TYPE, NoteColumns.PARENT_ID,
                            NoteColumns.SNIPPET, NoteColumns.BG_COLOR_ID, NoteColumns.IS_PINNED
                    }, null, null, null);
            if (cursor == null || !cursor.moveToFirst()) {
                throw new IllegalArgumentException("找不到 id 为 " + noteId + " 的便签");
            }
            int type = cursor.getInt(1);
            long parentId = cursor.getLong(2);
            if (type != Notes.TYPE_NOTE) {
                throw new IllegalArgumentException("id " + noteId + " 不是便签");
            }
            if (parentId == Notes.ID_TRASH_FOLER) {
                throw new IllegalArgumentException("该便签在回收站中，不能访问");
            }
            if (privateFolderId > 0 && parentId == privateFolderId) {
                throw new IllegalArgumentException("该便签在私密空间，AI 助手不能访问");
            }
            JSONObject note = new JSONObject();
            note.put("id", noteId);
            note.put("snippet", DataUtils.stripImagePlaceholders(cursor.getString(3)));
            note.put("bg_color_id", cursor.getInt(4));
            note.put("pinned", cursor.getInt(5) == 1);
            return note;
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /**
     * 功能说明：把中文或英文颜色名转换成应用使用的颜色编号
     * @param name 颜色名
     * @return 颜色编号；无法识别时返回 -1
     */
    private static int colorIdOf(String name) {
        String value = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        if (value.contains("黄") || value.equals("yellow")) {
            return ResourceParser.YELLOW;
        }
        if (value.contains("蓝") || value.equals("blue")) {
            return ResourceParser.BLUE;
        }
        if (value.contains("白") || value.equals("white")) {
            return ResourceParser.WHITE;
        }
        if (value.contains("绿") || value.equals("green")) {
            return ResourceParser.GREEN;
        }
        if (value.contains("红") || value.equals("red")) {
            return ResourceParser.RED;
        }
        return -1;
    }
}
