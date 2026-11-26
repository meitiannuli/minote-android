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
import android.os.Build;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.view.ActionMode;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MenuItem.OnMenuItemClickListener;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.inputmethod.InputMethodManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;


import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.remote.GTaskSyncService;
import net.micode.notes.model.WorkingNote;
import net.micode.notes.tool.BackupUtils;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ImageStore;
import net.micode.notes.tool.ResourceParser;
import net.micode.notes.ui.NotesListAdapter.AppWidgetAttribute;
import net.micode.notes.widget.NoteWidgetProvider_2x;
import net.micode.notes.widget.NoteWidgetProvider_4x;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.security.MessageDigest;
import java.util.HashSet;

/**
 * 类名：NotesListActivity
 * 功能：便签列表主界面，负责展示根目录与子文件夹下的便签列表，并处理文件夹切换、批量操作、搜索与菜单等核心交互逻辑
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class NotesListActivity extends Activity implements OnClickListener {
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

    /** 多选操作栏菜单项 ID：全选 / 取消全选。 */
    private static final int MENU_SELECT_ALL = 10;

    /** SharedPreferences 键：标记是否已自动创建“使用说明”便签。 */
    private static final String PREFERENCE_ADD_INTRODUCTION = "net.micode.notes.introduction";

    /** 列表界面所处状态：根目录便签列表 / 子文件夹 / 通话记录文件夹 / 私密空间。 */
    private enum ListEditState {
        NOTE_LIST, SUB_FOLDER, CALL_RECORD_FOLDER, PRIVATE_SPACE
    }

    /** 当前列表界面所处状态。 */
    private ListEditState mState;

    /** 根目录下拉手势层：用于触发私密空间密码门禁。 */
    private SwipeRefreshLayout mSwipeRefresh;

    /** 私密空间文件夹 ID；-1 表示尚未创建。 */
    private long mPrivateFolderId = -1;

    /** 后台异步查询处理器，避免数据库查询阻塞主线程。 */
    private BackgroundQueryHandler mBackgroundQueryHandler;

    /** 便签列表适配器（两列错落卡片网格）。 */
    private NotesGridAdapter mNotesListAdapter;

    /** 便签卡片网格控件。 */
    private RecyclerView mNotesRecyclerView;

    /** 布局方式偏好键：宫格或列表 */
    private static final String PREF_LAYOUT_MODE = "pref_layout_mode";

    /** 宫格模式（两列瀑布流） */
    private static final int LAYOUT_GRID = 0;

    /** 列表模式（单列） */
    private static final int LAYOUT_LIST = 1;

    /** 当前布局方式 */
    private int mLayoutMode = LAYOUT_GRID;

    /** 排序偏好键：按创建日期或修改日期 */
    private static final String PREF_SORT_MODE = "pref_sort_mode";

    /** 按修改日期排序（默认） */
    private static final int SORT_MODIFIED = 0;

    /** 按创建日期排序 */
    private static final int SORT_CREATED = 1;

    /** 当前排序方式 */
    private int mSortMode = SORT_MODIFIED;

    /** “新建便签”悬浮按钮。 */
    private View mAddNewNote;

    /** 顶部文件夹标签栏容器，用于横向排列各文件夹标签 */
    private LinearLayout mFolderTabBar;

    /** 顶部“新建文件夹”加号按钮 */
    private View mBtnNewFolderTab;

    /** 顶部标签栏整体，私密空间时隐藏 */
    private View mFolderTabStrip;

    /** 底部导航栏，私密空间时隐藏，避免暴露当前所在位置 */
    private View mBottomNav;

    /** 标题栏容器（子文件夹时显示，含返回箭头与文件夹名）。 */
    private View mTitleBarContainer;

    /** 标题栏文本控件，显示当前文件夹名称。 */
    private TextView mTitleBar;

    /** 列表为空时的提示文案。 */
    private View mEmptyHint;

    /** 空状态容器：无便签时显示提示与“新建便签”按钮 */
    private View mEmptyContainer;

    /** 滑动删除后的撤销条 */
    private View mUndoBar;

    /** 撤销条上待恢复的便签 ID */
    private long mPendingUndoNoteId = -1;

    /** 自动隐藏撤销条的延时任务 */
    private final Runnable mHideUndoBar = new Runnable() {
        public void run() {
            mUndoBar.setVisibility(View.GONE);
            mPendingUndoNoteId = -1;
        }
    };

    /** Android 13+ 的返回回调（预测性返回生效时使用）。 */
    private OnBackInvokedCallback mBackCallback;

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
            // 立刻重新查询，保证编辑/删除返回后列表即时更新
            startAsyncNotesListQuery();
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
        mNotesRecyclerView = (RecyclerView) findViewById(R.id.notes_grid);
        // 布局方式由用户选择：宫格是两列瀑布流，列表是单列
        mLayoutMode = PreferenceManager.getDefaultSharedPreferences(this)
                .getInt(PREF_LAYOUT_MODE, LAYOUT_GRID);
        applyLayoutMode();
        // 排序方式：默认按修改日期倒序
        mSortMode = PreferenceManager.getDefaultSharedPreferences(this)
                .getInt(PREF_SORT_MODE, SORT_MODIFIED);
        mNotesRecyclerView.setHasFixedSize(false);
        // 卡片点击/长按统一交给 OnNoteCardClickListener 处理
        mNotesListAdapter = new NotesGridAdapter(this, new OnNoteCardClickListener());
        mNotesRecyclerView.setAdapter(mNotesListAdapter);
        attachSwipeToDelete();
        mAddNewNote = findViewById(R.id.btn_new_note);
        mAddNewNote.setOnClickListener(this);
        // 长按新建按钮：选择新建文本便签或清单便签
        mAddNewNote.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                showNewNoteTypeDialog();
                return true;
            }
        });
        // 顶部文件夹标签栏：右侧“+”独立承担新建文件夹
        mFolderTabStrip = findViewById(R.id.folder_tab_strip);
        mBottomNav = findViewById(R.id.bottom_nav);
        mFolderTabBar = (LinearLayout) findViewById(R.id.folder_tab_bar);
        mBtnNewFolderTab = findViewById(R.id.btn_new_folder_tab);
        mBtnNewFolderTab.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                showCreateOrModifyFolderDialog(true);
            }
        });
        // 底部左侧入口：新建文件夹、导出文本、同步、设置、搜索都收在它的弹出菜单里
        findViewById(R.id.btn_bar_menu).setOnClickListener(this);
        findViewById(R.id.btn_search_top).setOnClickListener(this);
        // 底部右侧入口：AI 助手，独立于便签功能
        findViewById(R.id.btn_agent).setOnClickListener(this);
        // 底部第三个入口：回收站
        findViewById(R.id.btn_trash).setOnClickListener(this);
        mTitleBarContainer = findViewById(R.id.title_bar);
        mTitleBar = (TextView) findViewById(R.id.tv_title_bar);
        mEmptyHint = findViewById(R.id.tv_empty_hint);
        mEmptyContainer = findViewById(R.id.empty_container);
        findViewById(R.id.btn_empty_new).setOnClickListener(this);
        mUndoBar = findViewById(R.id.undo_bar);
        findViewById(R.id.btn_undo_action).setOnClickListener(this);
        // 私密空间文件夹 ID：用于把私密空间从根目录、文件夹选择器中隐藏
        mPrivateFolderId = Notes.getPrivateFolderId(this);
        // 私密文件夹 ID 就绪后再刷新标签栏，避免把私密文件夹显示成普通标签
        refreshFolderTabs();
        // 根目录下拉手势：松手后触发密码门禁，进入私密空间
        mSwipeRefresh = (SwipeRefreshLayout) findViewById(R.id.swipe_refresh);
        mSwipeRefresh.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            public void onRefresh() {
                // 本功能不是网络刷新，收到手势后立即收起指示器
                mSwipeRefresh.setRefreshing(false);
                if (mState == ListEditState.NOTE_LIST) {
                    requestPrivateSpace();
                }
            }
        });
        // 子文件夹标题栏的返回箭头：回到根目录，避免用户只能靠系统返回手势退出
        findViewById(R.id.btn_back).setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                onBackPressed();
            }
        });
        // 初始状态为根目录便签列表
        mState = ListEditState.NOTE_LIST;
        mModeCallBack = new ModeCallback();
        // 注册系统返回回调，保证子文件夹里按返回能退回根目录而不是直接退出应用
        registerBackCallback();
    }

    /**
     * 内部类：多选模式回调
     * 功能：实现 ActionMode 多选生命周期回调与菜单点击处理，配合下拉菜单提供“全选/删除/移动”等批量操作
     */
    private class ModeCallback implements ActionMode.Callback, OnMenuItemClickListener {
        /** 当前多选操作模式对象。 */
        private ActionMode mActionMode;
        /** “移动”菜单项。 */
        private MenuItem mMoveMenu;
        /** “全选/取消全选”菜单项。 */
        private MenuItem mSelectAllMenu;

        /**
         * 功能说明：进入多选模式时回调：加载批量操作菜单、隐藏新建按钮，并显示“全选”菜单项
         * @param mode 多选操作模式对象
         * @param menu 操作栏菜单
         * @return 固定返回 true，表示已接管操作栏
         */
        public boolean onCreateActionMode(ActionMode mode, Menu menu) {
            getMenuInflater().inflate(R.menu.note_list_options, menu);
            menu.findItem(R.id.delete).setOnMenuItemClickListener(this);
            mMoveMenu = menu.findItem(R.id.move);
            // 置顶菜单项
            MenuItem pinItem = menu.findItem(R.id.pin);
            if (pinItem != null) {
                pinItem.setOnMenuItemClickListener(this);
            }
            // 通话记录文件夹中的便签不能移动；没有用户文件夹时“移动”也没有意义，直接隐藏该菜单
            if (mFocusNoteDataItem.getParentId() == Notes.ID_CALL_RECORD_FOLDER
                    || DataUtils.getUserFolderCount(mContentResolver) == 0) {
                mMoveMenu.setVisible(false);
            } else {
                mMoveMenu.setVisible(true);
                mMoveMenu.setOnMenuItemClickListener(this);
            }
            // “全选/取消全选”放进溢出菜单，避免自定义标题视图在浮动操作栏里错位
            mSelectAllMenu = menu.add(0, MENU_SELECT_ALL, 0, R.string.menu_select_all);
            mSelectAllMenu.setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
            mSelectAllMenu.setOnMenuItemClickListener(this);
            mActionMode = mode;
            // 进入多选状态：适配器开启选择模式、隐藏新建按钮
            mNotesListAdapter.setChoiceMode(true);
            mAddNewNote.setVisibility(View.GONE);
            updateMenu();
            return true;
        }

        /**
         * 功能说明：根据已选数量刷新操作栏标题与“全选/取消全选”菜单项的状态
         */
        private void updateMenu() {
            if (mActionMode == null) {
                return;
            }
            int selectedCount = mNotesListAdapter.getSelectedCount();
            // 操作栏标题显示“已选 N 项”
            mActionMode.setTitle(getResources().getString(R.string.menu_select_title, selectedCount));
            // 根据当前是否全选，切换菜单标题与勾选标记
            if (mSelectAllMenu != null) {
                if (mNotesListAdapter.isAllSelected()) {
                    mSelectAllMenu.setChecked(true);
                    mSelectAllMenu.setTitle(R.string.menu_deselect_all);
                } else {
                    mSelectAllMenu.setChecked(false);
                    mSelectAllMenu.setTitle(R.string.menu_select_all);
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
            // 恢复普通列表模式：关闭选择模式、显示新建按钮，并清空操作栏引用
            mNotesListAdapter.setChoiceMode(false);
            mAddNewNote.setVisibility(View.VISIBLE);
            mActionMode = null;
            mSelectAllMenu = null;
            mMoveMenu = null;
        }

        /**
         * 功能说明：主动结束当前多选模式（批量操作完成后调用）
         */
        public void finishActionMode() {
            if (mActionMode != null) {
                mActionMode.finish();
            }
        }

        /**
         * 功能说明：处理操作栏“删除/移动”菜单的点击：删除前弹确认框，移动前先查询目标文件夹
         * @param item 被点击的菜单项
         * @return true 表示事件已处理
         */
        public boolean onMenuItemClick(MenuItem item) {
            int id = item.getItemId();
            // “全选/取消全选”不受已选数量限制，先处理
            if (id == MENU_SELECT_ALL) {
                mNotesListAdapter.selectAll(!mNotesListAdapter.isAllSelected());
                updateMenu();
                return true;
            }
            // 其余操作（删除/移动）在没有选中任何便签时给出提示，不继续执行
            if (mNotesListAdapter.getSelectedCount() == 0) {
                Toast.makeText(NotesListActivity.this, getString(R.string.menu_select_none),
                        Toast.LENGTH_SHORT).show();
                return true;
            }

            if (id == R.id.pin) {
                togglePinForSelected();
                return true;
            }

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
                // 不在私密空间且已创建私密空间时，让用户选择“移到普通文件夹”还是“移入私密空间”
                if (mPrivateFolderId > 0 && mCurrentFolderId != mPrivateFolderId) {
                    showMoveTargetDialog();
                } else {
                    startQueryDestinationFolders();
                }
            } else {
                return false;
            }
            return true;
        }
    }

    /**
     * 功能说明：下拉手势后的入口：未设置过密码时先设置密码，否则校验密码后进入私密空间
     */
    private void requestPrivateSpace() {
        SharedPreferences prefs = getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE);
        mPrivateFolderId = prefs.getLong(Notes.PREF_PRIVATE_FOLDER_ID, -1);
        String storedHash = prefs.getString(Notes.PREF_PRIVATE_HASH, null);
        if (storedHash == null) {
            // 首次使用：设置密码
            showSetPasswordDialog();
        } else {
            // 已设置过：输入密码校验
            showEnterPasswordDialog(storedHash);
        }
    }

    /**
     * 功能说明：首次进入私密空间时设置密码：校验长度与两次输入一致后保存密码摘要
     */
    private void showSetPasswordDialog() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_private_password, null);
        final EditText password = (EditText) content.findViewById(R.id.et_password);
        final EditText confirm = (EditText) content.findViewById(R.id.et_password_confirm);
        // 设置密码时需要“确认密码”输入框
        confirm.setVisibility(View.VISIBLE);
        final Dialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_set_title)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Button ok = (Button) dialog.findViewById(android.R.id.button1);
        ok.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                String pwd = password.getText().toString();
                if (pwd.length() < 4) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_password_short,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!pwd.equals(confirm.getText().toString())) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_password_mismatch,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                // 只保存摘要，不保存明文密码
                getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE).edit()
                        .putString(Notes.PREF_PRIVATE_HASH, hashPassword(pwd)).apply();
                dialog.dismiss();
                // 设置完密码后引导设置安全问题，用于忘记密码时找回
                showSecurityQuestionDialog();
            }
        });
    }

    /**
     * 功能说明：设置安全问题（可跳过）：答案只保存摘要，忘记密码时可凭答案重置
     */
    private void showSecurityQuestionDialog() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_private_question, null);
        final EditText question = (EditText) content.findViewById(R.id.et_question);
        final EditText answer = (EditText) content.findViewById(R.id.et_answer);
        final Dialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_set_question_title)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(R.string.private_space_skip, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        // 跳过：直接创建并进入私密空间
                        enterPrivateSpaceIfReady();
                    }
                })
                .show();
        Button ok = (Button) dialog.findViewById(android.R.id.button1);
        ok.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                String q = question.getText().toString().trim();
                String a = answer.getText().toString().trim();
                if (TextUtils.isEmpty(q) || TextUtils.isEmpty(a)) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_question_empty,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE).edit()
                        .putString(Notes.PREF_PRIVATE_QUESTION, q)
                        .putString(Notes.PREF_PRIVATE_ANSWER_HASH, hashAnswer(a)).apply();
                dialog.dismiss();
                enterPrivateSpaceIfReady();
            }
        });
    }

    /**
     * 功能说明：确保私密空间文件夹可用后进入
     */
    private void enterPrivateSpaceIfReady() {
        if (ensurePrivateFolder()) {
            enterPrivateSpace();
        }
    }

    /**
     * 功能说明：忘记密码入口：已设置安全问题则回答问题重置密码，否则只能清空私密空间
     */
    private void startPasswordRecovery() {
        SharedPreferences prefs = getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE);
        String question = prefs.getString(Notes.PREF_PRIVATE_QUESTION, null);
        String answerHash = prefs.getString(Notes.PREF_PRIVATE_ANSWER_HASH, null);
        if (TextUtils.isEmpty(question) || TextUtils.isEmpty(answerHash)) {
            showNoRecoveryDialog();
        } else {
            showAnswerQuestionDialog(question, answerHash);
        }
    }

    /**
     * 功能说明：回答安全问题的对话框：答案正确则进入重置密码流程
     * @param question 之前设置的问题
     * @param answerHash 已保存的答案摘要
     */
    private void showAnswerQuestionDialog(String question, final String answerHash) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_private_password, null);
        final EditText answer = (EditText) content.findViewById(R.id.et_password);
        // 复用密码输入框，改成“答案”提示并显示明文，便于核对
        answer.setHint(R.string.private_space_answer_hint);
        answer.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        final Dialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_recover_title)
                .setMessage(question)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Button ok = (Button) dialog.findViewById(android.R.id.button1);
        ok.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                if (!hashAnswer(answer.getText().toString()).equals(answerHash)) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_wrong_answer,
                            Toast.LENGTH_SHORT).show();
                    answer.setText("");
                    return;
                }
                dialog.dismiss();
                showResetPasswordDialog();
            }
        });
    }

    /**
     * 功能说明：答案校验通过后设置新密码
     */
    private void showResetPasswordDialog() {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_private_password, null);
        final EditText password = (EditText) content.findViewById(R.id.et_password);
        final EditText confirm = (EditText) content.findViewById(R.id.et_password_confirm);
        confirm.setVisibility(View.VISIBLE);
        final Dialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_new_password_title)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show();
        Button ok = (Button) dialog.findViewById(android.R.id.button1);
        ok.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                String pwd = password.getText().toString();
                if (pwd.length() < 4) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_password_short,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!pwd.equals(confirm.getText().toString())) {
                    Toast.makeText(NotesListActivity.this, R.string.private_space_password_mismatch,
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE).edit()
                        .putString(Notes.PREF_PRIVATE_HASH, hashPassword(pwd)).apply();
                dialog.dismiss();
                enterPrivateSpaceIfReady();
            }
        });
    }

    /**
     * 功能说明：未设置安全问题时的兜底提示：只能清空私密空间
     */
    private void showNoRecoveryDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_clear_title)
                .setMessage(R.string.private_space_no_recovery)
                .setPositiveButton(R.string.private_space_clear_title,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                confirmClearPrivateSpace();
                            }
                        })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * 功能说明：清空私密空间前的二次确认，防止误删
     */
    private void confirmClearPrivateSpace() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_clear_title)
                .setMessage(R.string.private_space_clear_confirm)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        clearPrivateSpace();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * 功能说明：清空私密空间：删除其中全部便签与文件夹，并清除密码与安全问题
     */
    private void clearPrivateSpace() {
        long folderId = mPrivateFolderId > 0 ? mPrivateFolderId
                : Notes.getPrivateFolderId(this);
        if (folderId > 0) {
            // 先删除文件夹内的便签，再删除文件夹本身
            mContentResolver.delete(Notes.CONTENT_NOTE_URI, NoteColumns.PARENT_ID + "=?",
                    new String[] {
                        String.valueOf(folderId)
                    });
            mContentResolver.delete(Notes.CONTENT_NOTE_URI, NoteColumns.ID + "=?", new String[] {
                String.valueOf(folderId)
            });
        }
        getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE).edit()
                .remove(Notes.PREF_PRIVATE_HASH)
                .remove(Notes.PREF_PRIVATE_QUESTION)
                .remove(Notes.PREF_PRIVATE_ANSWER_HASH)
                .remove(Notes.PREF_PRIVATE_FOLDER_ID)
                .apply();
        mPrivateFolderId = -1;
        startAsyncNotesListQuery();
        Toast.makeText(this, R.string.private_space_cleared, Toast.LENGTH_SHORT).show();
    }

    /**
     * 功能说明：计算安全问题的答案摘要：忽略大小写与首尾空白
     * @param answer 用户输入的答案
     * @return 十六进制摘要
     */
    private String hashAnswer(String answer) {
        return hashPassword("answer:" + answer.trim().toLowerCase(java.util.Locale.ROOT));
    }

    /**
     * 功能说明：输入密码校验，通过后进入私密空间
     * @param storedHash 已保存的密码摘要
     */
    private void showEnterPasswordDialog(final String storedHash) {
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_private_password, null);
        final EditText password = (EditText) content.findViewById(R.id.et_password);
        final Dialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.private_space_enter_title)
                .setView(content)
                .setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null)
                // 忘记密码：走安全问题校验或清空私密空间
                .setNeutralButton(R.string.private_space_forgot_password,
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int which) {
                                startPasswordRecovery();
                            }
                        })
                .show();
        Button ok = (Button) dialog.findViewById(android.R.id.button1);
        ok.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                if (!hashPassword(password.getText().toString()).equals(storedHash)) {
                    // 密码错误：提示并清空输入框，对话框保持打开
                    Toast.makeText(NotesListActivity.this, R.string.private_space_wrong_password,
                            Toast.LENGTH_SHORT).show();
                    password.setText("");
                    return;
                }
                dialog.dismiss();
                if (ensurePrivateFolder()) {
                    enterPrivateSpace();
                }
            }
        });
    }

    /**
     * 功能说明：计算密码摘要（SHA-256 + 固定盐），避免明文落盘
     * @param password 明文密码
     * @return 十六进制摘要
     */
    private String hashPassword(String password) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((Notes.PRIVATE_PASSWORD_SALT + password).getBytes("UTF-8"));
            StringBuilder builder = new StringBuilder();
            for (byte b : digest.digest()) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            Log.e(TAG, "Hash password failed", e);
            return "";
        }
    }

    /**
     * 功能说明：确保私密空间文件夹存在：已存在则复用，被删除或首次使用时重新创建
     * @return true 表示文件夹可用
     */
    private boolean ensurePrivateFolder() {
        if (mPrivateFolderId > 0 && folderExists(mPrivateFolderId)) {
            return true;
        }
        ContentValues values = new ContentValues();
        values.put(NoteColumns.SNIPPET, getString(R.string.private_space_name));
        values.put(NoteColumns.TYPE, Notes.TYPE_FOLDER);
        android.net.Uri uri = mContentResolver.insert(Notes.CONTENT_NOTE_URI, values);
        if (uri == null) {
            Log.e(TAG, "Create private folder failed");
            return false;
        }
        mPrivateFolderId = Long.parseLong(uri.getLastPathSegment());
        getSharedPreferences(Notes.PREF_PRIVATE_SPACE, MODE_PRIVATE).edit()
                .putLong(Notes.PREF_PRIVATE_FOLDER_ID, mPrivateFolderId).apply();
        return true;
    }

    /**
     * 功能说明：判断指定文件夹是否仍存在于数据库
     * @param folderId 文件夹 ID
     * @return true 表示存在
     */
    private boolean folderExists(long folderId) {
        Cursor cursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                new String[] {
                    NoteColumns.ID
                }, NoteColumns.ID + "=?", new String[] {
                    String.valueOf(folderId)
                }, null);
        boolean exists = cursor != null && cursor.getCount() > 0;
        if (cursor != null) {
            cursor.close();
        }
        return exists;
    }

    /**
     * 功能说明：切换到私密空间：标题栏显示“私密空间”，列表查询该文件夹下的便签，其余交互与原空间一致
     */
    private void enterPrivateSpace() {
        mCurrentFolderId = mPrivateFolderId;
        // 进入私密空间时隐藏顶部文件夹标签栏
        refreshFolderTabs();
        mState = ListEditState.PRIVATE_SPACE;
        mTitleBar.setText(R.string.private_space_name);
        mTitleBarContainer.setVisibility(View.VISIBLE);
        mAddNewNote.setVisibility(View.VISIBLE);
        startAsyncNotesListQuery();
        mNotesRecyclerView.scrollToPosition(0);
    }

    /**
     * 功能说明：启动异步查询，加载当前文件夹下的便签列表；根目录与普通文件夹使用不同的查询条件
     */
    private void startAsyncNotesListQuery() {
        // 根目录需显示用户文件夹与通话记录文件夹，普通文件夹只需按父 ID 查询
        String selection = (mCurrentFolderId == Notes.ID_ROOT_FOLDER) ? ROOT_FOLDER_SELECTION
                : NORMAL_SELECTION;
        // 根目录隐藏私密空间文件夹，避免未解锁时被看到或点开
        if (mCurrentFolderId == Notes.ID_ROOT_FOLDER && mPrivateFolderId > 0) {
            selection = "(" + selection + ") AND " + NoteColumns.ID + "<>" + mPrivateFolderId;
        }
        // 异步查询避免数据库操作阻塞主线程；文件夹在前，便签按用户选择的日期倒序
        String dateColumn = mSortMode == SORT_CREATED ? NoteColumns.CREATED_DATE
                : NoteColumns.MODIFIED_DATE;
        mBackgroundQueryHandler.startQuery(FOLDER_NOTE_LIST_QUERY_TOKEN, null,
                Notes.CONTENT_NOTE_URI, NoteItemData.PROJECTION, selection, new String[] {
                    String.valueOf(mCurrentFolderId)
                }, NoteColumns.IS_PINNED + " DESC," + NoteColumns.TYPE + " DESC,"
                + dateColumn + " DESC");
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
                    // 空文件夹/空列表时显示提示，否则用户只会看到一片空白，误以为界面“坏了”
                    boolean empty = mNotesListAdapter.getItemCount() == 0;
                    mEmptyHint.setVisibility(empty ? View.VISIBLE : View.GONE);
                    mEmptyContainer.setVisibility(empty ? View.VISIBLE : View.GONE);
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
     * 功能说明：移动前先选择目标类型：普通文件夹或私密空间
     */
    private void showMoveTargetDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.menu_move)
                .setItems(new String[] {
                        getString(R.string.menu_title_select_folder),
                        getString(R.string.private_space_name)
                }, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            startQueryDestinationFolders();
                        } else {
                            moveSelectedToPrivateSpace();
                        }
                    }
                }).show();
    }

    /**
     * 功能说明：把选中的便签批量移入私密空间文件夹
     */
    private void moveSelectedToPrivateSpace() {
        if (mPrivateFolderId <= 0) {
            return;
        }
        int count = mNotesListAdapter.getSelectedCount();
        if (!DataUtils.batchMoveToFolder(mContentResolver,
                mNotesListAdapter.getSelectedItemIds(), mPrivateFolderId)) {
            Toast.makeText(this, R.string.menu_select_none, Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this,
                getString(R.string.format_move_notes_to_folder, count,
                        getString(R.string.private_space_name)),
                Toast.LENGTH_SHORT).show();
        startAsyncNotesListQuery();
        refreshFolderTabs();
        mModeCallBack.finishActionMode();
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
                // 移动完成后立即刷新列表与标签栏，再退出多选模式
                startAsyncNotesListQuery();
                refreshFolderTabs();
                mModeCallBack.finishActionMode();
            }
        });
        builder.show();
    }

    /**
     * 功能说明：刷新顶部文件夹标签栏：根目录标签 + 各文件夹标签，末尾“+”用于新建文件夹
     */
    private void refreshFolderTabs() {
        if (mFolderTabBar == null || mFolderTabStrip == null) {
            return;
        }
        // 私密空间里隐藏普通文件夹标签与底部导航，避免误触跳出、也不暴露当前位置
        if (mPrivateFolderId > 0 && mCurrentFolderId == mPrivateFolderId) {
            mFolderTabStrip.setVisibility(View.GONE);
            if (mBottomNav != null) {
                mBottomNav.setVisibility(View.GONE);
            }
            return;
        }
        mFolderTabStrip.setVisibility(View.VISIBLE);
        if (mBottomNav != null) {
            mBottomNav.setVisibility(View.VISIBLE);
        }
        mFolderTabBar.removeAllViews();
        addFolderTab(Notes.ID_ROOT_FOLDER, getString(R.string.app_name),
                mCurrentFolderId == Notes.ID_ROOT_FOLDER);
        Cursor cursor = null;
        try {
            cursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                    new String[] { NoteColumns.ID, NoteColumns.SNIPPET },
                    NoteColumns.PARENT_ID + "=" + Notes.ID_ROOT_FOLDER + " AND "
                            + NoteColumns.TYPE + "=" + Notes.TYPE_FOLDER,
                    null, NoteColumns.ID + " ASC");
            while (cursor != null && cursor.moveToNext()) {
                long folderId = cursor.getLong(0);
                // 私密文件夹不作为普通标签展示
                if (mPrivateFolderId > 0 && folderId == mPrivateFolderId) {
                    continue;
                }
                String name = cursor.getString(1);
                if (TextUtils.isEmpty(name)) {
                    continue;
                }
                addFolderTab(folderId, name, folderId == mCurrentFolderId);
            }
        } catch (Exception e) {
            Log.e(TAG, "refreshFolderTabs failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
    }

    /**
     * 功能说明：向标签栏添加一个文件夹标签
     * @param folderId 文件夹 ID
     * @param name 标签文字
     * @param selected 是否为当前选中的文件夹
     */
    private void addFolderTab(final long folderId, String name, boolean selected) {
        TextView tab = new TextView(this);
        tab.setText(name);
        tab.setTextSize(14);
        tab.setSingleLine(true);
        tab.setEllipsize(TextUtils.TruncateAt.END);
        tab.setPadding(30, 12, 30, 12);
        tab.setTextColor(selected ? 0xFF3A2E00 : 0xFF555555);
        tab.setBackgroundResource(selected
                ? R.drawable.bg_folder_tab_selected : R.drawable.bg_folder_tab);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = 10;
        tab.setLayoutParams(lp);
        tab.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                switchFolder(folderId);
            }
        });
        mFolderTabBar.addView(tab);
    }

    /**
     * 功能说明：点击标签切换到对应文件夹；根目录标签回到根目录
     * @param folderId 目标文件夹 ID
     */
    private void switchFolder(long folderId) {
        if (folderId == mCurrentFolderId) {
            return;
        }
        mCurrentFolderId = folderId;
        if (folderId == Notes.ID_ROOT_FOLDER) {
            mState = ListEditState.NOTE_LIST;
            mTitleBarContainer.setVisibility(View.GONE);
        } else {
            mState = ListEditState.SUB_FOLDER;
            mTitleBar.setText(getFolderName(folderId));
            mTitleBarContainer.setVisibility(View.VISIBLE);
        }
        mAddNewNote.setVisibility(View.VISIBLE);
        startAsyncNotesListQuery();
        mNotesRecyclerView.scrollToPosition(0);
        refreshFolderTabs();
    }

    /**
     * 功能说明：查询指定文件夹的名称
     * @param folderId 文件夹 ID
     * @return 文件夹名称，查不到时返回空串
     */
    private String getFolderName(long folderId) {
        Cursor cursor = null;
        try {
            cursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                    new String[] { NoteColumns.SNIPPET },
                    NoteColumns.ID + "=" + folderId, null, null);
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                return name == null ? "" : name;
            }
        } catch (Exception e) {
            Log.e(TAG, "getFolderName failed", e);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return "";
    }
    /**
     * 功能说明：启动便签编辑界面新建便签，并把当前文件夹 ID 传过去，保证新便签保存到当前文件夹下
     */
    private void createNewNote() {
        createNewNote(false);
    }

    /**
     * 功能说明：新建便签，可选择直接以清单模式打开
     * @param checklist true 表示新建清单便签
     */
    private void createNewNote(boolean checklist) {
        Intent intent = new Intent(this, NoteEditActivity.class);
        intent.setAction(Intent.ACTION_INSERT_OR_EDIT);
        // 携带当前文件夹 ID，编辑界面据此把新便签保存到对应文件夹
        intent.putExtra(Notes.INTENT_EXTRA_FOLDER_ID, mCurrentFolderId);
        intent.putExtra(NoteEditActivity.EXTRA_CHECKLIST, checklist);
        this.startActivityForResult(intent, REQUEST_CODE_NEW_NODE);
    }

    /**
     * 功能说明：给列表加“左滑删除”：滑走即移入回收站，并提供撤销
     */
    private void attachSwipeToDelete() {
        ItemTouchHelper helper = new ItemTouchHelper(
                new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT) {
                    public boolean onMove(RecyclerView recyclerView,
                            RecyclerView.ViewHolder viewHolder,
                            RecyclerView.ViewHolder target) {
                        return false;
                    }

                    public void onSwiped(RecyclerView.ViewHolder viewHolder, int direction) {
                        int position = viewHolder.getBindingAdapterPosition();
                        NoteItemData data = mNotesListAdapter.getItemData(position);
                        if (data == null || data.getType() != Notes.TYPE_NOTE) {
                            // 文件夹不支持滑动删除，直接刷新恢复原样
                            startAsyncNotesListQuery();
                            return;
                        }
                        final long noteId = data.getId();
                        HashSet<Long> ids = new HashSet<Long>();
                        ids.add(noteId);
                        if (isSyncMode()) {
                            DataUtils.batchMoveToFolder(mContentResolver, ids,
                                    Notes.ID_TRASH_FOLER);
                        } else {
                            DataUtils.batchMoveToTrash(mContentResolver, ids);
                        }
                        startAsyncNotesListQuery();
                        showUndoBar(noteId);
                    }
                });
        helper.attachToRecyclerView(mNotesRecyclerView);
    }

    /**
     * 功能说明：显示“已移入回收站”的撤销条，4 秒后自动隐藏
     * @param noteId 可撤销的便签 ID
     */
    private void showUndoBar(final long noteId) {
        mPendingUndoNoteId = noteId;
        mUndoBar.setVisibility(View.VISIBLE);
        mUndoBar.removeCallbacks(mHideUndoBar);
        mUndoBar.postDelayed(mHideUndoBar, 4000);
    }

    /**
     * 功能说明：撤销一次“移入回收站”，把便签放回删除前所在的文件夹
     * @param noteId 便签 ID
     */
    private void undoTrash(long noteId) {
        long parent = Notes.ID_ROOT_FOLDER;
        Cursor cursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ORIGIN_PARENT_ID
                }, NoteColumns.ID + "=?", new String[] {
                        String.valueOf(noteId)
                }, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                parent = cursor.getLong(0);
            }
            cursor.close();
        }
        ContentValues values = new ContentValues();
        values.put(NoteColumns.PARENT_ID, parent);
        values.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
        mContentResolver.update(Notes.CONTENT_NOTE_URI, values,
                NoteColumns.ID + "=?", new String[] {
                        String.valueOf(noteId)
                });
        startAsyncNotesListQuery();
    }

    /**
     * 功能说明：长按新建按钮时选择新建文本便签还是清单便签
     */
    private void showNewNoteTypeDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.notelist_menu_new)
                .setItems(new String[] {
                        getString(R.string.new_note_text),
                        getString(R.string.new_note_checklist)
                }, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        createNewNote(which == 1);
                    }
                }).show();
    }

    /**
     * 功能说明：对选中的便签批量切换置顶状态：全部已置顶则取消，否则统一置顶
     */
    private void togglePinForSelected() {
        HashSet<Long> ids = mNotesListAdapter.getSelectedItemIds();
        if (ids == null || ids.isEmpty()) {
            return;
        }
        StringBuilder in = new StringBuilder();
        for (Long id : ids) {
            if (in.length() > 0) {
                in.append(',');
            }
            in.append(id.longValue());
        }
        // 查询其中已置顶的数量，判断是“置顶”还是“取消置顶”
        int pinnedCount = 0;
        Cursor cursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                new String[] { NoteColumns.ID },
                NoteColumns.ID + " IN (" + in + ") AND " + NoteColumns.IS_PINNED + "=1",
                null, null);
        if (cursor != null) {
            pinnedCount = cursor.getCount();
            cursor.close();
        }
        boolean unpin = pinnedCount == ids.size();
        ContentValues values = new ContentValues();
        values.put(NoteColumns.IS_PINNED, unpin ? 0 : 1);
        mContentResolver.update(Notes.CONTENT_NOTE_URI, values,
                NoteColumns.ID + " IN (" + in + ")", new String[0]);
        // 置顶后顺序变化，立即重查刷新列表
        startAsyncNotesListQuery();
        Toast.makeText(this, unpin ? R.string.menu_unpinned : R.string.menu_pinned,
                Toast.LENGTH_SHORT).show();
        mModeCallBack.finishActionMode();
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
                    // 未开启同步时也统一移入回收站，保留 30 天，期间可恢复
                    if (!DataUtils.batchMoveToTrash(mContentResolver, mNotesListAdapter
                            .getSelectedItemIds())) {
                        Log.e(TAG, "Move notes to recycle bin failed");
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
                // 删除完成后立即重新查询列表，避免已删除的便签残留在界面上
                startAsyncNotesListQuery();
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
            // 中文补充：未开启同步时直接从数据库删除文件夹，删除前先清理其下便签的图片文件
            Cursor childCursor = mContentResolver.query(Notes.CONTENT_NOTE_URI,
                    new String[] { NoteColumns.ID }, NoteColumns.PARENT_ID + "=?",
                    new String[] { String.valueOf(folderId) }, null);
            if (childCursor != null) {
                try {
                    while (childCursor.moveToNext()) {
                        ImageStore.deleteNoteFiles(NotesListActivity.this, mContentResolver,
                                childCursor.getLong(0));
                    }
                } finally {
                    childCursor.close();
                }
            }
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
        // 若删除的是当前所在文件夹，先退回根目录
        if (folderId == mCurrentFolderId) {
            mCurrentFolderId = Notes.ID_ROOT_FOLDER;
            mState = ListEditState.NOTE_LIST;
            mTitleBarContainer.setVisibility(View.GONE);
        }
        // 删除后立即刷新列表与顶部标签栏，避免已删除的文件夹残留在界面上
        startAsyncNotesListQuery();
        refreshFolderTabs();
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
        mTitleBarContainer.setVisibility(View.VISIBLE);
        // 进入新文件夹时把网格滚回顶部，避免沿用上一个文件夹的滚动位置
        mNotesRecyclerView.scrollToPosition(0);
        refreshFolderTabs();
    }

    /**
     * 功能说明：点击事件统一入口：新建便签按钮与左下角功能入口
     * @param v 被点击的视图
     */
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btn_new_note) {
            // 点击“新建便签”按钮，跳转到编辑界面新建
            createNewNote();
        } else if (id == R.id.btn_undo_action) {
            if (mPendingUndoNoteId > 0) {
                undoTrash(mPendingUndoNoteId);
                mPendingUndoNoteId = -1;
            }
            mUndoBar.setVisibility(View.GONE);
        } else if (id == R.id.btn_empty_new) {
            createNewNote();
        } else if (id == R.id.btn_search_top) {
            onSearchRequested();
        } else if (id == R.id.btn_bar_menu) {
            // 底部左侧“笔在便签上”图标：展开便签功能菜单
            showFunctionMenu(v);
        } else if (id == R.id.btn_agent) {
            // 底部右侧 AI 助手：独立于便签功能的会话界面
            startActivity(new Intent(NotesListActivity.this, AgentActivity.class));
        } else if (id == R.id.btn_trash) {
            // 回收站：查看已删除便签，支持恢复与彻底删除
            startActivity(new Intent(NotesListActivity.this, RecycleBinActivity.class));
        }
    }

    /**
     * 功能说明：在以功能按钮为锚点的弹出菜单中展示全部功能入口；后续新增功能只需往菜单资源里加条目
     * @param anchor 弹出菜单的锚点视图（左下角功能按钮）
     */
    private void showFunctionMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.note_list, popup.getMenu());
        // 同步项标题随当前同步状态在“同步/取消同步”之间切换
        popup.getMenu().findItem(R.id.menu_sync).setTitle(
                GTaskSyncService.isSyncing() ? R.string.menu_sync_cancel : R.string.menu_sync);
        // 布局切换项：标题显示点击后会切换到的模式
        popup.getMenu().findItem(R.id.menu_layout_mode).setTitle(
                mLayoutMode == LAYOUT_GRID ? R.string.menu_layout_to_list
                        : R.string.menu_layout_to_grid);
        // 排序切换项：标题显示点击后会采用的排序方式
        popup.getMenu().findItem(R.id.menu_sort_mode).setTitle(
                mSortMode == SORT_MODIFIED ? R.string.menu_sort_by_created
                        : R.string.menu_sort_by_modified);
        popup.setOnMenuItemClickListener(new PopupMenu.OnMenuItemClickListener() {
            public boolean onMenuItemClick(MenuItem item) {
                return handleFunctionItem(item.getItemId());
            }
        });
        popup.show();
    }

    /**
     * 功能说明：按菜单项 ID 执行对应功能
     * @param id 菜单项 ID
     * @return true 表示事件已处理
     */
    private boolean handleFunctionItem(int id) {
        if (id == R.id.menu_export_text) {
            exportNoteToText();
        } else if (id == R.id.menu_sync) {
            syncOrCancel();
        } else if (id == R.id.menu_setting) {
            startPreferenceActivity();
        } else if (id == R.id.menu_sort_mode) {
            toggleSortMode();
        } else if (id == R.id.menu_layout_mode) {
            toggleLayoutMode();
        } else if (id == R.id.menu_search) {
            onSearchRequested();
        } else {
            return false;
        }
        return true;
    }

    /**
     * 功能说明：在按修改日期与按创建日期之间切换排序，保存偏好并立即刷新列表
     */
    private void toggleSortMode() {
        mSortMode = mSortMode == SORT_MODIFIED ? SORT_CREATED : SORT_MODIFIED;
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putInt(PREF_SORT_MODE, mSortMode).apply();
        startAsyncNotesListQuery();
        mNotesRecyclerView.scrollToPosition(0);
        Toast.makeText(this, mSortMode == SORT_CREATED ? R.string.sort_created_on
                : R.string.sort_modified_on, Toast.LENGTH_SHORT).show();
    }
    /**
     * 功能说明：按当前模式设置 RecyclerView 的布局管理器
     */
    private void applyLayoutMode() {
        if (mLayoutMode == LAYOUT_LIST) {
            mNotesRecyclerView.setLayoutManager(new LinearLayoutManager(this,
                    LinearLayoutManager.VERTICAL, false));
        } else {
            mNotesRecyclerView.setLayoutManager(new StaggeredGridLayoutManager(2,
                    StaggeredGridLayoutManager.VERTICAL));
        }
        mNotesRecyclerView.setHasFixedSize(false);
    }

    /**
     * 功能说明：在宫格与列表之间切换，保存偏好并立即生效
     */
    private void toggleLayoutMode() {
        mLayoutMode = mLayoutMode == LAYOUT_GRID ? LAYOUT_LIST : LAYOUT_GRID;
        PreferenceManager.getDefaultSharedPreferences(this).edit()
                .putInt(PREF_LAYOUT_MODE, mLayoutMode).apply();
        applyLayoutMode();
        mNotesRecyclerView.scrollToPosition(0);
        Toast.makeText(this, mLayoutMode == LAYOUT_LIST ? R.string.layout_list_on
                : R.string.layout_grid_on, Toast.LENGTH_SHORT).show();
    }
    /**
     * 功能说明：根据是否配置了同步账号决定开始同步还是引导去设置；已配置时再按当前同步状态切换“开始/取消”
     */
    private void syncOrCancel() {
        if (!isSyncMode()) {
            // 没有配置同步账号时，引导用户进入设置界面完成配置
            startPreferenceActivity();
            return;
        }
        if (!GTaskSyncService.isSyncing()) {
            GTaskSyncService.startSync(this);
        } else {
            GTaskSyncService.cancelSync(this);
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
                    // 新建文件夹后立刻刷新列表与顶部标签栏，让新文件夹马上可见
                    startAsyncNotesListQuery();
                    refreshFolderTabs();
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
     * 功能说明：注册系统返回回调。targetSdk 35+ 默认启用预测性返回，onBackPressed() 不再被调用，
     * 必须通过 OnBackInvokedDispatcher 才能拿到返回事件，否则在子文件夹里按返回会直接退出应用
     */
    private void registerBackCallback() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mBackCallback = new OnBackInvokedCallback() {
                public void onBackInvoked() {
                    handleBackKey();
                }
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, mBackCallback);
        }
    }

    /**
     * 功能说明：兼容旧版本系统的返回键入口
     */
    @Override
    public void onBackPressed() {
        handleBackKey();
    }

    /**
     * 功能说明：处理返回逻辑：子文件夹/通话记录文件夹状态下返回根目录，根目录状态下退出界面
     */
    private void handleBackKey() {
        switch (mState) {
            case PRIVATE_SPACE:
                // 退出私密空间：回到根目录，隐藏标题栏
                mCurrentFolderId = Notes.ID_ROOT_FOLDER;
                mState = ListEditState.NOTE_LIST;
                startAsyncNotesListQuery();
                mTitleBarContainer.setVisibility(View.GONE);
                refreshFolderTabs();
                break;
            case SUB_FOLDER:
                // 返回根目录：恢复根目录 ID 与状态，重新查询并隐藏标题栏
                mCurrentFolderId = Notes.ID_ROOT_FOLDER;
                mState = ListEditState.NOTE_LIST;
                startAsyncNotesListQuery();
                mTitleBarContainer.setVisibility(View.GONE);
                refreshFolderTabs();
                break;
            case CALL_RECORD_FOLDER:
                // 从通话记录文件夹返回根目录，同时恢复“新建便签”按钮
                mCurrentFolderId = Notes.ID_ROOT_FOLDER;
                mState = ListEditState.NOTE_LIST;
                mAddNewNote.setVisibility(View.VISIBLE);
                mTitleBarContainer.setVisibility(View.GONE);
                startAsyncNotesListQuery();
                refreshFolderTabs();
                break;
            case NOTE_LIST:
                // 已在根目录：注销返回回调后正常退出，交回系统处理
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && mBackCallback != null) {
                    getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(mBackCallback);
                    mBackCallback = null;
                }
                finish();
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

    /**
     * 功能说明：长按文件夹时弹出操作菜单（查看 / 重命名 / 删除），替代原来的上下文菜单
     * @param item 被长按的文件夹数据
     */
    private void showFolderContextDialog(final NoteItemData item) {
        mFocusNoteDataItem = item;
        String[] entries = {
                getString(R.string.menu_folder_view),
                getString(R.string.menu_folder_change_name),
                getString(R.string.menu_folder_delete)
        };
        new AlertDialog.Builder(this)
                .setTitle(item.getSnippet())
                .setItems(entries, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            // 查看：进入文件夹
                            openFolder(item);
                        } else if (which == 1) {
                            // 重命名：复用新建/重命名文件夹对话框
                            showCreateOrModifyFolderDialog(false);
                        } else if (which == 2) {
                            // 删除：先弹确认框防止误删
                            confirmDeleteFolder(item.getId());
                        }
                    }
                })
                .show();
    }

    /**
     * 功能说明：弹出删除文件夹的确认对话框，确认后执行删除
     * @param folderId 要删除的文件夹 ID
     */
    private void confirmDeleteFolder(final long folderId) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.alert_title_delete));
        builder.setIcon(android.R.drawable.ic_dialog_alert);
        builder.setMessage(getString(R.string.alert_message_delete_folder));
        builder.setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                deleteFolder(folderId);
            }
        });
        builder.setNegativeButton(android.R.string.cancel, null);
        builder.show();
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
     * 功能说明：处理选项菜单点击：统一转交给功能菜单的同一套处理逻辑
     * @param item 被点击的菜单项
     * @return true 表示事件已处理
     */
    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.menu_new_note) {
            createNewNote();
            return true;
        }
        return handleFunctionItem(id);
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
     * 内部类：卡片点击监听器
     * 功能：多选模式下点击切换勾选状态；普通模式下根据条目类型打开文件夹或便签
     */
    private class OnNoteCardClickListener implements NotesGridAdapter.OnNoteCardListener {

        /**
         * 功能说明：卡片点击：多选模式切换勾选，普通模式打开文件夹或便签
         * @param position 卡片位置
         * @param item 卡片数据
         */
        public void onNoteClick(int position, NoteItemData item) {
            if (mNotesListAdapter.isInChoiceMode()) {
                // 多选模式下，点击便签等价于切换其勾选状态
                if (item.getType() == Notes.TYPE_NOTE) {
                    mNotesListAdapter.setCheckedItem(position,
                            !mNotesListAdapter.isSelectedItem(position));
                    mModeCallBack.updateMenu();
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
                case PRIVATE_SPACE:
                    // 子文件夹 / 通话记录 / 私密空间里只有便签，点击直接打开编辑界面
                    if (item.getType() == Notes.TYPE_NOTE) {
                        openNode(item);
                    } else {
                        Log.e(TAG, "Wrong note type in " + mState);
                    }
                    break;
                default:
                    break;
            }
        }

        /**
         * 功能说明：卡片长按：便签进入多选并选中，文件夹弹出操作菜单
         * @param position 卡片位置
         * @param item 卡片数据
         */
        public void onNoteLongClick(int position, NoteItemData item) {
            handleNoteLongClick(position, item);
        }
    }

    /**
     * 功能说明：处理卡片长按：长按便签进入多选模式并默认勾选该项，长按文件夹弹出“查看/重命名/删除”菜单
     * @param position 卡片位置
     * @param item 卡片数据
     */
    private void handleNoteLongClick(int position, NoteItemData item) {
        mFocusNoteDataItem = item;
        if (item.getType() == Notes.TYPE_NOTE && !mNotesListAdapter.isInChoiceMode()) {
            // 长按便签：进入多选模式并默认勾选该项，同时给出震动反馈
            if (startActionMode(mModeCallBack) != null) {
                mNotesListAdapter.setCheckedItem(position, true);
                mModeCallBack.updateMenu();
                mNotesRecyclerView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } else {
                Log.e(TAG, "startActionMode fails");
            }
        } else if (item.getType() == Notes.TYPE_FOLDER
                || item.getType() == Notes.TYPE_SYSTEM) {
            // 长按文件夹：弹出“查看/重命名/删除”菜单
            showFolderContextDialog(item);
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
        // 私密空间文件夹不能作为普通便签的移动目标
        if (mPrivateFolderId > 0) {
            selection = "(" + selection + ") AND " + NoteColumns.ID + "<>" + mPrivateFolderId;
        }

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

}
