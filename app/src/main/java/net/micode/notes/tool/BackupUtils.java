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

package net.micode.notes.tool;

import android.content.Context;
import android.database.Cursor;
import android.os.Environment;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.Log;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.DataConstants;
import net.micode.notes.data.Notes.NoteColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;


/**
 * 类名：BackupUtils
 * 功能：便签备份工具类，将数据库中的便签导出为 SD 卡上的文本文件
 * 所属模块：net.micode.notes.tool（工具层）
 */
public class BackupUtils {
    /** 日志标签 */
    private static final String TAG = "BackupUtils";
    /** 单例实例，全局唯一 */
    // Singleton stuff
    private static BackupUtils sInstance;

    /**
     * 功能说明：获取 BackupUtils 的单例实例
     * @param context 应用上下文，用于初始化文本导出器
     * @return 单例实例
     */
    public static synchronized BackupUtils getInstance(Context context) {
        // 首次访问时创建实例，后续直接复用，避免重复初始化
        if (sInstance == null) {
            sInstance = new BackupUtils(context);
        }
        return sInstance;
    }

    /**
     * Following states are signs to represents backup or restore
     * status
     * 以下常量是备份/恢复过程的状态码，供调用方判断备份结果
     */
    /** 状态码：SD 卡未挂载 */
    // Currently, the sdcard is not mounted
    public static final int STATE_SD_CARD_UNMOUONTED           = 0;
    /** 状态码：备份文件不存在 */
    // The backup file not exist
    public static final int STATE_BACKUP_FILE_NOT_EXIST        = 1;
    /** 状态码：数据被破坏（可能被其他程序修改过），格式不合法 */
    // The data is not well formated, may be changed by other programs
    public static final int STATE_DATA_DESTROIED               = 2;
    /** 状态码：发生运行时异常导致备份/恢复失败 */
    // Some run-time exception which causes restore or backup fails
    public static final int STATE_SYSTEM_ERROR                 = 3;
    /** 状态码：备份或恢复成功 */
    // Backup or restore success
    public static final int STATE_SUCCESS                      = 4;

    /** 文本导出器实例，负责具体导出逻辑 */
    private TextExport mTextExport;

    /**
     * 功能说明：私有构造方法，初始化文本导出器
     * @param context 应用上下文
     */
    private BackupUtils(Context context) {
        mTextExport = new TextExport(context);
    }

