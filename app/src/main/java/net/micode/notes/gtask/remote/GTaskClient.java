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

import android.accounts.Account;
import android.accounts.AccountManager;
import android.accounts.AccountManagerFuture;
import android.app.Activity;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Log;

import net.micode.notes.gtask.data.Node;
import net.micode.notes.gtask.data.Task;
import net.micode.notes.gtask.data.TaskList;
import net.micode.notes.gtask.exception.ActionFailureException;
import net.micode.notes.gtask.exception.NetworkFailureException;
import net.micode.notes.tool.GTaskStringUtils;
import net.micode.notes.ui.NotesPreferenceActivity;

import org.apache.http.HttpEntity;
import org.apache.http.HttpResponse;
import org.apache.http.client.ClientProtocolException;
import org.apache.http.client.entity.UrlEncodedFormEntity;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.cookie.Cookie;
import org.apache.http.impl.client.BasicCookieStore;
import org.apache.http.impl.client.DefaultHttpClient;
import org.apache.http.message.BasicNameValuePair;
import org.apache.http.params.BasicHttpParams;
import org.apache.http.params.HttpConnectionParams;
import org.apache.http.params.HttpParams;
import org.apache.http.params.HttpProtocolParams;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.LinkedList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;


/**
 * 类名：GTaskClient
 * 功能：Google Tasks 网络通信客户端（单例），负责账号登录鉴权以及任务的增删改查、移动等全部服务器交互
 * 所属模块：net.micode.notes.gtask.remote（Google Tasks 同步通信与调度）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class GTaskClient {
    /** 日志标签，取类名便于在日志中按类过滤定位 */
    private static final String TAG = GTaskClient.class.getSimpleName();

    /** Google Tasks 服务基础地址，用于拼接企业自定义域名的登录地址 */
    private static final String GTASK_URL = "https://mail.google.com/tasks/";

    /** Google Tasks 查询接口地址（GET 方式） */
    private static final String GTASK_GET_URL = "https://mail.google.com/tasks/ig";

    /** Google Tasks 提交接口地址（POST 方式） */
    private static final String GTASK_POST_URL = "https://mail.google.com/tasks/r/ig";

    /** 客户端单例实例，保证整个应用共享同一个登录会话 */
    private static GTaskClient mInstance = null;

    /** Apache HTTP 客户端，持有会话 Cookie 与连接参数 */
    private DefaultHttpClient mHttpClient;

    /** 当前实际使用的查询接口地址，登录企业域名账号时会被改写 */
    private String mGetUrl;

    /** 当前实际使用的提交接口地址，登录企业域名账号时会被改写 */
    private String mPostUrl;

    /** 服务器返回的客户端协议版本号，所有 POST 请求中必须回传 */
    private long mClientVersion;

    /** 登录状态标记，true 表示当前会话可用 */
    private boolean mLoggedin;

    /** 最近一次登录时间，用于判断会话 Cookie 是否过期 */
    private long mLastLoginTime;

    /** 动作 ID 自增计数器，保证每个提交动作在服务器端唯一可追踪 */
    private int mActionId;

    /** 当前用于同步的 Google 账号 */
    private Account mAccount;

    /** 待批量提交的更新动作队列，攒够数量后统一提交 */
    private JSONArray mUpdateArray;

    /**
     * 功能说明：私有构造方法，初始化各字段为空状态（版本号 -1 表示尚未从服务器获取）
     */
    private GTaskClient() {
        // 全部字段置为初始状态，登录流程中再逐步填充
        mHttpClient = null;
        mGetUrl = GTASK_GET_URL;
        mPostUrl = GTASK_POST_URL;
        mClientVersion = -1;
        mLoggedin = false;
        mLastLoginTime = 0;
        mActionId = 1;
        mAccount = null;
        mUpdateArray = null;
    }

    /**
     * 功能说明：获取客户端单例（懒加载），并保证多线程访问安全
     * @return 全局唯一的 GTaskClient 实例
     */
    public static synchronized GTaskClient getInstance() {
        if (mInstance == null) {
            // 首次访问时才创建实例
            mInstance = new GTaskClient();
        }
        return mInstance;
    }

    /**
     * 功能说明：登录 Google Tasks；5 分钟内直接复用会话，账号切换或会话过期时重新登录，企业域名账号额外走自定义域名登录流程
     * @param activity 用于获取系统账号信息的界面上下文
     * @return 登录成功返回 true，失败返回 false
     */
    public boolean login(Activity activity) {
        // we suppose that the cookie would expire after 5 minutes
        // then we need to re-login
        final long interval = 1000 * 60 * 5;
        if (mLastLoginTime + interval < System.currentTimeMillis()) {
            // 距上次登录已超过 5 分钟，判定会话过期，需要重新登录
            mLoggedin = false;
        }

        // need to re-login after account switch
        if (mLoggedin
                && !TextUtils.equals(getSyncAccount().name, NotesPreferenceActivity
                        .getSyncAccountName(activity))) {
            // 设置中的同步账号与当前会话账号不一致，说明账号已切换
            mLoggedin = false;
        }

        if (mLoggedin) {
            Log.d(TAG, "already logged in");
            return true;
        }

        // 记录本次登录时间，作为会话有效期的起点
        mLastLoginTime = System.currentTimeMillis();
        String authToken = loginGoogleAccount(activity, false);
        if (authToken == null) {
            // 拿不到授权令牌就无法继续登录
            Log.e(TAG, "login google account failed");
            return false;
        }

        // login with custom domain if necessary
        if (!(mAccount.name.toLowerCase().endsWith("gmail.com") || mAccount.name.toLowerCase()
                .endsWith("googlemail.com"))) {
            // 非 gmail 系账号（如企业域名邮箱）需要拼接自定义域名地址
            StringBuilder url = new StringBuilder(GTASK_URL).append("a/");
            int index = mAccount.name.indexOf('@') + 1;
            String suffix = mAccount.name.substring(index);
            url.append(suffix + "/");
            mGetUrl = url.toString() + "ig";
            mPostUrl = url.toString() + "r/ig";

            // 先用自定义域名地址尝试登录
            if (tryToLoginGtask(activity, authToken)) {
                mLoggedin = true;
            }
        }

        // try to login with google official url
        if (!mLoggedin) {
            // 自定义域名失败则回退到 Google 官方地址再试一次
            mGetUrl = GTASK_GET_URL;
            mPostUrl = GTASK_POST_URL;
            if (!tryToLoginGtask(activity, authToken)) {
                return false;
            }
        }

        mLoggedin = true;
        return true;
    }

    /**
     * 功能说明：从系统 AccountManager 中查找与设置一致的 Google 账号，并获取其授权令牌
     * @param activity 用于与 AccountManager 交互的界面上下文
     * @param invalidateToken 为 true 时先作废旧令牌并重新获取
     * @return 成功返回授权令牌，失败返回 null
     */
    private String loginGoogleAccount(Activity activity, boolean invalidateToken) {
        String authToken;
        AccountManager accountManager = AccountManager.get(activity);
        // 取出系统里已添加的全部 Google 账号
        Account[] accounts = accountManager.getAccountsByType("com.google");

        if (accounts.length == 0) {
            // 系统里没有任何 Google 账号可用
            Log.e(TAG, "there is no available google account");
            return null;
        }

        // 在账号列表中查找与设置中同步账号名一致的账号
        String accountName = NotesPreferenceActivity.getSyncAccountName(activity);
        Account account = null;
        for (Account a : accounts) {
            if (a.name.equals(accountName)) {
                account = a;
                break;
            }
        }
        if (account != null) {
            mAccount = account;
        } else {
            // 设置中指定的账号在系统里不存在，无法继续
            Log.e(TAG, "unable to get an account with the same name in the settings");
            return null;
        }

        // get the token now
        AccountManagerFuture<Bundle> accountManagerFuture = accountManager.getAuthToken(account,
                "goanna_mobile", null, activity, null, null);
        try {
            Bundle authTokenBundle = accountManagerFuture.getResult();
            authToken = authTokenBundle.getString(AccountManager.KEY_AUTHTOKEN);
            if (invalidateToken) {
                // 令牌已失效：先作废旧令牌，再以正常流程重新获取一次
                accountManager.invalidateAuthToken("com.google", authToken);
                loginGoogleAccount(activity, false);
            }
        } catch (Exception e) {
            // 获取令牌出现异常（如用户拒绝授权）时置空返回
            Log.e(TAG, "get auth token failed");
            authToken = null;
        }

        return authToken;
    }

    /**
     * 功能说明：用授权令牌尝试登录 Google Tasks；若令牌过期则作废重取后重试一次
     * @param activity 界面上下文，令牌失效时用于重新授权
     * @param authToken 当前的 Google 授权令牌
     * @return 登录成功返回 true，失败返回 false
     */
    private boolean tryToLoginGtask(Activity activity, String authToken) {
        if (!loginGtask(authToken)) {
            // maybe the auth token is out of date, now let's invalidate the
            // token and try again
            authToken = loginGoogleAccount(activity, true);
            if (authToken == null) {
                Log.e(TAG, "login google account failed");
                return false;
            }

            // 换新令牌后再次尝试登录，仍失败则放弃
            if (!loginGtask(authToken)) {
                Log.e(TAG, "login gtask failed");
                return false;
            }
        }
        return true;
    }

    /**
     * 功能说明：执行实际登录：携带令牌请求 Tasks 页面，保存会话 Cookie 并解析服务器下发的客户端版本号
     * @param authToken Google 授权令牌
     * @return 登录成功返回 true，失败返回 false
     */
    private boolean loginGtask(String authToken) {
        // 设置连接与读取超时，避免网络异常时长时间挂起
        int timeoutConnection = 10000;
        int timeoutSocket = 15000;
        HttpParams httpParameters = new BasicHttpParams();
        HttpConnectionParams.setConnectionTimeout(httpParameters, timeoutConnection);
        HttpConnectionParams.setSoTimeout(httpParameters, timeoutSocket);
        // 新建 HTTP 客户端并挂载 Cookie 存储，登录后的会话凭据保存在 Cookie 中
        mHttpClient = new DefaultHttpClient(httpParameters);
        BasicCookieStore localBasicCookieStore = new BasicCookieStore();
        mHttpClient.setCookieStore(localBasicCookieStore);
        HttpProtocolParams.setUseExpectContinue(mHttpClient.getParams(), false);

        // login gtask
        try {
            // 把授权令牌拼接到查询地址后发起 GET 请求完成登录
            String loginUrl = mGetUrl + "?auth=" + authToken;
            HttpGet httpGet = new HttpGet(loginUrl);
            HttpResponse response = null;
            response = mHttpClient.execute(httpGet);

            // get the cookie now
            List<Cookie> cookies = mHttpClient.getCookieStore().getCookies();
            boolean hasAuthCookie = false;
            for (Cookie cookie : cookies) {
                // GTL Cookie 是登录成功的凭证，后续请求会自动携带
                if (cookie.getName().contains("GTL")) {
                    hasAuthCookie = true;
                }
            }
            if (!hasAuthCookie) {
                // 没有 GTL Cookie 说明登录可能未完全成功，仅记录告警
                Log.w(TAG, "it seems that there is no auth cookie");
            }

            // get the client version
            String resString = getResponseContent(response.getEntity());
            String jsBegin = "_setup(";
            String jsEnd = ")}</script>";
            int begin = resString.indexOf(jsBegin);
            int end = resString.lastIndexOf(jsEnd);
            String jsString = null;
            if (begin != -1 && end != -1 && begin < end) {
                // 页面内嵌 _setup(...) 初始化脚本，截取其中的 JSON 配置
                jsString = resString.substring(begin + jsBegin.length(), end);
            }
            JSONObject js = new JSONObject(jsString);
            // 记录客户端版本号，后续所有 POST 请求都要回传
            mClientVersion = js.getLong("v");
        } catch (JSONException e) {
            // JSON 解析失败说明响应内容与预期不符
            Log.e(TAG, e.toString());
            e.printStackTrace();
            return false;
        } catch (Exception e) {
            // simply catch all exceptions
            Log.e(TAG, "httpget gtask_url failed");
            return false;
        }

        return true;
    }

    /**
     * 功能说明：生成并返回下一个动作 ID（从 1 起自增），供协议中标识每个独立动作
     * @return 本次分配的动作 ID
     */
    private int getActionId() {
        // 先返回当前值再自增，动作 ID 依次递增保证唯一
        return mActionId++;
    }

    /**
     * 功能说明：构造发往提交接口的 POST 请求，并按协议约定设置请求头
     * @return 已配置好的 HttpPost 请求对象
     */
    private HttpPost createHttpPost() {
        HttpPost httpPost = new HttpPost(mPostUrl);
        // 以表单编码方式提交，并携带 Google Tasks 协议要求的 "AT: 1" 请求头
        httpPost.setHeader("Content-Type", "application/x-www-form-urlencoded;charset=utf-8");
        httpPost.setHeader("AT", "1");
        return httpPost;
    }

    /**
     * 功能说明：读取 HTTP 响应体为字符串，并根据 Content-Encoding 自动解压 gzip / deflate 压缩内容
     * @param entity HTTP 响应实体
     * @return 解压后的响应文本
     * @throws IOException 读取响应流失败时抛出
     */
    private String getResponseContent(HttpEntity entity) throws IOException {
        String contentEncoding = null;
        if (entity.getContentEncoding() != null) {
            // 服务器一般会对响应做压缩，记录编码方式以便选择解压流
            contentEncoding = entity.getContentEncoding().getValue();
            Log.d(TAG, "encoding: " + contentEncoding);
        }

        InputStream input = entity.getContent();
        if (contentEncoding != null && contentEncoding.equalsIgnoreCase("gzip")) {
            // gzip 压缩的响应体用 GZIPInputStream 解压
            input = new GZIPInputStream(entity.getContent());
        } else if (contentEncoding != null && contentEncoding.equalsIgnoreCase("deflate")) {
            // deflate 压缩（zlib 包装）的响应体用 InflaterInputStream 解压
            Inflater inflater = new Inflater(true);
            input = new InflaterInputStream(entity.getContent(), inflater);
        }

        try {
            InputStreamReader isr = new InputStreamReader(input);
            BufferedReader br = new BufferedReader(isr);
            StringBuilder sb = new StringBuilder();

            while (true) {
                String buff = br.readLine();
                if (buff == null) {
                    // 读到流末尾，返回已拼接的完整内容
                    return sb.toString();
                }
                sb = sb.append(buff);
            }
        } finally {
            // 无论读取是否成功都关闭输入流，释放连接资源
            input.close();
        }
    }

    /**
     * 功能说明：把动作请求 JSON 以 POST 方式提交给服务器，并将响应解析为 JSONObject 返回
     * @param js 待提交的请求体 JSON 对象
     * @return 服务器返回的 JSON 响应对象
     * @throws NetworkFailureException 网络层错误（协议错误、IO 错误）时抛出
     */
    private JSONObject postRequest(JSONObject js) throws NetworkFailureException {
        if (!mLoggedin) {
            // 所有写操作都依赖已登录会话，未登录直接拒绝
            Log.e(TAG, "please login first");
            throw new ActionFailureException("not logged in");
        }

        HttpPost httpPost = createHttpPost();
        try {
            // 按协议约定把 JSON 文本作为表单字段 r 提交
            LinkedList<BasicNameValuePair> list = new LinkedList<BasicNameValuePair>();
            list.add(new BasicNameValuePair("r", js.toString()));
            UrlEncodedFormEntity entity = new UrlEncodedFormEntity(list, "UTF-8");
            httpPost.setEntity(entity);

            // execute the post
            HttpResponse response = mHttpClient.execute(httpPost);
            String jsString = getResponseContent(response.getEntity());
            return new JSONObject(jsString);

        } catch (ClientProtocolException e) {
            // 协议类异常与 IO 异常统一归为网络错误
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new NetworkFailureException("postRequest failed");
        } catch (IOException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new NetworkFailureException("postRequest failed");
        } catch (JSONException e) {
            // 响应不是合法 JSON，属于服务器返回异常
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("unable to convert response content to jsonobject");
        } catch (Exception e) {
            // 兜底捕获其余未知异常
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("error occurs when posting request");
        }
    }

    /**
     * 功能说明：在服务器上新建一条任务，并把服务器分配的新 gid 回写到 Task 对象
     * @param task 内容已填充的待创建任务对象
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void createTask(Task task) throws NetworkFailureException {
        // 新建动作前先提交此前积攒的批量更新，保证服务器端动作顺序与本地一致
        commitUpdate();
        try {
            JSONObject jsPost = new JSONObject();
            JSONArray actionList = new JSONArray();

            // action_list
            actionList.put(task.getCreateAction(getActionId()));
            jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, actionList);

            // client_version
            jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

            // post
            JSONObject jsResponse = postRequest(jsPost);
            JSONObject jsResult = (JSONObject) jsResponse.getJSONArray(
                    GTaskStringUtils.GTASK_JSON_RESULTS).get(0);
            // 把服务器分配的新 ID 回写到本地对象，后续操作依赖该 ID
            task.setGid(jsResult.getString(GTaskStringUtils.GTASK_JSON_NEW_ID));

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("create task: handing jsonobject failed");
        }
    }

    /**
     * 功能说明：在服务器上新建一个任务列表，并把服务器分配的新 gid 回写到 TaskList 对象
     * @param tasklist 内容已填充的待创建任务列表对象
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void createTaskList(TaskList tasklist) throws NetworkFailureException {
        // 新建动作前先提交此前积攒的批量更新，保证服务器端动作顺序与本地一致
        commitUpdate();
        try {
            JSONObject jsPost = new JSONObject();
            JSONArray actionList = new JSONArray();

            // action_list
            actionList.put(tasklist.getCreateAction(getActionId()));
            jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, actionList);

            // client version
            jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

            // post
            JSONObject jsResponse = postRequest(jsPost);
            JSONObject jsResult = (JSONObject) jsResponse.getJSONArray(
                    GTaskStringUtils.GTASK_JSON_RESULTS).get(0);
            // 把服务器分配的新 ID 回写到本地对象，后续操作依赖该 ID
            tasklist.setGid(jsResult.getString(GTaskStringUtils.GTASK_JSON_NEW_ID));

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("create tasklist: handing jsonobject failed");
        }
    }

    /**
     * 功能说明：把队列中积攒的批量更新动作一次性提交到服务器，成功后清空队列
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void commitUpdate() throws NetworkFailureException {
        // 队列为空说明没有待提交内容，直接返回
        if (mUpdateArray != null) {
            try {
                JSONObject jsPost = new JSONObject();

                // action_list
                jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, mUpdateArray);

                // client_version
                jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

                postRequest(jsPost);
                // 提交成功后清空队列，避免同一批更新被重复提交
                mUpdateArray = null;
            } catch (JSONException e) {
                Log.e(TAG, e.toString());
                e.printStackTrace();
                throw new ActionFailureException("commit update: handing jsonobject failed");
            }
        }
    }

    /**
     * 功能说明：把节点的更新动作加入批量提交队列；队列超过 10 条时先提交一次，防止单次请求过大被服务器拒绝
     * @param node 需要更新到服务器的节点
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void addUpdateNode(Node node) throws NetworkFailureException {
        if (node != null) {
            // too many update items may result in an error
            // set max to 10 items
            if (mUpdateArray != null && mUpdateArray.length() > 10) {
                // 队列积压超过 10 条就先提交一次，控制单次请求体大小
                commitUpdate();
            }

            if (mUpdateArray == null)
                mUpdateArray = new JSONArray();
            mUpdateArray.put(node.getUpdateAction(getActionId()));
        }
    }

    /**
     * 功能说明：把任务移动到新的任务列表或新位置，按协议组织 MOVE 动作并提交给服务器
     * @param task 被移动的任务
     * @param preParent 移动前所在的任务列表
     * @param curParent 移动后所在的任务列表
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void moveTask(Task task, TaskList preParent, TaskList curParent)
            throws NetworkFailureException {
        // 移动前先提交积攒的更新，保证动作先后顺序正确
        commitUpdate();
        try {
            JSONObject jsPost = new JSONObject();
            JSONArray actionList = new JSONArray();
            JSONObject action = new JSONObject();

            // action_list
            action.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_MOVE);
            action.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, getActionId());
            action.put(GTaskStringUtils.GTASK_JSON_ID, task.getGid());
            if (preParent == curParent && task.getPriorSibling() != null) {
                // put prioring_sibing_id only if moving within the tasklist and
                // it is not the first one
                action.put(GTaskStringUtils.GTASK_JSON_PRIOR_SIBLING_ID, task.getPriorSibling());
            }
            action.put(GTaskStringUtils.GTASK_JSON_SOURCE_LIST, preParent.getGid());
            action.put(GTaskStringUtils.GTASK_JSON_DEST_PARENT, curParent.getGid());
            if (preParent != curParent) {
                // put the dest_list only if moving between tasklists
                action.put(GTaskStringUtils.GTASK_JSON_DEST_LIST, curParent.getGid());
            }
            actionList.put(action);
            jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, actionList);

            // client_version
            jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

            postRequest(jsPost);

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("move task: handing jsonobject failed");
        }
    }

    /**
     * 功能说明：在服务器上删除指定节点：先将节点标记为已删除，再提交其更新动作
     * @param node 待删除的节点（任务或任务列表）
     * @throws NetworkFailureException 网络错误时抛出
     */
    public void deleteNode(Node node) throws NetworkFailureException {
        // 删除前先提交积攒的更新，保证动作顺序
        commitUpdate();
        try {
            JSONObject jsPost = new JSONObject();
            JSONArray actionList = new JSONArray();

            // action_list
            // 将节点标记为已删除，其更新动作会携带删除语义
            node.setDeleted(true);
            actionList.put(node.getUpdateAction(getActionId()));
            jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, actionList);

            // client_version
            jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

            postRequest(jsPost);
            // 删除成功后清空队列，防止残留动作被再次提交
            mUpdateArray = null;
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("delete node: handing jsonobject failed");
        }
    }

    /**
     * 功能说明：从服务器获取全部任务列表，解析页面内嵌 JSON 后返回列表数组
     * @return 服务器上全部任务列表的 JSON 数组
     * @throws NetworkFailureException 网络错误时抛出
     */
    public JSONArray getTaskLists() throws NetworkFailureException {
        if (!mLoggedin) {
            // 未登录时无法读取服务器数据
            Log.e(TAG, "please login first");
            throw new ActionFailureException("not logged in");
        }

        try {
            // 直接 GET 查询地址即可得到包含任务列表的页面
            HttpGet httpGet = new HttpGet(mGetUrl);
            HttpResponse response = null;
            response = mHttpClient.execute(httpGet);

            // get the task list
            String resString = getResponseContent(response.getEntity());
            String jsBegin = "_setup(";
            String jsEnd = ")}</script>";
            int begin = resString.indexOf(jsBegin);
            int end = resString.lastIndexOf(jsEnd);
            String jsString = null;
            if (begin != -1 && end != -1 && begin < end) {
                // 任务列表数据内嵌在页面 _setup(...) 脚本中，需要截取解析
                jsString = resString.substring(begin + jsBegin.length(), end);
            }
            JSONObject js = new JSONObject(jsString);
            return js.getJSONObject("t").getJSONArray(GTaskStringUtils.GTASK_JSON_LISTS);
        } catch (ClientProtocolException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new NetworkFailureException("gettasklists: httpget failed");
        } catch (IOException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new NetworkFailureException("gettasklists: httpget failed");
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("get task lists: handing jasonobject failed");
        }
    }

    /**
     * 功能说明：获取指定任务列表下的全部未删除任务（GETALL 动作）
     * @param listGid 任务列表的全局 ID
     * @return 该列表下全部任务的 JSON 数组
     * @throws NetworkFailureException 网络错误时抛出
     */
    public JSONArray getTaskList(String listGid) throws NetworkFailureException {
        // 读取前先提交积攒的更新，保证先写后读的顺序
        commitUpdate();
        try {
            JSONObject jsPost = new JSONObject();
            JSONArray actionList = new JSONArray();
            JSONObject action = new JSONObject();

            // action_list
            action.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_GETALL);
            action.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, getActionId());
            action.put(GTaskStringUtils.GTASK_JSON_LIST_ID, listGid);
            // 只取未删除的任务，已删除任务由同步逻辑另行处理
            action.put(GTaskStringUtils.GTASK_JSON_GET_DELETED, false);
            actionList.put(action);
            jsPost.put(GTaskStringUtils.GTASK_JSON_ACTION_LIST, actionList);

            // client_version
            jsPost.put(GTaskStringUtils.GTASK_JSON_CLIENT_VERSION, mClientVersion);

            JSONObject jsResponse = postRequest(jsPost);
            return jsResponse.getJSONArray(GTaskStringUtils.GTASK_JSON_TASKS);
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            throw new ActionFailureException("get task list: handing jsonobject failed");
        }
    }

    /**
     * 功能说明：返回当前用于同步的 Google 账号
     * @return 当前同步账号，尚未登录时为 null
     */
    public Account getSyncAccount() {
        return mAccount;
    }

    /**
     * 功能说明：清空待提交的更新队列，一般用于每轮同步开始前的状态重置
     */
    public void resetUpdateArray() {
        mUpdateArray = null;
    }
}
