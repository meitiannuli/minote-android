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
import android.view.View;
import android.view.ViewGroup;
import android.widget.CursorAdapter;
import android.widget.LinearLayout;
import android.widget.TextView;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;


/**
 * 类名：FoldersListAdapter
 * 功能：文件夹列表适配器，把数据库中的文件夹数据绑定到列表视图，供用户选择笔记移动的目标文件夹
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class FoldersListAdapter extends CursorAdapter {
    /** 数据库查询的投影列：只需文件夹 id 与名称两列 */
    public static final String [] PROJECTION = {
        NoteColumns.ID,
        NoteColumns.SNIPPET
    };

    /** 查询结果中文件夹 id 列的下标 */
    public static final int ID_COLUMN   = 0;
    /** 查询结果中文件夹名称列的下标 */
    public static final int NAME_COLUMN = 1;

    /**
     * 功能说明：构造文件夹列表适配器，把数据库游标中的文件夹数据与列表绑定
     * @param context 上下文
     * @param c 查询文件夹数据的数据库游标
     */
    public FoldersListAdapter(Context context, Cursor c) {
        super(context, c);
        // TODO Auto-generated constructor stub
    }

    /**
     * 功能说明：为列表项创建新的视图，直接返回自定义的文件夹列表项控件
     * @param context 上下文
     * @param cursor 当前游标（此处未使用）
     * @param parent 列表项所属的父容器
     * @return 新建的文件夹列表项视图
     */
    @Override
    public View newView(Context context, Cursor cursor, ViewGroup parent) {
        return new FolderListItem(context);
    }

    /**
     * 功能说明：把游标当前位置的文件夹数据绑定到列表项视图上
     * @param view 待绑定的列表项视图
     * @param context 上下文
     * @param cursor 当前位置的游标
     */
    @Override
    public void bindView(View view, Context context, Cursor cursor) {
        // 仅当视图是文件夹列表项时才执行绑定，防御性判断
        if (view instanceof FolderListItem) {
            // 根文件夹显示"父文件夹"本地化文案，普通文件夹直接显示数据库中的名称
            String folderName = (cursor.getLong(ID_COLUMN) == Notes.ID_ROOT_FOLDER) ? context
                    .getString(R.string.menu_move_parent_folder) : cursor.getString(NAME_COLUMN);
            // 把解析出的名称显示到列表项上
            ((FolderListItem) view).bind(folderName);
        }
    }

    /**
     * 功能说明：获取指定位置文件夹的显示名称，根文件夹返回"父文件夹"文案
     * @param context 上下文
     * @param position 列表位置
     * @return 该位置文件夹的显示名称
     */
    public String getFolderName(Context context, int position) {
        // 取出该位置的游标，再解析其中的文件夹数据
        Cursor cursor = (Cursor) getItem(position);
        // 根文件夹（笔记移动的父文件夹）用本地化文案代替数据库中的名称
        return (cursor.getLong(ID_COLUMN) == Notes.ID_ROOT_FOLDER) ? context
                .getString(R.string.menu_move_parent_folder) : cursor.getString(NAME_COLUMN);
    }

    /** 文件夹列表项控件：一个显示文件夹名称的线性布局 */
    private class FolderListItem extends LinearLayout {
        /** 显示文件夹名称的文本控件 */
        private TextView mName;

        /**
         * 功能说明：构造文件夹列表项，加载布局并取得名称文本控件
         * @param context 上下文
         */
        public FolderListItem(Context context) {
            super(context);
            // 加载文件夹列表项布局文件
            inflate(context, R.layout.folder_list_item, this);
            // 从布局中找到名称文本控件
            mName = (TextView) findViewById(R.id.tv_folder_name);
        }

        /**
         * 功能说明：把文件夹名称显示到文本控件上
         * @param name 要显示的文件夹名称
         */
        public void bind(String name) {
            mName.setText(name);
        }
    }

}
