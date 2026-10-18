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
import android.util.Log;

import net.micode.notes.tool.GTaskStringUtils;

import org.json.JSONException;
import org.json.JSONObject;


/**
 * 类名：MetaData
 * 功能：GTask 同步中的“元数据”节点，记录任务/列表与本地笔记、文件夹之间的关联关系（关联 gid）
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class MetaData extends Task {
    /** 日志标签：输出日志时标识本类，便于按类过滤排查 */
    private final static String TAG = MetaData.class.getSimpleName();

    /** 关联的 GTask 节点 id（gid），指向本元数据所描述的笔记或文件夹 */
    private String mRelatedGid = null;

    /**
     * 功能说明：把关联节点的 gid 写入元信息，并将整个元信息作为备注保存，使本节点成为“元数据”节点
     * @param gid 需要关联的 GTask 节点 id
     * @param metaInfo 来自本地笔记/文件夹的元信息 JSON 对象
     */
    public void setMeta(String gid, JSONObject metaInfo) {
        try {
            // 把关联 gid 写入元信息，供日后恢复与本地数据的对应关系
            metaInfo.put(GTaskStringUtils.META_HEAD_GTASK_ID, gid);
        } catch (JSONException e) {
            Log.e(TAG, "failed to put related gid");
        }
        // 将元信息整体序列化后存入备注字段，随同步请求上传到服务器
        setNotes(metaInfo.toString());
        // 使用固定名称，标识这是一个元数据节点
        setName(GTaskStringUtils.META_NOTE_NAME);
    }

    /**
     * 功能说明：获取本元数据节点关联的 GTask 节点 id
     * @return 关联节点的 gid；尚未解析成功时为 null
     */
    public String getRelatedGid() {
        return mRelatedGid;
    }

    /**
     * 功能说明：判断元数据节点是否有保存价值（即是否携带了元信息内容）
     * @return 备注字段非空时返回 true
     */
    @Override
    public boolean isWorthSaving() {
        // 元数据节点的全部内容都保存在备注字段中，因此以其是否为空作为判断依据
        return getNotes() != null;
    }

    /**
     * 功能说明：用服务器返回的 JSON 填充节点内容，并从中解析出关联的 gid
     * @param js 服务器返回的 JSON 对象
     */
    @Override
    public void setContentByRemoteJSON(JSONObject js) {
        // 先让父类 Task 解析通用字段（gid、名称、备注等）
        super.setContentByRemoteJSON(js);
        // 备注中存有元信息时才需要解析关联 gid
        if (getNotes() != null) {
            try {
                // trim 去掉首尾空白，避免干扰 JSON 解析
                JSONObject metaInfo = new JSONObject(getNotes().trim());
                // 从元信息中取出关联节点的 gid
                mRelatedGid = metaInfo.getString(GTaskStringUtils.META_HEAD_GTASK_ID);
            } catch (JSONException e) {
                Log.w(TAG, "failed to get related gid");
                // 解析失败时置空，防止残留上一次的旧值
                mRelatedGid = null;
            }
        }
    }

    /**
     * 功能说明：元数据节点只存在于同步侧，不需要从本地 JSON 恢复内容，因此该方法被禁用
     * @param js 本地 JSON 对象（不使用）
     */
    @Override
    public void setContentByLocalJSON(JSONObject js) {
        // this function should not be called
        throw new IllegalAccessError("MetaData:setContentByLocalJSON should not be called");
    }

    /**
     * 功能说明：元数据节点不会写回本地数据库，因此该方法被禁用
     * @return 无返回值（调用即抛出异常）
     */
    @Override
    public JSONObject getLocalJSONFromContent() {
        throw new IllegalAccessError("MetaData:getLocalJSONFromContent should not be called");
    }

    /**
     * 功能说明：元数据节点不直接参与同步动作判断，因此该方法被禁用
     * @param c 数据库游标（不使用）
     * @return 无返回值（调用即抛出异常）
     */
    @Override
    public int getSyncAction(Cursor c) {
        throw new IllegalAccessError("MetaData:getSyncAction should not be called");
    }

}
