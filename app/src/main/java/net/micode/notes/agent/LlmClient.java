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

import java.util.List;

/**
 * 类名：LlmClient
 * 功能：模型客户端接口；当前提供本地演示实现，后续可替换为 HTTP 实现而不改上层
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public interface LlmClient {
    /**
     * 功能说明：发一轮对话，返回助手消息（可能携带工具调用）
     * @param history 当前会话消息
     * @param toolsJson 可用工具的 JSON Schema
     * @return 助手消息
     * @throws Exception 网络或解析失败
     */
    AgentMessage chat(List<AgentMessage> history, String toolsJson) throws Exception;
}
