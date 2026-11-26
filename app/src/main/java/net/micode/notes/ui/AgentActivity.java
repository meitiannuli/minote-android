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
import android.content.DialogInterface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import net.micode.notes.R;
import net.micode.notes.agent.AgentLoop;
import net.micode.notes.agent.AgentMessage;
import net.micode.notes.agent.HttpLlmClient;
import net.micode.notes.agent.LlmClient;
import net.micode.notes.agent.MockLlmClient;
import net.micode.notes.agent.ToolRegistry;
import net.micode.notes.agent.tools.ListFoldersTool;
import net.micode.notes.agent.tools.SearchNotesTool;

import java.util.ArrayList;
import java.util.List;

/**
 * 类名：AgentActivity
 * 功能：AI 助手会话界面：展示消息流与工具调用，把输入交给 AgentLoop；当前接的是本地演示模型
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class AgentActivity extends Activity implements View.OnClickListener {
    /** 消息容器 */
    private LinearLayout mMessages;

    /** 消息滚动区 */
    private ScrollView mScrollView;

    /** 输入框 */
    private EditText mInput;

    /** 发送按钮 */
    private Button mSend;

    /** Agent 循环 */
    private AgentLoop mLoop;

    /** 模式标签：点击进入模型设置 */
    private TextView mModeLabel;

    /** 模型配置 */
    private HttpLlmClient.Config mConfig;

    /** 未配置模型时的提示条 */
    private TextView mBanner;

    /** 取消标记，供循环线程读取 */
    private volatile boolean mCancelled;

    /** 循环回调：全部在主线程执行 */
    private final AgentLoop.Listener mListener = new AgentLoop.Listener() {
        public void onAssistant(String text) {
            // 模型没有给出任何内容时，给一句兜底提示，避免空白气泡
            addBubble(TextUtils.isEmpty(text) ? getString(R.string.agent_fallback) : text, false);
        }

        public void onTool(String toolName, String summary) {
            addToolCard(toolName, summary);
        }

        public void onError(String message) {
            addBubble(getString(R.string.agent_error, message), false);
        }

        public void onFinished() {
            mCancelled = false;
            mSend.setEnabled(true);
        }

        public boolean isCancelled() {
            return mCancelled;
        }
    };

    /**
     * 功能说明：初始化界面、工具注册表与会话循环
     * @param savedInstanceState 上次保存的状态
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_agent);
        // 微信式聊天背景
        findViewById(R.id.agent_scroll).setBackgroundColor(0xFFEDEDED);

        mMessages = (LinearLayout) findViewById(R.id.agent_messages);
        mScrollView = (ScrollView) findViewById(R.id.agent_scroll);
        mInput = (EditText) findViewById(R.id.agent_input);
        mSend = (Button) findViewById(R.id.btn_agent_send);
        mModeLabel = (TextView) findViewById(R.id.tv_agent_mode);
        mBanner = (TextView) findViewById(R.id.tv_agent_banner);
        mBanner.setOnClickListener(this);
        findViewById(R.id.btn_agent_back).setOnClickListener(this);
        mSend.setOnClickListener(this);
        // 点输入区任何位置都主动唤起键盘，避免个别机型点了不弹
        findViewById(R.id.agent_input_bar).setOnClickListener(this);
        mInput.setOnClickListener(this);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        // 点击模式标签可以配置模型
        mModeLabel.setOnClickListener(this);

        setupLoop();

        addBubble(getString(R.string.agent_intro), false);
    }

    /**
     * 功能说明：按当前配置创建模型客户端与工具注册表；配置完整时用真实模型，否则退回本地演示
     */
    private void setupLoop() {
        mConfig = HttpLlmClient.Config.load(this);
        ToolRegistry registry = new ToolRegistry();
        registry.register(new ListFoldersTool(this));
        registry.register(new SearchNotesTool(this));
        LlmClient client = mConfig.isComplete() ? new HttpLlmClient(mConfig)
                : new MockLlmClient();
        mLoop = new AgentLoop(client, registry);
        mModeLabel.setText(mConfig.isComplete() ? R.string.agent_real_mode
                : R.string.agent_demo_mode);
        // 未配置模型时显示提示条，点击可直接打开配置
        mBanner.setVisibility(mConfig.isComplete() ? View.GONE : View.VISIBLE);
    }

    /**
     * 功能说明：弹出模型配置对话框：API 地址、Key、模型名
     */
    private void showConfigDialog() {
        final int padding = dp(20);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(padding, dp(8), padding, 0);

        final EditText baseUrl = buildConfigInput(container, R.string.agent_base_url_hint,
                mConfig == null ? "" : mConfig.baseUrl, false);
        // 真机上 127.0.0.1 不可用，这里给一行说明
        TextView urlHint = new TextView(this);
        urlHint.setText(R.string.agent_url_hint);
        urlHint.setTextSize(11);
        urlHint.setTextColor(0xFF9E9E9E);
        container.addView(urlHint);
        final EditText apiKey = buildConfigInput(container, R.string.agent_api_key_hint,
                mConfig == null ? "" : mConfig.apiKey, true);
        final EditText model = buildConfigInput(container, R.string.agent_model_hint,
                mConfig == null ? "" : mConfig.model, false);

        new AlertDialog.Builder(this)
                .setTitle(R.string.agent_settings_title)
                .setView(container)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        HttpLlmClient.Config config = new HttpLlmClient.Config();
                        config.baseUrl = baseUrl.getText().toString().trim();
                        config.apiKey = apiKey.getText().toString().trim();
                        config.model = model.getText().toString().trim();
                        config.save(AgentActivity.this);
                        setupLoop();
                        Toast.makeText(AgentActivity.this, R.string.agent_saved,
                                Toast.LENGTH_SHORT).show();
                    }
                })
                .setNeutralButton(R.string.agent_test, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        HttpLlmClient.Config config = new HttpLlmClient.Config();
                        config.baseUrl = baseUrl.getText().toString().trim();
                        config.apiKey = apiKey.getText().toString().trim();
                        config.model = model.getText().toString().trim();
                        config.save(AgentActivity.this);
                        setupLoop();
                        testConnection(config);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * 功能说明：主动唤起软键盘；个别机型点输入框不会自动弹，这里补一次显式调用
     */
    private void showKeyboard() {
        mInput.requestFocus();
        mInput.postDelayed(new Runnable() {
            public void run() {
                InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(mInput, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        }, 100);
    }

    /**
     * 功能说明：用当前填写的配置发一次最小请求，验证地址与 Key 是否可用
     * @param config 待测试的配置
     */
    private void testConnection(final HttpLlmClient.Config config) {
        if (!config.isComplete()) {
            Toast.makeText(this, R.string.agent_not_configured, Toast.LENGTH_SHORT).show();
            return;
        }
        // 127.0.0.1 / localhost 指向手机本机，真机上一定连不上，直接给出可读的提示
        String lowerUrl = config.baseUrl.toLowerCase();
        if (lowerUrl.contains("127.0.0.1") || lowerUrl.contains("localhost")) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.agent_test)
                    .setMessage(R.string.agent_localhost_error)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
            return;
        }
        Toast.makeText(this, R.string.agent_test_running, Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                String error = null;
                try {
                    HttpLlmClient client = new HttpLlmClient(config);
                    List<AgentMessage> history = new ArrayList<AgentMessage>();
                    history.add(AgentMessage.user("ping"));
                    client.chat(history, null);
                } catch (Exception e) {
                    error = e.getMessage() == null ? e.toString() : e.getMessage();
                }
                final String message = error;
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (message == null) {
                            Toast.makeText(AgentActivity.this, R.string.agent_test_ok,
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            new AlertDialog.Builder(AgentActivity.this)
                                    .setTitle(R.string.agent_test)
                                    .setMessage(getString(R.string.agent_test_failed, message))
                                    .setPositiveButton(android.R.string.ok, null)
                                    .show();
                        }
                    }
                });
            }
        }).start();
    }
    /**
     * 功能说明：在配置对话框里追加一个输入框
     * @param container 容器
     * @param hintRes 提示文案
     * @param value 初始值
     * @param password 是否按密码显示
     * @return 输入框
     */
    private EditText buildConfigInput(LinearLayout container, int hintRes, String value,
            boolean password) {
        EditText input = new EditText(this);
        input.setHint(hintRes);
        input.setText(value);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT
                | (password ? InputType.TYPE_TEXT_VARIATION_PASSWORD : 0));
        container.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return input;
    }

    /**
     * 功能说明：处理返回与发送按钮
     * @param v 被点击的视图
     */
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btn_agent_back) {
            finish();
        } else if (id == R.id.btn_agent_send) {
            send();
        } else if (id == R.id.tv_agent_mode) {
            showConfigDialog();
        } else if (id == R.id.tv_agent_banner) {
            showConfigDialog();
        } else if (id == R.id.agent_input_bar || id == R.id.agent_input) {
            showKeyboard();
        }
    }

    /**
     * 功能说明：把输入交给 Agent 循环，并暂时禁用发送按钮
     */
    private void send() {
        String text = mInput.getText().toString().trim();
        if (TextUtils.isEmpty(text)) {
            return;
        }
        mInput.setText("");
        addBubble(text, true);
        mSend.setEnabled(false);
        mLoop.run(text, mListener);
    }

    /**
     * 功能说明：界面销毁时取消仍在运行的循环
     */
    @Override
    protected void onDestroy() {
        mCancelled = true;
        if (mLoop != null) {
            mLoop.cancel();
        }
        super.onDestroy();
    }

    /**
     * 功能说明：追加一条微信式消息行：左/右对齐的气泡 + 头像框
     * @param text 文本
     * @param fromUser 是否用户消息
     */
    private void addBubble(String text, boolean fromUser) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(fromUser ? Gravity.END : Gravity.START);
        row.setPadding(0, dp(6), 0, dp(6));

        // 头像：智能体用鲸鱼娘，用户用灰色人形，外面加白色圆角框
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(fromUser ? R.drawable.ic_chat_user : R.drawable.ic_agent_avatar);
        avatar.setScaleType(ImageView.ScaleType.FIT_CENTER);
        avatar.setPadding(dp(3), dp(3), dp(3), dp(3));
        GradientDrawable avatarBackground = new GradientDrawable();
        avatarBackground.setColor(0xFFFFFFFF);
        avatarBackground.setCornerRadius(dp(8));
        avatar.setBackground(avatarBackground);
        LinearLayout.LayoutParams avatarParams =
                new LinearLayout.LayoutParams(dp(42), dp(42));
        if (fromUser) {
            avatarParams.leftMargin = dp(8);
        } else {
            avatarParams.rightMargin = dp(8);
        }

        // 气泡：左边白色、右边微信绿，宽度不超过屏幕的 68%
        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextSize(15.5f);
        bubble.setTextColor(0xFF111111);
        bubble.setLineSpacing(dp(2), 1f);
        bubble.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable bubbleBackground = new GradientDrawable();
        bubbleBackground.setColor(fromUser ? 0xFF95EC69 : 0xFFFFFFFF);
        bubbleBackground.setCornerRadius(dp(8));
        bubble.setBackground(bubbleBackground);
        bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.68f));

        LinearLayout.LayoutParams bubbleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (fromUser) {
            row.addView(bubble, bubbleParams);
            row.addView(avatar, avatarParams);
        } else {
            row.addView(avatar, avatarParams);
            row.addView(bubble, bubbleParams);
        }
        mMessages.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        scrollToBottom();
    }

    /**
     * 功能说明：追加一条系统样式提示（居中灰字），用于展示工具调用
     * @param toolName 工具名
     * @param summary 摘要
     */
    private void addToolCard(String toolName, String summary) {
        TextView card = new TextView(this);
        // 工具名转成中文展示，避免界面上出现英文标识
        String displayName = toolName;
        if ("list_folders".equals(toolName)) {
            displayName = getString(R.string.agent_tool_list_folders);
        } else if ("search_notes".equals(toolName)) {
            displayName = getString(R.string.agent_tool_search_notes);
        }
        card.setText(getString(R.string.agent_tool_card, displayName, summary));
        card.setTextSize(12);
        card.setTextColor(0xFFA0A0A0);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(24), dp(6), dp(24), dp(6));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(2);
        mMessages.addView(card, params);
        scrollToBottom();
    }

    /**
     * 功能说明：滚动到最新消息
     */
    private void scrollToBottom() {
        mScrollView.post(new Runnable() {
            public void run() {
                mScrollView.fullScroll(View.FOCUS_DOWN);
            }
        });
    }

    /**
     * 功能说明：dp 转像素
     * @param value dp 值
     * @return 像素值
     */
    private int dp(int value) {
        return Math.round(getResources().getDisplayMetrics().density * value);
    }
}
