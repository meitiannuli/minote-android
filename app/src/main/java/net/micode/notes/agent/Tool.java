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

/**
 * 类名：Tool
 * 功能：Agent 可调用工具的接口，工具只做数据访问，不负责界面展示
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public interface Tool {
    /**
     * 功能说明：工具名，模型调用时使用
     * @return 工具名
     */
    String name();

    /**
     * 功能说明：工具说明，会作为 schema 的 description 提供给模型
     * @return 说明文字
     */
    String description();

    /**
     * 功能说明：参数的 JSON Schema 片段
     * @return JSON 字符串
     */
    String parametersJson();

    /**
     * 功能说明：执行工具
     * @param argumentsJson 模型给出的参数 JSON
     * @return 执行结果
     * @throws Exception 参数不合法或查询失败
     */
    ToolResult execute(String argumentsJson) throws Exception;
}
