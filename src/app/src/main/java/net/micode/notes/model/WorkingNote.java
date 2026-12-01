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

package net.micode.notes.model;

import android.appwidget.AppWidgetManager;
import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.text.TextUtils;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.CallNote;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.DataConstants;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.data.Notes.TextNote;
import net.micode.notes.tool.ImageStore;
import net.micode.notes.tool.ResourceParser.NoteBgResources;

import java.util.ArrayList;
import java.util.List;


/**
 * 类名：WorkingNote
 * 功能：正在编辑中的便签模型，缓存编辑状态（内容、颜色、提醒时间、桌面小部件等），并提供加载与保存数据库的方法
 * 所属模块：net.micode.notes.model（数据模型层）
 */
public class WorkingNote {
    /** 底层数据操作的 Note 对象，负责把修改写入数据库 */
    // Note for the working note
    private Note mNote;
    /** 当前便签在数据库中的 ID */
    // Note Id
    private long mNoteId;
    /** 便签文本内容缓存 */
    // Note content
    private String mContent;
    /** 编辑模式（普通模式/清单模式） */
    // Note mode
    private int mMode;

    /** 提醒时间（毫秒时间戳，0 表示未设置） */
    private long mAlertDate;

    /** 最后修改时间（毫秒时间戳） */
    private long mModifiedDate;

    /** 背景颜色编号 */
    private int mBgColorId;

    /** 绑定的桌面小部件 ID */
    private int mWidgetId;

    /** 绑定的桌面小部件类型 */
    private int mWidgetType;

    /** 便签所属文件夹 ID */
    private long mFolderId;

    /** 应用上下文 */
    private Context mContext;

    /** 日志标签 */
    private static final String TAG = "WorkingNote";

    /** 便签是否已被删除的标记 */
    private boolean mIsDeleted;

    /** 便签的图片附件列表，按正文中的字符偏移升序 */
    private List<ImageStore.Attachment> mImages = new ArrayList<ImageStore.Attachment>();

    /** 便签设置变更监听器，用于通知界面刷新 */
    private NoteSettingChangedListener mNoteSettingStatusListener;

    /** 查询 data 表时使用的列投影 */
    public static final String[] DATA_PROJECTION = new String[] {
            DataColumns.ID,
            DataColumns.CONTENT,
            DataColumns.MIME_TYPE,
            DataColumns.DATA1,
            DataColumns.DATA2,
            DataColumns.DATA3,
            DataColumns.DATA4,
    };

    /** 查询 note 表时使用的列投影 */
    public static final String[] NOTE_PROJECTION = new String[] {
            NoteColumns.PARENT_ID,
            NoteColumns.ALERTED_DATE,
            NoteColumns.BG_COLOR_ID,
            NoteColumns.WIDGET_ID,
            NoteColumns.WIDGET_TYPE,
            NoteColumns.MODIFIED_DATE
    };

    /** data 查询结果中 ID 列的列下标 */
    private static final int DATA_ID_COLUMN = 0;

    /** data 查询结果中内容列的列下标 */
    private static final int DATA_CONTENT_COLUMN = 1;

    /** data 查询结果中 MIME 类型列的列下标 */
    private static final int DATA_MIME_TYPE_COLUMN = 2;

    /** data 查询结果中模式列的列下标（即 DATA1） */
    private static final int DATA_MODE_COLUMN = 3;

    /** note 查询结果中父文件夹 ID 列的列下标 */
    private static final int NOTE_PARENT_ID_COLUMN = 0;

    /** note 查询结果中提醒时间列的列下标 */
    private static final int NOTE_ALERTED_DATE_COLUMN = 1;

    /** note 查询结果中背景颜色编号列的列下标 */
    private static final int NOTE_BG_COLOR_ID_COLUMN = 2;

    /** note 查询结果中小部件 ID 列的列下标 */
    private static final int NOTE_WIDGET_ID_COLUMN = 3;

    /** note 查询结果中小部件类型列的列下标 */
    private static final int NOTE_WIDGET_TYPE_COLUMN = 4;

    /** note 查询结果中修改时间列的列下标 */
    private static final int NOTE_MODIFIED_DATE_COLUMN = 5;

    /**
     * 功能说明：私有构造方法，为新建便签创建 WorkingNote 对象
     * @param context 应用上下文
     * @param folderId 新建便签所属文件夹 ID
     */
    // New note construct
    private WorkingNote(Context context, long folderId) {
        mContext = context;
        mAlertDate = 0;
        mModifiedDate = System.currentTimeMillis();
        mFolderId = folderId;
        mNote = new Note();
        mNoteId = 0;
        mIsDeleted = false;
        mMode = 0;
        mWidgetType = Notes.TYPE_WIDGET_INVALIDE;
    }

