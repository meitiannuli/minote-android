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
import android.text.TextUtils;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.DataConstants;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.exception.ActionFailureException;
import net.micode.notes.tool.GTaskStringUtils;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;


/**
 * 类名：Task
 * 功能：GTask 同步中的“任务”节点，对应本地一条便签；负责任务与同步 JSON 的互转、与服务器状态的对比及任务顺序关系维护
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class Task extends Node {
    /** 日志标签：输出日志时标识本类，便于按类过滤排查 */
    private static final String TAG = Task.class.getSimpleName();

    /** 完成状态：true 表示任务已完成 */
    private boolean mCompleted;

    /** 任务备注文本（MetaData 子类用它存放序列化后的元信息） */
    private String mNotes;

    /** 从本地元数据解析出的便签完整信息，是任务与本地便签之间的桥梁 */
    private JSONObject mMetaInfo;

    /** 前一个兄弟任务：用于确定任务在列表中的顺序 */
    private Task mPriorSibling;

    /** 所属的任务列表 */
    private TaskList mParent;

    /**
     * 功能说明：构造一个空任务，各字段初始化为默认值
     */
    public Task() {
        super();
        // 初始状态：未完成、无备注、无元信息、无兄弟与父节点
        mCompleted = false;
        mNotes = null;
        mPriorSibling = null;
        mParent = null;
        mMetaInfo = null;
    }

    /**
     * 功能说明：生成“创建任务”的 GTask 操作 JSON，携带任务名称、备注及其在列表中的位置
     * @param actionId 本次操作的动作编号，服务器回包时原样返回以便对应
     * @return 创建操作 JSON 对象
     */
    public JSONObject getCreateAction(int actionId) {
        JSONObject js = new JSONObject();

        try {
            // action_type
            // 动作类型：创建任务
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_CREATE);

            // action_id
            // 动作编号：服务器回包时原样返回，用于把响应与请求对应起来
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, actionId);

            // index
            // 任务在列表中的位置，服务器据此确定展示顺序
            js.put(GTaskStringUtils.GTASK_JSON_INDEX, mParent.getChildTaskIndex(this));

            // entity_delta
            // 实体内容：名称、创建者、实体类型及备注
            JSONObject entity = new JSONObject();
            entity.put(GTaskStringUtils.GTASK_JSON_NAME, getName());
            // 创建者字段固定填 "null"，由服务器负责回填
            entity.put(GTaskStringUtils.GTASK_JSON_CREATOR_ID, "null");
            entity.put(GTaskStringUtils.GTASK_JSON_ENTITY_TYPE,
                    GTaskStringUtils.GTASK_JSON_TYPE_TASK);
            // 有备注时才携带备注字段
            if (getNotes() != null) {
                entity.put(GTaskStringUtils.GTASK_JSON_NOTES, getNotes());
            }
            js.put(GTaskStringUtils.GTASK_JSON_ENTITY_DELTA, entity);

            // parent_id
            // 父列表的 gid，任务必须挂靠在某个列表之下
            js.put(GTaskStringUtils.GTASK_JSON_PARENT_ID, mParent.getGid());

            // dest_parent_type
            // 目标父节点类型：分组（列表）
            js.put(GTaskStringUtils.GTASK_JSON_DEST_PARENT_TYPE,
                    GTaskStringUtils.GTASK_JSON_TYPE_GROUP);

            // list_id
            // 所属列表的 gid
            js.put(GTaskStringUtils.GTASK_JSON_LIST_ID, mParent.getGid());

            // prior_sibling_id
            // 有前兄弟节点时记录其 gid，用于保持任务之间的先后顺序
            if (mPriorSibling != null) {
                js.put(GTaskStringUtils.GTASK_JSON_PRIOR_SIBLING_ID, mPriorSibling.getGid());
            }

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            // 构造失败属于同步层面的致命错误，直接抛出异常中止操作
            throw new ActionFailureException("fail to generate task-create jsonobject");
        }

        return js;
    }

    /**
     * 功能说明：生成“更新任务”的 GTask 操作 JSON，携带任务最新名称、备注与删除标记
     * @param actionId 本次操作的动作编号
     * @return 更新操作 JSON 对象
     */
    public JSONObject getUpdateAction(int actionId) {
        JSONObject js = new JSONObject();

        try {
            // action_type
            // 动作类型：更新任务
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_UPDATE);

            // action_id
            // 动作编号：服务器回包时原样返回
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, actionId);

            // id
            // 更新必须指明任务的 gid
            js.put(GTaskStringUtils.GTASK_JSON_ID, getGid());

            // entity_delta
            // 实体内容：最新名称、备注与删除标记
            JSONObject entity = new JSONObject();
            entity.put(GTaskStringUtils.GTASK_JSON_NAME, getName());
            if (getNotes() != null) {
                entity.put(GTaskStringUtils.GTASK_JSON_NOTES, getNotes());
            }
            // 删除标记随更新一起上报，服务器据此决定是否删除
            entity.put(GTaskStringUtils.GTASK_JSON_DELETED, getDeleted());
            js.put(GTaskStringUtils.GTASK_JSON_ENTITY_DELTA, entity);

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            // 构造失败直接抛出异常中止操作
            throw new ActionFailureException("fail to generate task-update jsonobject");
        }

        return js;
    }

    /**
     * 功能说明：解析服务器返回的 JSON，逐字段填充任务内容（字段存在才赋值）
     * @param js 服务器返回的 JSON 对象
     */
    public void setContentByRemoteJSON(JSONObject js) {
        // 服务器可能返回空对象，此时保持现状即可
        if (js != null) {
            try {
                // 下面各字段都先判断 js.has(...) 再取值，避免字段缺失时抛异常
                // id
                // 服务器侧 id
                if (js.has(GTaskStringUtils.GTASK_JSON_ID)) {
                    setGid(js.getString(GTaskStringUtils.GTASK_JSON_ID));
                }

                // last_modified
                // 最后修改时间
                if (js.has(GTaskStringUtils.GTASK_JSON_LAST_MODIFIED)) {
                    setLastModified(js.getLong(GTaskStringUtils.GTASK_JSON_LAST_MODIFIED));
                }

                // name
                // 任务名称
                if (js.has(GTaskStringUtils.GTASK_JSON_NAME)) {
                    setName(js.getString(GTaskStringUtils.GTASK_JSON_NAME));
                }

                // notes
                // 任务备注
                if (js.has(GTaskStringUtils.GTASK_JSON_NOTES)) {
                    setNotes(js.getString(GTaskStringUtils.GTASK_JSON_NOTES));
                }

                // deleted
                // 删除标记
                if (js.has(GTaskStringUtils.GTASK_JSON_DELETED)) {
                    setDeleted(js.getBoolean(GTaskStringUtils.GTASK_JSON_DELETED));
                }

                // completed
                // 完成状态
                if (js.has(GTaskStringUtils.GTASK_JSON_COMPLETED)) {
                    setCompleted(js.getBoolean(GTaskStringUtils.GTASK_JSON_COMPLETED));
                }
            } catch (JSONException e) {
                Log.e(TAG, e.toString());
                e.printStackTrace();
                // 解析失败抛出同步异常，交由上层处理
                throw new ActionFailureException("fail to get task content from jsonobject");
            }
        }
    }

    /**
     * 功能说明：解析本地数据格式的 JSON，取出便签正文作为任务名称
     * @param js 本地 JSON 对象（须包含便签与数据记录两部分）
     */
    public void setContentByLocalJSON(JSONObject js) {
        // 缺少必要部分时只记录日志（沿用原逻辑），下面仍会尝试解析
        if (js == null || !js.has(GTaskStringUtils.META_HEAD_NOTE)
                || !js.has(GTaskStringUtils.META_HEAD_DATA)) {
            Log.w(TAG, "setContentByLocalJSON: nothing is avaiable");
        }

        try {
            JSONObject note = js.getJSONObject(GTaskStringUtils.META_HEAD_NOTE);
            JSONArray dataArray = js.getJSONArray(GTaskStringUtils.META_HEAD_DATA);

            // 非普通便签不能转成任务，直接返回
            if (note.getInt(NoteColumns.TYPE) != Notes.TYPE_NOTE) {
                Log.e(TAG, "invalid type");
                return;
            }

            // 遍历数据记录，找到 MIME 类型为便签文本的那条作为任务名称
            for (int i = 0; i < dataArray.length(); i++) {
                JSONObject data = dataArray.getJSONObject(i);
                if (TextUtils.equals(data.getString(DataColumns.MIME_TYPE), DataConstants.NOTE)) {
                    // 用正文内容作为任务名称，找到即停止
                    setName(data.getString(DataColumns.CONTENT));
                    break;
                }
            }

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
        }
    }

    /**
     * 功能说明：把任务内容打包成本地便签数据格式的 JSON，供写回本地数据库使用
     * @return 本地 JSON 对象；任务名称为空时返回 null
     */
    public JSONObject getLocalJSONFromContent() {
        String name = getName();
        try {
            if (mMetaInfo == null) {
                // new task created from web
                // 从未同步过的网页端新任务：直接用名称构造一条最小化的便签数据
                if (name == null) {
                    // 名称为空说明任务没有内容，没有可写回的数据
                    Log.w(TAG, "the note seems to be an empty one");
                    return null;
                }

                JSONObject js = new JSONObject();
                JSONObject note = new JSONObject();
                JSONArray dataArray = new JSONArray();
                JSONObject data = new JSONObject();
                // 名称即正文内容
                data.put(DataColumns.CONTENT, name);
                dataArray.put(data);
                js.put(GTaskStringUtils.META_HEAD_DATA, dataArray);
                note.put(NoteColumns.TYPE, Notes.TYPE_NOTE);
                js.put(GTaskStringUtils.META_HEAD_NOTE, note);
                return js;
            } else {
                // synced task
                // 同步过的任务：在既有元信息的基础上更新正文，保留其余字段
                JSONObject note = mMetaInfo.getJSONObject(GTaskStringUtils.META_HEAD_NOTE);
                JSONArray dataArray = mMetaInfo.getJSONArray(GTaskStringUtils.META_HEAD_DATA);

                // 找到正文数据记录，用最新名称覆盖原正文
                for (int i = 0; i < dataArray.length(); i++) {
                    JSONObject data = dataArray.getJSONObject(i);
                    if (TextUtils.equals(data.getString(DataColumns.MIME_TYPE), DataConstants.NOTE)) {
                        data.put(DataColumns.CONTENT, getName());
                        break;
                    }
                }

                note.put(NoteColumns.TYPE, Notes.TYPE_NOTE);
                return mMetaInfo;
            }
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            return null;
        }
    }

    /**
     * 功能说明：把元数据节点中的便签信息解析保存到 mMetaInfo，作为本地内容的基础
     * @param metaData 元数据节点；为空或内容为空时不做任何事
     */
    public void setMetaInfo(MetaData metaData) {
        if (metaData != null && metaData.getNotes() != null) {
            try {
                // 元数据节点的备注字段存放了序列化后的便签信息，重新解析为 JSON 对象
                mMetaInfo = new JSONObject(metaData.getNotes());
            } catch (JSONException e) {
                Log.w(TAG, e.toString());
                // 解析失败时置空，后续按“新任务”处理
                mMetaInfo = null;
            }
        }
    }

    /**
     * 功能说明：对比本地数据库记录与服务器任务状态，决定本次同步动作（无变化/上传/下载/冲突/错误）
     * @param c 指向本地数据库便签记录的游标
     * @return 同步动作常量（见 Node 的 SYNC_ACTION_* 定义）
     */
    public int getSyncAction(Cursor c) {
        try {
            JSONObject noteInfo = null;
            if (mMetaInfo != null && mMetaInfo.has(GTaskStringUtils.META_HEAD_NOTE)) {
                noteInfo = mMetaInfo.getJSONObject(GTaskStringUtils.META_HEAD_NOTE);
            }

            // 元信息中已无便签数据（元数据可能已被删除），以本地内容为准更新远端任务
            if (noteInfo == null) {
                Log.w(TAG, "it seems that note meta has been deleted");
                return SYNC_ACTION_UPDATE_REMOTE;
            }

            // 远端内容缺少便签 id，只能从服务器更新本地
            if (!noteInfo.has(NoteColumns.ID)) {
                Log.w(TAG, "remote note id seems to be deleted");
                return SYNC_ACTION_UPDATE_LOCAL;
            }

            // validate the note id now
            // 本地 id 与元信息不一致，说明映射关系已变化，以服务器为准
            if (c.getLong(SqlNote.ID_COLUMN) != noteInfo.getLong(NoteColumns.ID)) {
                Log.w(TAG, "note id doesn't match");
                return SYNC_ACTION_UPDATE_LOCAL;
            }

            if (c.getInt(SqlNote.LOCAL_MODIFIED_COLUMN) == 0) {
                // there is no local update
                // 本地没有修改：进一步比较双方时间戳
                if (c.getLong(SqlNote.SYNC_ID_COLUMN) == getLastModified()) {
                    // no update both side
                    // 两端时间戳一致，内容相同，无需同步
                    return SYNC_ACTION_NONE;
                } else {
                    // apply remote to local
                    // 服务器有更新，拉取覆盖本地
                    return SYNC_ACTION_UPDATE_LOCAL;
                }
            } else {
                // validate gtask id
                // 本地有修改：先校验 gtask id 映射是否一致
                if (!c.getString(SqlNote.GTASK_ID_COLUMN).equals(getGid())) {
                    Log.e(TAG, "gtask id doesn't match");
                    return SYNC_ACTION_ERROR;
                }
                if (c.getLong(SqlNote.SYNC_ID_COLUMN) == getLastModified()) {
                    // local modification only
                    // 服务器没有新变化，只需上传本地修改
                    return SYNC_ACTION_UPDATE_REMOTE;
                } else {
                    // 两端都修改过，进入冲突处理流程
                    return SYNC_ACTION_UPDATE_CONFLICT;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
        }

        // 出现异常时按错误处理，交由上层记录并重试
        return SYNC_ACTION_ERROR;
    }

    /**
     * 功能说明：判断任务是否值得保存到本地
     * @return 有元信息、名称或备注非空时返回 true
     */
    public boolean isWorthSaving() {
        // 三个条件满足其一即认为有内容：曾同步过（有元信息）、有名称或有备注
        return mMetaInfo != null || (getName() != null && getName().trim().length() > 0)
                || (getNotes() != null && getNotes().trim().length() > 0);
    }

    /**
     * 功能说明：设置任务完成状态
     * @param completed true 表示已完成
     */
    public void setCompleted(boolean completed) {
        this.mCompleted = completed;
    }

    /**
     * 功能说明：设置任务备注
     * @param notes 备注文本
     */
    public void setNotes(String notes) {
        this.mNotes = notes;
    }

    /**
     * 功能说明：设置前一个兄弟任务
     * @param priorSibling 位于本任务之前的兄弟任务
     */
    public void setPriorSibling(Task priorSibling) {
        this.mPriorSibling = priorSibling;
    }

    /**
     * 功能说明：设置所属任务列表
     * @param parent 父任务列表
     */
    public void setParent(TaskList parent) {
        this.mParent = parent;
    }

    /**
     * 功能说明：获取任务完成状态
     * @return true 表示已完成
     */
    public boolean getCompleted() {
        return this.mCompleted;
    }

    /**
     * 功能说明：获取任务备注
     * @return 备注文本；未设置时为 null
     */
    public String getNotes() {
        return this.mNotes;
    }

    /**
     * 功能说明：获取前一个兄弟任务
     * @return 前兄弟任务；为 null 表示本任务是列表中的第一个
     */
    public Task getPriorSibling() {
        return this.mPriorSibling;
    }

    /**
     * 功能说明：获取所属任务列表
     * @return 父任务列表
     */
    public TaskList getParent() {
        return this.mParent;
    }

}
