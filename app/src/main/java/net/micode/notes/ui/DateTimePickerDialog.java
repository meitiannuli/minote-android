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

import java.util.Calendar;

import net.micode.notes.R;
import net.micode.notes.ui.DateTimePicker;
import net.micode.notes.ui.DateTimePicker.OnDateTimeChangedListener;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.text.format.DateFormat;
import android.text.format.DateUtils;

/**
 * 类名：DateTimePickerDialog
 * 功能：日期时间选择对话框，封装 DateTimePicker 控件，并在标题上实时显示用户选择的日期时间
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class DateTimePickerDialog extends AlertDialog implements OnClickListener {

    /** 保存用户当前选择的日期时间，初始为当前时间 */
    private Calendar mDate = Calendar.getInstance();
    /** 是否采用 24 小时制格式化标题 */
    private boolean mIs24HourView;
    /** 用户点击"确定"后的回调监听器，把最终时间戳交给外部 */
    private OnDateTimeSetListener mOnDateTimeSetListener;
    /** 内嵌的日期时间选择控件 */
    private DateTimePicker mDateTimePicker;

    /** 日期时间设置完成的回调接口，由使用方注册以接收最终结果 */
    public interface OnDateTimeSetListener {
        /** 功能说明：用户确认选择后回调，参数为对话框与最终选定的时间戳 */
        void OnDateTimeSet(AlertDialog dialog, long date);
    }

    /**
     * 功能说明：构造日期时间选择对话框，内嵌选择控件并配置"确定/取消"按钮
     * @param context 上下文
     * @param date 初始日期时间（毫秒时间戳）
     */
    public DateTimePickerDialog(Context context, long date) {
        super(context);
        // 创建内嵌的日期时间选择控件
        mDateTimePicker = new DateTimePicker(context);
        // 把选择控件设置为对话框的内容视图
        setView(mDateTimePicker);
        mDateTimePicker.setOnDateTimeChangedListener(new OnDateTimeChangedListener() {
            /** 功能说明：用户滚动选择时回调，把最新结果同步到 mDate 并刷新标题 */
            public void onDateTimeChanged(DateTimePicker view, int year, int month,
                    int dayOfMonth, int hourOfDay, int minute) {
                mDate.set(Calendar.YEAR, year);
                mDate.set(Calendar.MONTH, month);
                mDate.set(Calendar.DAY_OF_MONTH, dayOfMonth);
                mDate.set(Calendar.HOUR_OF_DAY, hourOfDay);
                mDate.set(Calendar.MINUTE, minute);
                updateTitle(mDate.getTimeInMillis());
            }
        });
        mDate.setTimeInMillis(date);
        // 秒清零，保证最终时间戳只精确到分钟
        mDate.set(Calendar.SECOND, 0);
        // 把初始日期时间同步给内嵌选择控件
        mDateTimePicker.setCurrentDate(mDate.getTimeInMillis());
        // "确定"按钮绑定本类回调，点击后向外返回结果
        setButton(context.getString(R.string.datetime_dialog_ok), this);
        // "取消"按钮不设监听，点击后仅关闭对话框
        setButton2(context.getString(R.string.datetime_dialog_cancel), (OnClickListener)null);
        // 跟随系统的 12/24 小时制设置
        set24HourView(DateFormat.is24HourFormat(this.getContext()));
        // 初始化对话框标题
        updateTitle(mDate.getTimeInMillis());
    }

    /**
     * 功能说明：设置对话框标题采用 12 小时制还是 24 小时制显示
     * @param is24HourView true 表示 24 小时制，false 表示 12 小时制
     */
    public void set24HourView(boolean is24HourView) {
        mIs24HourView = is24HourView;
    }

    /**
     * 功能说明：注册日期时间设置完成的回调监听器
     * @param callBack 回调监听器，用户点击"确定"后收到最终时间戳
     */
    public void setOnDateTimeSetListener(OnDateTimeSetListener callBack) {
        mOnDateTimeSetListener = callBack;
    }

    /**
     * 功能说明：按系统本地化格式把所选日期时间显示到对话框标题上
     * @param date 要显示的日期时间（毫秒时间戳）
     */
    private void updateTitle(long date) {
        // 组合标题格式标志：显示年、月日和时刻
        int flag =
            DateUtils.FORMAT_SHOW_YEAR |
            DateUtils.FORMAT_SHOW_DATE |
            DateUtils.FORMAT_SHOW_TIME;
        // 追加时间制式标志；原代码三元两分支相同，效果上始终按 24 小时制格式化
        flag |= mIs24HourView ? DateUtils.FORMAT_24HOUR : DateUtils.FORMAT_24HOUR;
        // 格式化日期时间并设置为对话框标题
        setTitle(DateUtils.formatDateTime(this.getContext(), date, flag));
    }

    /**
     * 功能说明：对话框按钮（"确定"）被点击时回调，把最终选定的时间戳交给外部监听器
     * @param arg0 被点击按钮所在的对话框
     * @param arg1 被点击的按钮常量（BUTTON_POSITIVE 等）
     */
    public void onClick(DialogInterface arg0, int arg1) {
        // 仅当外部已注册监听器时才回调，避免空指针
        if (mOnDateTimeSetListener != null) {
            mOnDateTimeSetListener.OnDateTimeSet(this, mDate.getTimeInMillis());
        }
    }

}