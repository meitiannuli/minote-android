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

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.SearchManager;
import android.appwidget.AppWidgetManager;
import android.content.ContentUris;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Paint;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.text.style.BackgroundColorSpan;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.CompoundButton.OnCheckedChangeListener;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.TextNote;
import net.micode.notes.model.WorkingNote;
import net.micode.notes.model.WorkingNote.NoteSettingChangedListener;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser;
import net.micode.notes.tool.ResourceParser.TextAppearanceResources;
import net.micode.notes.ui.DateTimePickerDialog.OnDateTimeSetListener;
import net.micode.notes.ui.NoteEditText.OnTextViewChangeListener;
import net.micode.notes.widget.NoteWidgetProvider_2x;
import net.micode.notes.widget.NoteWidgetProvider_4x;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * 类名：NoteEditActivity
 * 功能：便签编辑界面（Activity），负责便签的创建、编辑与删除，并提供背景色、字号、提醒等设置入口
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NoteEditActivity extends Activity implements OnClickListener,
        NoteSettingChangedListener, OnTextViewChangeListener {
    /**
     * 内部类：便签编辑页顶部标题栏各子控件的持有者，集中管理避免重复 findViewById
     */
    private class HeadViewHolder {
        /** 显示便签最后修改时间的文本控件 */
        public TextView tvModified;

        /** 显示提醒图标（小闹钟）的图像控件 */
        public ImageView ivAlertIcon;

        /** 显示提醒日期/时间的文本控件 */
        public TextView tvAlertDate;

        /** 点击后弹出背景色选择面板的按钮 */
        public ImageView ibSetBgColor;
    }

    /** 背景色按钮控件 id 与对应颜色值（ResourceParser 中的颜色常量）的映射表 */
    private static final Map<Integer, Integer> sBgSelectorBtnsMap = new HashMap<Integer, Integer>();
    // 静态代码块：初始化背景色按钮 id 到颜色值的映射，供点击分发时反查颜色
    static {
        sBgSelectorBtnsMap.put(R.id.iv_bg_yellow, ResourceParser.YELLOW);
        sBgSelectorBtnsMap.put(R.id.iv_bg_red, ResourceParser.RED);
        sBgSelectorBtnsMap.put(R.id.iv_bg_blue, ResourceParser.BLUE);
        sBgSelectorBtnsMap.put(R.id.iv_bg_green, ResourceParser.GREEN);
        sBgSelectorBtnsMap.put(R.id.iv_bg_white, ResourceParser.WHITE);
    }

    /** 背景色值到对应“选中标记”控件 id 的映射表，用于高亮当前选中的背景色 */
    private static final Map<Integer, Integer> sBgSelectorSelectionMap = new HashMap<Integer, Integer>();
    // 静态代码块：初始化颜色值到选中标记控件的映射
    static {
        sBgSelectorSelectionMap.put(ResourceParser.YELLOW, R.id.iv_bg_yellow_select);
        sBgSelectorSelectionMap.put(ResourceParser.RED, R.id.iv_bg_red_select);
        sBgSelectorSelectionMap.put(ResourceParser.BLUE, R.id.iv_bg_blue_select);
        sBgSelectorSelectionMap.put(ResourceParser.GREEN, R.id.iv_bg_green_select);
        sBgSelectorSelectionMap.put(ResourceParser.WHITE, R.id.iv_bg_white_select);
    }

    /** 字号按钮控件 id 与对应字号常量（ResourceParser 中的文本大小）的映射表 */
    private static final Map<Integer, Integer> sFontSizeBtnsMap = new HashMap<Integer, Integer>();
    // 静态代码块：初始化字号按钮 id 到字号常量的映射
    static {
        sFontSizeBtnsMap.put(R.id.ll_font_large, ResourceParser.TEXT_LARGE);
        sFontSizeBtnsMap.put(R.id.ll_font_small, ResourceParser.TEXT_SMALL);
        sFontSizeBtnsMap.put(R.id.ll_font_normal, ResourceParser.TEXT_MEDIUM);
        sFontSizeBtnsMap.put(R.id.ll_font_super, ResourceParser.TEXT_SUPER);
    }

    /** 字号常量到对应“选中标记”控件 id 的映射表，用于高亮当前选中的字号 */
    private static final Map<Integer, Integer> sFontSelectorSelectionMap = new HashMap<Integer, Integer>();
    // 静态代码块：初始化字号常量到选中标记控件的映射
    static {
        sFontSelectorSelectionMap.put(ResourceParser.TEXT_LARGE, R.id.iv_large_select);
        sFontSelectorSelectionMap.put(ResourceParser.TEXT_SMALL, R.id.iv_small_select);
        sFontSelectorSelectionMap.put(ResourceParser.TEXT_MEDIUM, R.id.iv_medium_select);
        sFontSelectorSelectionMap.put(ResourceParser.TEXT_SUPER, R.id.iv_super_select);
    }

    /** 日志标签，打印日志时用于标识来源为便签编辑界面 */
    private static final String TAG = "NoteEditActivity";

    /** 顶部标题栏各子控件的持有者 */
    private HeadViewHolder mNoteHeaderHolder;

    /** 顶部标题栏面板（标题区域） */
    private View mHeadViewPanel;

    /** 背景色选择面板（弹出层） */
    private View mNoteBgColorSelector;

    /** 字号选择面板（弹出层） */
    private View mFontSizeSelector;

    /** 便签正文编辑框（普通文本模式） */
    private EditText mNoteEditor;

    /** 编辑区所在的面板（滚动容器），背景色随便签背景变化 */
    private View mNoteEditorPanel;

    /** 当前正在编辑的便签（WorkingNote 封装了便签的数据与保存逻辑） */
    private WorkingNote mWorkingNote;

    /** 偏好设置存储，用于记住用户选择的字号 */
    private SharedPreferences mSharedPrefs;
    /** 当前便签使用的字号常量（见 ResourceParser） */
    private int mFontSizeId;

    /** 偏好设置中保存字号项的键名 */
    private static final String PREFERENCE_FONT_SIZE = "pref_font_size";

    /** 桌面快捷方式图标标题的最大长度，超过部分将被截断 */
    private static final int SHORTCUT_ICON_TITLE_MAX_LEN = 10;

    /** 清单模式下“已勾选”条目的前缀标记（√） */
    public static final String TAG_CHECKED = String.valueOf('\u221A');
    /** 清单模式下“未勾选”条目的前缀标记（□） */
    public static final String TAG_UNCHECKED = String.valueOf('\u25A1');

    /** 清单模式下容纳多个编辑项（NoteEditText）的线性布局 */
    private LinearLayout mEditTextList;

    /** 从搜索结果进入时用户输入的查询关键字，用于高亮显示 */
    private String mUserQuery;
    /** 由查询关键字编译出的正则模式，用于在正文中定位匹配片段 */
    private Pattern mPattern;

    /**
     * 功能说明：Activity 创建入口，加载便签编辑布局并根据启动意图初始化便签状态
     * @param savedInstanceState 上次销毁时保存的状态数据，首次创建时为 null
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        this.setContentView(R.layout.note_edit);

        // 仅当是首次创建（无历史状态）且根据 Intent 初始化失败时才退出界面
        if (savedInstanceState == null && !initActivityState(getIntent())) {
            finish();
            return;
        }
        // 初始化各控件引用与字号等资源
        initResources();
    }

    /**
     * 功能说明：内存不足导致界面被系统回收后，重新进入时恢复此前编辑的便签状态
     * Current activity may be killed when the memory is low. Once it is killed, for another time
     * user load this activity, we should restore the former state
     * @param savedInstanceState 系统保存的界面状态数据
     */
    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        super.onRestoreInstanceState(savedInstanceState);
        // 只有在状态中确实保存了便签 id 时才需要恢复，避免误触发
        if (savedInstanceState != null && savedInstanceState.containsKey(Intent.EXTRA_UID)) {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.putExtra(Intent.EXTRA_UID, savedInstanceState.getLong(Intent.EXTRA_UID));
            // 用保存的便签 id 重新初始化，失败则退出界面
            if (!initActivityState(intent)) {
                finish();
                return;
            }
            Log.d(TAG, "Restoring from killed activity");
        }
    }

    /**
     * 功能说明：根据启动 Intent 的动作初始化便签数据，支持“查看既有便签”与“新建便签”两种入口
     * @param intent 启动本界面的意图，携带动作类型与便签 id 等信息
     * @return true 表示初始化成功，可以继续显示界面；false 表示失败，调用方应结束界面
     */
    private boolean initActivityState(Intent intent) {
        /**
         * If the user specified the {@link Intent#ACTION_VIEW} but not provided with id,
         * then jump to the NotesListActivity
         */
        // 先清空旧的便签引用，保证每次初始化都从干净状态开始
        mWorkingNote = null;
        // 查看动作：打开一条已存在的便签
        if (TextUtils.equals(Intent.ACTION_VIEW, intent.getAction())) {
            long noteId = intent.getLongExtra(Intent.EXTRA_UID, 0);
            // 默认无搜索关键字，不进行高亮
            mUserQuery = "";

            /**
             * Starting from the searched result
             */
            // 从全局搜索结果进入时，改从搜索附带的数据中取便签 id 和查询关键字
            if (intent.hasExtra(SearchManager.EXTRA_DATA_KEY)) {
                noteId = Long.parseLong(intent.getStringExtra(SearchManager.EXTRA_DATA_KEY));
                mUserQuery = intent.getStringExtra(SearchManager.USER_QUERY);
            }

            // 便签在数据库中不存在（可能已被删除）时，跳回列表并提示用户
            if (!DataUtils.visibleInNoteDatabase(getContentResolver(), noteId, Notes.TYPE_NOTE)) {
                Intent jump = new Intent(this, NotesListActivity.class);
                startActivity(jump);
                showToast(R.string.error_note_not_exist);
                finish();
                return false;
            } else {
                // 从数据库加载便签数据，加载失败则退出
                mWorkingNote = WorkingNote.load(this, noteId);
                if (mWorkingNote == null) {
                    Log.e(TAG, "load note failed with note id" + noteId);
                    finish();
                    return false;
                }
            }
            // 打开已有便签时先隐藏软键盘，避免遮挡正文
            getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        } else if(TextUtils.equals(Intent.ACTION_INSERT_OR_EDIT, intent.getAction())) {
            // New note
            // 插入或编辑动作：新建便签，从 Intent 中读取所属文件夹、桌面小部件等参数
            long folderId = intent.getLongExtra(Notes.INTENT_EXTRA_FOLDER_ID, 0);
            int widgetId = intent.getIntExtra(Notes.INTENT_EXTRA_WIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
            int widgetType = intent.getIntExtra(Notes.INTENT_EXTRA_WIDGET_TYPE,
                    Notes.TYPE_WIDGET_INVALIDE);
            int bgResId = intent.getIntExtra(Notes.INTENT_EXTRA_BACKGROUND_ID,
                    ResourceParser.getDefaultBgId(this));

            // Parse call-record note
            // 解析通话记录便签：同时携带了电话号码与通话时间才按通话便签处理
            String phoneNumber = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER);
            long callDate = intent.getLongExtra(Notes.INTENT_EXTRA_CALL_DATE, 0);
            if (callDate != 0 && phoneNumber != null) {
                if (TextUtils.isEmpty(phoneNumber)) {
                    Log.w(TAG, "The call record number is null");
                }
                long noteId = 0;
                // 数据库中已存在同号码同时间的通话便签，则直接打开而非重复创建
                if ((noteId = DataUtils.getNoteIdByPhoneNumberAndCallDate(getContentResolver(),
                        phoneNumber, callDate)) > 0) {
                    mWorkingNote = WorkingNote.load(this, noteId);
                    if (mWorkingNote == null) {
                        Log.e(TAG, "load call note failed with note id" + noteId);
                        finish();
                        return false;
                    }
                } else {
                    // 尚无该通话记录便签，先创建空白便签再转成通话便签
                    mWorkingNote = WorkingNote.createEmptyNote(this, folderId, widgetId,
                            widgetType, bgResId);
                    mWorkingNote.convertToCallNote(phoneNumber, callDate);
                }
            } else {
                // 普通新便签：按 Intent 携带的参数创建空白便签
                mWorkingNote = WorkingNote.createEmptyNote(this, folderId, widgetId, widgetType,
                        bgResId);
            }

            // 新建便签时直接弹出软键盘，方便用户立即输入
            getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                            | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        } else {
            Log.e(TAG, "Intent not specified action, should not support");
            finish();
            return false;
        }
        // 注册设置变化监听，使背景色、字号、提醒等变化能及时反映到界面
        mWorkingNote.setOnSettingStatusChangedListener(this);
        return true;
    }

    /**
     * 功能说明：界面重新可见时刷新整个编辑界面（正文、背景、修改时间等）
     */
    @Override
    protected void onResume() {
        super.onResume();
        // 每次回到前台都重新初始化界面，保证显示与数据一致
        initNoteScreen();
    }

    /**
     * 功能说明：按便签的当前数据刷新编辑界面，包括正文字号、背景色与修改时间
     */
    private void initNoteScreen() {
        // 应用用户设置的字号到正文编辑框
        mNoteEditor.setTextAppearance(this, TextAppearanceResources
                .getTexAppearanceResource(mFontSizeId));
        // 清单模式用多个编辑项展示，普通模式直接显示正文并高亮搜索关键字
        if (mWorkingNote.getCheckListMode() == TextNote.MODE_CHECK_LIST) {
            switchToListMode(mWorkingNote.getContent());
        } else {
            mNoteEditor.setText(getHighlightQueryResult(mWorkingNote.getContent(), mUserQuery));
            // 光标移到文末，方便继续编辑
            mNoteEditor.setSelection(mNoteEditor.getText().length());
        }
        // 先将所有颜色选中标记隐藏，后续按需显示
        for (Integer id : sBgSelectorSelectionMap.keySet()) {
            findViewById(sBgSelectorSelectionMap.get(id)).setVisibility(View.GONE);
        }
        // 设置标题栏与正文面板的背景色，使界面与便签保存的背景一致
        mHeadViewPanel.setBackgroundResource(mWorkingNote.getTitleBgResId());
        mNoteEditorPanel.setBackgroundResource(mWorkingNote.getBgColorResId());

        // 按本地习惯格式化并显示便签的最后修改时间
        mNoteHeaderHolder.tvModified.setText(DateUtils.formatDateTime(this,
                mWorkingNote.getModifiedDate(), DateUtils.FORMAT_SHOW_DATE
                        | DateUtils.FORMAT_NUMERIC_DATE | DateUtils.FORMAT_SHOW_TIME
                        | DateUtils.FORMAT_SHOW_YEAR));

        /**
         * TODO: Add the menu for setting alert. Currently disable it because the DateTimePicker
         * is not ready
         */
        // 根据是否设置了提醒决定显示或隐藏提醒信息
        showAlertHeader();
    }

    /**
     * 功能说明：更新顶部提醒区域的显示：已设提醒显示时间（过期则提示过期），未设提醒则隐藏
     */
    private void showAlertHeader() {
        if (mWorkingNote.hasClockAlert()) {
            long time = System.currentTimeMillis();
            // 提醒时间已过则显示“已过期”，否则显示相对时间
            if (time > mWorkingNote.getAlertDate()) {
                mNoteHeaderHolder.tvAlertDate.setText(R.string.note_alert_expired);
            } else {
                mNoteHeaderHolder.tvAlertDate.setText(DateUtils.getRelativeTimeSpanString(
                        mWorkingNote.getAlertDate(), time, DateUtils.MINUTE_IN_MILLIS));
            }
            mNoteHeaderHolder.tvAlertDate.setVisibility(View.VISIBLE);
            mNoteHeaderHolder.ivAlertIcon.setVisibility(View.VISIBLE);
        } else {
            // 未设置提醒时隐藏提醒时间和图标
            mNoteHeaderHolder.tvAlertDate.setVisibility(View.GONE);
            mNoteHeaderHolder.ivAlertIcon.setVisibility(View.GONE);
        };
    }

    /**
     * 功能说明：界面已存在时收到新的启动意图（如从搜索结果再次进入），按新意图重新初始化便签
     * @param intent 新收到的启动意图
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        initActivityState(intent);
    }

    /**
     * 功能说明：界面即将被系统回收时保存状态，确保此后能恢复当前编辑的便签
     * @param outState 用于保存界面状态的容器
     */
    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        /**
         * For new note without note id, we should firstly save it to
         * generate a id. If the editing note is not worth saving, there
         * is no id which is equivalent to create new note
         */
        // 新建且尚未入库的便签必须先保存以获得 id，否则无法在恢复时定位
        if (!mWorkingNote.existInDatabase()) {
            saveNote();
        }
        // 把便签 id 存入状态，供界面被回收后恢复
        outState.putLong(Intent.EXTRA_UID, mWorkingNote.getNoteId());
        Log.d(TAG, "Save working note id: " + mWorkingNote.getNoteId() + " onSaveInstanceState");
    }

    /**
     * 功能说明：拦截触摸事件分发，实现“点击弹出面板外部区域时自动收起面板”
     * @param ev 触摸事件
     * @return true 表示事件已被本方法消费，不再向下分发
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        // 背景色面板处于展开状态且触摸点落在面板之外，则收起面板并消费事件
        if (mNoteBgColorSelector.getVisibility() == View.VISIBLE
                && !inRangeOfView(mNoteBgColorSelector, ev)) {
            mNoteBgColorSelector.setVisibility(View.GONE);
            return true;
        }

        // 同理：字号面板展开时点击其外部区域也收起面板
        if (mFontSizeSelector.getVisibility() == View.VISIBLE
                && !inRangeOfView(mFontSizeSelector, ev)) {
            mFontSizeSelector.setVisibility(View.GONE);
            return true;
        }
        return super.dispatchTouchEvent(ev);
    }

    /**
     * 功能说明：判断触摸点的屏幕坐标是否落在指定视图的矩形范围内
     * @param view 待判断的视图
     * @param ev 触摸事件
     * @return true 表示触摸点在视图范围内
     */
    private boolean inRangeOfView(View view, MotionEvent ev) {
        int []location = new int[2];
        // 获取视图左上角在屏幕上的坐标作为比较基准
        view.getLocationOnScreen(location);
        int x = location[0];
        int y = location[1];
        // 触摸点超出视图的左右或上下边界即为范围之外
        if (ev.getX() < x
                || ev.getX() > (x + view.getWidth())
                || ev.getY() < y
                || ev.getY() > (y + view.getHeight())) {
                    return false;
                }
        return true;
    }

    /**
     * 功能说明：获取界面各控件引用、绑定点击监听，并读取字号等偏好设置
     */
    private void initResources() {
        mHeadViewPanel = findViewById(R.id.note_title);
        mNoteHeaderHolder = new HeadViewHolder();
        mNoteHeaderHolder.tvModified = (TextView) findViewById(R.id.tv_modified_date);
        mNoteHeaderHolder.ivAlertIcon = (ImageView) findViewById(R.id.iv_alert_icon);
        mNoteHeaderHolder.tvAlertDate = (TextView) findViewById(R.id.tv_alert_date);
        mNoteHeaderHolder.ibSetBgColor = (ImageView) findViewById(R.id.btn_set_bg_color);
        mNoteHeaderHolder.ibSetBgColor.setOnClickListener(this);
        mNoteEditor = (EditText) findViewById(R.id.note_edit_view);
        mNoteEditorPanel = findViewById(R.id.sv_note_edit);
        mNoteBgColorSelector = findViewById(R.id.note_bg_color_selector);
        // 遍历背景色按钮映射表，为每个颜色按钮统一绑定点击监听
        for (int id : sBgSelectorBtnsMap.keySet()) {
            ImageView iv = (ImageView) findViewById(id);
            iv.setOnClickListener(this);
        }

        mFontSizeSelector = findViewById(R.id.font_size_selector);
        // 遍历字号按钮映射表，为每个字号按钮统一绑定点击监听
        for (int id : sFontSizeBtnsMap.keySet()) {
            View view = findViewById(id);
            view.setOnClickListener(this);
        };
        mSharedPrefs = PreferenceManager.getDefaultSharedPreferences(this);
        // 从偏好设置中读取用户上次选择的字号，无记录时使用默认字号
        mFontSizeId = mSharedPrefs.getInt(PREFERENCE_FONT_SIZE, ResourceParser.BG_DEFAULT_FONT_SIZE);
        /**
         * HACKME: Fix bug of store the resource id in shared preference.
         * The id may larger than the length of resources, in this case,
         * return the {@link ResourceParser#BG_DEFAULT_FONT_SIZE}
         */
        // 校验读取到的字号是否仍有效，防止资源变动导致越界
        if(mFontSizeId >= TextAppearanceResources.getResourcesSize()) {
            mFontSizeId = ResourceParser.BG_DEFAULT_FONT_SIZE;
        }
        mEditTextList = (LinearLayout) findViewById(R.id.note_edit_list);
    }

    /**
     * 功能说明：界面离开前台时保存便签并收起展开的面板，防止数据丢失
     */
    @Override
    protected void onPause() {
        super.onPause();
        // 离开界面前保存便签，成功则记录保存内容的长度
        if(saveNote()) {
            Log.d(TAG, "Note data was saved with length:" + mWorkingNote.getContent().length());
        }
        // 收起可能还展开着的背景色/字号面板
        clearSettingState();
    }

    /**
     * 功能说明：便签内容变化后通知桌面对应的小部件刷新显示
     */
    private void updateWidget() {
        Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        // 根据便签关联的小部件类型选择 2x 或 4x 小部件的接收者
        if (mWorkingNote.getWidgetType() == Notes.TYPE_WIDGET_2X) {
            intent.setClass(this, NoteWidgetProvider_2x.class);
        } else if (mWorkingNote.getWidgetType() == Notes.TYPE_WIDGET_4X) {
            intent.setClass(this, NoteWidgetProvider_4x.class);
        } else {
            // 不是已知的小部件类型，无法刷新，直接返回
            Log.e(TAG, "Unspported widget type");
            return;
        }

        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {
            mWorkingNote.getWidgetId()
        });

        sendBroadcast(intent);
        setResult(RESULT_OK, intent);
    }

    /**
     * 功能说明：点击事件统一入口，处理背景色按钮、字号按钮等各类控件的点击
     * @param v 被点击的视图
     */
    public void onClick(View v) {
        int id = v.getId();
        // 点击标题栏设置按钮：展开背景色选择面板并高亮当前颜色
        if (id == R.id.btn_set_bg_color) {
            mNoteBgColorSelector.setVisibility(View.VISIBLE);
            findViewById(sBgSelectorSelectionMap.get(mWorkingNote.getBgColorId())).setVisibility(
                    -                    View.VISIBLE);
        } else if (sBgSelectorBtnsMap.containsKey(id)) {
            // 点击了某个颜色按钮：先取消旧颜色高亮，再保存新颜色并收起面板
            findViewById(sBgSelectorSelectionMap.get(mWorkingNote.getBgColorId())).setVisibility(
                    View.GONE);
            mWorkingNote.setBgColorId(sBgSelectorBtnsMap.get(id));
            mNoteBgColorSelector.setVisibility(View.GONE);
        } else if (sFontSizeBtnsMap.containsKey(id)) {
            // 点击了某个字号按钮：取消旧字号高亮，保存新字号并持久化到偏好设置
            findViewById(sFontSelectorSelectionMap.get(mFontSizeId)).setVisibility(View.GONE);
            mFontSizeId = sFontSizeBtnsMap.get(id);
            mSharedPrefs.edit().putInt(PREFERENCE_FONT_SIZE, mFontSizeId).commit();
            findViewById(sFontSelectorSelectionMap.get(mFontSizeId)).setVisibility(View.VISIBLE);
            // 清单模式需按新字号重建列表项，普通模式直接更新编辑框外观
            if (mWorkingNote.getCheckListMode() == TextNote.MODE_CHECK_LIST) {
                getWorkingText();
                switchToListMode(mWorkingNote.getContent());
            } else {
                mNoteEditor.setTextAppearance(this,
                        TextAppearanceResources.getTexAppearanceResource(mFontSizeId));
            }
            mFontSizeSelector.setVisibility(View.GONE);
        }
    }

    /**
     * 功能说明：重写返回键处理：优先收起展开的面板，否则保存便签后退出界面
     */
    @Override
    public void onBackPressed() {
        // 面板还展开时，第一次返回只收起面板，不退出界面
        if(clearSettingState()) {
            return;
        }

        // 面板已收起，保存便签后正常退出
        saveNote();
        super.onBackPressed();
    }

    /**
     * 功能说明：收起展开的背景色或字号选择面板
     * @return true 表示本次收起了某个面板；false 表示没有面板处于展开状态
     */
    private boolean clearSettingState() {
        if (mNoteBgColorSelector.getVisibility() == View.VISIBLE) {
            mNoteBgColorSelector.setVisibility(View.GONE);
            return true;
        } else if (mFontSizeSelector.getVisibility() == View.VISIBLE) {
            mFontSizeSelector.setVisibility(View.GONE);
            return true;
        }
        return false;
    }

    /**
     * 功能说明：背景色变化监听回调，刷新颜色选中标记及标题栏、编辑区背景
     */
    public void onBackgroundColorChanged() {
        // 高亮当前选中的颜色，并把新背景应用到标题栏与编辑区
        findViewById(sBgSelectorSelectionMap.get(mWorkingNote.getBgColorId())).setVisibility(
                View.VISIBLE);
        mNoteEditorPanel.setBackgroundResource(mWorkingNote.getBgColorResId());
        mHeadViewPanel.setBackgroundResource(mWorkingNote.getTitleBgResId());
    }

    /**
     * 功能说明：菜单显示前的准备：按便签类型装载菜单项并设置各项的初始可见性
     * @param menu 待显示的菜单
     * @return true 表示菜单可以显示
     */
    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        // 界面正在结束时不处理菜单
        if (isFinishing()) {
            return true;
        }
        clearSettingState();
        menu.clear();
        // 通话记录便签与普通便签使用不同的菜单资源
        if (mWorkingNote.getFolderId() == Notes.ID_CALL_RECORD_FOLDER) {
            getMenuInflater().inflate(R.menu.call_note_edit, menu);
        } else {
            getMenuInflater().inflate(R.menu.note_edit, menu);
        }
        // 按当前模式切换“清单/普通模式”菜单项的文字
        if (mWorkingNote.getCheckListMode() == TextNote.MODE_CHECK_LIST) {
            menu.findItem(R.id.menu_list_mode).setTitle(R.string.menu_normal_mode);
        } else {
            menu.findItem(R.id.menu_list_mode).setTitle(R.string.menu_list_mode);
        }
        // 已设提醒显示“删除提醒”，未设提醒显示“添加提醒”
        if (mWorkingNote.hasClockAlert()) {
            menu.findItem(R.id.menu_alert).setVisible(false);
        } else {
            menu.findItem(R.id.menu_delete_remind).setVisible(false);
        }
        return true;
    }

    /**
     * 功能说明：菜单项点击处理，分发给新建、删除、字号、清单模式、分享等具体操作
     * @param item 被点击的菜单项
     * @return true 表示菜单事件已被处理
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        // 新建便签：保存当前便签后另起一个编辑界面
        if (id == R.id.menu_new_note) {
            createNewNote();
        } else if (id == R.id.menu_delete) {
            // 删除便签前弹出确认对话框，防止误删
            AlertDialog.Builder builder = new AlertDialog.Builder(this);
            builder.setTitle(getString(R.string.alert_title_delete));
            builder.setIcon(android.R.drawable.ic_dialog_alert);
            builder.setMessage(getString(R.string.alert_message_delete_note));
            builder.setPositiveButton(android.R.string.ok,
                    new DialogInterface.OnClickListener() {
                        /**
                         * 功能说明：用户在确认对话框上点击“确定”，执行删除并关闭界面
                         * @param dialog 对话框对象
                         * @param which 被点击的按钮标识
                         */
                        public void onClick(DialogInterface dialog, int which) {
                            deleteCurrentNote();
                            finish();
                        }
                    });
            builder.setNegativeButton(android.R.string.cancel, null);
            builder.show();
        } else if (id == R.id.menu_font_size) {
            // 展开字号选择面板并高亮当前字号
            mFontSizeSelector.setVisibility(View.VISIBLE);
            findViewById(sFontSelectorSelectionMap.get(mFontSizeId)).setVisibility(View.VISIBLE);
        } else if (id == R.id.menu_list_mode) {
            // 在普通模式与清单模式之间切换
            mWorkingNote.setCheckListMode(mWorkingNote.getCheckListMode() == 0 ?
                    TextNote.MODE_CHECK_LIST : 0);
        } else if (id == R.id.menu_share) {
            // 先把当前编辑内容收集到 WorkingNote，再作为纯文本分享出去
            getWorkingText();
            sendTo(this, mWorkingNote.getContent());
        } else if (id == R.id.menu_send_to_desktop) {
            sendToDesktop();
        } else if (id == R.id.menu_alert) {
            // 弹出日期时间选择框设置提醒
            setReminder();
        } else if (id == R.id.menu_delete_remind) {
            // 删除提醒：把提醒时间清零且不再触发闹钟
            mWorkingNote.setAlertDate(0, false);
        }
