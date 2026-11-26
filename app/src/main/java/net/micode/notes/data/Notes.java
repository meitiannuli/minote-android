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

package net.micode.notes.data;

import android.content.Context;
import android.net.Uri;

/**
 * 类名：Notes
 * 功能：定义便签应用的数据字典：Provider 授权标识、数据类型常量、列名、URI 与 MIME 类型，供数据库与 ContentProvider 统一引用
 * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
 */
public class Notes {
    /** ContentProvider 的授权标识（authority），即 content:// 之后的部分，用于定位本应用的 Provider */
    public static final String AUTHORITY = "micode_notes";
    /** 日志标签，便于在 Logcat 中过滤本类日志 */
    public static final String TAG = "Notes";
    /** 数据类型：便签 */
    public static final int TYPE_NOTE     = 0;
    /** 数据类型：文件夹 */
    public static final int TYPE_FOLDER   = 1;
    /** 数据类型：系统文件夹（根目录、通话记录、回收站等） */
    public static final int TYPE_SYSTEM   = 2;

    //这些 ID 是系统内置文件夹的固定标识，其中 ID_TRASH_FOLER 为回收站文件夹

    /** 默认根文件夹 ID，用户新建的便签默认归属于它 */
    public static final int ID_ROOT_FOLDER = 0;
    /** 临时文件夹 ID，用于存放暂时不属于任何文件夹的便签 */
    public static final int ID_TEMPARAY_FOLDER = -1;
    /** 通话记录文件夹 ID，用于存放通话便签 */
    public static final int ID_CALL_RECORD_FOLDER = -2;
    /** 回收站文件夹 ID，被删除的便签先移入此处 */
    public static final int ID_TRASH_FOLER = -3;

    /**
     * 私密空间的偏好设置文件名：保存密码摘要与私密空间文件夹 ID
     * 列表页（密码门禁）、Provider（搜索结果过滤）与导出模块共用这些键
     */
    public static final String PREF_PRIVATE_SPACE = "net.micode.notes.private_space";

    /** 私密空间密码摘要的偏好键（SHA-256，不保存明文） */
    public static final String PREF_PRIVATE_HASH = "private_password_hash";

    /** 私密空间文件夹 ID 的偏好键；未创建过私密空间时为 -1 */
    public static final String PREF_PRIVATE_FOLDER_ID = "private_folder_id";

    /** 私密空间安全问题的偏好键（问题为明文，答案只存摘要） */
    public static final String PREF_PRIVATE_QUESTION = "private_question";

    /** 私密空间安全问题答案摘要的偏好键 */
    public static final String PREF_PRIVATE_ANSWER_HASH = "private_answer_hash";

    /** 密码摘要的固定盐值，避免相同密码产生相同摘要 */
    public static final String PRIVATE_PASSWORD_SALT = "micode-notes-private-space:";

    /**
     * 功能说明：读取私密空间文件夹 ID，供查询过滤使用
     * @param context 上下文
     * @return 私密空间文件夹 ID；尚未创建时返回 -1
     */
    public static long getPrivateFolderId(Context context) {
        return context.getSharedPreferences(PREF_PRIVATE_SPACE, Context.MODE_PRIVATE)
                .getLong(PREF_PRIVATE_FOLDER_ID, -1);
    }

    /** 便签提醒时间 */
    public static final String INTENT_EXTRA_ALERT_DATE = "net.micode.notes.alert_date";
    /** 便签背景色 ID */
    public static final String INTENT_EXTRA_BACKGROUND_ID = "net.micode.notes.background_color_id";
    /** 桌面小部件 ID */
    public static final String INTENT_EXTRA_WIDGET_ID = "net.micode.notes.widget_id";
    /** 桌面小部件类型 */
    public static final String INTENT_EXTRA_WIDGET_TYPE = "net.micode.notes.widget_type";
    /** 文件夹 ID */
    public static final String INTENT_EXTRA_FOLDER_ID = "net.micode.notes.folder_id";
    /** 通话时间 */
    public static final String INTENT_EXTRA_CALL_DATE = "net.micode.notes.call_date";

    /** 小部件类型：无效值 */
    public static final int TYPE_WIDGET_INVALIDE      = -1;
    /** 小部件类型：2x 尺寸 */
    public static final int TYPE_WIDGET_2X            = 0;
    /** 小部件类型：4x 尺寸 */
    public static final int TYPE_WIDGET_4X            = 1;

