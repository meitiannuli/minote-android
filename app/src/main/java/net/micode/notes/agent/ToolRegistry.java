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

package net.micode.notes.agent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 类名：ToolRegistry
 * 功能：工具注册表：登记工具、生成给模型的 schema、按名称分发调用
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public class ToolRegistry {
    /** 工具名到工具实现的映射，保持注册顺序 */
    private final Map<String, Tool> mTools = new LinkedHashMap<String, Tool>();

    /**
     * 功能说明：注册一个工具
     * @param tool 工具实现
     */
    public void register(Tool tool) {
        mTools.put(tool.name(), tool);
    }

    /**
     * 功能说明：生成 OpenAI 兼容的 tools 数组
     * @return JSON 字符串
     */
    public String schemasJson() {
        JSONArray array = new JSONArray();
        for (Tool tool : mTools.values()) {
            try {
                JSONObject function = new JSONObject();
                function.put("name", tool.name());
                function.put("description", tool.description());
                function.put("parameters", new JSONObject(tool.parametersJson()));
                JSONObject wrapper = new JSONObject();
                wrapper.put("type", "function");
                wrapper.put("function", function);
                array.put(wrapper);
            } catch (Exception e) {
                // schema 拼装失败时跳过该工具，避免整个会话不可用
            }
        }
        return array.toString();
    }

    /**
     * 功能说明：执行指定工具；未知工具或参数错误都转成错误结果，不抛给界面
     * @param name 工具名
     * @param arguments 参数 JSON
     * @return 执行结果
     */
    public ToolResult execute(String name, String arguments) {
        Tool tool = mTools.get(name);
        if (tool == null) {
            return new ToolResult("未知工具：" + name, "error: unknown tool " + name);
        }
        try {
            return tool.execute(arguments);
        } catch (Exception e) {
            return new ToolResult("调用失败：" + name, "error: " + e.getMessage());
        }
    }
}