    /**
     * 功能说明：私有构造方法，按 ID 加载数据库中已存在的便签
     * @param context 应用上下文
     * @param noteId 便签 ID
     * @param folderId 文件夹 ID（加载后会以数据库中的值为准）
     */
    // Existing note construct
    private WorkingNote(Context context, long noteId, long folderId) {
        mContext = context;
        mNoteId = noteId;
        mFolderId = folderId;
        mIsDeleted = false;
        mNote = new Note();
        // 从数据库读取便签属性，覆盖构造参数中的默认值
        loadNote();
    }

    /**
     * 功能说明：从数据库加载便签本体的属性（文件夹、颜色、小部件、提醒时间、修改时间等）
     */
    private void loadNote() {
        // 按便签 ID 查询 note 表记录
        Cursor cursor = mContext.getContentResolver().query(
                ContentUris.withAppendedId(Notes.CONTENT_NOTE_URI, mNoteId), NOTE_PROJECTION, null,
                null, null);

        if (cursor != null) {
            if (cursor.moveToFirst()) {
                // 按列下标逐一取出便签属性并缓存到成员变量
                mFolderId = cursor.getLong(NOTE_PARENT_ID_COLUMN);
                mBgColorId = cursor.getInt(NOTE_BG_COLOR_ID_COLUMN);
                mWidgetId = cursor.getInt(NOTE_WIDGET_ID_COLUMN);
                mWidgetType = cursor.getInt(NOTE_WIDGET_TYPE_COLUMN);
                mAlertDate = cursor.getLong(NOTE_ALERTED_DATE_COLUMN);
                mModifiedDate = cursor.getLong(NOTE_MODIFIED_DATE_COLUMN);
            }
            // 使用完及时关闭游标，释放数据库资源
            cursor.close();
        } else {
            // 游标为空说明查询失败，记录日志并抛出异常
            Log.e(TAG, "No note with id:" + mNoteId);
            throw new IllegalArgumentException("Unable to find note with id " + mNoteId);
        }
        // 继续加载便签的内容数据
        loadNoteData();
    }

    /**
     * 功能说明：从 data 表加载便签的内容数据（文本内容或通话记录）
     */
    private void loadNoteData() {
        // 按所属便签 ID 查询该便签的所有数据记录
        Cursor cursor = mContext.getContentResolver().query(Notes.CONTENT_DATA_URI, DATA_PROJECTION,
                DataColumns.NOTE_ID + "=?", new String[] {
                    String.valueOf(mNoteId)
                }, null);

        if (cursor != null) {
            if (cursor.moveToFirst()) {
                do {
                    // 遍历数据记录，按 MIME 类型分别处理
                    String type = cursor.getString(DATA_MIME_TYPE_COLUMN);
                    if (DataConstants.NOTE.equals(type)) {
                        // 文本数据：读取内容与模式，并记录数据 ID
                        mContent = cursor.getString(DATA_CONTENT_COLUMN);
                        mMode = cursor.getInt(DATA_MODE_COLUMN);
                        mNote.setTextDataId(cursor.getLong(DATA_ID_COLUMN));
                    } else if (DataConstants.CALL_NOTE.equals(type)) {
                        // 通话数据：只需记录数据 ID
                        mNote.setCallDataId(cursor.getLong(DATA_ID_COLUMN));
                    } else {
                        // 未知类型视为异常数据，仅记录日志
                        Log.d(TAG, "Wrong note type with type:" + type);
                    }
                } while (cursor.moveToNext());
            }
            cursor.close();
        } else {
            Log.e(TAG, "No data with id:" + mNoteId);
            throw new IllegalArgumentException("Unable to find note's data with id " + mNoteId);
        }
        // 图片附件单独查询：正文里只有占位字符，图片信息都在这组附件行里
        mImages = ImageStore.query(mContext.getContentResolver(), mNoteId);
    }

    /**
     * 功能说明：获取当前便签的图片附件列表
     * @return 附件列表，按正文中的字符偏移升序
     */
    public List<ImageStore.Attachment> getImages() {
        return mImages;
    }

    /**
     * 功能说明：创建一条全新的空白便签对象，并设置默认背景色与小部件信息
     * @param context 应用上下文
     * @param folderId 便签所属文件夹 ID
     * @param widgetId 关联的小部件 ID
     * @param widgetType 关联的小部件类型
     * @param defaultBgColorId 默认背景颜色编号
     * @return 新建的 WorkingNote 对象
     */
    public static WorkingNote createEmptyNote(Context context, long folderId, int widgetId,
            int widgetType, int defaultBgColorId) {
        WorkingNote note = new WorkingNote(context, folderId);
        // 依次设置默认背景色与桌面小部件信息
        note.setBgColorId(defaultBgColorId);
        note.setWidgetId(widgetId);
        note.setWidgetType(widgetType);
        return note;
    }