// 原来的default break直接删掉，不需要
        return true;
    }

    /**
     * 功能说明：弹出日期时间选择对话框，把用户选定的时间设为便签提醒
     */
    private void setReminder() {
        // 以当前时间为初始值弹出选择框
        DateTimePickerDialog d = new DateTimePickerDialog(this, System.currentTimeMillis());
        d.setOnDateTimeSetListener(new OnDateTimeSetListener() {
            /**
             * 功能说明：时间选择完成的回调，将选定的时间保存为提醒时间并开启闹钟
             * @param dialog 日期时间选择对话框
             * @param date 用户选定的提醒时间（毫秒时间戳）
             */
            public void OnDateTimeSet(AlertDialog dialog, long date) {
                mWorkingNote.setAlertDate(date	, true);
            }
        });
        d.show();
    }

    /**
     * 功能说明：通过系统分享框架把便签内容以纯文本形式发送给其他应用
     * Share note to apps that support {@link Intent#ACTION_SEND} action
     * and {@text/plain} type
     * @param context 发起分享的上下文
     * @param info 要分享的文本内容
     */
    private void sendTo(Context context, String info) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.putExtra(Intent.EXTRA_TEXT, info);
        intent.setType("text/plain");
        context.startActivity(intent);
    }

    /**
     * 功能说明：保存当前便签后，再启动一个新的编辑界面来创建新便签
     */
    private void createNewNote() {
        // Firstly, save current editing notes
        // 先保存当前便签，避免切换时丢失修改
        saveNote();

        // For safety, start a new NoteEditActivity
        // 结束当前界面并携带同一文件夹参数启动新的编辑界面
        finish();
        Intent intent = new Intent(this, NoteEditActivity.class);
        intent.setAction(Intent.ACTION_INSERT_OR_EDIT);
        intent.putExtra(Notes.INTENT_EXTRA_FOLDER_ID, mWorkingNote.getFolderId());
        startActivity(intent);
    }

    /**
     * 功能说明：删除当前便签：同步模式下移入回收站，否则直接从数据库删除
     */
    private void deleteCurrentNote() {
        // 只有数据库中真实存在的便签才需要执行删除
        if (mWorkingNote.existInDatabase()) {
            HashSet<Long> ids = new HashSet<Long>();
            long id = mWorkingNote.getNoteId();
            if (id != Notes.ID_ROOT_FOLDER) {
                ids.add(id);
            } else {
                Log.d(TAG, "Wrong note id, should not happen");
            }
            // 未开启同步时物理删除；开启同步时移入回收站，等待服务端同步
            if (!isSyncMode()) {
                if (!DataUtils.batchDeleteNotes(getContentResolver(), ids)) {
                    Log.e(TAG, "Delete Note error");
                }
            } else {
                if (!DataUtils.batchMoveToFolder(getContentResolver(), ids, Notes.ID_TRASH_FOLER)) {
                    Log.e(TAG, "Move notes to trash folder error, should not happens");
                }
            }
        }
        // 在内存中标记为已删除，保证后续操作不再使用该便签
        mWorkingNote.markDeleted(true);
    }

    /**
     * 功能说明：判断用户是否配置了同步账户，决定删除时走回收站还是直接删除
     * @return true 表示已开启同步模式
     */
    private boolean isSyncMode() {
        return NotesPreferenceActivity.getSyncAccountName(this).trim().length() > 0;
    }

    /**
     * 功能说明：提醒设置变化的回调，负责向系统注册或取消闹钟
     * @param date 提醒时间（毫秒时间戳）
     * @param set true 表示设置提醒，false 表示取消提醒
     */
    public void onClockAlertChanged(long date, boolean set) {
        /**
         * User could set clock to an unsaved note, so before setting the
         * alert clock, we should save the note first
         */
        // 未保存的便签先保存以获得 id，否则无法唯一标识闹钟
        if (!mWorkingNote.existInDatabase()) {
            saveNote();
        }
        // 有有效 id 时才注册闹钟：以 note id 构造指向 AlarmReceiver 的广播意图
        if (mWorkingNote.getNoteId() > 0) {
            Intent intent = new Intent(this, AlarmReceiver.class);
            intent.setData(ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, mWorkingNote.getNoteId()));
            PendingIntent pendingIntent = PendingIntent.getBroadcast(this, 0, intent, 0);
            AlarmManager alarmManager = ((AlarmManager) getSystemService(ALARM_SERVICE));
            showAlertHeader();
            // 取消或设置系统闹钟：RTC_WAKEUP 保证设备休眠时也能唤醒
            if(!set) {
                alarmManager.cancel(pendingIntent);
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, date, pendingIntent);
            }
        } else {
            /**
             * There is the condition that user has input nothing (the note is
             * not worthy saving), we have no note id, remind the user that he
             * should input something
             */
            Log.e(TAG, "Clock alert setting error");
            showToast(R.string.error_note_empty_for_clock);
        }
    }

    /**
     * 功能说明：便签与小部件的关联变化时刷新桌面小部件
     */
    public void onWidgetChanged() {
        updateWidget();
    }

    /**
     * 功能说明：清单模式下删除第 index 个编辑项，并把其内容并入相邻项
     * @param index 待删除编辑项的序号
     * @param text 被删除项中原有的文本，删除后追加到相邻项
     */
    public void onEditTextDelete(int index, String text) {
        int childCount = mEditTextList.getChildCount();
        // 只剩一个编辑项时不允许删除，保证清单至少保留一项
        if (childCount == 1) {
            return;
        }

        // 删除后，把其后所有编辑项的序号依次前移一位
        for (int i = index + 1; i < childCount; i++) {
            ((NoteEditText) mEditTextList.getChildAt(i).findViewById(R.id.et_edit_text))
                    .setIndex(i - 1);
        }

        mEditTextList.removeViewAt(index);
        NoteEditText edit = null;
        if(index == 0) {
            edit = (NoteEditText) mEditTextList.getChildAt(0).findViewById(
                    R.id.et_edit_text);
        } else {
            edit = (NoteEditText) mEditTextList.getChildAt(index - 1).findViewById(
                    R.id.et_edit_text);
        }
        int length = edit.length();
        // 被删项的内容并入相邻项，光标停在原内容末尾方便查看
        edit.append(text);
        edit.requestFocus();
        edit.setSelection(length);
    }

    /**
     * 功能说明：清单模式下用户在某项中按回车，在该项后插入一个新的编辑项
     * @param index 当前编辑项的序号
     * @param text 回车处之后的文本，将作为新项的内容
     */
    public void onEditTextEnter(int index, String text) {
        /**
         * Should not happen, check for debug
         */
        // 序号越界属于异常情况，仅打日志提示，不阻断流程
        if(index > mEditTextList.getChildCount()) {
            Log.e(TAG, "Index out of mEditTextList boundrary, should not happen");
        }

        // 以截出的文本创建新列表项并插入到当前项之后
        View view = getListItem(text, index);
        mEditTextList.addView(view, index);
        NoteEditText edit = (NoteEditText) view.findViewById(R.id.et_edit_text);
        edit.requestFocus();
        // 光标定位到新项开头，方便立即输入
        edit.setSelection(0);
        // 新项插入后，其后所有编辑项的序号依次后移一位
        for (int i = index + 1; i < mEditTextList.getChildCount(); i++) {
            ((NoteEditText) mEditTextList.getChildAt(i).findViewById(R.id.et_edit_text))
                    .setIndex(i);
        }
    }

    /**
     * 功能说明：把普通文本模式切换为清单模式：按换行拆分成多个可勾选的编辑项
     * @param text 便签正文，每个以换行分隔的片段对应一个清单项
     */
    private void switchToListMode(String text) {
        mEditTextList.removeAllViews();
        // 按换行符拆分正文，每个非空片段生成一个清单项
        String[] items = text.split("\n");
        int index = 0;
        for (String item : items) {
            if(!TextUtils.isEmpty(item)) {
                mEditTextList.addView(getListItem(item, index));
                index++;
            }
        }
        // 末尾追加一个空白项，方便用户继续添加新条目
        mEditTextList.addView(getListItem("", index));
        mEditTextList.getChildAt(index).findViewById(R.id.et_edit_text).requestFocus();

        // 隐藏普通编辑框，显示清单列表容器
        mNoteEditor.setVisibility(View.GONE);
        mEditTextList.setVisibility(View.VISIBLE);
    }

    /**
     * 功能说明：把正文中与搜索关键字匹配的片段加上背景色高亮，用于搜索结果预览
     * @param fullText 便签正文全文
     * @param userQuery 用户输入的搜索关键字
     * @return 带有高亮背景样式的可编辑文本
     */
    private Spannable getHighlightQueryResult(String fullText, String userQuery) {
        SpannableString spannable = new SpannableString(fullText == null ? "" : fullText);
        // 有关键字时才进行高亮，否则直接返回原文
        if (!TextUtils.isEmpty(userQuery)) {
            mPattern = Pattern.compile(userQuery);
            Matcher m = mPattern.matcher(fullText);
            int start = 0;
            // 循环查找所有匹配片段并逐一设置高亮背景
            while (m.find(start)) {
                spannable.setSpan(
                        new BackgroundColorSpan(this.getResources().getColor(
                                R.color.user_query_highlight)), m.start(), m.end(),
                        Spannable.SPAN_INCLUSIVE_EXCLUSIVE);
                start = m.end();
            }
        }
        return spannable;
    }

    /**
     * 功能说明：根据清单项内容构建一个列表项视图（勾选框 + 文本编辑框）
     * @param item 该清单项的文本内容，可能带有勾选/未勾选前缀标记
     * @param index 该清单项的序号
     * @return 构建好的清单项视图
     */
    private View getListItem(String item, int index) {
        // 加载清单项布局并取得其中的编辑框
        View view = LayoutInflater.from(this).inflate(R.layout.note_edit_list_item, null);
        final NoteEditText edit = (NoteEditText) view.findViewById(R.id.et_edit_text);
        edit.setTextAppearance(this, TextAppearanceResources.getTexAppearanceResource(mFontSizeId));
        CheckBox cb = ((CheckBox) view.findViewById(R.id.cb_edit_item));
        cb.setOnCheckedChangeListener(new OnCheckedChangeListener() {
            /**
             * 功能说明：勾选状态变化时切换文本的删除线样式，直观表示条目完成与否
             * @param buttonView 被点击的勾选框
             * @param isChecked 新的勾选状态
             */
            public void onCheckedChanged(CompoundButton buttonView, boolean isChecked) {
                // 勾选时加删除线，取消勾选时恢复常规抗锯齿样式
                if (isChecked) {
                    edit.setPaintFlags(edit.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                } else {
                    edit.setPaintFlags(Paint.ANTI_ALIAS_FLAG | Paint.DEV_KERN_TEXT_FLAG);
                }
            }
        });

        // 根据前缀标记恢复该项的勾选状态，并去掉前缀只显示正文
        if (item.startsWith(TAG_CHECKED)) {
            cb.setChecked(true);
            edit.setPaintFlags(edit.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            item = item.substring(TAG_CHECKED.length(), item.length()).trim();
        } else if (item.startsWith(TAG_UNCHECKED)) {
            cb.setChecked(false);
            edit.setPaintFlags(Paint.ANTI_ALIAS_FLAG | Paint.DEV_KERN_TEXT_FLAG);
            item = item.substring(TAG_UNCHECKED.length(), item.length()).trim();
        }

        // 绑定文本变化监听、记录序号，并对搜索关键字高亮
        edit.setOnTextViewChangeListener(this);
        edit.setIndex(index);
        edit.setText(getHighlightQueryResult(item, mUserQuery));
        return view;
    }

    /**
     * 功能说明：清单项文本变化的回调，按有无内容决定是否显示该项的勾选框
     * @param index 发生变化的清单项序号
     * @param hasText true 表示该项有内容，false 表示为空
     */
    public void onTextChange(int index, boolean hasText) {
        // 序号越界属于异常情况，仅记录日志
        if (index >= mEditTextList.getChildCount()) {
            Log.e(TAG, "Wrong index, should not happen");
            return;
        }
        if(hasText) {
            mEditTextList.getChildAt(index).findViewById(R.id.cb_edit_item).setVisibility(View.VISIBLE);
        } else {
            mEditTextList.getChildAt(index).findViewById(R.id.cb_edit_item).setVisibility(View.GONE);
        }
    }

    /**
     * 功能说明：清单模式切换的回调，完成普通文本与清单视图之间的转换
     * @param oldMode 切换前的模式
     * @param newMode 切换后的模式
     */
    public void onCheckListModeChanged(int oldMode, int newMode) {
        // 切换到清单模式：把编辑框中的文本拆分为清单项
        if (newMode == TextNote.MODE_CHECK_LIST) {
            switchToListMode(mNoteEditor.getText().toString());
        } else {
            // 切回普通模式：先收集清单内容；若没有任何勾选项，则去掉未勾选前缀再合并
            if (!getWorkingText()) {
                mWorkingNote.setWorkingText(mWorkingNote.getContent().replace(TAG_UNCHECKED + " ",
                        ""));
            }
            mNoteEditor.setText(getHighlightQueryResult(mWorkingNote.getContent(), mUserQuery));
            mEditTextList.setVisibility(View.GONE);
            mNoteEditor.setVisibility(View.VISIBLE);
        }
    }

    /**
     * 功能说明：把界面上当前的编辑内容收集到 WorkingNote 中，清单模式逐项拼接勾选标记
     * @return true 表示清单中存在至少一个已勾选项
     */
    private boolean getWorkingText() {
        boolean hasChecked = false;
        if (mWorkingNote.getCheckListMode() == TextNote.MODE_CHECK_LIST) {
            StringBuilder sb = new StringBuilder();
            // 遍历每个清单项，按勾选状态加上 √ 或 □ 前缀后拼接为正文
            for (int i = 0; i < mEditTextList.getChildCount(); i++) {
                View view = mEditTextList.getChildAt(i);
                NoteEditText edit = (NoteEditText) view.findViewById(R.id.et_edit_text);
                // 空项不写入正文，避免产生多余的空行
                if (!TextUtils.isEmpty(edit.getText())) {
                    if (((CheckBox) view.findViewById(R.id.cb_edit_item)).isChecked()) {
                        sb.append(TAG_CHECKED).append(" ").append(edit.getText()).append("\n");
                        hasChecked = true;
                    } else {
                        sb.append(TAG_UNCHECKED).append(" ").append(edit.getText()).append("\n");
                    }
                }
            }
            mWorkingNote.setWorkingText(sb.toString());
        } else {
            // 普通模式直接把编辑框文本作为正文
            mWorkingNote.setWorkingText(mNoteEditor.getText().toString());
        }
        return hasChecked;
    }

    /**
     * 功能说明：收集编辑内容并保存便签到数据库
     * @return true 表示保存成功
     */
    private boolean saveNote() {
        // 先把界面内容同步到 WorkingNote，再触发数据库保存
        getWorkingText();
        boolean saved = mWorkingNote.saveNote();
        if (saved) {
            /**
             * There are two modes from List view to edit view, open one note,
             * create/edit a node. Opening node requires to the original
             * position in the list when back from edit view, while creating a
             * new node requires to the top of the list. This code
             * {@link #RESULT_OK} is used to identify the create/edit state
             */
            setResult(RESULT_OK);
        }
        return saved;
    }

    /**
     * 功能说明：把当前便签以快捷方式形式发送到桌面
     */
    private void sendToDesktop() {
        /**
         * Before send message to home, we should make sure that current
         * editing note is exists in databases. So, for new note, firstly
         * save it
         */
        // 快捷方式需要指向真实存在的便签，新建便签先保存以获得 id
        if (!mWorkingNote.existInDatabase()) {
            saveNote();
        }

        // 有有效 id 时构造快捷方式广播，让桌面创建快捷图标
        if (mWorkingNote.getNoteId() > 0) {
            Intent sender = new Intent();
            Intent shortcutIntent = new Intent(this, NoteEditActivity.class);
            shortcutIntent.setAction(Intent.ACTION_VIEW);
            shortcutIntent.putExtra(Intent.EXTRA_UID, mWorkingNote.getNoteId());
            sender.putExtra(Intent.EXTRA_SHORTCUT_INTENT, shortcutIntent);
            sender.putExtra(Intent.EXTRA_SHORTCUT_NAME,
                    makeShortcutIconTitle(mWorkingNote.getContent()));
            sender.putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE,
                    Intent.ShortcutIconResource.fromContext(this, R.drawable.icon_app));
            sender.putExtra("duplicate", true);
            sender.setAction("com.android.launcher.action.INSTALL_SHORTCUT");
            showToast(R.string.info_note_enter_desktop);
            sendBroadcast(sender);
        } else {
            /**
             * There is the condition that user has input nothing (the note is
             * not worthy saving), we have no note id, remind the user that he
             * should input something
             */
            Log.e(TAG, "Send to desktop error");
            showToast(R.string.error_note_empty_for_send_to_desktop);
        }
    }

    /**
     * 功能说明：根据便签内容生成快捷方式图标的标题：去掉勾选标记并限制长度
     * @param content 便签正文
     * @return 处理后的标题文本
     */
    private String makeShortcutIconTitle(String content) {
        // 标题中不应出现清单勾选标记
        content = content.replace(TAG_CHECKED, "");
        content = content.replace(TAG_UNCHECKED, "");
        // 标题过长时截取前 SHORTCUT_ICON_TITLE_MAX_LEN 个字符
        return content.length() > SHORTCUT_ICON_TITLE_MAX_LEN ? content.substring(0,
                SHORTCUT_ICON_TITLE_MAX_LEN) : content;
    }

    /**
     * 功能说明：以短时长显示一条提示信息（Toast）
     * @param resId 提示文案的字符串资源 id
     */
    private void showToast(int resId) {
        showToast(resId, Toast.LENGTH_SHORT);
    }

    /**
     * 功能说明：按指定时长显示一条提示信息（Toast）
     * @param resId 提示文案的字符串资源 id
     * @param duration 提示显示时长（Toast.LENGTH_SHORT 或 Toast.LENGTH_LONG）
     */
    private void showToast(int resId, int duration) {
        Toast.makeText(this, resId, duration).show();
    }
}