    /**
     * 类名：DataConstants
     * 功能：聚合文本便签与通话便签的单条数据 MIME 类型常量，供数据库触发器 SQL 拼接时引用
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     */
    public static class DataConstants {
        /** 文本便签数据的 MIME 类型，复用 TextNote 的单条数据类型 */
        public static final String NOTE = TextNote.CONTENT_ITEM_TYPE;
        /** 通话便签数据的 MIME 类型，复用 CallNote 的单条数据类型 */
        public static final String CALL_NOTE = CallNote.CONTENT_ITEM_TYPE;
    }

    /**
     * 查询所有便签和文件夹的 Uri
     */
    public static final Uri CONTENT_NOTE_URI = Uri.parse("content://" + AUTHORITY + "/note");

    /**
     * 查询便签数据的 Uri
     */
    public static final Uri CONTENT_DATA_URI = Uri.parse("content://" + AUTHORITY + "/data");

    /**
     * 接口名：NoteColumns
     * 功能：集中定义 note 表（便签/文件夹）各列的列名常量，供建表 SQL 与查询语句引用，避免散落的字符串
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     */
    public interface NoteColumns {
        /**
         * 行的唯一 ID，自增主键
         */
        public static final String ID = "_id";

        /**
         * 所属父文件夹的 ID，便签归属哪个文件夹由它决定
         */
        public static final String PARENT_ID = "parent_id";

        /**
         * 创建时间（毫秒时间戳）
         */
        public static final String CREATED_DATE = "created_date";

        /**
         * 最近修改时间（毫秒时间戳）
         */
        public static final String MODIFIED_DATE = "modified_date";


        /**
         * 提醒时间（毫秒时间戳），到时触发提醒
         */
        public static final String ALERTED_DATE = "alert_date";

        /**
         * 文件夹名或便签正文摘要，列表界面直接展示该列
         */
        public static final String SNIPPET = "snippet";

        /**
         * 便签对应的桌面小部件 ID，用于小部件与便签的绑定
         */
        public static final String WIDGET_ID = "widget_id";

        /**
         * 便签对应的桌面小部件类型（2x/4x）
         */
        public static final String WIDGET_TYPE = "widget_type";

        /**
         * 便签背景色 ID，编辑界面按它恢复用户选定的背景
         */
        public static final String BG_COLOR_ID = "bg_color_id";

        /**
         * 是否带附件：纯文本便签无附件，多媒体便签至少一个附件
         */
        public static final String HAS_ATTACHMENT = "has_attachment";
        /** 是否置顶：1 置顶，0 普通 */
        public static final String IS_PINNED = "is_pinned";

        /**
         * 文件夹内的便签数量，由触发器自动维护，用于列表显示计数
         */
        public static final String NOTES_COUNT = "notes_count";

        /**
         * 行类型：文件夹还是便签（对应 TYPE_NOTE/TYPE_FOLDER/TYPE_SYSTEM）
         */
        public static final String TYPE = "type";

        /**
         * 最近一次同步的 ID，供同步模块记录同步进度
         */
        public static final String SYNC_ID = "sync_id";

        /**
         * 本地是否被修改过的标记，供同步模块判断哪些数据需要上传
         */
        public static final String LOCAL_MODIFIED = "local_modified";

        /**
         * 移入临时文件夹之前的原父文件夹 ID，移回时可据此还原归属
         */
        public static final String ORIGIN_PARENT_ID = "origin_parent_id";

        /**
         * Google Task 同步用的任务 ID，用于与云端记录对应
         */
        public static final String GTASK_ID = "gtask_id";

        /**
         * 版本号，每次更新便签时自增，供同步模块判断数据新旧
         */
        public static final String VERSION = "version";
    }

    /**
     * 接口名：DataColumns
     * 功能：集中定义 data 表各列的列名常量，其中 DATA1~DATA5 是通用列，具体含义由 mime_type 决定
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     */
    public interface DataColumns {
        /**
         * 行的唯一 ID，自增主键
         */
        public static final String ID = "_id";

        /**
         * 本行数据的 MIME 类型，区分文本便签、通话便签等不同数据
         */
        public static final String MIME_TYPE = "mime_type";

        /**
         * 所属便签的 ID，把数据行与便签关联起来
         */
        public static final String NOTE_ID = "note_id";

        /**
         * 创建时间（毫秒时间戳）
         */
        public static final String CREATED_DATE = "created_date";

        /**
         * 最近修改时间（毫秒时间戳）
         */
        public static final String MODIFIED_DATE = "modified_date";

        /**
         * 数据正文内容，文本便签的正文就存在这一列
         */
        public static final String CONTENT = "content";


