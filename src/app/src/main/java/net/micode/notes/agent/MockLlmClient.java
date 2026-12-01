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

import org.json.JSONObject;

import java.util.List;

/**
 * 类名：MockLlmClient
 * 功能：本地演示用的模型客户端：不联网，按输入关键词选择工具，再把工具结果整理成回答。
 * 用来验证"消息 → 工具调用 → 结果回填 → 回答"这条链路，接入真实模型时替换本类即可
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public class MockLlmClient implements LlmClient {
    /**
     * 功能说明：产生一轮回复：已存在工具结果时整理成回答，否则发起一次工具调用
     * @param history 会话消息
     * @param toolsJson 工具 schema，本实现不解析
     * @return 助手消息
     */
    public AgentMessage chat(List<AgentMessage> history, String toolsJson) {
        AgentMessage lastTool = null;
        String input = "";
        // 只看最后一轮用户消息之后的内容，避免把上一轮的工具结果当成这一轮的
        int lastUser = -1;
        for (int i = history.size() - 1; i >= 0; i--) {
            if (AgentMessage.ROLE_USER.equals(history.get(i).role)) {
                lastUser = i;
                input = history.get(i).content;
                break;
            }
        }
        for (int i = history.size() - 1; i > lastUser; i--) {
            AgentMessage message = history.get(i);
            if (AgentMessage.ROLE_TOOL.equals(message.role)) {
                lastTool = message;
                break;
            }
        }
        if (lastTool != null) {
            // 已经有了工具结果，直接整理成回答
            return AgentMessage.assistant("我翻了一下，找到这些：\n" + lastTool.content);
        }
        // 第一轮：按关键词挑一个工具
        boolean search = input.contains("搜") || input.contains("找") || input.contains("待办")
                || input.toLowerCase().contains("search");
        try {
            if (search) {
                JSONObject args = new JSONObject();
                args.put("query", input);
                return AgentMessage.assistantWithToolCall("search_notes", args.toString());
            }
        } catch (Exception e) {
            // 参数拼装失败时退回列表工具
        }
        return AgentMessage.assistantWithToolCall("list_folders", "{}");
    }
}
