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

package net.micode.notes.widget;

import android.appwidget.AppWidgetManager;
import android.content.Context;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.tool.ResourceParser;


/**
 * 类名：NoteWidgetProvider_2x
 * 功能：2x2 尺寸的便签桌面小部件，为基类提供该尺寸专属的布局、背景与类型信息
 * 所属模块：net.micode.notes.widget（桌面小部件）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class NoteWidgetProvider_2x extends NoteWidgetProvider {
    /**
     * 功能说明：系统请求更新小部件时调用，交给基类完成统一刷新
     * @param context 上下文环境
     * @param appWidgetManager 小部件管理器
     * @param appWidgetIds 需要更新的小部件 ID 数组
     */
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        // 复用基类的刷新逻辑，本类只负责提供 2x 尺寸的定制信息
        super.update(context, appWidgetManager, appWidgetIds);
    }

    /**
     * 功能说明：返回 2x2 小部件使用的布局资源
     * @return 2x2 小部件布局资源 ID
     */
    @Override
    protected int getLayoutId() {
        return R.layout.widget_2x;
    }

    /**
     * 功能说明：根据背景色 ID 返回 2x2 小部件对应的背景图片资源
     * @param bgId 背景色 ID
     * @return 2x2 小部件背景图片资源 ID
     */
    @Override
    protected int getBgResourceId(int bgId) {
        return ResourceParser.WidgetBgResources.getWidget2xBgResource(bgId);
    }

    /**
     * 功能说明：返回本小部件的类型标识
     * @return 2x 小部件类型常量 Notes.TYPE_WIDGET_2X
     */
    @Override
    protected int getWidgetType() {
        return Notes.TYPE_WIDGET_2X;
    }
}
