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

import android.app.Activity;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;

/**
 * 类名：GTaskSyncService
 * 功能：负责在后台执行 Google Tasks 同步的 Android 服务，接收启动/取消同步的请求并向界面广播同步进度
 * 所属模块：net.micode.notes.gtask.remote（Google Tasks 同步通信与调度）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class GTaskSyncService extends Service {
    /** Intent 附加数据中携带同步动作类型的键名 */
    public final static String ACTION_STRING_NAME = "sync_action_type";

    /** 同步动作：开始同步 */
    public final static int ACTION_START_SYNC = 0;

    /** 同步动作：取消同步 */
    public final static int ACTION_CANCEL_SYNC = 1;

    /** 同步动作：无效动作 */
    public final static int ACTION_INVALID = 2;

    /** 同步状态广播的 Action 名称，界面通过监听该广播刷新同步进度 */
    public final static String GTASK_SERVICE_BROADCAST_NAME = "net.micode.notes.gtask.remote.gtask_sync_service";

    /** 广播附加数据中标识“是否正在同步”的键名 */
    public final static String GTASK_SERVICE_BROADCAST_IS_SYNCING = "isSyncing";

    /** 广播附加数据中携带同步进度消息的键名 */
    public final static String GTASK_SERVICE_BROADCAST_PROGRESS_MSG = "progressMsg";

    /** 当前正在运行的同步任务，为 null 表示当前没有同步进行 */
    private static GTaskASyncTask mSyncTask = null;

    /** 最近一次同步进度消息，静态保存以便外部随时查询 */
    private static String mSyncProgress = "";

    /**
     * 功能说明：启动 Google Tasks 同步任务；若已有任务在运行则直接忽略，防止重复同步
     */
    private void startSync() {
        // 仅当没有正在运行的同步任务时才新建任务，避免并发同步
        if (mSyncTask == null) {
            // 创建异步同步任务，并注册同步完成后的回调
            mSyncTask = new GTaskASyncTask(this, new GTaskASyncTask.OnCompleteListener() {
                /**
                 * 功能说明：同步完成后的回调：清空任务引用、广播进度并停止服务
                 */
                public void onComplete() {
                    // 先清空任务引用，再广播空进度消息通知界面，最后停止服务
                    mSyncTask = null;
                    sendBroadcast("");
                    stopSelf();
                }
            });
            sendBroadcast("");
            mSyncTask.execute();
        }
    }

    /**
     * 功能说明：取消当前正在运行的同步任务
     */
    private void cancelSync() {
        // 只有存在同步任务时才需要取消
        if (mSyncTask != null) {
            mSyncTask.cancelSync();
        }
    }

    /**
     * 功能说明：服务创建时重置同步任务引用（Android 服务生命周期回调）
     */
    @Override
    public void onCreate() {
        // 服务重启后视为当前没有同步任务在运行
        mSyncTask = null;
    }

    /**
     * 功能说明：接收外部发来的启动/取消同步命令，解析动作类型后分发处理
     * @param intent 携带同步动作类型参数的意图
     * @param flags 服务启动标志
     * @param startId 本次启动请求的唯一标识
     * @return START_STICKY 表示服务被系统杀死后会自动重建
     */
    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Bundle bundle = intent.getExtras();
        // 从意图附加数据中解析出本次要求的同步动作
        if (bundle != null && bundle.containsKey(ACTION_STRING_NAME)) {
            switch (bundle.getInt(ACTION_STRING_NAME, ACTION_INVALID)) {
                case ACTION_START_SYNC:
                    startSync();
                    break;
                case ACTION_CANCEL_SYNC:
                    cancelSync();
                    break;
                default:
                    // 未知动作类型直接忽略，不做任何处理
                    break;
            }
            // 同步期间返回 STICKY，让系统在服务被回收后尽快重启
            return START_STICKY;
        }
        return super.onStartCommand(intent, flags, startId);
    }

    /**
     * 功能说明：系统内存不足时取消同步，及时释放占用的内存
     */
    @Override
    public void onLowMemory() {
        // 低内存状态下优先保证系统稳定，主动停止同步
        if (mSyncTask != null) {
            mSyncTask.cancelSync();
        }
    }

    /**
     * 功能说明：本服务不提供绑定接口
     * @param intent 绑定意图
     * @return 固定返回 null，表示不支持通过绑定方式使用本服务
     */
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * 功能说明：保存当前进度并广播同步状态，供界面实时刷新
     * @param msg 要广播的进度消息（空串表示同步结束）
     */
    public void sendBroadcast(String msg) {
        // 静态保存进度消息，便于外部随时查询
        mSyncProgress = msg;
        Intent intent = new Intent(GTASK_SERVICE_BROADCAST_NAME);
        // 以“任务引用是否为空”作为是否正在同步的依据
        intent.putExtra(GTASK_SERVICE_BROADCAST_IS_SYNCING, mSyncTask != null);
        intent.putExtra(GTASK_SERVICE_BROADCAST_PROGRESS_MSG, msg);
        sendBroadcast(intent);
    }

    /**
     * 功能说明：供界面调用的静态入口：记录发起同步的界面并启动同步服务
     * @param activity 发起同步的界面（后续登录获取授权令牌时需要用到）
     */
    public static void startSync(Activity activity) {
        // 先把界面上下文交给同步管理器，登录获取令牌时需要用到
        GTaskManager.getInstance().setActivityContext(activity);
        Intent intent = new Intent(activity, GTaskSyncService.class);
        intent.putExtra(GTaskSyncService.ACTION_STRING_NAME, GTaskSyncService.ACTION_START_SYNC);
        activity.startService(intent);
    }

    /**
     * 功能说明：供外部调用的静态入口：向服务发送取消同步的命令
     * @param context 应用上下文
     */
    public static void cancelSync(Context context) {
        Intent intent = new Intent(context, GTaskSyncService.class);
        intent.putExtra(GTaskSyncService.ACTION_STRING_NAME, GTaskSyncService.ACTION_CANCEL_SYNC);
        context.startService(intent);
    }

    /**
     * 功能说明：查询当前是否有同步任务正在运行
     * @return 有同步任务返回 true，否则返回 false
     */
    public static boolean isSyncing() {
        return mSyncTask != null;
    }

    /**
     * 功能说明：获取最近一次同步进度消息
     * @return 进度文本，初始为空字符串
     */
    public static String getProgressString() {
        return mSyncProgress;
    }
}
