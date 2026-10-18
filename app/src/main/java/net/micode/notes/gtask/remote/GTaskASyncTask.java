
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

package net.micode.notes.gtask.remote;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.AsyncTask;

import net.micode.notes.R;
import net.micode.notes.ui.NotesListActivity;
import net.micode.notes.ui.NotesPreferenceActivity;


/**
 * 类名：GTaskASyncTask
 * 功能：异步执行 Google Tasks 同步任务的封装类，在后台线程运行同步流程并实时发布同步进度通知
 * 所属模块：net.micode.notes.gtask.remote（Google Tasks 同步通信与调度）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class GTaskASyncTask extends AsyncTask<Void, String, Integer> {

    /** 同步状态通知使用的固定通知 ID，保证多次进度更新复用同一条通知 */
    private static int GTASK_SYNC_NOTIFICATION_ID = 5234235;

    /**
     * 功能说明：同步完成监听接口，供外部注册以便在同步结束后收到回调
     */
    public interface OnCompleteListener {
        /**
         * 功能说明：同步完成时的回调方法
         */
        void onComplete();
    }

    /** 应用上下文，用于获取通知服务与界面资源 */
    private Context mContext;

    /** 系统通知管理器，负责弹出与更新同步进度通知 */
    private NotificationManager mNotifiManager;

    /** 同步管理器单例，实际执行同步逻辑 */
    private GTaskManager mTaskManager;

    /** 同步完成监听器，由外部在构造时传入 */
    private OnCompleteListener mOnCompleteListener;

    /**
     * 功能说明：构造同步任务：记录上下文与完成监听器，并准备通知服务与同步管理器
     * @param context 应用上下文
     * @param listener 同步完成监听器
     */
    public GTaskASyncTask(Context context, OnCompleteListener listener) {
        mContext = context;
        mOnCompleteListener = listener;
        // 从系统服务中取得通知管理器，用于展示同步进度
        mNotifiManager = (NotificationManager) mContext
                .getSystemService(Context.NOTIFICATION_SERVICE);
        mTaskManager = GTaskManager.getInstance();
    }

    /**
     * 功能说明：请求取消当前同步，供用户在同步过程中随时中断
     */
    public void cancelSync() {
        mTaskManager.cancelSync();
    }

    /**
     * 功能说明：向 AsyncTask 发布一条进度消息，驱动 onProgressUpdate 刷新界面
     * @param message 进度消息文本
     */
    public void publishProgess(String message) {
        publishProgress(new String[] {
            message
        });
    }

// 以下注释块为旧版通知实现（基于已废弃的 API），注释保留仅作历史参考
/*    private void showNotification(int tickerId, String content) {
        Notification notification = new Notification(R.drawable.notification, mContext
                .getString(tickerId), System.currentTimeMillis());
        notification.defaults = Notification.DEFAULT_LIGHTS;
        notification.flags = Notification.FLAG_AUTO_CANCEL;
        PendingIntent pendingIntent;
        if (tickerId != R.string.ticker_success) {
            pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(mContext,
                    NotesPreferenceActivity.class), 0);

        } else {
            pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(mContext,
                    NotesListActivity.class), 0);
        }
        notification.setLatestEventInfo(mContext, mContext.getString(R.string.app_name), content,
                pendingIntent);
        mNotifiManager.notify(GTASK_SYNC_NOTIFICATION_ID, notification);
    }*/
/**
 * 功能说明：根据同步结果状态弹出系统通知，并在用户点击时跳转到对应页面
 * @param tickerId 用于区分同步成功或失败状态的通知标题资源 ID
 * @param content 通知正文内容
 */
private void showNotification(int tickerId, String content) {
    PendingIntent pendingIntent;
    // 非成功状态（同步中/失败）点击通知跳转到同步设置页，方便用户排查配置
    if (tickerId != R.string.ticker_success) {
        pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(mContext,
                NotesPreferenceActivity.class), PendingIntent.FLAG_IMMUTABLE);
    } else {
        // 同步成功时点击通知直接进入便签列表
        pendingIntent = PendingIntent.getActivity(mContext, 0, new Intent(mContext,
                NotesListActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }
    // 用 Builder 构建常驻通知，避免同步过程中通知被用户误清或被系统回收
    Notification.Builder builder = new Notification.Builder(mContext)
            .setAutoCancel(true)
            .setContentTitle(mContext.getString(R.string.app_name))
            .setContentText(content)
            .setContentIntent(pendingIntent)
            .setWhen(System.currentTimeMillis())
            .setOngoing(true);
    Notification notification=builder.getNotification();
    // 使用固定 ID 更新通知，多次进度刷新只保留同一条通知记录
    mNotifiManager.notify(GTASK_SYNC_NOTIFICATION_ID, notification);
}

    /**
     * 功能说明：在后台线程执行同步主流程：先发布登录进度，再把整个同步委托给 GTaskManager
     * @param unused AsyncTask 约定的可变参数，本实现未使用
     * @return 同步结果状态码（成功、网络错误、内部错误或已取消）
     */
    @Override
    protected Integer doInBackground(Void... unused) {
        // 同步开始先向用户提示“正在登录”
        publishProgess(mContext.getString(R.string.sync_progress_login, NotesPreferenceActivity
                .getSyncAccountName(mContext)));
        return mTaskManager.sync(mContext, this);
    }

    /**
     * 功能说明：在主线程接收后台发布的进度并刷新通知；宿主为同步服务时再转发一次广播
     * @param progress 进度消息数组，progress[0] 为最新进度文本
     */
    @Override
    protected void onProgressUpdate(String... progress) {
        showNotification(R.string.ticker_syncing, progress[0]);
        // 若由后台同步服务启动本任务，需要广播进度供界面监听刷新
        if (mContext instanceof GTaskSyncService) {
            ((GTaskSyncService) mContext).sendBroadcast(progress[0]);
        }
    }

    /**
     * 功能说明：同步结束后的主线程回调：按结果状态码弹出对应通知，并异步回调完成监听器
     * @param result 同步结果状态码，取值见 GTaskManager 的 STATE_* 常量
     */
    @Override
    protected void onPostExecute(Integer result) {
        // 成功时弹出成功通知，并额外记录本次同步完成时间
        if (result == GTaskManager.STATE_SUCCESS) {
            showNotification(R.string.ticker_success, mContext.getString(
                    R.string.success_sync_account, mTaskManager.getSyncAccount()));
            NotesPreferenceActivity.setLastSyncTime(mContext, System.currentTimeMillis());
        } else if (result == GTaskManager.STATE_NETWORK_ERROR) {
            // 网络错误与内部错误、用户取消分别提示对应的失败文案
            showNotification(R.string.ticker_fail, mContext.getString(R.string.error_sync_network));
        } else if (result == GTaskManager.STATE_INTERNAL_ERROR) {
            showNotification(R.string.ticker_fail, mContext.getString(R.string.error_sync_internal));
        } else if (result == GTaskManager.STATE_SYNC_CANCELLED) {
            showNotification(R.string.ticker_cancel, mContext
                    .getString(R.string.error_sync_cancelled));
        }
        // 同步结束回调完成监听器；新开线程执行，避免阻塞主线程
        if (mOnCompleteListener != null) {
            new Thread(new Runnable() {

                /**
                 * 功能说明：在新线程中回调同步完成监听器
                 */
                public void run() {
                    mOnCompleteListener.onComplete();
                }
            }).start();
        }
    }
}
