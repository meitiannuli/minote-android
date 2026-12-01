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
import android.text.TextUtils;

import net.micode.notes.data.Contact;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.tool.DataUtils;


/**
 * 类名：NoteItemData
 * 功能：便签列表项的数据封装，从数据库游标解析字段并提供各项查询接口
 * 所属模块：net.micode.notes.ui（界面层）

 */
public class NoteItemData {
    /** 查询便签列表时使用的数据库列投影，只取界面需要的字段 */
    static final String [] PROJECTION = new String [] {
        NoteColumns.ID,
        NoteColumns.ALERTED_DATE,
        NoteColumns.BG_COLOR_ID,
        NoteColumns.CREATED_DATE,
        NoteColumns.HAS_ATTACHMENT,
        NoteColumns.MODIFIED_DATE,
        NoteColumns.NOTES_COUNT,
        NoteColumns.PARENT_ID,
        NoteColumns.SNIPPET,
        NoteColumns.TYPE,
        NoteColumns.WIDGET_ID,
        NoteColumns.WIDGET_TYPE,
        NoteColumns.IS_PINNED,
    };

    /** 便签 id 列在 PROJECTION 中的下标 */
    private static final int ID_COLUMN                    = 0;
    /** 提醒时间列下标 */
    private static final int ALERTED_DATE_COLUMN          = 1;
    /** 背景色 id 列下标 */
    private static final int BG_COLOR_ID_COLUMN           = 2;
    /** 创建时间列下标 */
    private static final int CREATED_DATE_COLUMN          = 3;
    /** 是否含附件列下标 */
    private static final int HAS_ATTACHMENT_COLUMN        = 4;
    /** 修改时间列下标 */
    private static final int MODIFIED_DATE_COLUMN         = 5;
    /** 子便签条数列下标 */
    private static final int NOTES_COUNT_COLUMN           = 6;
    /** 父文件夹 id 列下标 */
    private static final int PARENT_ID_COLUMN             = 7;
    /** 内容摘要列下标 */
    private static final int SNIPPET_COLUMN               = 8;
    /** 类型（便签/文件夹等）列下标 */
    private static final int TYPE_COLUMN                  = 9;
    /** 小部件 id 列下标 */
    private static final int WIDGET_ID_COLUMN             = 10;
    /** 小部件类型列下标 */
    private static final int WIDGET_TYPE_COLUMN           = 11;
    /** 置顶状态列下标 */
    private static final int IS_PINNED_COLUMN             = 12;

    /** 便签或文件夹的 id */
    private long mId;
    /** 提醒时间（毫秒时间戳，0 表示未设置） */
    private long mAlertDate;
    /** 背景色 id */
    private int mBgColorId;
    /** 创建时间（毫秒时间戳） */
    private long mCreatedDate;
    /** 是否包含附件 */
    private boolean mHasAttachment;
    /** 最后修改时间（毫秒时间戳） */
    private long mModifiedDate;
    /** 该文件夹下包含的便签条数 */
    private int mNotesCount;
    /** 父文件夹 id */
    private long mParentId;
    /** 内容摘要（用于列表预览） */
    private String mSnippet;
    /** 条目类型（便签、文件夹或系统文件夹） */
    private int mType;
    /** 关联桌面小部件的 id */
    private int mWidgetId;
    /** 关联桌面小部件的类型 */
    private int mWidgetType;
    /** 是否置顶 */
    private boolean mIsPinned;
    /** 通话记录便签对应的联系人姓名 */
    private String mName;
    /** 通话记录便签对应的电话号码 */
    private String mPhoneNumber;

    /** 是否为列表中的最后一项 */
    private boolean mIsLastItem;
    /** 是否为列表中的第一项 */
    private boolean mIsFirstItem;
    /** 是否为列表中唯一的一项 */
    private boolean mIsOnlyOneItem;
    /** 是否紧跟文件夹后且文件夹下仅此一条便签 */
    private boolean mIsOneNoteFollowingFolder;
    /** 是否紧跟文件夹后且文件夹下有多条便签 */
    private boolean mIsMultiNotesFollowingFolder;