    /**
     * 功能说明：按 ID 加载数据库中已存在的便签
     * @param context 应用上下文
     * @param id 便签 ID
     * @return 加载完成的 WorkingNote 对象
     */
    public static WorkingNote load(Context context, long id) {
        return new WorkingNote(context, id, 0);
    }

    /**
     * 功能说明：保存当前便签；若尚未入库则先在数据库中创建，再把本地修改同步进去
     * @return 保存成功返回 true，否则返回 false
     */
    public synchronized boolean saveNote() {
        // 只有值得保存（有内容变化）的便签才执行保存流程
        if (isWorthSaving()) {
            if (!existInDatabase()) {
                // 便签尚未入库时，先申请一个新的便签 ID
                if ((mNoteId = Note.getNewNoteId(mContext, mFolderId)) == 0) {
                    // 获取不到有效 ID 说明创建失败，直接返回 false
                    Log.e(TAG, "Create new note fail with id:" + mNoteId);
                    return false;
                }
            }

            // 把缓存的修改写入数据库
            mNote.syncNote(mContext, mNoteId);

            /**
             * Update widget content if there exist any widget of this note
             * 若该便签绑定在桌面小部件上，则通知小部件刷新显示
             */
            if (mWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                    && mWidgetType != Notes.TYPE_WIDGET_INVALIDE
                    && mNoteSettingStatusListener != null) {
                mNoteSettingStatusListener.onWidgetChanged();
            }
            return true;
        } else {
            return false;
        }
    }

    /**
     * 功能说明：判断当前便签是否已存在于数据库
     * @return 已存在返回 true
     */
    public boolean existInDatabase() {
        return mNoteId > 0;
    }

    /**
     * 功能说明：判断便签是否值得保存（未被删除，且有内容或有本地修改）
     * @return 值得保存返回 true
     */
    private boolean isWorthSaving() {
        // 已删除的便签、既无内容又未入库的空便签、以及没有新修改的便签都不必保存
        if (mIsDeleted || (!existInDatabase() && TextUtils.isEmpty(mContent))
                || (existInDatabase() && !mNote.isLocalModified())) {
            return false;
        } else {
            return true;
        }
    }

    /**
     * 功能说明：注册便签设置变更监听器
     * @param l 监听器实例，置为 null 可注销
     */
    public void setOnSettingStatusChangedListener(NoteSettingChangedListener l) {
        mNoteSettingStatusListener = l;
    }

    /**
     * 功能说明：设置或取消提醒时间
     * @param date 提醒时间（毫秒时间戳）
     * @param set true 表示设置提醒，false 表示取消提醒
     */
    public void setAlertDate(long date, boolean set) {
        // 时间与旧值不同才写入修改，避免无谓的数据库更新
        if (date != mAlertDate) {
            mAlertDate = date;
            mNote.setNoteValue(NoteColumns.ALERTED_DATE, String.valueOf(mAlertDate));
        }
        // 通知监听器提醒状态已变化，用于刷新闹钟图标等界面元素
        if (mNoteSettingStatusListener != null) {
            mNoteSettingStatusListener.onClockAlertChanged(date, set);
        }
    }

    /**
     * 功能说明：标记便签为已删除或恢复删除状态
     * @param mark true 表示标记删除，false 表示恢复
     */
    public void markDeleted(boolean mark) {
        mIsDeleted = mark;
        // 便签绑定了小部件时，删除/恢复后通知小部件刷新
        if (mWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                && mWidgetType != Notes.TYPE_WIDGET_INVALIDE && mNoteSettingStatusListener != null) {
                mNoteSettingStatusListener.onWidgetChanged();
        }
    }

    /**
     * 功能说明：设置便签背景颜色编号
     * @param id 背景颜色编号
     */
    public void setBgColorId(int id) {
        // 颜色有变化才更新，并通知界面刷新背景
        if (id != mBgColorId) {
            mBgColorId = id;
            if (mNoteSettingStatusListener != null) {
                mNoteSettingStatusListener.onBackgroundColorChanged();
            }
            mNote.setNoteValue(NoteColumns.BG_COLOR_ID, String.valueOf(id));
        }
    }

    /**
     * 功能说明：设置清单编辑模式
     * @param mode 模式值（0 为普通模式，非 0 为清单模式）
     */
    public void setCheckListMode(int mode) {
        // 模式变化时先通知监听器（界面），再更新本地缓存并提交数据
        if (mMode != mode) {
            if (mNoteSettingStatusListener != null) {
                mNoteSettingStatusListener.onCheckListModeChanged(mMode, mode);
            }
            mMode = mode;
            mNote.setTextData(TextNote.MODE, String.valueOf(mMode));
        }
    }

