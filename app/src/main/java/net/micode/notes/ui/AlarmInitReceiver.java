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

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;


/**
 * 类名：AlarmInitReceiver
 * 功能：在系统启动完成或时间发生变化后，为所有未到期的便签提醒重新注册系统闹钟
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class AlarmInitReceiver extends BroadcastReceiver {

    /** 查询便签提醒所需的数据库字段：便签 ID 与提醒时间 */
    private static final String [] PROJECTION = new String [] {
        NoteColumns.ID,
        NoteColumns.ALERTED_DATE
    };

    /** 查询结果中便签 ID 字段所在的列索引 */
    private static final int COLUMN_ID                = 0;
    /** 查询结果中提醒时间字段所在的列索引 */
    private static final int COLUMN_ALERTED_DATE      = 1;

    /**
     * 功能说明：接收开机完成或时间变化广播，查询所有提醒时间未到的便签并逐一重新注册系统闹钟
     * @param context 接收广播的上下文环境
     * @param intent 触发的广播意图
     */
    @Override
    public void onReceive(Context context, Intent intent) {
        // 取当前时间作为筛选基准
        long currentDate = System.currentTimeMillis();
        // 查询提醒时间在当前时间之后（尚未提醒）的便签记录
        Cursor c = context.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                PROJECTION,
                NoteColumns.ALERTED_DATE + ">? AND " + NoteColumns.TYPE + "=" + Notes.TYPE_NOTE,
                new String[] { String.valueOf(currentDate) },
                null);

        // 查询失败时游标可能为 null，先判空
        if (c != null) {
            // 存在待设置提醒的便签时才进入循环
            if (c.moveToFirst()) {
                do {
                    // 取出该便签的提醒时间
                    long alertDate = c.getLong(COLUMN_ALERTED_DATE);
                    // 构造发给 AlarmReceiver 的广播意图，由它启动提醒界面
                    Intent sender = new Intent(context, AlarmReceiver.class);
                    // 把便签 ID 写入 Intent 数据，便于闹钟触发时定位对应便签
                    sender.setData(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, c.getLong(COLUMN_ID)));
                    // 包装成 PendingIntent，保证闹钟触发时携带相同的数据
                    PendingIntent pendingIntent = PendingIntent.getBroadcast(context, 0, sender, 0);
                    // 获取系统闹钟管理服务
                    AlarmManager alermManager = (AlarmManager) context
                            .getSystemService(Context.ALARM_SERVICE);
                    // 使用 RTC_WAKEUP 类型：到点后唤醒设备并发送广播
                    alermManager.set(AlarmManager.RTC_WAKEUP, alertDate, pendingIntent);
                    // 继续处理下一条便签
                } while (c.moveToNext());
            }
            // 关闭游标，释放数据库资源
            c.close();
        }
    }
}