    /**
     * 功能说明：构造方法，从数据库游标的当前行解析出列表项所需的全部字段
     * @param context 上下文环境，用于查询通话记录的联系人信息
     * @param cursor 指向数据库查询结果的游标，当前行即待解析的记录
     */
    public NoteItemData(Context context, Cursor cursor) {
        mId = cursor.getLong(ID_COLUMN);
        mAlertDate = cursor.getLong(ALERTED_DATE_COLUMN);
        mBgColorId = cursor.getInt(BG_COLOR_ID_COLUMN);
        mCreatedDate = cursor.getLong(CREATED_DATE_COLUMN);
        mHasAttachment = (cursor.getInt(HAS_ATTACHMENT_COLUMN) > 0) ? true : false;
        mModifiedDate = cursor.getLong(MODIFIED_DATE_COLUMN);
        mNotesCount = cursor.getInt(NOTES_COUNT_COLUMN);
        mParentId = cursor.getLong(PARENT_ID_COLUMN);
        mSnippet = cursor.getString(SNIPPET_COLUMN);
        // 摘要中不应出现清单勾选标记，取出时统一去掉
        mSnippet = mSnippet.replace(NoteEditActivity.TAG_CHECKED, "").replace(
                NoteEditActivity.TAG_UNCHECKED, "");
        mType = cursor.getInt(TYPE_COLUMN);
        mWidgetId = cursor.getInt(WIDGET_ID_COLUMN);
        mWidgetType = cursor.getInt(WIDGET_TYPE_COLUMN);
        mIsPinned = cursor.getInt(IS_PINNED_COLUMN) > 0;

        mPhoneNumber = "";
        // 通话记录便签需要额外查出号码与联系人姓名
        if (mParentId == Notes.ID_CALL_RECORD_FOLDER) {
            mPhoneNumber = DataUtils.getCallNumberByNoteId(context.getContentResolver(), mId);
            if (!TextUtils.isEmpty(mPhoneNumber)) {
                mName = Contact.getContact(context, mPhoneNumber);
                // 查不到联系人时退而用号码充当显示名
                if (mName == null) {
                    mName = mPhoneNumber;
                }
            }
        }

        if (mName == null) {
            mName = "";
        }
        // 计算该项在列表中的位置特征（首项/末项/是否紧跟文件夹等）
        checkPostion(cursor);
    }

    /**
     * 功能说明：根据游标当前位置判断该条目在列表中的位置特征，供列表界面决定是否显示文件夹分组样式
     * @param cursor 数据库查询游标
     */
    private void checkPostion(Cursor cursor) {
        mIsLastItem = cursor.isLast() ? true : false;
        mIsFirstItem = cursor.isFirst() ? true : false;
        mIsOnlyOneItem = (cursor.getCount() == 1);
        mIsMultiNotesFollowingFolder = false;
        mIsOneNoteFollowingFolder = false;

        // 只有“非首项的便签”才可能紧跟某个文件夹，需要回看前一条记录
        if (mType == Notes.TYPE_NOTE && !mIsFirstItem) {
            int position = cursor.getPosition();
            if (cursor.moveToPrevious()) {
                // 前一条是文件夹时，判断其后是否还有更多便签，以区分“单条/多条紧跟文件夹”样式
                if (cursor.getInt(TYPE_COLUMN) == Notes.TYPE_FOLDER
                        || cursor.getInt(TYPE_COLUMN) == Notes.TYPE_SYSTEM) {
                    if (cursor.getCount() > (position + 1)) {
                        mIsMultiNotesFollowingFolder = true;
                    } else {
                        mIsOneNoteFollowingFolder = true;
                    }
                }
                // 游标必须移回原位置，否则会破坏外层遍历
                if (!cursor.moveToNext()) {
                    throw new IllegalStateException("cursor move to previous but can't move back");
                }
            }
        }
    }

    /**
     * 功能说明：判断该便签是否紧跟文件夹且是该文件夹下唯一一条便签
     * @return true 表示是文件夹下唯一的一条便签
     */
    public boolean isOneFollowingFolder() {
        return mIsOneNoteFollowingFolder;
    }

