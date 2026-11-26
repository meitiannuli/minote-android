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
import android.text.format.DateUtils;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser.NoteItemBgResources;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;

/**
 * 类名：NotesGridAdapter
 * 功能：便签卡片网格适配器（基于 RecyclerView），把便签游标数据绑定到两列错落卡片上，并维护多选模式下的勾选状态
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class NotesGridAdapter extends RecyclerView.Adapter<NotesGridAdapter.CardHolder> {
    /** 日志标签。 */
    private static final String TAG = "NotesGridAdapter";

    /**
     * 接口名：OnNoteCardListener
     * 功能：卡片点击与长按回调，由列表界面实现具体的打开/多选/文件夹菜单逻辑
     */
    public interface OnNoteCardListener {
        /**
         * 功能说明：卡片被点击时回调
         * @param position 卡片在列表中的位置
         * @param data 卡片对应的便签数据
         */
        void onNoteClick(int position, NoteItemData data);

        /**
         * 功能说明：卡片被长按时回调
         * @param position 卡片在列表中的位置
         * @param data 卡片对应的便签数据
         */
        void onNoteLongClick(int position, NoteItemData data);
    }

    /** 上下文。 */
    private final Context mContext;
    /** 便签数据游标，由列表界面的异步查询结果提供。 */
    private Cursor mCursor;
    /** 点击回调。 */
    private final OnNoteCardListener mListener;
    /** 勾选状态表：以列表位置为键记录是否勾选。 */
    private final HashMap<Integer, Boolean> mSelectedIndex = new HashMap<Integer, Boolean>();
    /** 是否处于多选模式。 */
    private boolean mChoiceMode;
    /** 便签（不含文件夹）数量，供“全选”判断。 */
    private int mNotesCount;

    /**
     * 功能说明：构造适配器
     * @param context 上下文
     * @param listener 卡片点击回调
     */
    public NotesGridAdapter(Context context, OnNoteCardListener listener) {
        mContext = context;
        mListener = listener;
    }

    /**
     * 功能说明：创建卡片视图并绑定点击/长按监听
     * @param parent 父容器
     * @param viewType 视图类型，本适配器只有一种
     * @return 卡片视图持有者
     */
    @NonNull
    @Override
    public CardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(mContext).inflate(R.layout.note_grid_item, parent, false);
        final CardHolder holder = new CardHolder(view);
        // 点击：普通模式打开便签/文件夹，多选模式切换勾选
        view.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return;
                }
                NoteItemData data = getItemData(position);
                if (data != null && mListener != null) {
                    mListener.onNoteClick(position, data);
                }
            }
        });
        // 长按：便签进入多选，文件夹弹出操作菜单
        view.setOnLongClickListener(new View.OnLongClickListener() {
            public boolean onLongClick(View v) {
                int position = holder.getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) {
                    return false;
                }
                NoteItemData data = getItemData(position);
                if (data != null && mListener != null) {
                    mListener.onNoteLongClick(position, data);
                    return true;
                }
                return false;
            }
        });
        return holder;
    }

    /**
     * 功能说明：把指定位置的便签数据绑定到卡片视图
     * @param holder 卡片视图持有者
     * @param position 卡片位置
     */
    @Override
    public void onBindViewHolder(@NonNull CardHolder holder, int position) {
        if (mCursor == null || !mCursor.moveToPosition(position)) {
            return;
        }
        NoteItemData data = new NoteItemData(mContext, mCursor);
        holder.bind(data, mChoiceMode, isSelectedItem(position));
    }

    /**
     * 功能说明：返回卡片总数
     * @return 卡片数量
     */
    @Override
    public int getItemCount() {
        return mCursor == null ? 0 : mCursor.getCount();
    }

    /**
     * 功能说明：取出指定位置的便签数据
     * @param position 卡片位置
     * @return 便签数据；位置无效时返回 null
     */
    public NoteItemData getItemData(int position) {
        if (mCursor == null || !mCursor.moveToPosition(position)) {
            return null;
        }
        return new NoteItemData(mContext, mCursor);
    }

    /**
     * 功能说明：更换数据游标并刷新网格，同时重新统计便签数量
     * @param cursor 新的查询结果；传 null 表示清空
     */
    public void changeCursor(Cursor cursor) {
        if (mCursor != null && mCursor != cursor) {
            mCursor.close();
        }
        mCursor = cursor;
        mSelectedIndex.clear();
        calcNotesCount();
        notifyDataSetChanged();
    }

    /**
     * 功能说明：统计便签（不含文件夹）数量，供“全选/取消全选”判断
     */
    private void calcNotesCount() {
        mNotesCount = 0;
        if (mCursor == null) {
            return;
        }
        for (int i = 0; i < mCursor.getCount(); i++) {
            if (mCursor.moveToPosition(i) && NoteItemData.getNoteType(mCursor) == Notes.TYPE_NOTE) {
                mNotesCount++;
            }
        }
    }

    /**
     * 功能说明：设置多选模式，切换时清空旧的勾选记录
     * @param mode true 进入多选模式
     */
    public void setChoiceMode(boolean mode) {
        mSelectedIndex.clear();
        mChoiceMode = mode;
        notifyDataSetChanged();
    }

    /**
     * 功能说明：查询当前是否处于多选模式
     * @return true 表示多选模式
     */
    public boolean isInChoiceMode() {
        return mChoiceMode;
    }

    /**
     * 功能说明：记录指定位置卡片的勾选状态并刷新
     * @param position 卡片位置
     * @param checked 是否勾选
     */
    public void setCheckedItem(final int position, final boolean checked) {
        mSelectedIndex.put(position, checked);
        notifyItemChanged(position);
    }

    /**
     * 功能说明：查询指定位置卡片是否被勾选
     * @param position 卡片位置
     * @return true 表示已勾选
     */
    public boolean isSelectedItem(final int position) {
        Boolean checked = mSelectedIndex.get(position);
        return checked != null && checked;
    }

    /**
     * 功能说明：全选或取消全选（文件夹不参与勾选）
     * @param checked true 全选
     */
    public void selectAll(boolean checked) {
        for (int i = 0; i < getItemCount(); i++) {
            if (mCursor != null && mCursor.moveToPosition(i)
                    && NoteItemData.getNoteType(mCursor) == Notes.TYPE_NOTE) {
                mSelectedIndex.put(i, checked);
            }
        }
        notifyDataSetChanged();
    }

    /**
     * 功能说明：返回所有被勾选便签的数据库 ID 集合
     * @return 被勾选便签的 ID 集合
     */
    public HashSet<Long> getSelectedItemIds() {
        HashSet<Long> itemSet = new HashSet<Long>();
        for (Integer position : mSelectedIndex.keySet()) {
            if (mSelectedIndex.get(position)) {
                NoteItemData data = getItemData(position);
                if (data == null) {
                    continue;
                }
                if (data.getId() == Notes.ID_ROOT_FOLDER) {
                    // 根目录不是普通便签，正常情况下不会出现在这里
                    Log.d(TAG, "Wrong item id, should not happen");
                } else {
                    itemSet.add(data.getId());
                }
            }
        }
        return itemSet;
    }

    /**
     * 功能说明：返回与选中便签关联的桌面小部件属性集合，删除便签后据此刷新小部件
     * @return 小部件属性集合
     */
    public HashSet<NotesListAdapter.AppWidgetAttribute> getSelectedWidget() {
        HashSet<NotesListAdapter.AppWidgetAttribute> itemSet = new HashSet<NotesListAdapter.AppWidgetAttribute>();
        for (Integer position : mSelectedIndex.keySet()) {
            if (mSelectedIndex.get(position)) {
                NoteItemData data = getItemData(position);
                if (data == null) {
                    Log.e(TAG, "Invalid cursor");
                    return null;
                }
                NotesListAdapter.AppWidgetAttribute widget = new NotesListAdapter.AppWidgetAttribute();
                // 记录便签关联的小部件 ID 与类型，供删除后刷新小部件
                widget.widgetId = data.getWidgetId();
                widget.widgetType = data.getWidgetType();
                itemSet.add(widget);
            }
        }
        return itemSet;
    }

    /**
     * 功能说明：统计当前被勾选的卡片数量
     * @return 被勾选数量
     */
    public int getSelectedCount() {
        Collection<Boolean> values = mSelectedIndex.values();
        int count = 0;
        Iterator<Boolean> iter = values.iterator();
        while (iter.hasNext()) {
            if (iter.next()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 功能说明：判断是否已勾选全部便签
     * @return true 表示已全选
     */
    public boolean isAllSelected() {
        int checkedCount = getSelectedCount();
        return (checkedCount != 0 && checkedCount == mNotesCount);
    }

    /**
     * 类名：CardHolder
     * 功能：单张便签卡片的视图持有者，负责把便签数据渲染成卡片内容
     */
    static class CardHolder extends RecyclerView.ViewHolder {
        /** 卡片内容容器，背景色随便签颜色变化。 */
        private final View mCardContent;
        /** 标题/正文文本。 */
        private final TextView mTitle;
        /** 文件夹类型图标：便签不显示，用于区分“文件夹”和“便签”。 */
        private final ImageView mTypeIcon;
        /** 相对时间文本（文件夹改为显示便签数量）。 */
        private final TextView mTime;
        /** 多选勾选框。 */
        private final CheckBox mCheckBox;
        /** 提醒图标。 */
        private final ImageView mAlert;
        /** 图片附件角标。 */
        private final ImageView mAttachment;
        /** 置顶角标。 */
        private final ImageView mPin;

        /**
         * 功能说明：绑定布局中的各子控件
         * @param itemView 卡片根视图
         */
        CardHolder(View itemView) {
            super(itemView);
            mCardContent = itemView.findViewById(R.id.card_content);
            mTitle = (TextView) itemView.findViewById(R.id.tv_title);
            mTypeIcon = (ImageView) itemView.findViewById(R.id.iv_type_icon);
            mTime = (TextView) itemView.findViewById(R.id.tv_time);
            mCheckBox = (CheckBox) itemView.findViewById(android.R.id.checkbox);
            mAlert = (ImageView) itemView.findViewById(R.id.iv_alert_icon);
            mAttachment = (ImageView) itemView.findViewById(R.id.iv_attachment);
            mPin = (ImageView) itemView.findViewById(R.id.iv_pin);
        }

        /**
         * 功能说明：把一条便签数据渲染到卡片：正文（多行，行数随内容长度变化以形成错落效果）、时间、勾选框与提醒图标
         * @param data 便签数据
         * @param choiceMode 是否多选模式
         * @param checked 是否勾选
         */
        void bind(NoteItemData data, boolean choiceMode, boolean checked) {
            Context context = itemView.getContext();
            // 只有便签参与多选，文件夹不显示勾选框
            if (choiceMode && data.getType() == Notes.TYPE_NOTE) {
                mCheckBox.setVisibility(View.VISIBLE);
                mCheckBox.setChecked(checked);
            } else {
                mCheckBox.setVisibility(View.GONE);
            }
            // 默认不显示附件角标，仅带图便签在下面打开
            mAttachment.setVisibility(View.GONE);
            if (mPin != null) {
                mPin.setVisibility(View.GONE);
            }

            String text;
            String secondLine;
            if (data.getId() == Notes.ID_CALL_RECORD_FOLDER) {
                // 通话记录文件夹：显示专属名称，第二行显示条数
                text = context.getString(R.string.call_record_folder_name);
                mTypeIcon.setVisibility(View.VISIBLE);
                mTitle.setMaxLines(2);
                mAlert.setImageResource(R.drawable.call_record);
                mAlert.setVisibility(View.VISIBLE);
                secondLine = formatCount(context, data.getNotesCount());
            } else if (data.getType() == Notes.TYPE_FOLDER) {
                // 普通文件夹：显示文件夹图标 + 文件夹名，第二行显示“空文件夹 / N 条便签”
                text = data.getSnippet();
                mTypeIcon.setVisibility(View.VISIBLE);
                mTitle.setMaxLines(2);
                mAlert.setVisibility(View.GONE);
                secondLine = formatCount(context, data.getNotesCount());
            } else {
                // 普通便签：正文按内容长度决定显示行数，形成两列高矮不一的卡片；图片占位符换成可读文字
                text = DataUtils.stripImagePlaceholders(data.getSnippet());
                if (text == null) {
                    text = "";
                }
                mTypeIcon.setVisibility(View.GONE);
                mTitle.setMaxLines(computeMaxLines(text));
                if (data.hasAlert()) {
                    mAlert.setImageResource(R.drawable.clock);
                    mAlert.setVisibility(View.VISIBLE);
                } else {
                    mAlert.setVisibility(View.GONE);
                }
                // 图片便签在卡片右下角显示一个角标
                mAttachment.setVisibility(data.hasAttachment() ? View.VISIBLE : View.GONE);
            if (mPin != null) {
                mPin.setVisibility(data.isPinned() ? View.VISIBLE : View.GONE);
            }
                // 便签第二行用相对时间，如“3 分钟前”
                secondLine = DateUtils.getRelativeTimeSpanString(data.getModifiedDate()).toString();
            }
            mTitle.setText(text);
            mTime.setText(secondLine);

            // 便签使用自身背景色，文件夹使用统一的文件夹背景
            if (data.getType() == Notes.TYPE_NOTE) {
                mCardContent.setBackgroundResource(NoteItemBgResources.getNoteBgSingleRes(data
                        .getBgColorId()));
            } else {
                mCardContent.setBackgroundResource(NoteItemBgResources.getFolderBgRes());
            }
        }

        /**
         * 功能说明：格式化文件夹的便签数量文案，空文件夹单独提示，避免出现“（0）”这种看不懂的写法
         * @param context 上下文
         * @param count 文件夹内便签数量
         * @return 展示文案
         */
        private String formatCount(Context context, int count) {
            if (count <= 0) {
                return context.getString(R.string.folder_empty);
            }
            return context.getString(R.string.format_folder_note_count, count);
        }

        /**
         * 功能说明：按正文长度估算卡片显示行数，让两列卡片高度错落
         * @param text 正文文本
         * @return 显示行数（2~6 行）
         */
        private int computeMaxLines(String text) {
            int length = text.length();
            if (length <= 20) {
                return 2;
            } else if (length <= 45) {
                return 3;
            } else if (length <= 80) {
                return 4;
            } else if (length <= 130) {
                return 5;
            }
            return 6;
        }
    }
}
