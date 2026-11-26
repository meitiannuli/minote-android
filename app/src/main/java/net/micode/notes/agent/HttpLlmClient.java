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

package net.micode.notes.agent;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * 类名：HttpLlmClient
 * 功能：OpenAI 兼容的模型客户端：把会话与工具 Schema 发给 /chat/completions，解析文本回复与工具调用。
 * 自然语言理解完全由模型完成，本类只负责传输与解析
 * 所属模块：net.micode.notes.agent（Agent 模块）
 */
public class HttpLlmClient implements LlmClient {
    /** 连接超时 */
    private static final int CONNECT_TIMEOUT = 10000;

    /** 读取超时；工具调用场景下模型可能需要较长时间 */
    private static final int READ_TIMEOUT = 60000;

    /** 配置对象 */
    private final Config mConfig;

    /**
     * 功能说明：构造客户端
     * @param config 模型配置
     */
    public HttpLlmClient(Config config) {
        mConfig = config;
    }

    /**
     * 类名：Config
     * 功能：模型配置的读写；Key 只存本机 SharedPreferences，不写日志
     */
    public static class Config {
        /** 偏好文件名 */
        private static final String PREFS = "agent_llm_config";
        /** API 地址 */
        private static final String KEY_BASE_URL = "base_url";
        /** API Key */
        private static final String KEY_API_KEY = "api_key";
        /** 模型名 */
        private static final String KEY_MODEL = "model";

        /** API 地址，例如 https://api.deepseek.com/v1 */
        public String baseUrl = "";
        /** API Key */
        public String apiKey = "";
        /** 模型名，例如 deepseek-chat */
        public String model = "";

        /**
         * 功能说明：从偏好设置读取配置
         * @param context 上下文
         * @return 配置对象
         */
        public static Config load(Context context) {
            SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            Config config = new Config();
            config.baseUrl = prefs.getString(KEY_BASE_URL, "");
            config.apiKey = prefs.getString(KEY_API_KEY, "");
            config.model = prefs.getString(KEY_MODEL, "");
            return config;
        }

        /**
         * 功能说明：保存配置
         * @param context 上下文
         */
        public void save(Context context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(KEY_BASE_URL, baseUrl)
                    .putString(KEY_API_KEY, apiKey)
                    .putString(KEY_MODEL, model)
                    .apply();
        }

        /**
         * 功能说明：判断配置是否完整
         * @return true 表示三项都填写了
         */
        public boolean isComplete() {
            return !TextUtils.isEmpty(baseUrl) && !TextUtils.isEmpty(apiKey)
                    && !TextUtils.isEmpty(model);
        }
    }

    /**
     * 功能说明：发起一轮对话
     * @param history 会话消息
     * @param toolsJson 工具 Schema 数组
     * @return 助手消息，可能携带工具调用
     * @throws Exception 网络或解析失败
     */
    public AgentMessage chat(List<AgentMessage> history, String toolsJson) throws Exception {
        JSONObject body = new JSONObject();
        body.put("model", mConfig.model);
        body.put("messages", buildMessages(history));
        if (toolsJson != null && toolsJson.trim().length() > 2) {
            body.put("tools", new JSONArray(toolsJson));
            body.put("tool_choice", "auto");
        }
        body.put("temperature", 0.3);

        String url = mConfig.baseUrl.trim();
        if (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        // 没写协议时默认 https
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        // 公网地址强制走 https：应用只允许本机明文，http 会被系统直接拦截
        if (url.startsWith("http://")) {
            String rest = url.substring("http://".length());
            String host = rest.split("/")[0];
            if (!host.startsWith("127.0.0.1") && !host.startsWith("localhost")
                    && !host.startsWith("10.0.2.2")) {
                url = "https://" + rest;
            }
        }
        // 允许直接填完整端点（如 .../openai），否则按 OpenAI 约定补 /chat/completions
        if (!url.endsWith("/chat/completions") && !url.endsWith("/openai")) {
            url = url + "/chat/completions";
        }

        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(CONNECT_TIMEOUT);
        connection.setReadTimeout(READ_TIMEOUT);
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + mConfig.apiKey);

        OutputStream output = connection.getOutputStream();
        output.write(body.toString().getBytes("UTF-8"));
        output.flush();
        output.close();

        int code = connection.getResponseCode();
        InputStream input = code >= 200 && code < 300 ? connection.getInputStream()
                : connection.getErrorStream();
        String response = readAll(input);
        if (code < 200 || code >= 300) {
            throw new IOException("HTTP " + code + " " + response);
        }
        return parseResponse(response);
    }

    /**
     * 功能说明：把会话消息转成 API 需要的 JSON 数组
     * @param history 会话消息
     * @return JSON 数组
     * @throws Exception 拼装失败
     */
    private JSONArray buildMessages(List<AgentMessage> history) throws Exception {
        JSONArray array = new JSONArray();
        for (AgentMessage message : history) {
            JSONObject item = new JSONObject();
            item.put("role", message.role);
            if (AgentMessage.ROLE_TOOL.equals(message.role)) {
                item.put("tool_call_id", message.toolCallId);
                item.put("content", message.content == null ? "" : message.content);
            } else if (AgentMessage.ROLE_ASSISTANT.equals(message.role)
                    && !message.toolCalls.isEmpty()) {
                item.put("content", message.content == null ? "" : message.content);
                JSONArray calls = new JSONArray();
                for (AgentMessage.ToolCall call : message.toolCalls) {
                    JSONObject wrapper = new JSONObject();
                    wrapper.put("id", call.id);
                    wrapper.put("type", "function");
                    JSONObject function = new JSONObject();
                    function.put("name", call.name);
                    function.put("arguments", call.arguments);
                    wrapper.put("function", function);
                    calls.put(wrapper);
                }
                item.put("tool_calls", calls);
            } else {
                item.put("content", message.content == null ? "" : message.content);
            }
            array.put(item);
        }
        return array;
    }

    /**
     * 功能说明：解析模型响应，提取文本与工具调用
     * @param response 响应正文
     * @return 助手消息
     * @throws Exception 结构不符合预期
     */
    private AgentMessage parseResponse(String response) throws Exception {
        JSONObject root = new JSONObject(response);
        JSONArray choices = root.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new IOException("Empty choices: " + response);
        }
        JSONObject message = choices.getJSONObject(0).optJSONObject("message");
        if (message == null) {
            throw new IOException("No message in response");
        }
        AgentMessage reply = new AgentMessage();
        reply.role = AgentMessage.ROLE_ASSISTANT;
        reply.content = message.optString("content", "");
        JSONArray calls = message.optJSONArray("tool_calls");
        if (calls != null) {
            for (int i = 0; i < calls.length(); i++) {
                JSONObject callJson = calls.getJSONObject(i);
                JSONObject function = callJson.optJSONObject("function");
                if (function == null) {
                    continue;
                }
                AgentMessage.ToolCall call = new AgentMessage.ToolCall();
                call.id = callJson.optString("id", "call_" + i);
                call.name = function.optString("name");
                call.arguments = function.optString("arguments", "{}");
                reply.toolCalls.add(call);
            }
        }
        return reply;
    }

    /**
     * 功能说明：读取输入流全部内容
     * @param input 输入流
     * @return 文本
     * @throws IOException 读取失败
     */
    private String readAll(InputStream input) throws IOException {
        if (input == null) {
            return "";
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int read;
        try {
            while ((read = input.read(chunk)) != -1) {
                buffer.write(chunk, 0, read);
            }
        } finally {
            input.close();
        }
        return new String(buffer.toByteArray(), "UTF-8");
    }
}