    /**
     * 功能说明：判断该便签是否紧跟文件夹且该文件夹下还有多条便签
     * @return true 表示文件夹下有多条便签
     */
    public boolean isMultiFollowingFolder() {
        return mIsMultiNotesFollowingFolder;
    }

    /**
     * 功能说明：判断该条目是否为列表最后一项
     * @return true 表示是最后一项
     */
    public boolean isLast() {
        return mIsLastItem;
    }

    /**
     * 功能说明：获取通话记录便签对应的联系人显示名
     * @return 联系人姓名，无联系人时为电话号码或空串
     */
    public String getCallName() {
        return mName;
    }

    /**
     * 功能说明：判断该条目是否为列表第一项
     * @return true 表示是第一项
     */
    public boolean isFirst() {
        return mIsFirstItem;
    }

    /**
     * 功能说明：判断该条目是否为列表中唯一的一项
     * @return true 表示列表只有这一项
     */
    public boolean isSingle() {
        return mIsOnlyOneItem;
    }

    /**
     * 功能说明：获取条目 id
     * @return 条目 id
     */
    public long getId() {
        return mId;
    }

    /**
     * 功能说明：获取提醒时间
     * @return 提醒时间（毫秒时间戳）
     */
    public long getAlertDate() {
        return mAlertDate;
    }

    /**
     * 功能说明：获取创建时间
     * @return 创建时间（毫秒时间戳）
     */
    public long getCreatedDate() {
        return mCreatedDate;
    }

    /**
     * 功能说明：判断该便签是否包含附件
     * @return true 表示包含附件
     */
    /**
     * 功能说明：返回该便签是否置顶
     * @return true 表示已置顶
     */
    public boolean isPinned() {
        return mIsPinned;
    }

    public boolean hasAttachment() {
        return mHasAttachment;
    }

    /**
     * 功能说明：获取最后修改时间
     * @return 修改时间（毫秒时间戳）
     */
    public long getModifiedDate() {
        return mModifiedDate;
    }

    /**
     * 功能说明：获取背景色 id
     * @return 背景色 id
     */
    public int getBgColorId() {
        return mBgColorId;
    }

    /**
     * 功能说明：获取父文件夹 id
     * @return 父文件夹 id
     */
    public long getParentId() {
        return mParentId;
    }

    /**
     * 功能说明：获取文件夹下包含的便签条数
     * @return 便签条数
     */
    public int getNotesCount() {
        return mNotesCount;
    }

    /**
     * 功能说明：获取所属文件夹 id（与 getParentId 语义相同，保留以兼容旧调用）
     * @return 文件夹 id
     */
    public long getFolderId () {
        return mParentId;
    }

    /**
     * 功能说明：获取条目类型
     * @return 类型值（便签、文件夹或系统文件夹）
     */
    public int getType() {
        return mType;
    }

    /**
     * 功能说明：获取关联桌面小部件的类型
     * @return 小部件类型
     */
    public int getWidgetType() {
        return mWidgetType;
    }

    /**
     * 功能说明：获取关联桌面小部件的 id
     * @return 小部件 id
     */
    public int getWidgetId() {
        return mWidgetId;
    }

    /**
     * 功能说明：获取内容摘要
     * @return 摘要文本（已去除清单勾选标记）
     */
    public String getSnippet() {
        return mSnippet;
    }

    /**
     * 功能说明：判断该便签是否设置了提醒
     * @return true 表示已设置提醒
     */
    public boolean hasAlert() {
        return (mAlertDate > 0);
    }

    /**
     * 功能说明：判断该条目是否为通话记录便签
     * @return true 表示位于通话记录文件夹且能查到电话号码
     */
    public boolean isCallRecord() {
        return (mParentId == Notes.ID_CALL_RECORD_FOLDER && !TextUtils.isEmpty(mPhoneNumber));
    }

    /**
     * 功能说明：直接从游标读取当前行的条目类型，供无需构造对象的场景使用
     * @param cursor 数据库查询游标
     * @return 当前行的类型值
     */
    public static int getNoteType(Cursor cursor) {
        return cursor.getInt(TYPE_COLUMN);
    }
}
