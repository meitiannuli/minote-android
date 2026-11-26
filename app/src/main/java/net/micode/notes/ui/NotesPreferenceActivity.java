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

import android.accounts.Account;
import android.accounts.AccountManager;
import android.app.ActionBar;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.remote.GTaskSyncService;


/**
 * 类名：NotesPreferenceActivity
 * 功能：便签应用的设置界面，负责同步账号的添加、更换与移除以及手动同步操作
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class NotesPreferenceActivity extends PreferenceActivity {
    /** 保存便签偏好设置的 SharedPreferences 文件名 */
    public static final String PREFERENCE_NAME = "notes_preferences";

    /** 偏好文件中保存同步账号名称的键 */
    public static final String PREFERENCE_SYNC_ACCOUNT_NAME = "pref_key_account_name";

    /** 偏好文件中保存最近一次同步时间戳的键 */
    public static final String PREFERENCE_LAST_SYNC_TIME = "pref_last_sync_time";

    /** 偏好文件中随机背景色开关的键 */
    public static final String PREFERENCE_SET_BG_COLOR_KEY = "pref_key_bg_random_appear";

    /** 偏好布局文件中账号分组节点的键，用于查找账号分组控件 */
    private static final String PREFERENCE_SYNC_ACCOUNT_KEY = "pref_sync_account_key";

    /** 跳转系统添加账号页面时用于过滤账号类型的参数键 */
    private static final String AUTHORITIES_FILTER_KEY = "authorities";

    /** 账号分组控件，用于动态添加账号条目 */
    private PreferenceCategory mAccountCategory;

    /** 接收 GTask 同步服务进度广播的接收器 */
    private GTaskReceiver mReceiver;

    /** 接收器是否已成功注册，销毁时据此决定是否注销 */
    private boolean mReceiverRegistered;

    /** 进入选择账号对话框前系统中已有的 Google 账号列表 */
    private Account[] mOriAccounts;

    /** 标记用户是否在系统添加账号页面新添加了账号 */
    private boolean mHasAddedAccount;

    /**
     * 功能说明：初始化设置界面：加载偏好布局、注册同步广播接收器，并在列表顶部添加带应用图标的头部视图
     * @param icicle 上次保存的界面状态
     */
    @Override
    protected void onCreate(Bundle icicle) {
        super.onCreate(icicle);

        // 从 XML 资源文件加载偏好设置项
        addPreferencesFromResource(R.xml.preferences);
        // 找到账号分组控件，后续动态填充账号条目
        mAccountCategory = (PreferenceCategory) findPreference(PREFERENCE_SYNC_ACCOUNT_KEY);
        mReceiver = new GTaskReceiver();
        IntentFilter filter = new IntentFilter();
        // 只监听 GTask 同步服务的状态广播
        filter.addAction(GTaskSyncService.GTASK_SERVICE_BROADCAST_NAME);
        // 注册接收器，实时刷新同步进度显示；Android 13 起必须声明是否对外导出
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(mReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(mReceiver, filter);
        }
        mReceiverRegistered = true;

        // 初始化为空，表示尚未记录原始账号列表
        mOriAccounts = null;
        // 加载带应用图标的头部视图并添加到设置列表顶部
        View header = LayoutInflater.from(this).inflate(R.layout.settings_header, null);
        // 标题栏上的返回按钮：直接关闭设置页
        header.findViewById(R.id.btn_settings_back).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        // 头部不参与点击，避免出现列表选中态
        getListView().addHeaderView(header, null, false);
    }

    /**
     * 功能说明：界面恢复可见时检查用户是否在系统页面新增了 Google 账号，若有则自动设为同步账号，并刷新界面
     */
    @Override
    protected void onResume() {
        super.onResume();

        // need to set sync account automatically if user has added a new
        // account
        // 用户新增账号后，自动把新账号设为同步账号
        if (mHasAddedAccount) {
            // 重新读取当前系统中的 Google 账号列表
            Account[] accounts = getGoogleAccounts();
            // 通过数量对比快速判断是否新增了账号，旧列表为空时无法对比
            if (mOriAccounts != null && accounts.length > mOriAccounts.length) {
                // 遍历新列表，逐个找出新添加的账号
                for (Account accountNew : accounts) {
                    // 标记该账号是否已存在于旧列表中
                    boolean found = false;
                    for (Account accountOld : mOriAccounts) {
                        // 按账号名称逐一比对
                        if (TextUtils.equals(accountOld.name, accountNew.name)) {
                            found = true;
                            break;
                        }
                    }
                    // 找到新账号后立即设为同步账号，并停止查找
                    if (!found) {
                        setSyncAccount(accountNew.name);
                        break;
                    }
                }
            }
        }

        // 刷新账号条目与同步按钮状态
        refreshUI();
    }

    /**
     * 功能说明：销毁界面前注销同步广播接收器，避免内存泄漏
     */
    @Override
    protected void onDestroy() {
        // 接收器已注册才需要注销，避免重复注销抛异常
        if (mReceiverRegistered) {
            unregisterReceiver(mReceiver);
            mReceiverRegistered = false;
        }
        super.onDestroy();
    }

    /**
     * 功能说明：加载账号分组：展示当前同步账号，并设置点击账号条目后的处理逻辑
     */
    private void loadAccountPreference() {
        // 先清空旧条目，防止刷新时重复添加
        mAccountCategory.removeAll();

        // 动态创建账号条目，展示当前同步账号
        Preference accountPref = new Preference(this);
        final String defaultAccount = getSyncAccountName(this);
        accountPref.setTitle(getString(R.string.preferences_account_title));
        accountPref.setSummary(getString(R.string.preferences_account_summary));
        accountPref.setOnPreferenceClickListener(new OnPreferenceClickListener() {
            public boolean onPreferenceClick(Preference preference) {
                // 同步进行中不允许更换账号
                if (!GTaskSyncService.isSyncing()) {
                    if (TextUtils.isEmpty(defaultAccount)) {
                        // the first time to set account
                        // 尚未设置账号，直接弹出账号选择对话框
                        showSelectAccountAlertDialog();
                    } else {
                        // if the account has already been set, we need to promp
                        // user about the risk
                        // 已设置过账号，先弹出更换/移除确认对话框
                        showChangeAccountConfirmAlertDialog();
                    }
                } else {
                    // 正在同步时提示用户暂时不能更换账号
                    Toast.makeText(NotesPreferenceActivity.this,
                            R.string.preferences_toast_cannot_change_account, Toast.LENGTH_SHORT)
                            .show();
                }
                // 已消费点击事件，返回 true 阻止默认行为
                return true;
            }
        });

        // 把账号条目加入分组展示
        mAccountCategory.addPreference(accountPref);
    }

    /**
     * 功能说明：根据同步状态刷新同步按钮的文字与点击行为，并更新最近同步时间的显示
     */
    private void loadSyncButton() {
        // 获取同步按钮与同步状态文本控件
        Button syncButton = (Button) findViewById(R.id.preference_sync_button);
        TextView lastSyncTimeView = (TextView) findViewById(R.id.prefenerece_sync_status_textview);

        // set button state
        // 根据是否正在同步切换按钮的文字与行为
        if (GTaskSyncService.isSyncing()) {
            // 正在同步时按钮显示"取消同步"，点击后取消当前同步任务
            syncButton.setText(getString(R.string.preferences_button_sync_cancel));
            syncButton.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    GTaskSyncService.cancelSync(NotesPreferenceActivity.this);
                }
            });
        } else {
            // 空闲时按钮显示"立即同步"，点击后发起手动同步
            syncButton.setText(getString(R.string.preferences_button_sync_immediately));
            syncButton.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    GTaskSyncService.startSync(NotesPreferenceActivity.this);
                }
            });
        }
        // 未设置同步账号时禁用按钮，避免发起无效同步
        syncButton.setEnabled(!TextUtils.isEmpty(getSyncAccountName(this)));

        // set last sync time
        if (GTaskSyncService.isSyncing()) {
            // 同步进行中实时显示进度文本
            lastSyncTimeView.setText(GTaskSyncService.getProgressString());
            lastSyncTimeView.setVisibility(View.VISIBLE);
        } else {
            // 同步结束后读取最近一次同步完成的时间
            long lastSyncTime = getLastSyncTime(this);
            if (lastSyncTime != 0) {
                // 有同步记录时按格式显示完成时间
                lastSyncTimeView.setText(getString(R.string.preferences_last_sync_time,
                        DateFormat.format(getString(R.string.preferences_last_sync_time_format),
                                lastSyncTime)));
                lastSyncTimeView.setVisibility(View.VISIBLE);
            } else {
                // 从未同步过则隐藏时间文本
                lastSyncTimeView.setVisibility(View.GONE);
            }
        }
    }

    /**
     * 功能说明：刷新整个设置界面的 UI，包括账号条目与同步按钮
     */
    private void refreshUI() {
        // 刷新账号分组条目
        loadAccountPreference();
        // 刷新同步按钮与同步时间
        loadSyncButton();
    }

    /**
     * 功能说明：弹出选择同步账号的对话框，列出系统现有 Google 账号供选择，并提供添加新账号的入口
     */
    private void showSelectAccountAlertDialog() {
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);

        // 使用自定义布局作为对话框标题（包含标题与副标题两行文字）
        View titleView = LayoutInflater.from(this).inflate(R.layout.account_dialog_title, null);
        TextView titleTextView = (TextView) titleView.findViewById(R.id.account_dialog_title);
        titleTextView.setText(getString(R.string.preferences_dialog_select_account_title));
        TextView subtitleTextView = (TextView) titleView.findViewById(R.id.account_dialog_subtitle);
        subtitleTextView.setText(getString(R.string.preferences_dialog_select_account_tips));

        dialogBuilder.setCustomTitle(titleView);
        // 正按钮仅作占位，避免出现默认样式的确定按钮
        dialogBuilder.setPositiveButton(null, null);

        // 读取系统现有 Google 账号与当前同步账号
        Account[] accounts = getGoogleAccounts();
        String defAccount = getSyncAccountName(this);

        // 记录进入对话框时的账号列表，供 onResume 检测新增账号
        mOriAccounts = accounts;
        // 重置新增标记，仅当用户主动进入添加账号流程后才置为 true
        mHasAddedAccount = false;

        if (accounts.length > 0) {
            // 有账号时生成单选列表供用户选择
            CharSequence[] items = new CharSequence[accounts.length];
            final CharSequence[] itemMapping = items;
            // 当前同步账号在列表中的选中位置，-1 表示未设置
            int checkedItem = -1;
            int index = 0;
            for (Account account : accounts) {
                // 当前同步账号默认勾选
                if (TextUtils.equals(account.name, defAccount)) {
                    checkedItem = index;
                }
                items[index++] = account.name;
            }
            dialogBuilder.setSingleChoiceItems(items, checkedItem,
                    new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface dialog, int which) {
                            // 选中某个账号后立即保存为同步账号
                            setSyncAccount(itemMapping[which].toString());
                            dialog.dismiss();
                            // 刷新账号显示与同步按钮状态
                            refreshUI();
                        }
                    });
        }

        // 对话框底部附加"添加账号"入口
        View addAccountView = LayoutInflater.from(this).inflate(R.layout.add_account_text, null);
        dialogBuilder.setView(addAccountView);

        final AlertDialog dialog = dialogBuilder.show();
        addAccountView.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                // 标记进入添加账号流程，onResume 时据此检测新账号
                mHasAddedAccount = true;
                // 跳转系统添加账号页面
                Intent intent = new Intent("android.settings.ADD_ACCOUNT_SETTINGS");
                // 过滤账号类型，只允许添加 Gmail 账号
                intent.putExtra(AUTHORITIES_FILTER_KEY, new String[] {
                    "gmail-ls"
                });
                // 请求码无实际意义，因为不关心返回结果
                startActivityForResult(intent, -1);
                dialog.dismiss();
            }
        });
    }

    /**
     * 功能说明：已设置同步账号时弹出确认对话框，供用户选择更换账号或移除账号
     */
    private void showChangeAccountConfirmAlertDialog() {
        AlertDialog.Builder dialogBuilder = new AlertDialog.Builder(this);

        // 自定义标题视图：标题显示当前账号，副标题提示更换风险
        View titleView = LayoutInflater.from(this).inflate(R.layout.account_dialog_title, null);
        TextView titleTextView = (TextView) titleView.findViewById(R.id.account_dialog_title);
        titleTextView.setText(getString(R.string.preferences_dialog_change_account_title,
                getSyncAccountName(this)));
        TextView subtitleTextView = (TextView) titleView.findViewById(R.id.account_dialog_subtitle);
        subtitleTextView.setText(getString(R.string.preferences_dialog_change_account_warn_msg));
        dialogBuilder.setCustomTitle(titleView);

        // 菜单项依次为：更换账号、移除账号、取消
        CharSequence[] menuItemArray = new CharSequence[] {
                getString(R.string.preferences_menu_change_account),
                getString(R.string.preferences_menu_remove_account),
                getString(R.string.preferences_menu_cancel)
        };
        dialogBuilder.setItems(menuItemArray, new DialogInterface.OnClickListener() {
            public void onClick(DialogInterface dialog, int which) {
                if (which == 0) {
                    // 选择"更换账号"，弹出账号选择对话框
                    showSelectAccountAlertDialog();
                } else if (which == 1) {
                    // 选择"移除账号"，清除账号配置并刷新界面
                    removeSyncAccount();
                    refreshUI();
                }
                // 选择"取消"时不做任何处理
            }
        });
        // 显示确认对话框
        dialogBuilder.show();
    }

    /**
     * 功能说明：获取设备上登录的所有 Google 账号
     * @return 当前设备上的 Google 账号数组
     */
    private Account[] getGoogleAccounts() {
        AccountManager accountManager = AccountManager.get(this);
        // 按账号类型 com.google 过滤出 Google 账号
        return accountManager.getAccountsByType("com.google");
    }

    /**
     * 功能说明：设置同步账号；账号发生变化时清空同步时间与所有便签的云端同步标记，避免新旧账号数据混淆
     * @param account 要设置的账号名称，传入 null 表示清除账号
     */
    private void setSyncAccount(String account) {
        // 账号未变化时无需任何操作
        if (!getSyncAccountName(this).equals(account)) {
            // 使用应用私有偏好文件保存账号设置
            SharedPreferences settings = getSharedPreferences(PREFERENCE_NAME, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = settings.edit();
            if (account != null) {
                // 保存有效账号名称
                editor.putString(PREFERENCE_SYNC_ACCOUNT_NAME, account);
            } else {
                // 传入 null 时保存空串，表示清除账号
                editor.putString(PREFERENCE_SYNC_ACCOUNT_NAME, "");
            }
            // 立即提交修改，避免数据丢失
            editor.commit();

            // clean up last sync time
            // 账号更换后清空最近同步时间
            setLastSyncTime(this, 0);

            // clean up local gtask related info
            // 数据库清理较耗时，放到后台线程执行，避免阻塞界面
            new Thread(new Runnable() {
                public void run() {
                    ContentValues values = new ContentValues();
                    // 清空云端任务 ID，切断与旧账号云端数据的关联
                    values.put(NoteColumns.GTASK_ID, "");
                    // 重置同步版本号，让便签以全新状态重新同步
                    values.put(NoteColumns.SYNC_ID, 0);
                    // 批量重置所有便签的同步标记
                    getContentResolver().update(Notes.CONTENT_NOTE_URI, values, null, null);
                }
            }).start();

            // 提示用户账号设置成功
            Toast.makeText(NotesPreferenceActivity.this,
                    getString(R.string.preferences_toast_success_set_accout, account),
                    Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * 功能说明：移除已设置的同步账号与同步时间记录，并在后台线程清空所有便签的云端同步标记
     */
    private void removeSyncAccount() {
        SharedPreferences settings = getSharedPreferences(PREFERENCE_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = settings.edit();
        // 偏好中已保存账号键时才移除
        if (settings.contains(PREFERENCE_SYNC_ACCOUNT_NAME)) {
            editor.remove(PREFERENCE_SYNC_ACCOUNT_NAME);
        }
        // 偏好中已保存同步时间键时才移除
        if (settings.contains(PREFERENCE_LAST_SYNC_TIME)) {
            editor.remove(PREFERENCE_LAST_SYNC_TIME);
        }
        // 立即提交修改
        editor.commit();

        // clean up local gtask related info
        // 与 setSyncAccount 相同，在后台线程清空便签的云端同步标记
        new Thread(new Runnable() {
            public void run() {
                ContentValues values = new ContentValues();
                // 清空云端任务 ID，解除与旧账号的关联
                values.put(NoteColumns.GTASK_ID, "");
                // 重置同步版本号
                values.put(NoteColumns.SYNC_ID, 0);
                getContentResolver().update(Notes.CONTENT_NOTE_URI, values, null, null);
            }
        }).start();
    }

    /**
     * 功能说明：读取当前设置的同步账号名称
     * @param context 上下文环境
     * @return 已设置的同步账号名称，未设置时返回空字符串
     */
    public static String getSyncAccountName(Context context) {
        SharedPreferences settings = context.getSharedPreferences(PREFERENCE_NAME,
                Context.MODE_PRIVATE);
        return settings.getString(PREFERENCE_SYNC_ACCOUNT_NAME, "");
    }

    /**
     * 功能说明：保存最近一次同步完成的时间
     * @param context 上下文环境
     * @param time 同步完成的时间戳（毫秒），传 0 表示清除记录
     */
    public static void setLastSyncTime(Context context, long time) {
        SharedPreferences settings = context.getSharedPreferences(PREFERENCE_NAME,
                Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = settings.edit();
        editor.putLong(PREFERENCE_LAST_SYNC_TIME, time);
        editor.commit();
    }

    /**
     * 功能说明：读取最近一次同步完成的时间
     * @param context 上下文环境
     * @return 最近同步的时间戳，从未同步过时返回 0
     */
    public static long getLastSyncTime(Context context) {
        SharedPreferences settings = context.getSharedPreferences(PREFERENCE_NAME,
                Context.MODE_PRIVATE);
        return settings.getLong(PREFERENCE_LAST_SYNC_TIME, 0);
    }

    /**
     * 类名：GTaskReceiver
     * 功能：接收 GTask 同步服务的状态广播，实时刷新设置界面的同步进度显示
     * 所属模块：net.micode.notes.ui（界面层）
     * 来源：小米便签（MiCode/Notes）开源项目
     */
    private class GTaskReceiver extends BroadcastReceiver {

        /**
         * 功能说明：收到同步服务广播后刷新界面，并在同步进行中更新进度文本
         * @param context 接收广播的上下文环境
         * @param intent 携带同步状态与进度消息的广播意图
         */
        @Override
        public void onReceive(Context context, Intent intent) {
            // 同步状态变化后立即刷新按钮与账号条目
            refreshUI();
            // 仅在同步进行中更新进度文本
            if (intent.getBooleanExtra(GTaskSyncService.GTASK_SERVICE_BROADCAST_IS_SYNCING, false)) {
                // 找到同步状态文本控件
                TextView syncStatus = (TextView) findViewById(R.id.prefenerece_sync_status_textview);
                // 显示同步服务广播中的进度消息
                syncStatus.setText(intent
                        .getStringExtra(GTaskSyncService.GTASK_SERVICE_BROADCAST_PROGRESS_MSG));
            }

        }
    }

    /**
     * 功能说明：处理 ActionBar 菜单项点击事件，点击返回键时回到便签列表
     * @param item 被点击的菜单项
     * @return 已处理返回 true，否则返回 false 交由父类处理
     */
    public boolean onOptionsItemSelected(MenuItem item) {
        switch (item.getItemId()) {
            // 点击应用图标返回便签列表
            case android.R.id.home:
                Intent intent = new Intent(this, NotesListActivity.class);
                // 复用任务栈中已有的列表页，避免重复创建
                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
                // 事件已处理
                return true;
            // 其他菜单项交给父类默认处理
            default:
                return false;
        }
    }
}
