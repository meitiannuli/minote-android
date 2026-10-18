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

package net.micode.notes.gtask.exception;

/**
 * 类名：ActionFailureException
 * 功能：表示 Google Tasks 同步过程中业务动作执行失败（如协议解析、数据校验出错）的异常类型
 * 所属模块：net.micode.notes.gtask.exception（同步异常）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class ActionFailureException extends RuntimeException {
    /** 序列化版本号，用于反序列化时校验类结构版本的一致性 */
    private static final long serialVersionUID = 4425249765923293627L;

    /**
     * 功能说明：构造一个不带详细消息的动作失败异常
     */
    public ActionFailureException() {
        super();
    }

    /**
     * 功能说明：构造一个带详细错误描述的动作失败异常
     * @param paramString 异常详细信息
     */
    public ActionFailureException(String paramString) {
        super(paramString);
    }

    /**
     * 功能说明：构造一个带详细描述与根因异常的动作失败异常
     * @param paramString 异常详细信息
     * @param paramThrowable 引发本异常的原始异常（根因）
     */
    public ActionFailureException(String paramString, Throwable paramThrowable) {
        super(paramString, paramThrowable);
    }
}
