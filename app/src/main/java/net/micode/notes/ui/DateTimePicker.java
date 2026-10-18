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

import java.text.DateFormatSymbols;
import java.util.Calendar;

import net.micode.notes.R;


import android.content.Context;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.NumberPicker;

/**
 * 类名：DateTimePicker
 * 功能：日期时间选择控件，用四个 NumberPicker 滚动条组合选择日期、小时、分钟和上午/下午
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class DateTimePicker extends FrameLayout {

    /** 控件的默认启用状态：默认可用 */
    private static final boolean DEFAULT_ENABLE_STATE = true;

    /** 半天包含的小时数（12 小时制） */
    private static final int HOURS_IN_HALF_DAY = 12;
    /** 全天包含的小时数（24 小时制） */
    private static final int HOURS_IN_ALL_DAY = 24;
    /** 一周的天数：日期滚动条固定显示 7 天的选项 */
    private static final int DAYS_IN_ALL_WEEK = 7;
    /** 日期滚动条的最小值（一周的第一天） */
    private static final int DATE_SPINNER_MIN_VAL = 0;
    /** 日期滚动条的最大值（一周的最后一天） */
    private static final int DATE_SPINNER_MAX_VAL = DAYS_IN_ALL_WEEK - 1;
    /** 24 小时制下小时滚动条的最小值 */
    private static final int HOUR_SPINNER_MIN_VAL_24_HOUR_VIEW = 0;
    /** 24 小时制下小时滚动条的最大值 */
    private static final int HOUR_SPINNER_MAX_VAL_24_HOUR_VIEW = 23;
    /** 12 小时制下小时滚动条的最小值（从 1 点开始） */
    private static final int HOUR_SPINNER_MIN_VAL_12_HOUR_VIEW = 1;
    /** 12 小时制下小时滚动条的最大值 */
    private static final int HOUR_SPINNER_MAX_VAL_12_HOUR_VIEW = 12;
    /** 分钟滚动条的最小值 */
    private static final int MINUT_SPINNER_MIN_VAL = 0;
    /** 分钟滚动条的最大值 */
    private static final int MINUT_SPINNER_MAX_VAL = 59;
    /** 上午/下午滚动条的最小值（对应上午） */
    private static final int AMPM_SPINNER_MIN_VAL = 0;
    /** 上午/下午滚动条的最大值（对应下午） */
    private static final int AMPM_SPINNER_MAX_VAL = 1;

    /** 日期滚动控件：在一周的 7 天中选择某一天 */
    private final NumberPicker mDateSpinner;
    /** 小时滚动控件 */
    private final NumberPicker mHourSpinner;
    /** 分钟滚动控件 */
    private final NumberPicker mMinuteSpinner;
    /** 上午/下午滚动控件（仅 12 小时制下可见） */
    private final NumberPicker mAmPmSpinner;
    /** 内部保存当前所选日期时间的日历对象，所有读改写都以它为准 */
    private Calendar mDate;

    /** 日期滚动条要显示的 7 天文本缓存，格式为"月.日 星期几" */
    private String[] mDateDisplayValues = new String[DAYS_IN_ALL_WEEK];

    /** 当前是否处于上午（仅 12 小时制下有意义） */
    private boolean mIsAm;

    /** 是否采用 24 小时制显示 */
    private boolean mIs24HourView;

    /** 控件是否可用 */
    private boolean mIsEnabled = DEFAULT_ENABLE_STATE;

    /** 是否处于初始化过程中：初始化期间不触发变化回调 */
    private boolean mInitialising;

    /** 日期时间变化的监听器，选择结果变化时通知外部 */
    private OnDateTimeChangedListener mOnDateTimeChangedListener;

    /** 日期滚动条的值变化监听器：把滚动的格数换算为实际日期的偏移 */
    private NumberPicker.OnValueChangeListener mOnDateChangedListener = new NumberPicker.OnValueChangeListener() {
        /** 功能说明：日期滚动条值变化时回调，按滚动格数相对调整日期 */
        @Override
        public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
            // 用户滚动的格数即日期偏移量：新值减旧值，正值向后（未来）、负值向前
            mDate.add(Calendar.DAY_OF_YEAR, newVal - oldVal);
            // 刷新滚动条上"月.日 星期几"的显示文本
            updateDateControl();
            // 通知外部监听器日期已变化
            onDateTimeChanged();
        }
    };

    /** 小时滚动条的值变化监听器：处理 12/24 小时制的换算以及滚动跨天时的日期修正 */
    private NumberPicker.OnValueChangeListener mOnHourChangedListener = new NumberPicker.OnValueChangeListener() {
        /** 功能说明：小时滚动条值变化时回调，换算显示制式并处理跨天边界 */
        @Override
        public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
            // 标记本次滚动是否跨越了午夜（两种制式下滚动一圈都会引起日期变化）
            boolean isDateChanged = false;
            // 临时日历对象：暂存跨天后的日期，稍后同步给日期控件
            Calendar cal = Calendar.getInstance();
            if (!mIs24HourView) {
                // 12 小时制：下午时段从 11 滚到 12，意味着已进入次日凌晨
                if (!mIsAm && oldVal == HOURS_IN_HALF_DAY - 1 && newVal == HOURS_IN_HALF_DAY) {
                    cal.setTimeInMillis(mDate.getTimeInMillis());
                    // 日期加一天
                    cal.add(Calendar.DAY_OF_YEAR, 1);
                    isDateChanged = true;
                } else if (mIsAm && oldVal == HOURS_IN_HALF_DAY && newVal == HOURS_IN_HALF_DAY - 1) {
                    // 上午时段从 12 倒滚回 11，回到前一天
                    cal.setTimeInMillis(mDate.getTimeInMillis());
                    cal.add(Calendar.DAY_OF_YEAR, -1);
                    isDateChanged = true;
                }
                // 无论向前还是向后，只要跨过 11/12 边界就翻转上午/下午标记并刷新显示
                if (oldVal == HOURS_IN_HALF_DAY - 1 && newVal == HOURS_IN_HALF_DAY ||
                        oldVal == HOURS_IN_HALF_DAY && newVal == HOURS_IN_HALF_DAY - 1) {
                    mIsAm = !mIsAm;
                    updateAmPmControl();
                }
            } else {
                // 24 小时制：从 23 滚到 0 进入下一天
                if (oldVal == HOURS_IN_ALL_DAY - 1 && newVal == 0) {
                    cal.setTimeInMillis(mDate.getTimeInMillis());
                    cal.add(Calendar.DAY_OF_YEAR, 1);
                    isDateChanged = true;
                } else if (oldVal == 0 && newVal == HOURS_IN_ALL_DAY - 1) {
                    // 从 0 倒滚回 23，回到前一天
                    cal.setTimeInMillis(mDate.getTimeInMillis());
                    cal.add(Calendar.DAY_OF_YEAR, -1);
                    isDateChanged = true;
                }
            }
            // 把滚动条显示值换算为 24 小时制的真实小时：取 12 的余数，下午再加 12
            int newHour = mHourSpinner.getValue() % HOURS_IN_HALF_DAY + (mIsAm ? 0 : HOURS_IN_HALF_DAY);
            mDate.set(Calendar.HOUR_OF_DAY, newHour);
            onDateTimeChanged();
            if (isDateChanged) {
                // 发生了跨天滚动，把暂存的日期同步到年月日显示
                setCurrentYear(cal.get(Calendar.YEAR));
                setCurrentMonth(cal.get(Calendar.MONTH));
                setCurrentDay(cal.get(Calendar.DAY_OF_MONTH));
            }
        }
    };

    /** 分钟滚动条的值变化监听器：处理分钟从 59 绕回 0（或反向）时的进位与退位 */
    private NumberPicker.OnValueChangeListener mOnMinuteChangedListener = new NumberPicker.OnValueChangeListener() {
        /** 功能说明：分钟滚动条值变化时回调，处理跨小时的进位/退位 */
        @Override
        public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
            int minValue = mMinuteSpinner.getMinValue();
            int maxValue = mMinuteSpinner.getMaxValue();
            // 小时偏移量：仅在分钟环绕（59→0 或 0→59）时不为 0
            int offset = 0;
            if (oldVal == maxValue && newVal == minValue) {
                // 分钟从 59 滚到 0，小时进一位
                offset += 1;
            } else if (oldVal == minValue && newVal == maxValue) {
                // 分钟从 0 倒滚回 59，小时退一位
                offset -= 1;
            }
            if (offset != 0) {
                // 发生了跨小时滚动，按偏移量调整日期对象中的小时
                mDate.add(Calendar.HOUR_OF_DAY, offset);
                mHourSpinner.setValue(getCurrentHour());
                updateDateControl();
                int newHour = getCurrentHourOfDay();
                // 根据新小时重新判断上午还是下午
                if (newHour >= HOURS_IN_HALF_DAY) {
                    mIsAm = false;
                    updateAmPmControl();
                } else {
                    mIsAm = true;
                    updateAmPmControl();
                }
            }
            // 无论是否跨小时，都要把选中的分钟值写入日期对象
            mDate.set(Calendar.MINUTE, newVal);
            onDateTimeChanged();
        }
    };

    /** 上午/下午滚动条的值变化监听器：切换上午/下午时对小时做 ±12 小时的调整 */
    private NumberPicker.OnValueChangeListener mOnAmPmChangedListener = new NumberPicker.OnValueChangeListener() {
        /** 功能说明：上午/下午滚动条值变化时回调，翻转上午/下午标记并调整小时 */
        @Override
        public void onValueChange(NumberPicker picker, int oldVal, int newVal) {
            // 每次切换都意味着上午/下午状态被翻转
            mIsAm = !mIsAm;
            if (mIsAm) {
                // 切换到上午，小时回拨 12 小时
                mDate.add(Calendar.HOUR_OF_DAY, -HOURS_IN_HALF_DAY);
            } else {
                // 切换到下午，小时前拨 12 小时
                mDate.add(Calendar.HOUR_OF_DAY, HOURS_IN_HALF_DAY);
            }
            updateAmPmControl();
            onDateTimeChanged();
        }
    };

    /** 日期时间变化的监听接口：由外部注册，实时获取用户最新选择的年月日时分 */
    public interface OnDateTimeChangedListener {
        /** 功能说明：日期时间任一字段变化时回调 */
        void onDateTimeChanged(DateTimePicker view, int year, int month,
                int dayOfMonth, int hourOfDay, int minute);
    }

    /**
     * 功能说明：以当前系统时间构造日期时间选择器
     * @param context 上下文
     */
    public DateTimePicker(Context context) {
        this(context, System.currentTimeMillis());
    }

    /**
     * 功能说明：以指定时间戳构造日期时间选择器，显示制式跟随系统设置
     * @param context 上下文
     * @param date 初始日期时间（毫秒时间戳）
     */
    public DateTimePicker(Context context, long date) {
        this(context, date, DateFormat.is24HourFormat(context));
    }

    /**
     * 功能说明：以指定时间戳与显示制式构造日期时间选择器，完成各滚动控件的初始化
     * @param context 上下文
     * @param date 初始日期时间（毫秒时间戳）
     * @param is24HourView 是否采用 24 小时制显示
     */
    public DateTimePicker(Context context, long date, boolean is24HourView) {
        super(context);
        // 内部日期对象先初始化为当前时间
        mDate = Calendar.getInstance();
        // 进入初始化状态，避免初始化过程中设置控件值时误触发回调
        mInitialising = true;
        // 按当前小时判断处于上午还是下午
        mIsAm = getCurrentHourOfDay() >= HOURS_IN_HALF_DAY;
        // 加载日期时间选择器布局，把四个滚动控件挂到本容器下
        inflate(context, R.layout.datetime_picker, this);

        // 日期滚动条：取值范围 0~6，对应一周中的 7 天
        mDateSpinner = (NumberPicker) findViewById(R.id.date);
        mDateSpinner.setMinValue(DATE_SPINNER_MIN_VAL);
        mDateSpinner.setMaxValue(DATE_SPINNER_MAX_VAL);
        mDateSpinner.setOnValueChangedListener(mOnDateChangedListener);

        mHourSpinner = (NumberPicker) findViewById(R.id.hour);
        mHourSpinner.setOnValueChangedListener(mOnHourChangedListener);
        // 分钟滚动条：取值范围 0~59
        mMinuteSpinner =  (NumberPicker) findViewById(R.id.minute);
        mMinuteSpinner.setMinValue(MINUT_SPINNER_MIN_VAL);
        mMinuteSpinner.setMaxValue(MINUT_SPINNER_MAX_VAL);
        // 长按连续滚动时每 100ms 更新一次，加快分钟调节速度
        mMinuteSpinner.setOnLongPressUpdateInterval(100);
        mMinuteSpinner.setOnValueChangedListener(mOnMinuteChangedListener);

        // 取本地化的上午/下午文本（如"AM/PM"、"上午/下午"）
        String[] stringsForAmPm = new DateFormatSymbols().getAmPmStrings();
        mAmPmSpinner = (NumberPicker) findViewById(R.id.amPm);
        mAmPmSpinner.setMinValue(AMPM_SPINNER_MIN_VAL);
        mAmPmSpinner.setMaxValue(AMPM_SPINNER_MAX_VAL);
        mAmPmSpinner.setDisplayedValues(stringsForAmPm);
        mAmPmSpinner.setOnValueChangedListener(mOnAmPmChangedListener);

        // update controls to initial state
        updateDateControl();
        updateHourControl();
        updateAmPmControl();

        // 应用 12/24 小时制显示模式
        set24HourView(is24HourView);

        // set to current time
        setCurrentDate(date);

        // 按当前启用状态刷新各子控件
        setEnabled(isEnabled());

        // set the content descriptions
        // 初始化完成，恢复回调响应
        mInitialising = false;
    }

    /**
     * 功能说明：设置整个控件的启用状态，并同步给四个子滚动控件
     * @param enabled 是否启用
     */
    @Override
    public void setEnabled(boolean enabled) {
        // 状态未变化时直接返回，避免重复设置
        if (mIsEnabled == enabled) {
            return;
        }
        super.setEnabled(enabled);
        mDateSpinner.setEnabled(enabled);
        mMinuteSpinner.setEnabled(enabled);
        mHourSpinner.setEnabled(enabled);
        mAmPmSpinner.setEnabled(enabled);
        mIsEnabled = enabled;
    }

    /**
     * 功能说明：返回控件当前的启用状态
     * @return true 表示控件可用
     */
    @Override
    public boolean isEnabled() {
        return mIsEnabled;
    }

    /**
     * 功能说明：返回当前选中日期时间的毫秒时间戳
     * Get the current date in millis
     *
     * @return the current date in millis
     */
    public long getCurrentDateInTimeMillis() {
        return mDate.getTimeInMillis();
    }

    /**
     * 功能说明：按毫秒时间戳设置当前日期时间，先拆分成各分量再分别设置
     * Set the current date
     *
     * @param date The current date in millis
     */
    public void setCurrentDate(long date) {
        // 借助临时 Calendar 把时间戳拆成年月日时分各分量
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(date);
        setCurrentDate(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE));
    }

    /**
     * 功能说明：分别设置年月日时分五个分量，每个分量内部都会刷新对应控件
     * Set the current date
     *
     * @param year The current year
     * @param month The current month
     * @param dayOfMonth The current dayOfMonth
     * @param hourOfDay The current hourOfDay
     * @param minute The current minute
     */
    public void setCurrentDate(int year, int month,
            int dayOfMonth, int hourOfDay, int minute) {
        setCurrentYear(year);
        setCurrentMonth(month);
        setCurrentDay(dayOfMonth);
        setCurrentHour(hourOfDay);
        setCurrentMinute(minute);
    }

    /**
     * 功能说明：获取当前选中的年份
     * Get current year
     *
     * @return The current year
     */
    public int getCurrentYear() {
        return mDate.get(Calendar.YEAR);
    }

    /**
     * 功能说明：设置当前年份，并刷新日期滚动条的显示
     * Set current year
     *
     * @param year The current year
     */
    public void setCurrentYear(int year) {
        // 初始化期间直接设置；正常使用时若值未变化则忽略，避免重复刷新
        if (!mInitialising && year == getCurrentYear()) {
            return;
        }
        mDate.set(Calendar.YEAR, year);
        updateDateControl();
        onDateTimeChanged();
    }

    /**
     * 功能说明：获取当前选中的月份（0 表示一月，11 表示十二月）
     * Get current month in the year
     *
     * @return The current month in the year
     */
    public int getCurrentMonth() {
        return mDate.get(Calendar.MONTH);
    }

    /**
     * 功能说明：设置当前月份，并刷新日期滚动条的显示
     * Set current month in the year
     *
     * @param month The month in the year
     */
    public void setCurrentMonth(int month) {
        // 初始化期间直接设置；正常使用时若值未变化则忽略
        if (!mInitialising && month == getCurrentMonth()) {
            return;
        }
        mDate.set(Calendar.MONTH, month);
        updateDateControl();
        onDateTimeChanged();
    }

    /**
     * 功能说明：获取当前选中的"日"（几号）
     * Get current day of the month
     *
     * @return The day of the month
     */
    public int getCurrentDay() {
        return mDate.get(Calendar.DAY_OF_MONTH);
    }

    /**
     * 功能说明：设置当前的"日"，并刷新日期滚动条的显示
     * Set current day of the month
     *
     * @param dayOfMonth The day of the month
     */
    public void setCurrentDay(int dayOfMonth) {
        // 初始化期间直接设置；正常使用时若值未变化则忽略
        if (!mInitialising && dayOfMonth == getCurrentDay()) {
            return;
        }
        mDate.set(Calendar.DAY_OF_MONTH, dayOfMonth);
        updateDateControl();
        onDateTimeChanged();
    }

    /**
     * 功能说明：获取 24 小时制下当前选中的小时数（0~23）
     * Get current hour in 24 hour mode, in the range (0~23)
     * @return The current hour in 24 hour mode
     */
    public int getCurrentHourOfDay() {
        return mDate.get(Calendar.HOUR_OF_DAY);
    }

    /**
     * 功能说明：获取当前小时在滚动条上的显示值（12 小时制显示 1~12，24 小时制显示 0~23）
     * @return 滚动条应显示的小时数
     */
    private int getCurrentHour() {
        if (mIs24HourView){
            // 24 小时制直接返回真实小时数
            return getCurrentHourOfDay();
        } else {
            int hour = getCurrentHourOfDay();
            if (hour > HOURS_IN_HALF_DAY) {
                // 12 小时制下把 13~23 点换算为 1~11 点
                return hour - HOURS_IN_HALF_DAY;
            } else {
                // 0 点在 12 小时制下显示为 12 点，其余（1~12 点）保持不变
                return hour == 0 ? HOURS_IN_HALF_DAY : hour;
            }
        }
    }

    /**
     * 功能说明：按 24 小时制设置当前小时，并换算 12 小时制下的显示值与上午/下午标记
     * Set current hour in 24 hour mode, in the range (0~23)
     *
     * @param hourOfDay
     *        24 小时制的目标小时数（0~23）
     */
    public void setCurrentHour(int hourOfDay) {
        // 初始化期间直接设置；正常使用时若值未变化则忽略
        if (!mInitialising && hourOfDay == getCurrentHourOfDay()) {
            return;
        }
        mDate.set(Calendar.HOUR_OF_DAY, hourOfDay);
        if (!mIs24HourView) {
            // 12 小时制下需要换算滚动条显示值并更新上午/下午标记
            if (hourOfDay >= HOURS_IN_HALF_DAY) {
                // 12 点及之后属于下午
                mIsAm = false;
                if (hourOfDay > HOURS_IN_HALF_DAY) {
                    // 13~23 点换算为 1~11 点显示
                    hourOfDay -= HOURS_IN_HALF_DAY;
                }
            } else {
                // 12 点之前属于上午
                mIsAm = true;
                if (hourOfDay == 0) {
                    // 0 点换算为 12 点显示
                    hourOfDay = HOURS_IN_HALF_DAY;
                }
            }
            updateAmPmControl();
        }
        mHourSpinner.setValue(hourOfDay);
        onDateTimeChanged();
    }

    /**
     * 功能说明：获取当前选中的分钟数
     * Get currentMinute
     *
     * @return The Current Minute
     */
    public int getCurrentMinute() {
        return mDate.get(Calendar.MINUTE);
    }

    /**
     * 功能说明：设置当前分钟数，并同步分钟滚动条
     * Set current minute
     *
     * @param minute 目标分钟数（0~59）
     */
    public void setCurrentMinute(int minute) {
        // 初始化期间直接设置；正常使用时若值未变化则忽略
        if (!mInitialising && minute == getCurrentMinute()) {
            return;
        }
        mMinuteSpinner.setValue(minute);
        mDate.set(Calendar.MINUTE, minute);
        onDateTimeChanged();
    }

    /**
     * 功能说明：判断当前是否为 24 小时制显示模式
     * @return true if this is in 24 hour view else false.
     */
    public boolean is24HourView () {
        return mIs24HourView;
    }

    /**
     * 功能说明：切换 12/24 小时制显示模式，并刷新小时与上午/下午控件
     * Set whether in 24 hour or AM/PM mode.
     *
     * @param is24HourView True for 24 hour mode. False for AM/PM mode.
     */
    public void set24HourView(boolean is24HourView) {
        // 显示制式未变化时直接返回
        if (mIs24HourView == is24HourView) {
            return;
        }
        mIs24HourView = is24HourView;
        // 24 小时制隐藏上午/下午选择，12 小时制则显示
        mAmPmSpinner.setVisibility(is24HourView ? View.GONE : View.VISIBLE);
        int hour = getCurrentHourOfDay();
        // 重新设置小时滚动条取值范围，并恢复当前小时的显示值
        updateHourControl();
        setCurrentHour(hour);
        updateAmPmControl();
    }

    /**
     * 功能说明：刷新日期滚动条，围绕当前日期显示前后各 3 天、共 7 天的选项
     */
    private void updateDateControl() {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(mDate.getTimeInMillis());
        // 从当前日期往前推 4 天作为滚动条的起点（中间格对应当前日期）
        cal.add(Calendar.DAY_OF_YEAR, -DAYS_IN_ALL_WEEK / 2 - 1);
        // 先清空旧的显示文本，防止滚动时出现残留
        mDateSpinner.setDisplayedValues(null);
        for (int i = 0; i < DAYS_IN_ALL_WEEK; ++i) {
            // 逐天前进，生成连续 7 天的文本
            cal.add(Calendar.DAY_OF_YEAR, 1);
            // 格式化为"月.日 星期几"（如 01.02 星期五）
            mDateDisplayValues[i] = (String) DateFormat.format("MM.dd EEEE", cal);
        }
        mDateSpinner.setDisplayedValues(mDateDisplayValues);
        // 把当前日期定位在 7 格的正中间（第 4 格，下标 3）
        mDateSpinner.setValue(DAYS_IN_ALL_WEEK / 2);
        mDateSpinner.invalidate();
    }

    /**
     * 功能说明：刷新上午/下午滚动条的选中值与可见性
     */
    private void updateAmPmControl() {
        if (mIs24HourView) {
            // 24 小时制无需显示上午/下午选择
            mAmPmSpinner.setVisibility(View.GONE);
        } else {
            // 把布尔标记映射为 Calendar 的 AM/PM 常量作为滚动条选中值
            int index = mIsAm ? Calendar.AM : Calendar.PM;
            mAmPmSpinner.setValue(index);
            mAmPmSpinner.setVisibility(View.VISIBLE);
        }
    }

    /**
     * 功能说明：按当前制式刷新小时滚动条的取值范围（12 小时制为 1~12，24 小时制为 0~23）
     */
    private void updateHourControl() {
        if (mIs24HourView) {
            mHourSpinner.setMinValue(HOUR_SPINNER_MIN_VAL_24_HOUR_VIEW);
            mHourSpinner.setMaxValue(HOUR_SPINNER_MAX_VAL_24_HOUR_VIEW);
        } else {
            mHourSpinner.setMinValue(HOUR_SPINNER_MIN_VAL_12_HOUR_VIEW);
            mHourSpinner.setMaxValue(HOUR_SPINNER_MAX_VAL_12_HOUR_VIEW);
        }
    }

    /**
     * 功能说明：注册日期时间变化的回调监听器，供外部获知最新选择结果
     * Set the callback that indicates the 'Set' button has been pressed.
     * @param callback the callback, if null will do nothing
     */
    public void setOnDateTimeChangedListener(OnDateTimeChangedListener callback) {
        mOnDateTimeChangedListener = callback;
    }

    /**
     * 功能说明：日期时间任一字段变化时统一回调外部监听器，并携带最新年月日时分
     */
    private void onDateTimeChanged() {
        // 仅当外部已注册监听器时才通知
        if (mOnDateTimeChangedListener != null) {
            mOnDateTimeChangedListener.onDateTimeChanged(this, getCurrentYear(),
                    getCurrentMonth(), getCurrentDay(), getCurrentHourOfDay(), getCurrentMinute());
        }
    }
}