        /**
         * 通用数据列，含义由 MIME 类型决定，存放整型数据
         */
        public static final String DATA1 = "data1";


        public static final String DATA2 = "data2";


        public static final String DATA3 = "data3";


        public static final String DATA4 = "data4";


        public static final String DATA5 = "data5";
    }

    /**
     * 类名：TextNote
     * 功能：定义文本便签数据的专用列、模式常量与 URI/MIME 类型
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     */
    public static final class TextNote implements DataColumns {
        /**
         * 文本模式：1 为清单（勾选）模式，0 为普通模式
         */
        public static final String MODE = DATA1;

        /** 清单模式对应的 MODE 值 */
        public static final int MODE_CHECK_LIST = 1;

        /** 文本便签集合的 MIME 类型（dir 表示多行结果） */
        public static final String CONTENT_TYPE = "vnd.android.cursor.dir/text_note";

        /** 文本便签单条数据的 MIME 类型（item 表示单行） */
        public static final String CONTENT_ITEM_TYPE = "vnd.android.cursor.item/text_note";

        /** 文本便签数据的查询 Uri */
        public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/text_note");
    }

    /**
     * 类名：CallNote
     * 功能：定义通话便签数据的专用列与 URI/MIME 类型
     * 所属模块：net.micode.notes.data（数据层：数据库与 ContentProvider）
     */
    public static final class CallNote implements DataColumns {
        /**
         * 通话时间（毫秒时间戳）
         */
        public static final String CALL_DATE = DATA1;

        /**
         * 通话对方的电话号码
         */
        public static final String PHONE_NUMBER = DATA3;

        /** 通话便签集合的 MIME 类型（dir 表示多行结果） */
        public static final String CONTENT_TYPE = "vnd.android.cursor.dir/call_note";

        /** 通话便签单条数据的 MIME 类型（item 表示单行） */
        public static final String CONTENT_ITEM_TYPE = "vnd.android.cursor.item/call_note";

        /** 通话便签数据的查询 Uri */
        public static final Uri CONTENT_URI = Uri.parse("content://" + AUTHORITY + "/call_note");
    }

    /**
     * 类名：ImageNote
     * 功能：定义正文内嵌图片附件的 MIME 类型与列约定。
     * 正文里用占位字符标记图片位置，图片文件路径、宽高与该占位字符的偏移保存在 data 表的一行里
     */
    public static final class ImageNote implements DataColumns {
        /** 图片附件行的 MIME 类型 */
        public static final String CONTENT_ITEM_TYPE = "vnd.android.cursor.item/image_note";

        /** 图片宽度（像素），存于 data1 */
        public static final String WIDTH = DATA1;

        /** 图片高度（像素），存于 data2 */
        public static final String HEIGHT = DATA2;

        /** 图片相对路径（相对应用私有目录 filesDir），存于 data3 */
        public static final String PATH = DATA3;

        /** 图片在正文中的字符偏移，存于 data4，保存时重算 */
        public static final String OFFSET = DATA4;

        /** 正文中代表图片位置的占位字符（OBJECT REPLACEMENT CHARACTER） */
        public static final char PLACEHOLDER = '\uFFFC';

        /** 占位字符的字符串形式，便于替换与查找 */
        public static final String PLACEHOLDER_STRING = "\uFFFC";

        /** 导出、分享等纯文本出口里代替图片的可见文字 */
        public static final String TEXT_PLACEHOLDER = "[图片]";
    }

    /**
     * 类名：SpanNote
     * 功能：定义正文富文本（字体颜色、字号）的存储约定。
     * 正文本身仍是纯文本，样式以 JSON 数组存在 data 表的一行里，元素形如
     * {"s":起点,"e":终点,"t":"c"颜色 / "z"字号,"v":值}
     */
    public static final class SpanNote implements DataColumns {
        /** 富文本样式行的 MIME 类型 */
        public static final String CONTENT_ITEM_TYPE = "vnd.android.cursor.item/text_span";

        /** 样式 JSON，存于 data3 */
        public static final String SPANS = DATA3;

        /** 颜色类型标记 */
        public static final String TYPE_COLOR = "c";

        /** 字号类型标记 */
        public static final String TYPE_SIZE = "z";
    /** 加粗 */
    public static final String TYPE_BOLD = "b";
    /** 斜体 */
    public static final String TYPE_ITALIC = "i";
    /** 下划线 */
    public static final String TYPE_UNDERLINE = "u";
    /** 删除线 */
    public static final String TYPE_STRIKE = "s";
    /** 高亮底色 */
    public static final String TYPE_HIGHLIGHT = "h";
    }
}