    /**
     * 功能说明：设置便签关联的桌面小部件类型
     * @param type 小部件类型
     */
    public void setWidgetType(int type) {
        if (type != mWidgetType) {
            mWidgetType = type;
            mNote.setNoteValue(NoteColumns.WIDGET_TYPE, String.valueOf(mWidgetType));
        }
    }

    /**
     * 功能说明：设置便签关联的桌面小部件 ID
     * @param id 小部件 ID
     */
    public void setWidgetId(int id) {
        if (id != mWidgetId) {
            mWidgetId = id;
            mNote.setNoteValue(NoteColumns.WIDGET_ID, String.valueOf(mWidgetId));
        }
    }

    /**
     * 功能说明：更新正在编辑的文本内容
     * @param text 新的文本内容
     */
    public void setWorkingText(String text) {
        // 内容确实变化时才写入，避免产生多余的本地修改
        if (!TextUtils.equals(mContent, text)) {
            mContent = text;
            mNote.setTextData(DataColumns.CONTENT, mContent);
        }
    }

    /**
     * 功能说明：将当前便签转换为通话记录便签，记录电话号码与通话时间
     * @param phoneNumber 电话号码
     * @param callDate 通话时间（毫秒时间戳）
     */
    public void convertToCallNote(String phoneNumber, long callDate) {
        mNote.setCallData(CallNote.CALL_DATE, String.valueOf(callDate));
        mNote.setCallData(CallNote.PHONE_NUMBER, phoneNumber);
        // 通话记录便签统一归属到通话记录文件夹下
        mNote.setNoteValue(NoteColumns.PARENT_ID, String.valueOf(Notes.ID_CALL_RECORD_FOLDER));
    }

    /**
     * 功能说明：判断便签是否设置了提醒
     * @return 已设置提醒返回 true
     */
    public boolean hasClockAlert() {
        return (mAlertDate > 0 ? true : false);
    }

    /**
     * 功能说明：获取便签的文本内容
     * @return 文本内容
     */
    public String getContent() {
        return mContent;
    }

    /**
     * 功能说明：获取提醒时间
     * @return 提醒时间（毫秒时间戳）
     */
    public long getAlertDate() {
        return mAlertDate;
    }

    /**
     * 功能说明：获取最后修改时间
     * @return 修改时间（毫秒时间戳）
     */
    public long getModifiedDate() {
        return mModifiedDate;
    }

    /**
     * 功能说明：获取背景颜色对应的编辑界面正文背景资源 ID
     * @return 背景资源 ID
     */
    public int getBgColorResId() {
        return NoteBgResources.getNoteBgResource(mBgColorId);
    }

    /**
     * 功能说明：获取背景颜色编号
     * @return 颜色编号
     */
    public int getBgColorId() {
        return mBgColorId;
    }

    /**
     * 功能说明：获取背景颜色对应的标题栏背景资源 ID
     * @return 标题栏背景资源 ID
     */
    public int getTitleBgResId() {
        return NoteBgResources.getNoteTitleBgResource(mBgColorId);
    }

    /**
     * 功能说明：获取当前的清单模式值
     * @return 模式值
     */
    public int getCheckListMode() {
        return mMode;
    }

    /**
     * 功能说明：获取便签 ID
     * @return 便签 ID
     */
    public long getNoteId() {
        return mNoteId;
    }

    /**
     * 功能说明：获取所属文件夹 ID
     * @return 文件夹 ID
     */
    public long getFolderId() {
        return mFolderId;
    }

    /**
     * 功能说明：获取关联的桌面小部件 ID
     * @return 小部件 ID
     */
    public int getWidgetId() {
        return mWidgetId;
    }

    /**
     * 功能说明：获取关联的桌面小部件类型
     * @return 小部件类型
     */
    public int getWidgetType() {
        return mWidgetType;
    }

    /**
     * 接口名：NoteSettingChangedListener
     * 功能：便签设置变更监听接口，界面实现该接口以响应便签属性的变化
     */
    public interface NoteSettingChangedListener {
        /**
         * Called when the background color of current note has just changed
         * 当前便签的背景颜色刚发生变化时回调
         */
        void onBackgroundColorChanged();

        /**
         * Called when user set clock
         * 用户设置或取消提醒时回调
         * @param date 提醒时间
         * @param set 是否设置提醒
         */
        void onClockAlertChanged(long date, boolean set);

        /**
         * Call when user create note from widget
         * 用户从小部件创建便签时回调
         */
        void onWidgetChanged();

        /**
         * Call when switch between check list mode and normal mode
         * 在清单模式与普通模式之间切换时回调
         * @param oldMode is previous mode before change
         * @param newMode is new mode
         */
        void onCheckListModeChanged(int oldMode, int newMode);
    }
}
