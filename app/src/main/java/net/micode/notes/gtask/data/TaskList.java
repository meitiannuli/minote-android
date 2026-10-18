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

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.gtask.exception.ActionFailureException;
import net.micode.notes.tool.GTaskStringUtils;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;


/**
 * 类名：TaskList
 * 功能：GTask 同步中的“任务列表”（对应本地文件夹）节点，维护子任务的顺序关系，并负责列表与同步 JSON 的互转及同步动作判断
 * 所属模块：net.micode.notes.gtask.data（Google Tasks 同步数据层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class TaskList extends Node {
    /** 日志标签：输出日志时标识本类，便于按类过滤排查 */
    private static final String TAG = TaskList.class.getSimpleName();

    /** 列表在服务器侧的顺序索引 */
    private int mIndex;

    /** 列表中的全部子任务，按先后顺序存放 */
    private ArrayList<Task> mChildren;

    /**
     * 功能说明：构造空任务列表，初始索引为 1
     */
    public TaskList() {
        super();
        mChildren = new ArrayList<Task>();
        // GTask 服务端列表索引从 1 开始
        mIndex = 1;
    }

    /**
     * 功能说明：生成“创建任务列表”的 GTask 操作 JSON，携带列表名称与顺序索引
     * @param actionId 本次操作的动作编号，服务器回包时原样返回以便对应
     * @return 创建操作 JSON 对象
     */
    public JSONObject getCreateAction(int actionId) {
        JSONObject js = new JSONObject();

        try {
            // action_type
            // 动作类型：创建列表
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_CREATE);

            // action_id
            // 动作编号：服务器回包时原样返回，用于把响应与请求对应起来
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, actionId);

            // index
            // 列表在服务器上的顺序索引
            js.put(GTaskStringUtils.GTASK_JSON_INDEX, mIndex);

            // entity_delta
            // 实体内容：名称、创建者与实体类型
            JSONObject entity = new JSONObject();
            entity.put(GTaskStringUtils.GTASK_JSON_NAME, getName());
            // 创建者字段固定填 "null"，由服务器负责回填
            entity.put(GTaskStringUtils.GTASK_JSON_CREATOR_ID, "null");
            // 实体类型：分组（即任务列表）
            entity.put(GTaskStringUtils.GTASK_JSON_ENTITY_TYPE,
                    GTaskStringUtils.GTASK_JSON_TYPE_GROUP);
            js.put(GTaskStringUtils.GTASK_JSON_ENTITY_DELTA, entity);

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            // 构造失败属于同步层面的致命错误，直接抛出异常中止操作
            throw new ActionFailureException("fail to generate tasklist-create jsonobject");
        }

        return js;
    }

    /**
     * 功能说明：生成“更新任务列表”的 GTask 操作 JSON，携带最新名称与删除标记
     * @param actionId 本次操作的动作编号
     * @return 更新操作 JSON 对象
     */
    public JSONObject getUpdateAction(int actionId) {
        JSONObject js = new JSONObject();

        try {
            // action_type
            // 动作类型：更新列表
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_TYPE,
                    GTaskStringUtils.GTASK_JSON_ACTION_TYPE_UPDATE);

            // action_id
            // 动作编号：服务器回包时原样返回
            js.put(GTaskStringUtils.GTASK_JSON_ACTION_ID, actionId);

            // id
            // 更新必须指明列表的 gid
            js.put(GTaskStringUtils.GTASK_JSON_ID, getGid());

            // entity_delta
            // 实体内容：最新名称与删除标记
            JSONObject entity = new JSONObject();
            entity.put(GTaskStringUtils.GTASK_JSON_NAME, getName());
            // 删除标记随更新一起上报，服务器据此决定是否删除
            entity.put(GTaskStringUtils.GTASK_JSON_DELETED, getDeleted());
            js.put(GTaskStringUtils.GTASK_JSON_ENTITY_DELTA, entity);

        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            // 构造失败直接抛出异常中止操作
            throw new ActionFailureException("fail to generate tasklist-update jsonobject");
        }

        return js;
    }

    /**
     * 功能说明：解析服务器返回的 JSON，更新列表的 gid、最后修改时间与名称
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
                // 列表名称
                if (js.has(GTaskStringUtils.GTASK_JSON_NAME)) {
                    setName(js.getString(GTaskStringUtils.GTASK_JSON_NAME));
                }

            } catch (JSONException e) {
                Log.e(TAG, e.toString());
                e.printStackTrace();
                // 解析失败抛出同步异常，交由上层处理
                throw new ActionFailureException("fail to get tasklist content from jsonobject");
            }
        }
    }

    /**
     * 功能说明：解析本地文件夹 JSON，按文件夹类型转换为对应的列表名称（带 MIUI 前缀）
     * @param js 本地 JSON 对象
     */
    public void setContentByLocalJSON(JSONObject js) {
        // 缺少文件夹主体时只记录日志（沿用原逻辑），下面仍会尝试解析
        if (js == null || !js.has(GTaskStringUtils.META_HEAD_NOTE)) {
            Log.w(TAG, "setContentByLocalJSON: nothing is avaiable");
        }

        try {
            JSONObject folder = js.getJSONObject(GTaskStringUtils.META_HEAD_NOTE);

            if (folder.getInt(NoteColumns.TYPE) == Notes.TYPE_FOLDER) {
                // 普通文件夹：取摘要作为名称，并加上 MIUI 前缀以便识别来源
                String name = folder.getString(NoteColumns.SNIPPET);
                setName(GTaskStringUtils.MIUI_FOLDER_PREFFIX + name);
            } else if (folder.getInt(NoteColumns.TYPE) == Notes.TYPE_SYSTEM) {
                // 系统文件夹按 id 映射成固定的列表名称
                if (folder.getLong(NoteColumns.ID) == Notes.ID_ROOT_FOLDER)
                    // 根文件夹对应“默认”列表
                    setName(GTaskStringUtils.MIUI_FOLDER_PREFFIX + GTaskStringUtils.FOLDER_DEFAULT);
                else if (folder.getLong(NoteColumns.ID) == Notes.ID_CALL_RECORD_FOLDER)
                    // 通话记录文件夹对应“通话记录”列表
                    setName(GTaskStringUtils.MIUI_FOLDER_PREFFIX
                            + GTaskStringUtils.FOLDER_CALL_NOTE);
                else
                    Log.e(TAG, "invalid system folder");
            } else {
                Log.e(TAG, "error type");
            }
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
        }
    }

    /**
     * 功能说明：把列表内容打包成本地文件夹 JSON（去掉 MIUI 前缀，并识别系统文件夹）
     * @return 本地 JSON 对象；构造失败时返回 null
     */
    public JSONObject getLocalJSONFromContent() {
        try {
            JSONObject js = new JSONObject();
            JSONObject folder = new JSONObject();

            String folderName = getName();
            // 去掉名称中的 MIUI 前缀，恢复本地文件夹原名
            if (getName().startsWith(GTaskStringUtils.MIUI_FOLDER_PREFFIX))
                folderName = folderName.substring(GTaskStringUtils.MIUI_FOLDER_PREFFIX.length(),
                        folderName.length());
            folder.put(NoteColumns.SNIPPET, folderName);
            // 默认文件夹与通话记录文件夹映射回系统文件夹，其余按普通文件夹处理
            if (folderName.equals(GTaskStringUtils.FOLDER_DEFAULT)
                    || folderName.equals(GTaskStringUtils.FOLDER_CALL_NOTE))
                folder.put(NoteColumns.TYPE, Notes.TYPE_SYSTEM);
            else
                folder.put(NoteColumns.TYPE, Notes.TYPE_FOLDER);

            js.put(GTaskStringUtils.META_HEAD_NOTE, folder);

            return js;
        } catch (JSONException e) {
            Log.e(TAG, e.toString());
            e.printStackTrace();
            return null;
        }
    }

    /**
     * 功能说明：对比本地文件夹记录与服务器列表状态，决定同步动作（文件夹冲突时以本地修改为准）
     * @param c 指向本地数据库文件夹记录的游标
     * @return 同步动作常量（见 Node 的 SYNC_ACTION_* 定义）
     */
    public int getSyncAction(Cursor c) {
        try {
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
                    // for folder conflicts, just apply local modification
                    // 文件夹冲突时不合并，直接用本地修改覆盖远端
                    return SYNC_ACTION_UPDATE_REMOTE;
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
     * 功能说明：获取子任务数量
     * @return 子任务个数
     */
    public int getChildTaskCount() {
        return mChildren.size();
    }

    /**
     * 功能说明：向列表末尾追加子任务，并自动维护其前兄弟与父节点引用
     * @param task 待添加的任务；为 null 或已在列表中时不做任何事
     * @return 添加成功返回 true
     */
    public boolean addChildTask(Task task) {
        boolean ret = false;
        // 防止空引用与重复添加
        if (task != null && !mChildren.contains(task)) {
            ret = mChildren.add(task);
            if (ret) {
                // need to set prior sibling and parent
                // 新任务是最后一项，其前兄弟即原来的最后一项
                task.setPriorSibling(mChildren.isEmpty() ? null : mChildren
                        .get(mChildren.size() - 1));
                task.setParent(this);
            }
        }
        return ret;
    }

    /**
     * 功能说明：把子任务插入到指定位置，并修复前后邻居的兄弟引用
     * @param task 待插入的任务
     * @param index 目标位置（0 表示最前）
     * @return 插入成功返回 true；位置越界返回 false
     */
    public boolean addChildTask(Task task, int index) {
        // 位置越界直接拒绝
        if (index < 0 || index > mChildren.size()) {
            Log.e(TAG, "add child task: invalid index");
            return false;
        }

        int pos = mChildren.indexOf(task);
        // 任务不在列表中才插入，避免重复
        if (task != null && pos == -1) {
            mChildren.add(index, task);

            // update the task list
            // 找出插入位置的前后相邻任务，修正它们的兄弟引用
            Task preTask = null;
            Task afterTask = null;
            if (index != 0)
                preTask = mChildren.get(index - 1);
            if (index != mChildren.size() - 1)
                afterTask = mChildren.get(index + 1);

            task.setPriorSibling(preTask);
            // 后一个任务的前兄弟变为新插入的任务
            if (afterTask != null)
                afterTask.setPriorSibling(task);
        }

        return true;
    }

    /**
     * 功能说明：从列表移除子任务，并修复其前后邻居的兄弟引用
     * @param task 待移除的任务
     * @return 移除成功返回 true；任务不在列表中返回 false
     */
    public boolean removeChildTask(Task task) {
        boolean ret = false;
        int index = mChildren.indexOf(task);
        if (index != -1) {
            ret = mChildren.remove(task);

            if (ret) {
                // reset prior sibling and parent
                // 断开任务与原列表的关系
                task.setPriorSibling(null);
                task.setParent(null);

                // update the task list
                // 被移除的不是最后一项时，其后继需要重新挂接前兄弟
                if (index != mChildren.size()) {
                    mChildren.get(index).setPriorSibling(
                            index == 0 ? null : mChildren.get(index - 1));
                }
            }
        }
        return ret;
    }

    /**
     * 功能说明：把子任务移动到新位置（先移除再插入）
     * @param task 待移动的任务
     * @param index 目标位置
     * @return 移动成功返回 true；参数非法或任务不在列表中返回 false
     */
    public boolean moveChildTask(Task task, int index) {

        // 目标位置越界直接拒绝
        if (index < 0 || index >= mChildren.size()) {
            Log.e(TAG, "move child task: invalid index");
            return false;
        }

        int pos = mChildren.indexOf(task);
        // 任务必须已在列表中
        if (pos == -1) {
            Log.e(TAG, "move child task: the task should in the list");
            return false;
        }

        // 位置没变则无需移动
        if (pos == index)
            return true;
        // 先移除再按新位置插入，两步都成功才算移动成功
        return (removeChildTask(task) && addChildTask(task, index));
    }

    /**
     * 功能说明：按 gid 查找子任务
     * @param gid 任务的 GTask id
     * @return 找到的任务；找不到返回 null
     */
    public Task findChildTaskByGid(String gid) {
        // 顺序遍历，返回第一个 gid 匹配的任务
        for (int i = 0; i < mChildren.size(); i++) {
            Task t = mChildren.get(i);
            if (t.getGid().equals(gid)) {
                return t;
            }
        }
        return null;
    }

    /**
     * 功能说明：获取子任务在列表中的位置
     * @param task 子任务
     * @return 位置索引；不在列表中返回 -1
     */
    public int getChildTaskIndex(Task task) {
        return mChildren.indexOf(task);
    }

    /**
     * 功能说明：按位置获取子任务
     * @param index 位置索引
     * @return 对应任务；位置越界返回 null
     */
    public Task getChildTaskByIndex(int index) {
        // 位置越界返回 null
        if (index < 0 || index >= mChildren.size()) {
            Log.e(TAG, "getTaskByIndex: invalid index");
            return null;
        }
        return mChildren.get(index);
    }

    /**
     * 功能说明：按 gid 查找子任务
     * @param gid 任务的 GTask id
     * @return 找到的任务；找不到返回 null
     */
    public Task getChilTaskByGid(String gid) {
        for (Task task : mChildren) {
            if (task.getGid().equals(gid))
                return task;
        }
        return null;
    }

    /**
     * 功能说明：获取全部子任务列表
     * @return 子任务集合（返回内部引用，外部不应直接修改其顺序）
     */
    public ArrayList<Task> getChildTaskList() {
        return this.mChildren;
    }

    /**
     * 功能说明：设置列表的顺序索引
     * @param index 新的索引值
     */
    public void setIndex(int index) {
        this.mIndex = index;
    }

    /**
     * 功能说明：获取列表的顺序索引
     * @return 索引值
     */
    public int getIndex() {
        return this.mIndex;
    }
}
