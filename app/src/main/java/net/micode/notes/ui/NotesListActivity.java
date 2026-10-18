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
import android.app.AlertDialog;
import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.content.AsyncQueryHandler;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.os.AsyncTask;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.ActionMode;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.Display;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MenuItem.OnMenuItemClickListener;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.View.OnCreateContextMenuListener;
import android.view.View.OnTouchListener;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.AdapterView.OnItemClickListener;
import android.widget.AdapterView.OnItemLongClickListener;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.remote.GTaskSyncService;
import net.micode.notes.model.WorkingNote;
import net.micode.notes.tool.BackupUtils;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser;
import net.micode.notes.ui.NotesListAdapter.AppWidgetAttribute;
import net.micode.notes.widget.NoteWidgetProvider_2x;
import net.micode.notes.widget.NoteWidgetProvider_4x;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashSet;

/**
 * 类名：NotesListActivity
 * 功能：便签列表主界面，负责展示根目录与子文件夹下的便签列表，并处理文件夹切换、批量操作、搜索与菜单等核心交互逻辑
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NotesListActivity extends Activity implements OnClickListener, OnItemLongClickListener {
    /** 异步查询令牌：用于标识“查询当前文件夹下便签列表”的查询。 */
    private static final int FOLDER_NOTE_LIST_QUERY_TOKEN = 0;

    /** 异步查询令牌：用于标识“查询目标文件夹列表”的查询。 */
    private static final int FOLDER_LIST_QUERY_TOKEN      = 1;

    /** 文件夹上下文菜单项 ID：删除文件夹。 */
    private static final int MENU_FOLDER_DELETE = 0;

    /** 文件夹上下文菜单项 ID：查看（打开）文件夹。 */
    private static final int MENU_FOLDER_VIEW = 1;

    /** 文件夹上下文菜单项 ID：重命名文件夹。 */
    private static final int MENU_FOLDER_CHANGE_NAME = 2;

    /** SharedPreferences 键：标记是否已自动创建“使用说明”便签。 */
    private static final String PREFERENCE_ADD_INTRODUCTION = "net.micode.notes.introduction";

    /** 列表界面所处状态：根目录便签列表 / 子文件夹 / 通话记录文件夹。 */
    private enum ListEditState {
        NOTE_LIST, SUB_FOLDER, CALL_RECORD_FOLDER
    }

    /** 当前列表界面所处状态。 */
    private ListEditState mState;

    /** 后台异步查询处理器，避免数据库查询阻塞主线程。 */
    private BackgroundQueryHandler mBackgroundQueryHandler;

    /** 便签列表适配器。 */
    private NotesListAdapter mNotesListAdapter;

    /** 便签列表控件。 */
    private ListView mNotesListView;

    /** “新建便签”按钮。 */
    private Button mAddNewNote;

    /** 标记触摸事件是否已转发给列表处理。 */
    private boolean mDispatch;

    /** 手指按下时在“新建便签”按钮上的原始 Y 坐标。 */
    private int mOriginY;

    /** 转发给列表的触摸事件 Y 坐标。 */
    private int mDispatchY;

    /** 标题栏文本控件，显示当前文件夹名称。 */
    private TextView mTitleBar;

    /** 当前所在文件夹的 ID。 */
    private long mCurrentFolderId;

    /** 内容解析器，用于访问便签内容提供者。 */
    private ContentResolver mContentResolver;

    /** 多选模式回调，负责批量操作菜单与勾选状态管理。 */
    private ModeCallback mModeCallBack;

    /** 日志标签。 */
    private static final String TAG = "NotesListActivity";

    /** 列表滚动速率常量。 */
    public static final int NOTES_LISTVIEW_SCROLL_RATE = 30;

    /** 当前长按选中的列表项数据。 */
    private NoteItemData mFocusNoteDataItem;

    /** 普通文件夹的查询条件：按父文件夹 ID 过滤。 */
    private static final String NORMAL_SELECTION = NoteColumns.PARENT_ID + "=?";

    /** 根目录的查询条件：所有非系统项（用户文件夹与便签），以及有内容的通话记录文件夹。 */
    private static final String ROOT_FOLDER_SELECTION = "(" + NoteColumns.TYPE + "<>"
            + Notes.TYPE_SYSTEM + " AND " + NoteColumns.PARENT_ID + "=?)" + " OR ("
            + NoteColumns.ID + "=" + Notes.ID_CALL_RECORD_FOLDER + " AND "
            + NoteColumns.NOTES_COUNT + ">0)";

    /** 打开便签的请求码。 */
    private final static int REQUEST_CODE_OPEN_NODE = 102;
    /** 新建便签的请求码。 */
    private final static int REQUEST_CODE_NEW_NODE  = 103;

    /**
     * 功能说明：Activity 创建入口：加载便签列表布局、初始化控件与数据，并在用户首次使用时插入“使用说明”便签
     * @param savedInstanceState 上次销毁时保存的界面状态
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.note_list);
        // 初始化界面控件、适配器与事件监听
        initResources();

        /*
         * Insert an introduction when user firstly use this application
         * 中文补充：首次使用应用时自动插入一条“使用说明”便签
         */
        setAppInfoFromRawRes();
    }

    /**
     * 功能说明：接收编辑界面返回的结果；打开或新建便签成功返回后清空旧游标，界面恢复时 onStart 会重新查询并刷新列表
     * @param requestCode 启动子界面时传入的请求码
     * @param resultCode 子界面返回的结果码
     * @param data 子界面回传的 Intent 数据
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        // 编辑便签成功返回后清空适配器游标，待界面恢复时重新查询，确保列表显示最新内容
        if (resultCode == RESULT_OK
                && (requestCode == REQUEST_CODE_OPEN_NODE || requestCode == REQUEST_CODE_NEW_NODE)) {
            mNotesListAdapter.changeCursor(null);
        } else {
            super.onActivityResult(requestCode, resultCode, data);
        }
    }

    /**
     * 功能说明：首次启动应用时读取 raw 资源中的使用说明文本，自动创建一条介绍性便签，帮助新用户快速了解功能
     */
    private void setAppInfoFromRawRes() {
        SharedPreferences sp = PreferenceManager.getDefaultSharedPreferences(this);
        // 只有首次使用时才插入介绍便签，之后启动直接跳过
        if (!sp.getBoolean(PREFERENCE_ADD_INTRODUCTION, false)) {
            StringBuilder sb = new StringBuilder();
            InputStream in = null;
            try {
                 in = getResources().openRawResource(R.raw.introduction);
                if (in != null) {
                    InputStreamReader isr = new InputStreamReader(in);
                    BufferedReader br = new BufferedReader(isr);
                    char [] buf = new char[1024];
                    int len = 0;
                    // 分块读取说明文本，直到读完整份文件
                    while ((len = br.read(buf)) > 0) {
                        sb.append(buf, 0, len);
                    }
                } else {
                    Log.e(TAG, "Read introduction file error");
                    return;
                }
            } catch (IOException e) {
                e.printStackTrace();
                return;
            } finally {
                if(in != null) {
                    try {
                        in.close();
                    } catch (IOException e) {
                        // TODO Auto-generated catch block
                        e.printStackTrace();
                    }
                }
            }

            // 在根目录下创建一条空便签，把读到的说明文本写入其中
            WorkingNote note = WorkingNote.createEmptyNote(this, Notes.ID_ROOT_FOLDER,
                    AppWidgetManager.INVALID_APPWIDGET_ID, Notes.TYPE_WIDGET_INVALIDE,
                    ResourceParser.RED);
            note.setWorkingText(sb.toString());
            if (note.saveNote()) {
                // 保存成功后写入标记，避免下次启动重复插入
                sp.edit().putBoolean(PREFERENCE_ADD_INTRODUCTION, true).commit();
            } else {
                Log.e(TAG, "Save introduction note error");
                return;
            }
        }
    }

    /**
     * 功能说明：界面即将可见时启动异步查询，加载当前文件夹下的便签列表
     */
    @Override
    protected void onStart() {
        super.onStart();
        startAsyncNotesListQuery();
    }

    /**
     * 功能说明：初始化内容解析器、后台查询处理器、列表控件、适配器与各按钮监听，完成界面装配
     */
    private void initResources() {
        mContentResolver = this.getContentResolver();
        mBackgroundQueryHandler = new BackgroundQueryHandler(this.getContentResolver());
        // 首次进入时默认显示根目录
        mCurrentFolderId = Notes.ID_ROOT_FOLDER;
        mNotesListView = (ListView) findViewById(R.id.notes_list);
        // 列表底部添加脚布局，防止最后一项被“新建便签”按钮遮挡
        mNotesListView.addFooterView(LayoutInflater.from(this).inflate(R.layout.note_list_footer, null),
                null, false);
        // 注册列表的点击与长按监听
        mNotesListView.setOnItemClickListener(new OnListItemClickListener());
        mNotesListView.setOnItemLongClickListener(this);
        mNotesListAdapter = new NotesListAdapter(this);
        mNotesListView.setAdapter(mNotesListAdapter);
        mAddNewNote = (Button) findViewById(R.id.btn_new_note);
        mAddNewNote.setOnClickListener(this);
        // 触摸监听用于实现按钮透明区域的事件穿透（点击穿透到背后的列表）
        mAddNewNote.setOnTouchListener(new NewNoteOnTouchListener());
        // 初始化事件转发标记与坐标
        mDispatch = false;
        mDispatchY = 0;
        mOriginY = 0;
        mTitleBar = (TextView) findViewById(R.id.tv_title_bar);
        // 初始状态为根目录便签列表
        mState = ListEditState.NOTE_LIST;
        mModeCallBack = new ModeCallback();
    }

    /**
     * 内部类：多选模式回调
     * 功能：实现 ActionMode 多选生命周期回调与菜单点击处理，配合下拉菜单提供“全选/删除/移动”等批量操作
     */
    private class ModeCallback implements ListView.MultiChoiceModeListener, OnMenuItemClickListener {
        /** 操作栏上的“全选”下拉菜单。 */
        private DropdownMenu mDropDownMenu;
        /** 当前多选操作模式对象。 */
        private ActionMode mActionMode;
        /** “移动”菜单项。 */
        private MenuItem mMoveMenu;

        /**
         * 功能说明：进入多选模式时回调：加载批量操作菜单、隐藏新建按钮，并构建带“全选”下拉菜单的自定义操作栏
         * @param mode 多选操作模式对象
         * @param menu 操作栏菜单
         * @return 固定返回 true，表示已接管操作栏
         */
        public boolean onCreateActionMode(ActionMode mode, Menu menu) {
            getMenuInflater().inflate(R.menu.note_list_options, menu);
            menu.findItem(R.id.delete).setOnMenuItemClickListener(this);
            mMoveMenu = menu.findItem(R.id.move);
            // 通话记录文件夹中的便签不能移动；没有用户文件夹时“移动”也没有意义，直接隐藏该菜单
            if (mFocusNoteDataItem.getParentId() == Notes.ID_CALL_RECORD_FOLDER
                    || DataUtils.getUserFolderCount(mContentResolver) == 0) {
                mMoveMenu.setVisible(false);
            } else {
                mMoveMenu.setVisible(true);
                mMoveMenu.setOnMenuItemClickListener(this);
            }
            mActionMode = mode;
            // 进入多选状态：适配器开启选择模式、列表禁用长按、隐藏新建按钮
            mNotesListAdapter.setChoiceMode(true);
            mNotesListView.setLongClickable(false);
            mAddNewNote.setVisibility(View.GONE);

            View customView = LayoutInflater.from(NotesListActivity.this).inflate(
                    R.layout.note_list_dropdown_menu, null);
            // 用自定义视图替换操作栏标题，放置“全选”下拉菜单
            mode.setCustomView(customView);
            mDropDownMenu = new DropdownMenu(NotesListActivity.this,
                    (Button) customView.findViewById(R.id.selection_menu),
                    R.menu.note_list_dropdown);
            mDropDownMenu.setOnDropdownMenuItemClickListener(new PopupMenu.OnMenuItemClickListener(){
                public boolean onMenuItemClick(MenuItem item) {
                    // 点击“全选/取消全选”后切换选中状态并刷新菜单标题
                    mNotesListAdapter.selectAll(!mNotesListAdapter.isAllSelected());
                    updateMenu();
                    return true;
                }

            });
            return true;
        }

        /**
         * 功能说明：根据已选数量刷新下拉菜单标题与“全选/取消全选”菜单项的状态
         */
        private void updateMenu() {
            int selectedCount = mNotesListAdapter.getSelectedCount();
            // Update dropdown menu
            String format = getResources().getString(R.string.menu_select_title, selectedCount);
            mDropDownMenu.setTitle(format);
            MenuItem item = mDropDownMenu.findItem(R.id.action_select_all);
            // 根据当前是否全选，切换菜单标题与勾选标记
            if (item != null) {
                if (mNotesListAdapter.isAllSelected()) {
                    item.setChecked(true);
                    item.setTitle(R.string.menu_deselect_all);
                } else {
                    item.setChecked(false);
                    item.setTitle(R.string.menu_select_all);
                }
            }
        }

        /**
         * 功能说明：多选操作栏准备显示前回调；本项目未使用，直接返回 false
         * @param mode 多选操作模式对象
         * @param menu 操作栏菜单
         * @return 固定返回 false
         */
        public boolean onPrepareActionMode(ActionMode mode, Menu menu) {
            // TODO Auto-generated method stub
            return false;
        }

        /**
         * 功能说明：操作栏菜单项点击回调；本项目改用 setOnMenuItemClickListener 处理菜单，此方法未使用
         * @param mode 多选操作模式对象
         * @param item 被点击的菜单项
         * @return 固定返回 false
         */
        public boolean onActionItemClicked(ActionMode mode, MenuItem item) {
            // TODO Auto-generated method stub
            return false;
        }

        /**
         * 功能说明：退出多选模式时回调：适配器恢复正常模式，并恢复列表长按与新建按钮
         * @param mode 多选操作模式对象
         */
        public void onDestroyActionMode(ActionMode mode) {
            // 恢复普通列表模式：关闭选择模式、重新启用长按、显示新建按钮
            mNotesListAdapter.setChoiceMode(false);
            mNotesListView.setLongClickable(true);
            mAddNewNote.setVisibility(View.VISIBLE);
        }

        /**
         * 功能说明：主动结束当前多选模式（批量操作完成后调用）
         */
        public void finishActionMode() {
            mActionMode.finish();
        }

        /**
         * 功能说明：列表项勾选状态变化时回调：记录该状态并刷新操作栏菜单
         * @param mode 多选操作模式对象
         * @param position 列表项位置
         * @param id 列表项 ID
         * @param checked 新的勾选状态
         */
        public void onItemCheckedStateChanged(ActionMode mode, int position, long id,
                boolean checked) {
            mNotesListAdapter.setCheckedItem(position, checked);
            updateMenu();
        }

        /**
         * 功能说明：处理操作栏“删除/移动”菜单的点击：删除前弹确认框，移动前先查询目标文件夹
         * @param item 被点击的菜单项
         * @return true 表示事件已处理
         */
        public boolean onMenuItemClick(MenuItem item) {
            // 没有选中任何便签时给出提示，不继续执行
            if (mNotesListAdapter.getSelectedCount() == 0) {
                Toast.makeText(NotesListActivity.this, getString(R.string.menu_select_none),
                        Toast.LENGTH_SHORT).show();
                return true;
            }

            int id = item.getItemId();
            if (id == R.id.delete) {
                // 删除是不可逆操作，先弹出确认对话框防止误删
                AlertDialog.Builder builder = new AlertDialog.Builder(NotesListActivity.this);
                builder.setTitle(getString(R.string.alert_title_delete));
                builder.setIcon(android.R.drawable.ic_dialog_alert);
                builder.setMessage(getString(R.string.alert_message_delete_notes,
                        mNotesListAdapter.getSelectedCount()));
                builder.setPositiveButton(android.R.string.ok,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog,
                                                int which) {
                                // 用户确认后执行批量删除
                                batchDelete();
                            }
                        });
                builder.setNegativeButton(android.R.string.cancel, null);
                builder.show();
            } else if (id == R.id.move) {
                // 先查询可作为移动目标的文件夹，再弹出选择对话框
                startQueryDestinationFolders();
            } else {
                return false;
            }
            return true;
        }
    }

    /**
     * 内部类：新建按钮触摸监听器
     * 功能：实现“新建便签”按钮透明区域的事件穿透，把触摸事件转发给按钮背后的列表
     */
    private class NewNoteOnTouchListener implements OnTouchListener {

        /**
         * 功能说明：处理“新建便签”按钮的触摸事件：点击按钮透明区域时，把事件转发给其背后的列表，实现点击穿透效果
         * @param v 被触摸的视图（新建按钮）
         * @param event 触摸事件
         * @return true 表示事件已消费（转发给列表），false 表示交回系统处理
         */
        public boolean onTouch(View v, MotionEvent event) {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN: {
                    // 把按钮上的触摸点坐标换算成屏幕坐标，用于后续判断是否落在列表项上
                    Display display = getWindowManager().getDefaultDisplay();
                    int screenHeight = display.getHeight();
                    int newNoteViewHeight = mAddNewNote.getHeight();
                    int start = screenHeight - newNoteViewHeight;
                    int eventY = start + (int) event.getY();
                    /**
                     * Minus TitleBar's height
                     * 中文补充：需要减去标题栏的高度
                     */
                    if (mState == ListEditState.SUB_FOLDER) {
                        eventY -= mTitleBar.getHeight();
                        start -= mTitleBar.getHeight();
                    }
                    /**
                     * HACKME:When click the transparent part of "New Note" button, dispatch
                     * the event to the list view behind this button. The transparent part of
                     * "New Note" button could be expressed by formula y=-0.12x+94（Unit:pixel）
                     * and the line top of the button. The coordinate based on left of the "New
                     * Note" button. The 94 represents maximum height of the transparent part.
                     * Notice that, if the background of the button changes, the formula should
                     * also change. This is very bad, just for the UI designer's strong requirement.
                     * 中文补充：点击“新建便签”按钮的透明区域时，把事件转发给按钮后面的列表；
                     * 透明区域由直线 y=-0.12x+94 与按钮上边围成，公式随按钮背景变化，属于为满足 UI 设计需求的妥协方案。
                     */
                    if (event.getY() < (event.getX() * (-0.12) + 94)) {
                        View view = mNotesListView.getChildAt(mNotesListView.getChildCount() - 1
                                - mNotesListView.getFooterViewsCount());
                        if (view != null && view.getBottom() > start
                                && (view.getTop() < (start + 94))) {
                            mOriginY = (int) event.getY();
                            mDispatchY = eventY;
                            event.setLocation(event.getX(), mDispatchY);
                            mDispatch = true;
                            return mNotesListView.dispatchTouchEvent(event);
                        }
                    }
                    break;
                }
                case MotionEvent.ACTION_MOVE: {
                    // 按下时已转发给列表，移动事件也持续转发，并累加位移保持轨迹连续
                    if (mDispatch) {
                        mDispatchY += (int) event.getY() - mOriginY;
                        event.setLocation(event.getX(), mDispatchY);
                        return mNotesListView.dispatchTouchEvent(event);
                    }
                    break;
                }
                default: {
                    // 手指抬起或事件取消：转发最后一次事件并复位转发标记
                    if (mDispatch) {
                        event.setLocation(event.getX(), mDispatchY);
                        mDispatch = false;
                        return mNotesListView.dispatchTouchEvent(event);
                    }
                    break;
                }
            }
            // 点击非透明区域时不拦截，返回 false 交回系统按默认流程处理
            return false;
        }

    };

    /**
     * 功能说明：启动异步查询，加载当前文件夹下的便签列表；根目录与普通文件夹使用不同的查询条件
     */
    private void startAsyncNotesListQuery() {
        // 根目录需显示用户文件夹与通话记录文件夹，普通文件夹只需按父 ID 查询
        String selection = (mCurrentFolderId == Notes.ID_ROOT_FOLDER) ? ROOT_FOLDER_SELECTION
                : NORMAL_SELECTION;
        // 异步查询避免数据库操作阻塞主线程；按类型与修改时间倒序排列，保证文件夹在前、新便签在前
        mBackgroundQueryHandler.startQuery(FOLDER_NOTE_LIST_QUERY_TOKEN, null,
                Notes.CONTENT_NOTE_URI, NoteItemData.PROJECTION, selection, new String[] {
                    String.valueOf(mCurrentFolderId)
                }, NoteColumns.TYPE + " DESC," + NoteColumns.MODIFIED_DATE + " DESC");
    }

    /**
     * 内部类：后台查询处理器
     * 功能：在后台线程执行数据库查询，查询完成后回到主线程回调 onQueryComplete，避免阻塞界面
     */
    private final class BackgroundQueryHandler extends AsyncQueryHandler {
        /**
         * 功能说明：构造后台查询处理器
         * @param contentResolver 内容解析器
         */
        public BackgroundQueryHandler(ContentResolver contentResolver) {
            super(contentResolver);
        }

        /**
         * 功能说明：异步查询完成回调；根据查询令牌把结果交给列表适配器或文件夹选择对话框
         * @param token 启动查询时传入的令牌，用于区分不同类型的查询
         * @param cookie 查询附带的对象，此处未使用
         * @param cursor 查询结果游标
         */
        @Override
        protected void onQueryComplete(int token, Object cookie, Cursor cursor) {
            switch (token) {
                case FOLDER_NOTE_LIST_QUERY_TOKEN:
                    // 便签列表查询完成：换上新游标，适配器自动刷新列表
                    mNotesListAdapter.changeCursor(cursor);
                    break;
                case FOLDER_LIST_QUERY_TOKEN:
                    // 目标文件夹查询完成：有结果则弹出移动对话框
                    if (cursor != null && cursor.getCount() > 0) {
                        showFolderListMenu(cursor);
                    } else {
                        Log.e(TAG, "Query folder failed");
                    }
                    break;
                default:
                    return;
            }
        }
    }

    /**
     * 功能说明：弹出文件夹选择对话框，供用户把选中的便签批量移动到目标文件夹
     * @param cursor 目标文件夹列表的查询结果游标
     */
    private void showFolderListMenu(Cursor cursor) {
        AlertDialog.Builder builder = new AlertDialog.Builder(NotesListActivity.this);
        builder.setTitle(R.string.menu_title_select_folder);
        final FoldersListAdapter adapter = new FoldersListAdapter(this, cursor);
        builder.setAdapter(adapter, new DialogInterface.OnClickListener() {

            public void onClick(DialogInterface dialog, int which) {
                // 把选中便签批量移动到用户选择的文件夹
                DataUtils.batchMoveToFolder(mContentResolver,
                        mNotesListAdapter.getSelectedItemIds(), adapter.getItemId(which));
                Toast.makeText(
                        NotesListActivity.this,
                        getString(R.string.format_move_notes_to_folder,
                                mNotesListAdapter.getSelectedCount(),
                                adapter.getFolderName(NotesListActivity.this, which)),
                        Toast.LENGTH_SHORT).show();
                // 移动完成后退出多选模式，恢复正常列表
                mModeCallBack.finishActionMode();
            }
        });
        builder.show();
    }

    /**
     * 功能说明：启动便签编辑界面新建便签，并把当前文件夹 ID 传过去，保证新便签保存到当前文件夹下
     */
    private void createNewNote() {
        Intent intent = new Intent(this, NoteEditActivity.class);
        intent.setAction(Intent.ACTION_INSERT_OR_EDIT);
        // 携带当前文件夹 ID，编辑界面据此把新便签保存到对应文件夹
        intent.putExtra(Notes.INTENT_EXTRA_FOLDER_ID, mCurrentFolderId);
        this.startActivityForResult(intent, REQUEST_CODE_NEW_NODE);
    }

    /**
     * 功能说明：在后台线程批量删除选中的便签（同步模式下移入回收站），完成后刷新相关桌面小部件并退出多选模式
     */
    private void batchDelete() {
        new AsyncTask<Void, Void, HashSet<AppWidgetAttribute>>() {
            protected HashSet<AppWidgetAttribute> doInBackground(Void... unused) {
                // 删除前先收集选中便签关联的桌面小部件，删除完成后需要刷新它们
                HashSet<AppWidgetAttribute> widgets = mNotesListAdapter.getSelectedWidget();
                if (!isSyncMode()) {
                    // if not synced, delete notes directly
                    // 中文补充：未开启同步时直接从数据库删除便签
                    if (DataUtils.batchDeleteNotes(mContentResolver, mNotesListAdapter
                            .getSelectedItemIds())) {
                    } else {
                        Log.e(TAG, "Delete notes error, should not happens");
                    }
                } else {
                    // in sync mode, we'll move the deleted note into the trash
                    // folder
                    // 中文补充：同步模式下把删除的便签移入回收站，等待下次同步时同步删除
                    if (!DataUtils.batchMoveToFolder(mContentResolver, mNotesListAdapter
                            .getSelectedItemIds(), Notes.ID_TRASH_FOLER)) {
                        Log.e(TAG, "Move notes to trash folder error, should not happens");
                    }
                }
                return widgets;
            }

            @Override
            protected void onPostExecute(HashSet<AppWidgetAttribute> widgets) {
                if (widgets != null) {
                    // 逐个刷新与已删除便签关联的桌面小部件
                    for (AppWidgetAttribute widget : widgets) {
                        if (widget.widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                                && widget.widgetType != Notes.TYPE_WIDGET_INVALIDE) {
                            updateWidget(widget.widgetId, widget.widgetType);
                        }
                    }
                }
                mModeCallBack.finishActionMode();
            }
        }.execute();
    }

    /**
     * 功能说明：删除指定文件夹及其中的便签（同步模式下移入回收站），并刷新该文件夹关联的桌面小部件
     * @param folderId 要删除的文件夹 ID
     */
    private void deleteFolder(long folderId) {
        // 根目录是整个应用的根基，不能删除
        if (folderId == Notes.ID_ROOT_FOLDER) {
            Log.e(TAG, "Wrong folder id, should not happen " + folderId);
            return;
        }

        HashSet<Long> ids = new HashSet<Long>();
        ids.add(folderId);
        // 收集文件夹下便签关联的桌面小部件，删除后需要刷新
        HashSet<AppWidgetAttribute> widgets = DataUtils.getFolderNoteWidget(mContentResolver,
                folderId);
        if (!isSyncMode()) {
            // if not synced, delete folder directly
            // 中文补充：未开启同步时直接从数据库删除文件夹
            DataUtils.batchDeleteNotes(mContentResolver, ids);
        } else {
            // in sync mode, we'll move the deleted folder into the trash folder
            // 中文补充：同步模式下把文件夹移入回收站，由同步过程统一处理
            DataUtils.batchMoveToFolder(mContentResolver, ids, Notes.ID_TRASH_FOLER);
        }
        if (widgets != null) {
            // 逐个刷新文件夹下便签关联的桌面小部件
            for (AppWidgetAttribute widget : widgets) {
                if (widget.widgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                        && widget.widgetType != Notes.TYPE_WIDGET_INVALIDE) {
                    updateWidget(widget.widgetId, widget.widgetType);
                }
            }
        }
    }

    /**
     * 功能说明：启动便签编辑界面，以查看模式打开指定便签
     * @param data 被点击便签的列表项数据
     */
    private void openNode(NoteItemData data) {
        Intent intent = new Intent(this, NoteEditActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.putExtra(Intent.EXTRA_UID, data.getId());
        this.startActivityForResult(intent, REQUEST_CODE_OPEN_NODE);
    }

    /**
     * 功能说明：进入指定文件夹：更新当前文件夹 ID 与界面状态、重新查询列表，并显示标题栏
     * @param data 被点击文件夹的列表项数据
     */
    private void openFolder(NoteItemData data) {
        mCurrentFolderId = data.getId();
        // 进入文件夹后立即重新查询，加载该文件夹下的内容
        startAsyncNotesListQuery();
        if (data.getId() == Notes.ID_CALL_RECORD_FOLDER) {
            // 通话记录文件夹由系统自动生成记录，不允许手动新建便签
            mState = ListEditState.CALL_RECORD_FOLDER;
            mAddNewNote.setVisibility(View.GONE);
        } else {
            mState = ListEditState.SUB_FOLDER;
        }
        // 标题栏显示当前文件夹名，方便用户定位当前位置
        if (data.getId() == Notes.ID_CALL_RECORD_FOLDER) {
            mTitleBar.setText(R.string.call_record_folder_name);
        } else {
            mTitleBar.setText(data.getSnippet());
        }
        mTitleBar.setVisibility(View.VISIBLE);
    }

    /**
     * 功能说明：点击事件统一入口；目前仅处理“新建便签”按钮
     * @param v 被点击的视图
     */
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btn_new_note) {
            // 点击“新建便签”按钮，跳转到编辑界面新建
            createNewNote();
        }
    }

    /**
     * 功能说明：强制弹出软键盘，用于文件夹命名对话框打开时直接输入
     */
    private void showSoftInput() {
        InputMethodManager inputMethodManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (inputMethodManager != null) {
            inputMethodManager.toggleSoftInput(InputMethodManager.SHOW_FORCED, 0);
        }
    }

    /**
     * 功能说明：隐藏软键盘
     * @param view 当前持有输入焦点的视图，用于获取窗口令牌
     */
    private void hideSoftInput(View view) {
        InputMethodManager inputMethodManager = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        inputMethodManager.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    /**
     * 功能说明：弹出新建或重命名文件夹对话框：校验文件夹名不重复后写入数据库，输入为空时禁用确定按钮
     * @param create true 表示新建文件夹，false 表示重命名文件夹
     */
    private void showCreateOrModifyFolderDialog(final boolean create) {
        final AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View view = LayoutInflater.from(this).inflate(R.layout.dialog_edit_text, null);
        final EditText etName = (EditText) view.findViewById(R.id.et_foler_name);
        // 打开对话框的同时弹出软键盘，方便用户直接输入
        showSoftInput();
        if (!create) {
            if (mFocusNoteDataItem != null) {
                // 重命名时回填原文件夹名，便于用户修改
                etName.setText(mFocusNoteDataItem.getSnippet());
                builder.setTitle(getString(R.string.menu_folder_change_name));
            } else {
                Log.e(TAG, "The long click data item is null");
                return;
            }
        } else {
            etName.setText("");
            builder.setTitle(this.getString(R.string.menu_create_folder));
        }

        builder.setPositiveButton(android.R.string.ok, null);
        builder.setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                hideSoftInput(etName);
            }
        });

        final Dialog dialog = builder.setView(view).show();
        final Button positive = (Button)dialog.findViewById(android.R.id.button1);
        positive.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                hideSoftInput(etName);
                String name = etName.getText().toString();
                // 先检查是否存在同名文件夹，避免创建重名项
                if (DataUtils.checkVisibleFolderName(mContentResolver, name)) {
                    Toast.makeText(NotesListActivity.this, getString(R.string.folder_exist, name),
                            Toast.LENGTH_LONG).show();
                    // 全选输入框内容，方便用户直接输入新名称
                    etName.setSelection(0, etName.length());
                    return;
                }
                if (!create) {
                    // 重命名：更新数据库中文件夹的名称，并标记为本地已修改以便同步
                    if (!TextUtils.isEmpty(name)) {
                        ContentValues values = new ContentValues();
                        values.put(NoteColumns.SNIPPET, name);
                        values.put(NoteColumns.TYPE, Notes.TYPE_FOLDER);
                        values.put(NoteColumns.LOCAL_MODIFIED, 1);
                        mContentResolver.update(Notes.CONTENT_NOTE_URI, values, NoteColumns.ID
                                + "=?", new String[] {
                            String.valueOf(mFocusNoteDataItem.getId())
                        });
                    }
                } else if (!TextUtils.isEmpty(name)) {
                    // 新建：向数据库插入一条文件夹记录
                    ContentValues values = new ContentValues();
                    values.put(NoteColumns.SNIPPET, name);
                    values.put(NoteColumns.TYPE, Notes.TYPE_FOLDER);
                    mContentResolver.insert(Notes.CONTENT_NOTE_URI, values);
                }
                dialog.dismiss();
            }
        });

        // 打开对话框时若输入框为空，先禁用确定按钮
        if (TextUtils.isEmpty(etName.getText())) {
            positive.setEnabled(false);
        }
        /**
         * When the name edit text is null, disable the positive button
         * 中文补充：名称输入框为空时禁用确定按钮，防止创建空名称文件夹
         */
        etName.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                // TODO Auto-generated method stub

            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
                // 输入内容变化时动态启用/禁用确定按钮
                if (TextUtils.isEmpty(etName.getText())) {
                    positive.setEnabled(false);
                } else {
                    positive.setEnabled(true);
                }
            }

            public void afterTextChanged(Editable s) {
                // TODO Auto-generated method stub

            }
        });
    }

    /**
     * 功能说明：处理返回键：子文件夹/通话记录文件夹状态下返回根目录，根目录状态下交给系统退出界面
     */
    @Override
    public void onBackPressed() {
        switch (mState) {
            case SUB_FOLDER:
                // 返回根目录：恢复根目录 ID 与状态，重新查询并隐藏标题栏
                mCurrentFolderId = Notes.ID_ROOT_FOLDER;
                mState = ListEditState.NOTE_LIST;
                startAsyncNotesListQuery();
                mTitleBar.setVisibility(View.GONE);
                break;
            case CALL_RECORD_FOLDER:
                // 从通话记录文件夹返回根目录，同时恢复“新建便签”按钮
                mCurrentFolderId = Notes.ID_ROOT_FOLDER;
                mState = ListEditState.NOTE_LIST;
                mAddNewNote.setVisibility(View.VISIBLE);
                mTitleBar.setVisibility(View.GONE);
                startAsyncNotesListQuery();
                break;
            case NOTE_LIST:
                // 已在根目录：交给系统默认处理，退出 Activity
                super.onBackPressed();
                break;
            default:
                break;
        }
    }

    /**
     * 功能说明：发送广播通知桌面小部件刷新数据，使便签内容变化后小部件能及时更新
     * @param appWidgetId 要刷新的桌面小部件 ID
     * @param appWidgetType 小部件类型（2x2 或 4x4）
     */
    private void updateWidget(int appWidgetId, int appWidgetType) {
        Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_UPDATE);
        // 根据小部件类型选择对应的 Provider 类
        if (appWidgetType == Notes.TYPE_WIDGET_2X) {
            intent.setClass(this, NoteWidgetProvider_2x.class);
        } else if (appWidgetType == Notes.TYPE_WIDGET_4X) {
            intent.setClass(this, NoteWidgetProvider_4x.class);
        } else {
            Log.e(TAG, "Unspported widget type");
            return;
        }

        intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, new int[] {
            appWidgetId
        });

        // 广播给系统，由系统调用对应小部件的更新逻辑
        sendBroadcast(intent);
        setResult(RESULT_OK, intent);
    }

    /** 文件夹长按菜单的构建监听器：为长按的文件夹提供“查看/删除/重命名”菜单项。 */
    private final OnCreateContextMenuListener mFolderOnCreateContextMenuListener = new OnCreateContextMenuListener() {
        /**
         * 功能说明：长按文件夹时构建上下文菜单，标题显示文件夹名
         * @param menu 要构建的上下文菜单
         * @param v 被长按的视图
         * @param menuInfo 菜单附加信息
         */
        public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
            if (mFocusNoteDataItem != null) {
                menu.setHeaderTitle(mFocusNoteDataItem.getSnippet());
                menu.add(0, MENU_FOLDER_VIEW, 0, R.string.menu_folder_view);
                menu.add(0, MENU_FOLDER_DELETE, 0, R.string.menu_folder_delete);
                menu.add(0, MENU_FOLDER_CHANGE_NAME, 0, R.string.menu_folder_change_name);
            }
        }
    };

    /**
     * 功能说明：上下文菜单关闭后回调：移除列表的长按菜单监听，避免影响后续普通列表交互
     * @param menu 被关闭的上下文菜单
     */
    @Override
    public void onContextMenuClosed(Menu menu) {
        // 菜单关闭即取消监听，防止监听残留导致后续误弹菜单
        if (mNotesListView != null) {
            mNotesListView.setOnCreateContextMenuListener(null);
        }
        super.onContextMenuClosed(menu);
    }

    /**
     * 功能说明：处理文件夹上下文菜单项点击：打开、删除或重命名文件夹
     * @param item 被点击的菜单项
     * @return true 表示事件已处理
     */
    @Override
    public boolean onContextItemSelected(MenuItem item) {
        if (mFocusNoteDataItem == null) {
            Log.e(TAG, "The long click data item is null");
            return false;
        }
        switch (item.getItemId()) {
            case MENU_FOLDER_VIEW:
                openFolder(mFocusNoteDataItem);
                break;
            case MENU_FOLDER_DELETE:
                // 删除文件夹前弹出确认对话框，防止误删
                AlertDialog.Builder builder = new AlertDialog.Builder(this);
                builder.setTitle(getString(R.string.alert_title_delete));
                builder.setIcon(android.R.drawable.ic_dialog_alert);
                builder.setMessage(getString(R.string.alert_message_delete_folder));
                builder.setPositiveButton(android.R.string.ok,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface dialog, int which) {
                                deleteFolder(mFocusNoteDataItem.getId());
                            }
                        });
                builder.setNegativeButton(android.R.string.cancel, null);
                builder.show();
                break;
            case MENU_FOLDER_CHANGE_NAME:
                showCreateOrModifyFolderDialog(false);
                break;
            default:
                break;
        }

        return true;
    }

    /**
     * 功能说明：选项菜单显示前回调：根据当前列表状态加载不同的菜单资源，并更新同步菜单标题
     * @param menu 选项菜单
     * @return true 表示菜单已准备好
     */
    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        menu.clear();
        if (mState == ListEditState.NOTE_LIST) {
            getMenuInflater().inflate(R.menu.note_list, menu);
            // set sync or sync_cancel
            // 中文补充：根据当前是否正在同步，显示“同步”或“取消同步”标题
            menu.findItem(R.id.menu_sync).setTitle(
                    GTaskSyncService.isSyncing() ? R.string.menu_sync_cancel : R.string.menu_sync);
        } else if (mState == ListEditState.SUB_FOLDER) {
            getMenuInflater().inflate(R.menu.sub_folder, menu);
        } else if (mState == ListEditState.CALL_RECORD_FOLDER) {
            getMenuInflater().inflate(R.menu.call_record_folder, menu);
        } else {
            Log.e(TAG, "Wrong state:" + mState);
        }
        return true;
    }

    /**
     * 功能说明：处理选项菜单点击：新建文件夹、导出文本、同步、设置、新建便签与搜索
     * @param item 被点击的菜单项
     * @return true 表示事件已处理
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_new_folder) {
            showCreateOrModifyFolderDialog(true);
        } else if (id == R.id.menu_export_text) {
            exportNoteToText();
        } else if (id == R.id.menu_sync) {
            // 只有配置了同步账号才能手动同步；否则引导用户进入设置界面
            if (isSyncMode()) {
                // 根据菜单标题判断当前操作为开始同步还是取消同步
                if (TextUtils.equals(item.getTitle(), getString(R.string.menu_sync))) {
                    GTaskSyncService.startSync(this);
                } else {
                    GTaskSyncService.cancelSync(this);
                }
            } else {
                startPreferenceActivity();
            }
        } else if (id == R.id.menu_setting) {
            startPreferenceActivity();
        } else if (id == R.id.menu_new_note) {
            createNewNote();
        } else if (id == R.id.menu_search) {
            onSearchRequested();
        }
// default break 直接移除
        return true;
    }

    /**
     * 功能说明：启动系统搜索界面，供用户按关键字搜索便签
     * @return true 表示已接管搜索请求
     */
    @Override
    public boolean onSearchRequested() {
        startSearch(null, false, null /* appData */, false);
        return true;
    }

    /**
     * 功能说明：在后台线程把所有便签导出为文本文件，并根据导出结果弹出对应的提示对话框
     */
    private void exportNoteToText() {
        final BackupUtils backup = BackupUtils.getInstance(NotesListActivity.this);
        new AsyncTask<Void, Void, Integer>() {

            @Override
            protected Integer doInBackground(Void... unused) {
                // 导出操作涉及文件读写，放在后台线程执行以免阻塞界面
                return backup.exportToText();
            }

            @Override
            protected void onPostExecute(Integer result) {
                if (result == BackupUtils.STATE_SD_CARD_UNMOUONTED) {
                    // SD 卡未挂载：提示用户导出失败及原因
                    AlertDialog.Builder builder = new AlertDialog.Builder(NotesListActivity.this);
                    builder.setTitle(NotesListActivity.this
                            .getString(R.string.failed_sdcard_export));
                    builder.setMessage(NotesListActivity.this
                            .getString(R.string.error_sdcard_unmounted));
                    builder.setPositiveButton(android.R.string.ok, null);
                    builder.show();
                } else if (result == BackupUtils.STATE_SUCCESS) {
                    // 导出成功：提示导出文件的保存位置
                    AlertDialog.Builder builder = new AlertDialog.Builder(NotesListActivity.this);
                    builder.setTitle(NotesListActivity.this
                            .getString(R.string.success_sdcard_export));
                    builder.setMessage(NotesListActivity.this.getString(
                            R.string.format_exported_file_location, backup
                                    .getExportedTextFileName(), backup.getExportedTextFileDir()));
                    builder.setPositiveButton(android.R.string.ok, null);
                    builder.show();
                } else if (result == BackupUtils.STATE_SYSTEM_ERROR) {
                    // 系统错误：提示导出失败
                    AlertDialog.Builder builder = new AlertDialog.Builder(NotesListActivity.this);
                    builder.setTitle(NotesListActivity.this
                            .getString(R.string.failed_sdcard_export));
                    builder.setMessage(NotesListActivity.this
                            .getString(R.string.error_sdcard_export));
                    builder.setPositiveButton(android.R.string.ok, null);
                    builder.show();
                }
            }

        }.execute();
    }

    /**
     * 功能说明：判断当前是否配置了同步账号，即是否处于同步模式
     * @return true 表示已配置同步账号
     */
    private boolean isSyncMode() {
        // 配置了非空同步账号即视为同步模式
        return NotesPreferenceActivity.getSyncAccountName(this).trim().length() > 0;
    }

    /**
     * 功能说明：打开应用偏好设置界面（兼容 ActivityGroup 场景）
     */
    private void startPreferenceActivity() {
        // 若本界面嵌在父 Activity 中，从父 Activity 启动设置界面以保证返回行为正确
        Activity from = getParent() != null ? getParent() : this;
        Intent intent = new Intent(from, NotesPreferenceActivity.class);
        from.startActivityIfNeeded(intent, -1);
    }

    /**
     * 内部类：列表项点击监听器
     * 功能：多选模式下点击切换勾选状态；普通模式下根据条目类型打开文件夹或便签
     */
    private class OnListItemClickListener implements OnItemClickListener {

        /**
         * 功能说明：处理列表项点击：多选模式切换勾选，普通模式打开文件夹或便签
         * @param parent 列表视图
         * @param view 被点击的列表项视图
         * @param position 列表项位置
         * @param id 列表项 ID
         */
        public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
            if (view instanceof NotesListItem) {
                NoteItemData item = ((NotesListItem) view).getItemData();
                if (mNotesListAdapter.isInChoiceMode()) {
                    // 多选模式下，点击便签等价于切换其勾选状态
                    if (item.getType() == Notes.TYPE_NOTE) {
                        // 列表头不算数据项，需要减去头部视图数量得到真实数据位置
                        position = position - mNotesListView.getHeaderViewsCount();
                        mModeCallBack.onItemCheckedStateChanged(null, position, id,
                                !mNotesListAdapter.isSelectedItem(position));
                    }
                    return;
                }

                switch (mState) {
                    case NOTE_LIST:
                        // 根目录中：文件夹进入文件夹，便签进入编辑界面
                        if (item.getType() == Notes.TYPE_FOLDER
                                || item.getType() == Notes.TYPE_SYSTEM) {
                            openFolder(item);
                        } else if (item.getType() == Notes.TYPE_NOTE) {
                            openNode(item);
                        } else {
                            Log.e(TAG, "Wrong note type in NOTE_LIST");
                        }
                        break;
                    case SUB_FOLDER:
                    case CALL_RECORD_FOLDER:
                        // 子文件夹中只有便签，点击直接打开编辑界面
                        if (item.getType() == Notes.TYPE_NOTE) {
                            openNode(item);
                        } else {
                            Log.e(TAG, "Wrong note type in SUB_FOLDER");
                        }
                        break;
                    default:
                        break;
                }
            }
        }

    }

    /**
     * 功能说明：异步查询可作为移动目标的文件夹列表，供“移动到文件夹”对话框展示
     */
    private void startQueryDestinationFolders() {
        // 查询条件：类型为文件夹，排除回收站与当前文件夹
        String selection = NoteColumns.TYPE + "=? AND " + NoteColumns.PARENT_ID + "<>? AND " + NoteColumns.ID + "<>?";
        // 在子文件夹状态下，额外把根目录加入候选，允许把便签移回根目录
        selection = (mState == ListEditState.NOTE_LIST) ? selection:
            "(" + selection + ") OR (" + NoteColumns.ID + "=" + Notes.ID_ROOT_FOLDER + ")";

        mBackgroundQueryHandler.startQuery(FOLDER_LIST_QUERY_TOKEN,
                null,
                Notes.CONTENT_NOTE_URI,
                FoldersListAdapter.PROJECTION,
                selection,
                new String[] {
                        String.valueOf(Notes.TYPE_FOLDER),
                        String.valueOf(Notes.ID_TRASH_FOLER),
                        String.valueOf(mCurrentFolderId)
                },
                NoteColumns.MODIFIED_DATE + " DESC");
    }

    /**
     * 功能说明：处理列表项长按：长按便签进入多选模式并选中该项，长按文件夹弹出上下文菜单
     * @param parent 列表视图
     * @param view 被长按的列表项视图
     * @param position 列表项位置
     * @param id 列表项 ID
     * @return false 表示事件未完全消费，交给系统继续处理
     */
    public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
        if (view instanceof NotesListItem) {
            mFocusNoteDataItem = ((NotesListItem) view).getItemData();
            if (mFocusNoteDataItem.getType() == Notes.TYPE_NOTE && !mNotesListAdapter.isInChoiceMode()) {
                // 长按便签：进入多选模式并默认勾选该项，同时给出震动反馈
                if (mNotesListView.startActionMode(mModeCallBack) != null) {
                    mModeCallBack.onItemCheckedStateChanged(null, position, id, true);
                    mNotesListView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                } else {
                    Log.e(TAG, "startActionMode fails");
                }
            } else if (mFocusNoteDataItem.getType() == Notes.TYPE_FOLDER) {
                // 长按文件夹：注册监听，由系统弹出“查看/删除/重命名”上下文菜单
                mNotesListView.setOnCreateContextMenuListener(mFolderOnCreateContextMenuListener);
            }
        }
        return false;
    }
}
