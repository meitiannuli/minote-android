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
import android.text.format.DateUtils;
import android.view.View;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser.NoteItemBgResources;


/**
 * 类名：NotesListItem
 * 功能：便签列表项的视图封装（继承 LinearLayout），负责把单条便签/文件夹数据渲染为列表中的一行
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NotesListItem extends LinearLayout {
    /** 提醒/类型图标（闹钟、通话记录图标）。 */
    private ImageView mAlert;
    /** 标题文本控件。 */
    private TextView mTitle;
    /** 修改时间文本控件。 */
    private TextView mTime;
    /** 通话记录条目的联系人姓名文本控件。 */
    private TextView mCallName;
    /** 当前列表项绑定的数据。 */
    private NoteItemData mItemData;
    /** 多选模式下的勾选框。 */
    private CheckBox mCheckBox;

    /**
     * 功能说明：构造列表项视图：加载布局并获取各子控件引用
     * @param context 上下文
     */
    public NotesListItem(Context context) {
        super(context);
        inflate(context, R.layout.note_item, this);
        mAlert = (ImageView) findViewById(R.id.iv_alert_icon);
        mTitle = (TextView) findViewById(R.id.tv_title);
        mTime = (TextView) findViewById(R.id.tv_time);
        mCallName = (TextView) findViewById(R.id.tv_name);
        mCheckBox = (CheckBox) findViewById(android.R.id.checkbox);
    }

    /**
     * 功能说明：把一条列表项数据渲染到视图：根据多选模式与条目类型（文件夹/通话记录/普通便签）设置各控件的显示
     * @param context 上下文
     * @param data 列表项数据
     * @param choiceMode 是否处于多选模式
     * @param checked 该项是否已被勾选
     */
    public void bind(Context context, NoteItemData data, boolean choiceMode, boolean checked) {
        // 多选模式下仅便签显示勾选框，文件夹不参与批量选择
        if (choiceMode && data.getType() == Notes.TYPE_NOTE) {
            mCheckBox.setVisibility(View.VISIBLE);
            mCheckBox.setChecked(checked);
        } else {
            mCheckBox.setVisibility(View.GONE);
        }

        mItemData = data;
        if (data.getId() == Notes.ID_CALL_RECORD_FOLDER) {
            // 通话记录文件夹本身：显示专属图标、文件夹名与文件数
            mCallName.setVisibility(View.GONE);
            mAlert.setVisibility(View.VISIBLE);
            mTitle.setTextAppearance(context, R.style.TextAppearancePrimaryItem);
            mTitle.setText(context.getString(R.string.call_record_folder_name)
                    + context.getString(R.string.format_folder_files_count, data.getNotesCount()));
            mAlert.setImageResource(R.drawable.call_record);
        } else if (data.getParentId() == Notes.ID_CALL_RECORD_FOLDER) {
            // 通话记录文件夹下的条目：显示联系人姓名与便签摘要
            mCallName.setVisibility(View.VISIBLE);
            mCallName.setText(data.getCallName());
            mTitle.setTextAppearance(context,R.style.TextAppearanceSecondaryItem);
            mTitle.setText(DataUtils.getFormattedSnippet(data.getSnippet()));
            // 设置了提醒的便签显示闹钟图标
            if (data.hasAlert()) {
                mAlert.setImageResource(R.drawable.clock);
                mAlert.setVisibility(View.VISIBLE);
            } else {
                mAlert.setVisibility(View.GONE);
            }
        } else {
            mCallName.setVisibility(View.GONE);
            mTitle.setTextAppearance(context, R.style.TextAppearancePrimaryItem);

            if (data.getType() == Notes.TYPE_FOLDER) {
                // 普通文件夹：显示文件夹名与所含文件数
                mTitle.setText(data.getSnippet()
                        + context.getString(R.string.format_folder_files_count,
                                data.getNotesCount()));
                mAlert.setVisibility(View.GONE);
            } else {
                // 普通便签：显示摘要，有提醒则显示闹钟图标
                mTitle.setText(DataUtils.getFormattedSnippet(data.getSnippet()));
                if (data.hasAlert()) {
                    mAlert.setImageResource(R.drawable.clock);
                    mAlert.setVisibility(View.VISIBLE);
                } else {
                    mAlert.setVisibility(View.GONE);
                }
            }
        }
        // 用相对时间格式显示修改时间，如“3 分钟前”
        mTime.setText(DateUtils.getRelativeTimeSpanString(data.getModifiedDate()));

        setBackground(data);
    }

    /**
     * 功能说明：根据便签的背景色及其在分组中的位置（单条/末条/首条/中间）选择对应的背景资源，文件夹使用统一的文件夹背景
     * @param data 列表项数据
     */
    private void setBackground(NoteItemData data) {
        int id = data.getBgColorId();
        if (data.getType() == Notes.TYPE_NOTE) {
            // 便签按分组位置选择背景：独立单条/分组末条/分组首条/分组中间
            if (data.isSingle() || data.isOneFollowingFolder()) {
                setBackgroundResource(NoteItemBgResources.getNoteBgSingleRes(id));
            } else if (data.isLast()) {
                setBackgroundResource(NoteItemBgResources.getNoteBgLastRes(id));
            } else if (data.isFirst() || data.isMultiFollowingFolder()) {
                setBackgroundResource(NoteItemBgResources.getNoteBgFirstRes(id));
            } else {
                setBackgroundResource(NoteItemBgResources.getNoteBgNormalRes(id));
            }
        } else {
            // 文件夹使用统一的文件夹背景样式
            setBackgroundResource(NoteItemBgResources.getFolderBgRes());
        }
    }

    /**
     * 功能说明：返回当前列表项绑定的数据，供点击时判断条目类型
     * @return 列表项数据
     */
    public NoteItemData getItemData() {
        return mItemData;
    }
}
