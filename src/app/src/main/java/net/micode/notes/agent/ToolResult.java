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
 * 类名：ToolResult
 * 功能：工具执行结果：summary 用于界面上的工具卡片，content 回填给模型
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public class ToolResult {
    /** 界面上展示的一句话摘要 */
    public final String summary;
    /** 回填给模型的结果内容 */
    public final String content;

    /**
     * 功能说明：构造工具结果
     * @param summary 界面摘要
     * @param content 模型内容
     */
    public ToolResult(String summary, String content) {
        this.summary = summary;
        this.content = content;
    }
}
