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

package net.micode.notes.gtask.data;

import android.database.Cursor;

import org.json.JSONObject;

/**
 * 类名：Node
 * 功能：GTask 同步数据节点的抽象基类，定义节点公共字段、同步动作常量及本地/远端 JSON 转换接口
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public abstract class Node {
    /** 同步动作：无需同步，两端内容一致 */
    public static final int SYNC_ACTION_NONE = 0;

    /** 同步动作：本地新增，需要上传到服务器 */
    public static final int SYNC_ACTION_ADD_REMOTE = 1;

    /** 同步动作：服务器新增，需要写回本地 */
    public static final int SYNC_ACTION_ADD_LOCAL = 2;

    /** 同步动作：本地已删除，需要删除服务器上对应节点 */
    public static final int SYNC_ACTION_DEL_REMOTE = 3;

    /** 同步动作：服务器已删除，需要删除本地对应数据 */
    public static final int SYNC_ACTION_DEL_LOCAL = 4;

    /** 同步动作：本地有更新，需要上传覆盖服务器 */
    public static final int SYNC_ACTION_UPDATE_REMOTE = 5;

    /** 同步动作：服务器有更新，需要拉取覆盖本地 */
    public static final int SYNC_ACTION_UPDATE_LOCAL = 6;

    /** 同步动作：两端同时修改，发生冲突需解决 */
    public static final int SYNC_ACTION_UPDATE_CONFLICT = 7;

    /** 同步动作：同步过程中出现错误 */
    public static final int SYNC_ACTION_ERROR = 8;

    /** GTask 全局唯一 id（gid），服务器侧节点的标识 */
    private String mGid;

    /** 节点名称（任务名或文件夹名） */
    private String mName;

    /** 服务器上的最后修改时间戳（毫秒），用于判断哪一端更新 */
    private long mLastModified;

    /** 删除标记：true 表示该节点在服务器端已被删除 */
    private boolean mDeleted;

    /**
     * 功能说明：构造节点，并把各字段初始化为“未同步”状态
     */
    public Node() {
        // 初始状态：无服务器 id、空名称、最后修改时间为 0、未删除
        mGid = null;
        mName = "";
        mLastModified = 0;
        mDeleted = false;
    }

    /**
     * 功能说明：生成“创建该节点”的 GTask 操作 JSON，用于向服务器发起创建请求
     * @param actionId 本次操作的动作编号，服务器回包时原样返回以便对应
     * @return 构造好的操作 JSON 对象
     */
    public abstract JSONObject getCreateAction(int actionId);

    /**
     * 功能说明：生成“更新该节点”的 GTask 操作 JSON，携带节点最新内容
     * @param actionId 本次操作的动作编号
     * @return 构造好的操作 JSON 对象
     */
    public abstract JSONObject getUpdateAction(int actionId);

    /**
     * 功能说明：解析服务器返回的 JSON，把其中的字段填充到本节点
     * @param js 服务器返回的 JSON 对象
     */
    public abstract void setContentByRemoteJSON(JSONObject js);

    /**
     * 功能说明：解析本地数据生成的 JSON，把内容填充到本节点
     * @param js 本地 JSON 对象
     */
    public abstract void setContentByLocalJSON(JSONObject js);

    /**
     * 功能说明：把本节点的内容打包成本地数据格式的 JSON，供写回本地使用
     * @return 本地 JSON 对象；内容为空时返回 null
     */
    public abstract JSONObject getLocalJSONFromContent();

    /**
     * 功能说明：对比本地数据库记录与服务器节点状态，决定本次同步要执行的动作
     * @param c 指向本地数据库对应记录的游标
     * @return 同步动作常量（见本类的 SYNC_ACTION_* 定义）
     */
    public abstract int getSyncAction(Cursor c);

    /**
     * 功能说明：设置节点的 GTask id
     * @param gid 服务器侧全局唯一 id
     */
    public void setGid(String gid) {
        this.mGid = gid;
    }

    /**
     * 功能说明：设置节点名称
     * @param name 节点名称
     */
    public void setName(String name) {
        this.mName = name;
    }

    /**
     * 功能说明：设置服务器上的最后修改时间
     * @param lastModified 最后修改时间戳（毫秒）
     */
    public void setLastModified(long lastModified) {
        this.mLastModified = lastModified;
    }

    /**
     * 功能说明：设置删除标记
     * @param deleted true 表示节点在服务器端已删除
     */
    public void setDeleted(boolean deleted) {
        this.mDeleted = deleted;
    }

    /**
     * 功能说明：获取节点的 GTask id
     * @return GTask id；尚未同步到服务器时为 null
     */
    public String getGid() {
        return this.mGid;
    }

    /**
     * 功能说明：获取节点名称
     * @return 节点名称
     */
    public String getName() {
        return this.mName;
    }

    /**
     * 功能说明：获取服务器上的最后修改时间
     * @return 最后修改时间戳（毫秒）
     */
    public long getLastModified() {
        return this.mLastModified;
    }

    /**
     * 功能说明：获取删除标记
     * @return true 表示节点在服务器端已删除
     */
    public boolean getDeleted() {
        return this.mDeleted;
    }

}
