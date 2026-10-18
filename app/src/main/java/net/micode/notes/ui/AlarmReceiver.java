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

package net.micode.notes.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * 类名：AlarmReceiver
 * 功能：接收便签提醒闹钟到期的广播，并把用户带到提醒展示界面
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class AlarmReceiver extends BroadcastReceiver {
    /**
     * 功能说明：处理闹钟广播，启动 AlarmAlertActivity 展示提醒对话框
     * @param context 接收广播的上下文环境
     * @param intent 携带便签数据的广播意图
     */
    @Override
    public void onReceive(Context context, Intent intent) {
        // 把广播意图的接收目标改为提醒界面 Activity
        intent.setClass(context, AlarmAlertActivity.class);
        // 从广播接收器启动 Activity 必须添加 NEW_TASK 标志
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // 启动提醒界面，弹出对话框并播放提示音
        context.startActivity(intent);
    }
}
