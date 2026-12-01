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

import java.util.ArrayList;
import java.util.List;

/**
 * 类名：AgentMessage
 * 功能：Agent 会话中的一条消息，兼容 system / user / assistant / tool 四种角色与工具调用列表
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public class AgentMessage {
    /** 系统提示 */
    public static final String ROLE_SYSTEM = "system";
    /** 用户输入 */
    public static final String ROLE_USER = "user";
    /** 助手回复 */
    public static final String ROLE_ASSISTANT = "assistant";
    /** 工具执行结果 */
    public static final String ROLE_TOOL = "tool";

    /** 角色 */
    public String role;
    /** 文本内容；工具结果放在这里 */
    public String content = "";
    /** 工具结果对应的调用 ID */
    public String toolCallId;
    /** 工具名，仅用于调试展示 */
    public String toolName;
    /** 助手消息里携带的工具调用 */
    public List<ToolCall> toolCalls = new ArrayList<ToolCall>();

    /**
     * 类名：ToolCall
     * 功能：模型请求的一次工具调用
     */
    public static class ToolCall {
        /** 调用 ID，回填结果时用于配对 */
        public String id;
        /** 工具名 */
        public String name;
        /** 参数 JSON 字符串 */
        public String arguments;
    }

    /**
     * 功能说明：构造一条系统消息
     * @param content 提示内容
     * @return 消息对象
     */
    public static AgentMessage system(String content) {
        AgentMessage message = new AgentMessage();
        message.role = ROLE_SYSTEM;
        message.content = content;
        return message;
    }

    /**
     * 功能说明：构造一条用户消息
     * @param content 用户输入
     * @return 消息对象
     */
    public static AgentMessage user(String content) {
        AgentMessage message = new AgentMessage();
        message.role = ROLE_USER;
        message.content = content;
        return message;
    }

    /**
     * 功能说明：构造一条纯文本的助手消息
     * @param content 回复内容
     * @return 消息对象
     */
    public static AgentMessage assistant(String content) {
        AgentMessage message = new AgentMessage();
        message.role = ROLE_ASSISTANT;
        message.content = content;
        return message;
    }

    /**
     * 功能说明：构造一条携带工具调用的助手消息
     * @param name 工具名
     * @param arguments 参数 JSON
     * @return 消息对象
     */
    public static AgentMessage assistantWithToolCall(String name, String arguments) {
        AgentMessage message = new AgentMessage();
        message.role = ROLE_ASSISTANT;
        ToolCall call = new ToolCall();
        call.id = "call_" + System.currentTimeMillis();
        call.name = name;
        call.arguments = arguments;
        message.toolCalls.add(call);
        return message;
    }

    /**
     * 功能说明：构造一条工具结果消息
     * @param callId 对应的调用 ID
     * @param name 工具名
     * @param content 结果内容
     * @return 消息对象
     */
    public static AgentMessage tool(String callId, String name, String content) {
        AgentMessage message = new AgentMessage();
        message.role = ROLE_TOOL;
        message.toolCallId = callId;
        message.toolName = name;
        message.content = content;
        return message;
    }
}
