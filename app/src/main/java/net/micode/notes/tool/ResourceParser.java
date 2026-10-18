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
import android.preference.PreferenceManager;

import net.micode.notes.R;
import net.micode.notes.ui.NotesPreferenceActivity;

/**
 * 类名：ResourceParser
 * 功能：资源解析工具类，把颜色/字体等抽象配置编号映射为具体的资源 ID，供界面选择背景与文字样式
 * 所属模块：net.micode.notes.tool（工具层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class ResourceParser {

    /** 背景颜色编号：黄色 */
    public static final int YELLOW           = 0;
    /** 背景颜色编号：蓝色 */
    public static final int BLUE             = 1;
    /** 背景颜色编号：白色 */
    public static final int WHITE            = 2;
    /** 背景颜色编号：绿色 */
    public static final int GREEN            = 3;
    /** 背景颜色编号：红色 */
    public static final int RED              = 4;

    /** 默认背景颜色（黄色） */
    public static final int BG_DEFAULT_COLOR = YELLOW;

    /** 字体大小编号：小 */
    public static final int TEXT_SMALL       = 0;
    /** 字体大小编号：中 */
    public static final int TEXT_MEDIUM      = 1;
    /** 字体大小编号：大 */
    public static final int TEXT_LARGE       = 2;
    /** 字体大小编号：特大 */
    public static final int TEXT_SUPER       = 3;

    /** 默认字体大小（中号） */
    public static final int BG_DEFAULT_FONT_SIZE = TEXT_MEDIUM;

    /**
     * 内部类 NoteBgResources：编辑界面背景资源映射，按颜色编号返回对应背景图
     */
    public static class NoteBgResources {
        /** 编辑界面正文背景图资源数组，下标与颜色编号一一对应 */
        private final static int [] BG_EDIT_RESOURCES = new int [] {
            R.drawable.edit_yellow,
            R.drawable.edit_blue,
            R.drawable.edit_white,
            R.drawable.edit_green,
            R.drawable.edit_red
        };

        /** 编辑界面标题栏背景图资源数组，下标与颜色编号一一对应 */
        private final static int [] BG_EDIT_TITLE_RESOURCES = new int [] {
            R.drawable.edit_title_yellow,
            R.drawable.edit_title_blue,
            R.drawable.edit_title_white,
            R.drawable.edit_title_green,
            R.drawable.edit_title_red
        };

        /**
         * 功能说明：根据颜色编号获取编辑界面正文背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getNoteBgResource(int id) {
            return BG_EDIT_RESOURCES[id];
        }

        /**
         * 功能说明：根据颜色编号获取编辑界面标题栏背景资源
         * @param id 颜色编号
         * @return 标题栏背景资源 ID
         */
        public static int getNoteTitleBgResource(int id) {
            return BG_EDIT_TITLE_RESOURCES[id];
        }
    }

    /**
     * 功能说明：获取默认背景颜色编号；若用户在设置中开启"随机背景"，则随机取一种颜色
     * @param context 应用上下文，用于读取偏好设置
     * @return 颜色编号
     */
    public static int getDefaultBgId(Context context) {
        // 从共享偏好中读取"是否随机背景色"设置
        if (PreferenceManager.getDefaultSharedPreferences(context).getBoolean(
                NotesPreferenceActivity.PREFERENCE_SET_BG_COLOR_KEY, false)) {
            // 开启随机时在全部背景色中随机挑选一个，使每张便签色彩丰富
            return (int) (Math.random() * NoteBgResources.BG_EDIT_RESOURCES.length);
        } else {
            // 未开启随机则使用默认的黄色背景
            return BG_DEFAULT_COLOR;
        }
    }

    /**
     * 内部类 NoteItemBgResources：列表项背景资源映射，根据颜色编号与项位置（首/中/尾/单项）返回列表背景图
     */
    public static class NoteItemBgResources {
        /** 列表中第一项的顶部背景图数组，下标与颜色编号对应 */
        private final static int [] BG_FIRST_RESOURCES = new int [] {
            R.drawable.list_yellow_up,
            R.drawable.list_blue_up,
            R.drawable.list_white_up,
            R.drawable.list_green_up,
            R.drawable.list_red_up
        };

        /** 列表中中间项的普通背景图数组，下标与颜色编号对应 */
        private final static int [] BG_NORMAL_RESOURCES = new int [] {
            R.drawable.list_yellow_middle,
            R.drawable.list_blue_middle,
            R.drawable.list_white_middle,
            R.drawable.list_green_middle,
            R.drawable.list_red_middle
        };

        /** 列表中最后一项的底部背景图数组，下标与颜色编号对应 */
        private final static int [] BG_LAST_RESOURCES = new int [] {
            R.drawable.list_yellow_down,
            R.drawable.list_blue_down,
            R.drawable.list_white_down,
            R.drawable.list_green_down,
            R.drawable.list_red_down,
        };

        /** 列表中唯一一项（既是首项也是末项）的背景图数组，下标与颜色编号对应 */
        private final static int [] BG_SINGLE_RESOURCES = new int [] {
            R.drawable.list_yellow_single,
            R.drawable.list_blue_single,
            R.drawable.list_white_single,
            R.drawable.list_green_single,
            R.drawable.list_red_single
        };

        /**
         * 功能说明：获取列表中首项的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getNoteBgFirstRes(int id) {
            return BG_FIRST_RESOURCES[id];
        }

        /**
         * 功能说明：获取列表中末项的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getNoteBgLastRes(int id) {
            return BG_LAST_RESOURCES[id];
        }

        /**
         * 功能说明：获取列表中唯一项的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getNoteBgSingleRes(int id) {
            return BG_SINGLE_RESOURCES[id];
        }

        /**
         * 功能说明：获取列表中中间项的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getNoteBgNormalRes(int id) {
            return BG_NORMAL_RESOURCES[id];
        }

        /**
         * 功能说明：获取文件夹列表项的背景资源
         * @return 文件夹背景资源 ID
         */
        public static int getFolderBgRes() {
            return R.drawable.list_folder;
        }
    }

    /**
     * 内部类 WidgetBgResources：桌面小部件背景资源映射，按尺寸（2x/4x）与颜色编号返回背景图
     */
    public static class WidgetBgResources {
        /** 2 格尺寸小部件背景图数组，下标与颜色编号对应 */
        private final static int [] BG_2X_RESOURCES = new int [] {
            R.drawable.widget_2x_yellow,
            R.drawable.widget_2x_blue,
            R.drawable.widget_2x_white,
            R.drawable.widget_2x_green,
            R.drawable.widget_2x_red,
        };

        /**
         * 功能说明：获取 2x 尺寸小部件的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getWidget2xBgResource(int id) {
            return BG_2X_RESOURCES[id];
        }

        /** 4 格尺寸小部件背景图数组，下标与颜色编号对应 */
        private final static int [] BG_4X_RESOURCES = new int [] {
            R.drawable.widget_4x_yellow,
            R.drawable.widget_4x_blue,
            R.drawable.widget_4x_white,
            R.drawable.widget_4x_green,
            R.drawable.widget_4x_red
        };

        /**
         * 功能说明：获取 4x 尺寸小部件的背景资源
         * @param id 颜色编号
         * @return 背景资源 ID
         */
        public static int getWidget4xBgResource(int id) {
            return BG_4X_RESOURCES[id];
        }
    }

    /**
     * 内部类 TextAppearanceResources：字体样式资源映射，按字体编号返回文字外观样式
     */
    public static class TextAppearanceResources {
        /** 字体外观样式资源数组，下标与字体编号一一对应 */
        private final static int [] TEXTAPPEARANCE_RESOURCES = new int [] {
            R.style.TextAppearanceNormal,
            R.style.TextAppearanceMedium,
            R.style.TextAppearanceLarge,
            R.style.TextAppearanceSuper
        };

        /**
         * 功能说明：根据字体编号获取对应的文字外观样式资源
         * @param id 字体编号
         * @return 样式资源 ID
         */
        public static int getTexAppearanceResource(int id) {
            /**
             * HACKME: Fix bug of store the resource id in shared preference.
             * The id may larger than the length of resources, in this case,
             * return the {@link ResourceParser#BG_DEFAULT_FONT_SIZE}
             * 兼容修复：共享偏好里可能保存了超出数组范围的旧值，越界时回退到默认字号，避免数组越界崩溃
             */
            if (id >= TEXTAPPEARANCE_RESOURCES.length) {
                return BG_DEFAULT_FONT_SIZE;
            }
            return TEXTAPPEARANCE_RESOURCES[id];
        }

        /**
         * 功能说明：获取字体样式资源的总数量
         * @return 资源个数
         */
        public static int getResourcesSize() {
            return TEXTAPPEARANCE_RESOURCES.length;
        }
    }
}
