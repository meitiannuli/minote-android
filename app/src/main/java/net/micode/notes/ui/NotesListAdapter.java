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

import android.content.Context;
import android.database.Cursor;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CursorAdapter;

import net.micode.notes.data.Notes;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;


/**
 * 类名：NotesListAdapter
 * 功能：便签列表的数据适配器（继承 CursorAdapter），负责把数据库游标中的数据绑定到列表项视图，并维护多选模式下的勾选状态
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NotesListAdapter extends CursorAdapter {
    /** 日志标签，用于记录本类相关日志。 */
    private static final String TAG = "NotesListAdapter";
    /** 上下文，用于创建视图和读取数据。 */
    private Context mContext;
    /** 多选状态记录表：以列表项位置为键，记录每项是否被勾选。 */
    private HashMap<Integer, Boolean> mSelectedIndex;
    /** 列表中便签（非文件夹）的总数，用于判断是否“全选”。 */
    private int mNotesCount;
    /** 是否处于多选模式。 */
    private boolean mChoiceMode;

    /**
     * 静态内部类：桌面小部件属性
     * 功能：记录与便签关联的桌面小部件 ID 和类型，删除便签后据此刷新对应小部件
     */
    public static class AppWidgetAttribute {
        /** 桌面小部件 ID。 */
        public int widgetId;
        /** 桌面小部件类型（2x2 / 4x4）。 */
        public int widgetType;
    };

    /**
     * 功能说明：构造适配器，初始化多选状态记录表与上下文
     * @param context 界面上下文
     */
    public NotesListAdapter(Context context) {
        super(context, null);
        mSelectedIndex = new HashMap<Integer, Boolean>();
        mContext = context;
        mNotesCount = 0;
    }

    /**
     * 功能说明：为列表创建新的列表项视图（CursorAdapter 的视图创建回调）
     * @param context 上下文
     * @param cursor 数据库游标
     * @param parent 父视图容器
     * @return 新建的列表项视图
     */
    @Override
    public View newView(Context context, Cursor cursor, ViewGroup parent) {
        return new NotesListItem(context);
    }

    /**
     * 功能说明：把游标当前行的数据绑定到列表项视图，连同多选模式与勾选状态一起传给视图渲染
     * @param view 要绑定的列表项视图
     * @param context 上下文
     * @param cursor 指向当前行的数据库游标
     */
    @Override
    public void bindView(View view, Context context, Cursor cursor) {
        if (view instanceof NotesListItem) {
            // 从游标封装出列表项数据，并把勾选状态一并传给视图
            NoteItemData itemData = new NoteItemData(context, cursor);
            ((NotesListItem) view).bind(context, itemData, mChoiceMode,
                    isSelectedItem(cursor.getPosition()));
        }
    }

    /**
     * 功能说明：记录指定位置列表项的勾选状态，并刷新列表显示
     * @param position 列表项位置
     * @param checked 是否勾选
     */
    public void setCheckedItem(final int position, final boolean checked) {
        mSelectedIndex.put(position, checked);
        // 状态变化后刷新列表，让勾选框立即更新
        notifyDataSetChanged();
    }

    /**
     * 功能说明：查询当前是否处于多选模式
     * @return true 表示处于多选模式
     */
    public boolean isInChoiceMode() {
        return mChoiceMode;
    }

    /**
     * 功能说明：设置多选模式；切换模式时清空旧的勾选记录，避免脏状态残留
     * @param mode true 进入多选模式，false 恢复正常模式
     */
    public void setChoiceMode(boolean mode) {
        // 模式切换时清空记录，防止上次的选择状态影响本次
        mSelectedIndex.clear();
        mChoiceMode = mode;
    }

    /**
     * 功能说明：全选或全不选列表中的所有便签（文件夹不参与勾选）
     * @param checked true 全选，false 全不选
     */
    public void selectAll(boolean checked) {
        Cursor cursor = getCursor();
        for (int i = 0; i < getCount(); i++) {
            if (cursor.moveToPosition(i)) {
                // 只勾选便签类型，文件夹不能批量操作
                if (NoteItemData.getNoteType(cursor) == Notes.TYPE_NOTE) {
                    setCheckedItem(i, checked);
                }
            }
        }
    }

    /**
     * 功能说明：返回所有被勾选便签的数据库 ID 集合，供批量删除/移动操作使用
     * @return 被勾选便签的 ID 集合
     */
    public HashSet<Long> getSelectedItemIds() {
        HashSet<Long> itemSet = new HashSet<Long>();
        for (Integer position : mSelectedIndex.keySet()) {
            if (mSelectedIndex.get(position) == true) {
                Long id = getItemId(position);
                if (id == Notes.ID_ROOT_FOLDER) {
                    // 根目录不是普通便签，正常情况下不会出现在这里
                    Log.d(TAG, "Wrong item id, should not happen");
                } else {
                    itemSet.add(id);
                }
            }
        }

        return itemSet;
    }

    /**
     * 功能说明：返回与选中便签关联的桌面小部件属性集合，删除便签后据此刷新小部件
     * @return 小部件属性集合；游标无效时返回 null
     */
    public HashSet<AppWidgetAttribute> getSelectedWidget() {
        HashSet<AppWidgetAttribute> itemSet = new HashSet<AppWidgetAttribute>();
        for (Integer position : mSelectedIndex.keySet()) {
            if (mSelectedIndex.get(position) == true) {
                Cursor c = (Cursor) getItem(position);
                if (c != null) {
                    AppWidgetAttribute widget = new AppWidgetAttribute();
                    NoteItemData item = new NoteItemData(mContext, c);
                    // 记录便签关联的小部件 ID 与类型，供删除后刷新小部件
                    widget.widgetId = item.getWidgetId();
                    widget.widgetType = item.getWidgetType();
                    itemSet.add(widget);
                    /**
                     * Don't close cursor here, only the adapter could close it
                     * 中文补充：此处不能关闭游标，游标的生命周期由适配器统一管理
                     */
                } else {
                    Log.e(TAG, "Invalid cursor");
                    return null;
                }
            }
        }
        return itemSet;
    }

    /**
     * 功能说明：统计当前被勾选列表项的数量
     * @return 被勾选数量
     */
    public int getSelectedCount() {
        Collection<Boolean> values = mSelectedIndex.values();
        if (null == values) {
            return 0;
        }
        Iterator<Boolean> iter = values.iterator();
        int count = 0;
        // 遍历勾选状态集合，累加被勾选的数量
        while (iter.hasNext()) {
            if (true == iter.next()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 功能说明：判断是否已勾选全部便签，用于切换“全选/取消全选”菜单
     * @return true 表示已全选
     */
    public boolean isAllSelected() {
        int checkedCount = getSelectedCount();
        // 至少勾选一项且数量等于便签总数才算全选，避免空列表被误判
        return (checkedCount != 0 && checkedCount == mNotesCount);
    }

    /**
     * 功能说明：查询指定位置的列表项是否被勾选
     * @param position 列表项位置
     * @return true 表示已勾选
     */
    public boolean isSelectedItem(final int position) {
        // 未记录过的位置视为未勾选
        if (null == mSelectedIndex.get(position)) {
            return false;
        }
        return mSelectedIndex.get(position);
    }

    /**
     * 功能说明：数据内容变化时回调：重新统计便签总数，保证“全选”判断准确
     */
    @Override
    protected void onContentChanged() {
        super.onContentChanged();
        calcNotesCount();
    }

    /**
     * 功能说明：更换游标时回调：游标变化后列表数量可能改变，需要重新统计便签总数
     * @param cursor 新游标
     */
    @Override
    public void changeCursor(Cursor cursor) {
        super.changeCursor(cursor);
        calcNotesCount();
    }

    /**
     * 功能说明：遍历游标统计便签（非文件夹）总数，供全选判断使用
     */
    private void calcNotesCount() {
        mNotesCount = 0;
        for (int i = 0; i < getCount(); i++) {
            Cursor c = (Cursor) getItem(i);
            if (c != null) {
                // 只统计便签类型，文件夹不参与全选判断
                if (NoteItemData.getNoteType(c) == Notes.TYPE_NOTE) {
                    mNotesCount++;
                }
            } else {
                Log.e(TAG, "Invalid cursor");
                return;
            }
        }
    }
}
