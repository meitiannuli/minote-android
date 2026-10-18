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
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnClickListener;
import android.content.DialogInterface.OnDismissListener;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Window;
import android.view.WindowManager;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.tool.DataUtils;

import java.io.IOException;


/**
 * 类名：AlarmAlertActivity
 * 功能：弹出便签提醒对话框并播放闹钟提示音，让用户及时处理到期的便签
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class AlarmAlertActivity extends Activity implements OnClickListener, OnDismissListener {
    /** 触发本次提醒的便签在数据库中的 ID，从 Intent 中解析得到 */
    private long mNoteId;
    /** 便签内容摘要，用于在提醒对话框中展示 */
    private String mSnippet;
    /** 摘要预览的最大长度，超出部分截断并拼接省略提示 */
    private static final int SNIPPET_PREW_MAX_LEN = 60;
    /** 播放闹钟提示音的媒体播放器 */
    MediaPlayer mPlayer;

    /**
     * 功能说明：创建提醒界面：先点亮并保持屏幕，再解析便签数据；便签仍有效则弹出对话框并播放铃声，否则直接结束
     * @param savedInstanceState 上次保存的界面状态（此处未使用）
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 去掉标题栏，使提醒对话框在全屏状态下更醒目
        requestWindowFeature(Window.FEATURE_NO_TITLE);

        final Window win = getWindow();
        // 允许提醒窗口在锁屏状态下显示
        win.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);

        // 屏幕未点亮时添加标志，让系统自动点亮屏幕并保持常亮，确保用户能看到提醒
        if (!isScreenOn()) {
            win.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_ALLOW_LOCK_WHILE_SCREEN_ON
                    | WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR);
        }

        Intent intent = getIntent();

        try {
            // 从 Intent 的 Uri 路径段中解析出便签 ID，并读取其内容摘要
            mNoteId = Long.valueOf(intent.getData().getPathSegments().get(1));
            mSnippet = DataUtils.getSnippetById(this.getContentResolver(), mNoteId);
            // 摘要过长时截断到最大长度，并拼接省略提示语，避免对话框被撑满
            mSnippet = mSnippet.length() > SNIPPET_PREW_MAX_LEN ? mSnippet.substring(0,
                    SNIPPET_PREW_MAX_LEN) + getResources().getString(R.string.notelist_string_info)
                    : mSnippet;
        } catch (IllegalArgumentException e) {
            // 解析失败（如 Uri 格式异常）时打印日志并直接退出，不再展示提醒
            e.printStackTrace();
            return;
        }

        mPlayer = new MediaPlayer();
        // 便签仍然存在且可见时才展示提醒；若已被删除则直接关闭界面
        if (DataUtils.visibleInNoteDatabase(getContentResolver(), mNoteId, Notes.TYPE_NOTE)) {
            showActionDialog();
            playAlarmSound();
        } else {
            finish();
        }
    }

    /**
     * 功能说明：判断当前屏幕是否处于点亮状态
     * @return true 表示屏幕已点亮，false 表示屏幕熄灭
     */
    private boolean isScreenOn() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm.isScreenOn();
    }

    /**
     * 功能说明：读取系统默认闹钟铃声并循环播放，作为便签到期的提示音
     */
    private void playAlarmSound() {
        // 获取系统当前设置的闹钟铃声地址
        Uri url = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);

        // 读取"静音模式影响哪些音频流"的系统设置
        int silentModeStreams = Settings.System.getInt(getContentResolver(),
                Settings.System.MODE_RINGER_STREAMS_AFFECTED, 0);

        // 若系统配置允许静音模式影响闹钟流，则沿用该配置，保证静音状态下铃声同样被静音
        if ((silentModeStreams & (1 << AudioManager.STREAM_ALARM)) != 0) {
            mPlayer.setAudioStreamType(silentModeStreams);
        } else {
            // 否则默认使用闹钟音频流播放
            mPlayer.setAudioStreamType(AudioManager.STREAM_ALARM);
        }
        // 铃声文件可能不存在或播放器状态异常，这里捕获各种异常避免崩溃
        try {
            mPlayer.setDataSource(this, url);
            mPlayer.prepare();
            mPlayer.setLooping(true);
            mPlayer.start();
        } catch (IllegalArgumentException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        } catch (SecurityException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        } catch (IllegalStateException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        } catch (IOException e) {
            // TODO Auto-generated catch block
            e.printStackTrace();
        }
    }

    /**
     * 功能说明：弹出提醒对话框，展示便签摘要，并提供"确定"与"进入便签"两个操作按钮
     */
    private void showActionDialog() {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this);
        // 对话框标题使用应用名
        dialog.setTitle(R.string.app_name);
        // 正文展示便签摘要，让用户快速了解提醒内容
        dialog.setMessage(mSnippet);
        // "确定"按钮仅关闭对话框，收尾工作统一在 onDismiss 中处理
        dialog.setPositiveButton(R.string.notealert_ok, this);
        // 只有屏幕点亮时才提供"进入便签"按钮，避免锁屏状态下误触进入编辑
        if (isScreenOn()) {
            dialog.setNegativeButton(R.string.notealert_enter, this);
        }
        // 注册对话框关闭监听，用户关闭对话框后停止铃声并结束本界面
        dialog.show().setOnDismissListener(this);
    }

    /**
     * 功能说明：处理提醒对话框按钮的点击事件
     * @param dialog 被点击的对话框
     * @param which 被点击按钮的类型标识（正按钮 / 负按钮）
     */
    public void onClick(DialogInterface dialog, int which) {
        switch (which) {
            // "进入便签"按钮：跳转到编辑界面查看并编辑这条便签
            case DialogInterface.BUTTON_NEGATIVE:
                Intent intent = new Intent(this, NoteEditActivity.class);
                // 以查看模式打开便签
                intent.setAction(Intent.ACTION_VIEW);
                // 携带便签 ID，供编辑界面加载对应便签
                intent.putExtra(Intent.EXTRA_UID, mNoteId);
                startActivity(intent);
                break;
            // "确定"按钮无需额外处理，对话框关闭时统一停止铃声并退出
            default:
                break;
        }
    }

    /**
     * 功能说明：提醒对话框消失后的回调，停止播放铃声并结束当前界面
     * @param dialog 被关闭的对话框
     */
    public void onDismiss(DialogInterface dialog) {
        // 对话框消失即视为用户已处理提醒，停止铃声避免持续打扰
        stopAlarmSound();
        // 关闭提醒界面，防止页面残留
        finish();
    }

    /**
     * 功能说明：停止并释放媒体播放器，结束提示音播放
     */
    private void stopAlarmSound() {
        // 播放器可能已被释放，判空防止空指针
        if (mPlayer != null) {
            // 停止播放
            mPlayer.stop();
            // 释放底层媒体资源
            mPlayer.release();
            // 置空引用，避免重复释放
            mPlayer = null;
        }
    }
}