    /**
     * 功能说明：判断外部存储（SD 卡）是否已挂载可用
     * @return true 表示可用
     */
    private static boolean externalStorageAvailable() {
        // 只有处于 MEDIA_MOUNTED 状态才允许安全读写
        return Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState());
    }

    /**
     * 功能说明：将全部便签导出为文本文件
     * @return 备份状态码（见 STATE_* 常量）
     */
    public int exportToText() {
        return mTextExport.exportToText();
    }

    /**
     * 功能说明：获取最近一次导出生成的文本文件名
     * @return 文件名
     */
    public String getExportedTextFileName() {
        return mTextExport.mFileName;
    }

    /**
     * 功能说明：获取导出文件的存储目录
     * @return 目录路径
     */
    public String getExportedTextFileDir() {
        return mTextExport.mFileDirectory;
    }

    /**
     * 内部类 TextExport：负责把文件夹、便签内容按格式模板逐行写入文本输出流
     */
    private static class TextExport {
        /** 查询便签表时使用的列投影：ID、修改时间、摘要、类型 */
        private static final String[] NOTE_PROJECTION = {
                NoteColumns.ID,
                NoteColumns.MODIFIED_DATE,
                NoteColumns.SNIPPET,
                NoteColumns.TYPE
        };

        /** 便签 ID 在查询结果中的列下标 */
        private static final int NOTE_COLUMN_ID = 0;

        /** 修改时间在查询结果中的列下标 */
        private static final int NOTE_COLUMN_MODIFIED_DATE = 1;

        /** 摘要在查询结果中的列下标 */
        private static final int NOTE_COLUMN_SNIPPET = 2;

        /** 查询数据表时使用的列投影：内容、MIME 类型及 DATA1~DATA4 */
        private static final String[] DATA_PROJECTION = {
                DataColumns.CONTENT,
                DataColumns.MIME_TYPE,
                DataColumns.DATA1,
                DataColumns.DATA2,
                DataColumns.DATA3,
                DataColumns.DATA4,
        };

        /** 数据内容在查询结果中的列下标 */
        private static final int DATA_COLUMN_CONTENT = 0;

        /** MIME 类型在查询结果中的列下标 */
        private static final int DATA_COLUMN_MIME_TYPE = 1;

        /** 通话日期（DATA1）在查询结果中的列下标 */
        private static final int DATA_COLUMN_CALL_DATE = 2;

        /** 电话号码（DATA4）在查询结果中的列下标 */
        private static final int DATA_COLUMN_PHONE_NUMBER = 4;

        /** 导出文本时使用的格式模板字符串数组（来自资源文件） */
        private final String [] TEXT_FORMAT;
        /** 文件夹名模板在模板数组中的下标 */
        private static final int FORMAT_FOLDER_NAME          = 0;
        /** 便签日期模板在模板数组中的下标 */
        private static final int FORMAT_NOTE_DATE            = 1;
        /** 便签内容模板在模板数组中的下标 */
        private static final int FORMAT_NOTE_CONTENT         = 2;

        /** 应用上下文 */
        private Context mContext;
        /** 导出文件名 */
        private String mFileName;
        /** 导出文件目录 */
        private String mFileDirectory;

        /**
         * 功能说明：构造方法，从资源文件加载导出格式模板
         * @param context 应用上下文
         */
        public TextExport(Context context) {
            TEXT_FORMAT = context.getResources().getStringArray(R.array.format_for_exported_note);
            mContext = context;
            // 文件名与目录初始化为空字符串，导出成功后再回填
            mFileName = "";
            mFileDirectory = "";
        }

        /**
         * 功能说明：按 ID 获取指定位置的格式模板
         * @param id 模板下标（FORMAT_* 常量）
         * @return 格式字符串
         */
        private String getFormat(int id) {
            return TEXT_FORMAT[id];
        }

        /**
         * Export the folder identified by folder id to text
         * 功能说明：把指定文件夹下的所有便签导出到文本输出流
         * @param folderId 文件夹 ID
         * @param ps 目标输出流
         */
        private void exportFolderToText(String folderId, PrintStream ps) {
            // Query notes belong to this folder
            // 按父文件夹 ID 查询该文件夹下的所有便签
            Cursor notesCursor = mContext.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                    NOTE_PROJECTION, NoteColumns.PARENT_ID + "=?", new String[] {
                        folderId
                    }, null);

            if (notesCursor != null) {
                if (notesCursor.moveToFirst()) {
                    do {
                        // Print note's last modified date
                        // 用资源中的日期格式模板格式化修改时间，保证输出格式本地化
                        ps.println(String.format(getFormat(FORMAT_NOTE_DATE), DateFormat.format(
                                mContext.getString(R.string.format_datetime_mdhm),
                                notesCursor.getLong(NOTE_COLUMN_MODIFIED_DATE))));
                        // Query data belong to this note
                        // 取出便签 ID，继续导出该便签的数据内容
                        String noteId = notesCursor.getString(NOTE_COLUMN_ID);
                        exportNoteToText(noteId, ps);
                    } while (notesCursor.moveToNext());
                }
                // 导出完毕关闭游标，释放数据库资源
                notesCursor.close();
            }
        }

        /**
         * Export note identified by id to a print stream
         * 功能说明：把指定便签的数据内容导出到文本输出流
         * @param noteId 便签 ID
         * @param ps 目标输出流
         */
        private void exportNoteToText(String noteId, PrintStream ps) {
            // 按所属便签 ID 查询该便签的所有数据记录
            Cursor dataCursor = mContext.getContentResolver().query(Notes.CONTENT_DATA_URI,
                    DATA_PROJECTION, DataColumns.NOTE_ID + "=?", new String[] {
                        noteId
                    }, null);

            if (dataCursor != null) {
                if (dataCursor.moveToFirst()) {
                    do {
                        // 按 MIME 类型区分通话记录与普通文本
                        String mimeType = dataCursor.getString(DATA_COLUMN_MIME_TYPE);
                        if (DataConstants.CALL_NOTE.equals(mimeType)) {
                            // Print phone number
                            // 通话记录数据：依次输出电话号码、通话时间与附件位置
                            String phoneNumber = dataCursor.getString(DATA_COLUMN_PHONE_NUMBER);
                            long callDate = dataCursor.getLong(DATA_COLUMN_CALL_DATE);
                            String location = dataCursor.getString(DATA_COLUMN_CONTENT);

                            // 电话号码可能为空，判空后再输出，避免出现空行
                            if (!TextUtils.isEmpty(phoneNumber)) {
                                ps.println(String.format(getFormat(FORMAT_NOTE_CONTENT),
                                        phoneNumber));
                            }
                            // Print call date
                            // 通话时间按"月-日 时:分"格式输出
                            ps.println(String.format(getFormat(FORMAT_NOTE_CONTENT), DateFormat
                                    .format(mContext.getString(R.string.format_datetime_mdhm),
                                            callDate)));
                            // Print call attachment location
                            // 通话附件位置可能为空，判空后再输出
                            if (!TextUtils.isEmpty(location)) {
                                ps.println(String.format(getFormat(FORMAT_NOTE_CONTENT),
                                        location));
                            }
                        } else if (DataConstants.NOTE.equals(mimeType)) {
                            // 普通文本数据：直接输出内容，空内容不打印
                            String content = dataCursor.getString(DATA_COLUMN_CONTENT);
                            if (!TextUtils.isEmpty(content)) {
                                // 图片在导出文件里用文字占位，图片文件本身不导出
                                ps.println(String.format(getFormat(FORMAT_NOTE_CONTENT),
                                        DataUtils.stripImagePlaceholders(content)));
                            }
                        }
                    } while (dataCursor.moveToNext());
                }
                dataCursor.close();
            }
            // print a line separator between note
            // 每条便签之间写入一个行分隔符，使导出文本更易阅读
            try {
                ps.write(new byte[] {
                        Character.LINE_SEPARATOR, Character.LETTER_NUMBER
                });
            } catch (IOException e) {
                // 写分隔符失败仅记录日志，不影响整体导出流程
                Log.e(TAG, e.toString());
            }
        }

        /**
         * Note will be exported as text which is user readable
         * 功能说明：执行完整导出：把全部文件夹、便签及根目录便签写入文本文件
         * @return 导出状态码（见 STATE_* 常量）
         */
        public int exportToText() {
            // SD 卡未挂载时无法写文件，直接返回对应状态码
            if (!externalStorageAvailable()) {
                Log.d(TAG, "Media was not mounted");
                return STATE_SD_CARD_UNMOUONTED;
            }

            // 获取指向导出文件的输出流
            PrintStream ps = getExportToTextPrintStream();
            if (ps == null) {
                // 输出流创建失败（如无写权限），返回系统错误状态
                Log.e(TAG, "get print stream error");
                return STATE_SYSTEM_ERROR;
            }
            // First export folder and its notes
            // 先导出文件夹及其下的便签
            // 查询条件：类型为文件夹且不在回收站，或为通话记录文件夹
            String folderSelection = "(" + NoteColumns.TYPE + "=" + Notes.TYPE_FOLDER + " AND "
                    + NoteColumns.PARENT_ID + "<>" + Notes.ID_TRASH_FOLER + ") OR "
                    + NoteColumns.ID + "=" + Notes.ID_CALL_RECORD_FOLDER;
            // 私密空间不参与导出，避免密码保护的内容被明文备份
            long privateFolderId = Notes.getPrivateFolderId(mContext);
            if (privateFolderId > 0) {
                folderSelection = "(" + folderSelection + ") AND " + NoteColumns.ID + "<>"
                        + privateFolderId;
            }
            Cursor folderCursor = mContext.getContentResolver().query(
                    Notes.CONTENT_NOTE_URI,
                    NOTE_PROJECTION,
                    folderSelection, null, null);

            if (folderCursor != null) {
                if (folderCursor.moveToFirst()) {
                    do {
                        // Print folder's name
                        // 输出文件夹名称
                        String folderName = "";
                        if(folderCursor.getLong(NOTE_COLUMN_ID) == Notes.ID_CALL_RECORD_FOLDER) {
                            // 通话记录文件夹没有用户命名，使用资源中的固定名称
                            folderName = mContext.getString(R.string.call_record_folder_name);
                        } else {
                            // 普通文件夹的名称存于摘要（SNIPPET）字段
                            folderName = folderCursor.getString(NOTE_COLUMN_SNIPPET);
                        }
                        // 文件夹名为空则不输出
                        if (!TextUtils.isEmpty(folderName)) {
                            ps.println(String.format(getFormat(FORMAT_FOLDER_NAME), folderName));
                        }
                        String folderId = folderCursor.getString(NOTE_COLUMN_ID);
                        exportFolderToText(folderId, ps);
                    } while (folderCursor.moveToNext());
                }
                folderCursor.close();
            }

            // Export notes in root's folder
            // 再导出直接位于根目录（无父文件夹）的便签
            Cursor noteCursor = mContext.getContentResolver().query(
                    Notes.CONTENT_NOTE_URI,
                    NOTE_PROJECTION,
                    NoteColumns.TYPE + "=" + +Notes.TYPE_NOTE + " AND " + NoteColumns.PARENT_ID
                            + "=0", null, null);

            if (noteCursor != null) {
                if (noteCursor.moveToFirst()) {
                    do {
                        // 先打印便签的最后修改时间，再打印内容
                        ps.println(String.format(getFormat(FORMAT_NOTE_DATE), DateFormat.format(
                                mContext.getString(R.string.format_datetime_mdhm),
                                noteCursor.getLong(NOTE_COLUMN_MODIFIED_DATE))));
                        // Query data belong to this note
                        // 取出便签 ID，导出其数据内容
                        String noteId = noteCursor.getString(NOTE_COLUMN_ID);
                        exportNoteToText(noteId, ps);
                    } while (noteCursor.moveToNext());
                }
                noteCursor.close();
            }
            // 导出完毕关闭输出流，确保缓冲内容写入文件
            ps.close();

            return STATE_SUCCESS;
        }

        /**
         * Get a print stream pointed to the file {@generateExportedTextFile}
         * 功能说明：在 SD 卡上创建导出文件，并返回指向它的打印输出流
         * @return 打印输出流，创建失败返回 null
         */
        private PrintStream getExportToTextPrintStream() {
            // 在 SD 卡上生成导出文件（文件名含当天日期）
            File file = generateFileMountedOnSDcard(mContext, R.string.file_path,
                    R.string.file_name_txt_format);
            if (file == null) {
                // 文件创建失败直接返回 null，由调用方返回系统错误状态
                Log.e(TAG, "create file to exported failed");
                return null;
            }
            // 记录文件名与目录，供外部查询导出结果
            mFileName = file.getName();
            mFileDirectory = mContext.getString(R.string.file_path);
            PrintStream ps = null;
            try {
                // 包装文件输出流为打印流，方便逐行输出文本
                FileOutputStream fos = new FileOutputStream(file);
                ps = new PrintStream(fos);
            } catch (FileNotFoundException e) {
                // 文件不存在或路径非法时放弃导出
                e.printStackTrace();
                return null;
            } catch (NullPointerException e) {
                e.printStackTrace();
                return null;
            }
            return ps;
        }
    }

    /**
     * Generate the text file to store imported data
     * 功能说明：在 SD 卡上按资源中配置的目录与文件名模板生成文本文件
     * @param context 应用上下文
     * @param filePathResId 导出目录资源 ID
     * @param fileNameFormatResId 文件名模板资源 ID
     * @return 生成的文件对象，失败返回 null
     */
    private static File generateFileMountedOnSDcard(Context context, int filePathResId, int fileNameFormatResId) {
        StringBuilder sb = new StringBuilder();
        // 目录路径 = 外部存储根目录 + 资源中配置的子目录
        sb.append(Environment.getExternalStorageDirectory());
        sb.append(context.getString(filePathResId));
        File filedir = new File(sb.toString());
        // 文件名中嵌入当天日期，便于区分不同时间的备份
        sb.append(context.getString(
                fileNameFormatResId,
                DateFormat.format(context.getString(R.string.format_date_ymd),
                        System.currentTimeMillis())));
        File file = new File(sb.toString());

        try {
            if (!filedir.exists()) {
                // 目录不存在则先创建，否则写文件会失败
                filedir.mkdir();
            }
            if (!file.exists()) {
                // 文件不存在则新建空文件
                file.createNewFile();
            }
            return file;
        } catch (SecurityException e) {
            // 权限不足时返回 null，由调用方处理
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        return null;
    }
}


