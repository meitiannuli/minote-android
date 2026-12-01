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
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.util.Log;
import android.widget.RemoteViews;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.tool.DataUtils;
import net.micode.notes.tool.ResourceParser;
import net.micode.notes.ui.NoteEditActivity;
import net.micode.notes.ui.NotesListActivity;

/**
 * 类名：NoteWidgetProvider
 * 功能：桌面便签小部件的公共基类，负责小部件数据查询、界面刷新与点击跳转等通用逻辑
 * 所属模块：net.micode.notes.widget（桌面小部件）
 */
public abstract class NoteWidgetProvider extends AppWidgetProvider {
    /** 小部件展示所需的数据库字段：便签 ID、背景色、内容摘要 */
    public static final String [] PROJECTION = new String [] {
        NoteColumns.ID,
        NoteColumns.BG_COLOR_ID,
        NoteColumns.SNIPPET
    };

    /** 查询结果中便签 ID 字段的列索引 */
    public static final int COLUMN_ID           = 0;
    /** 查询结果中背景色字段的列索引 */
    public static final int COLUMN_BG_COLOR_ID  = 1;
    /** 查询结果中摘要字段的列索引 */
    public static final int COLUMN_SNIPPET      = 2;

    /** 日志标签，便于在 LogCat 中过滤本类的日志 */
    private static final String TAG = "NoteWidgetProvider";

    /**
     * 功能说明：小部件被用户从桌面删除后，把绑定到这些小部件的便签的部件 ID 置为无效
     * @param context 上下文环境
     * @param appWidgetIds 被删除的小部件 ID 数组
     */
    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        ContentValues values = new ContentValues();
        // 无效 ID 表示便签不再绑定任何小部件
        values.put(NoteColumns.WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        // 逐个处理被删除的小部件，每个可能绑定不同的便签
        for (int i = 0; i < appWidgetIds.length; i++) {
            // 只更新绑定该小部件的便签，避免误改其他数据
            context.getContentResolver().update(Notes.CONTENT_NOTE_URI,
                    values,
                    NoteColumns.WIDGET_ID + "=?",
                    new String[] { String.valueOf(appWidgetIds[i])});
        }
    }

    /**
     * 功能说明：查询绑定到指定小部件的便签（摘要与背景色），并排除回收站中的便签
     * @param context 上下文环境
     * @param widgetId 小部件 ID
     * @return 查询结果的游标，查询失败时可能为 null
     */
    private Cursor getNoteWidgetInfo(Context context, int widgetId) {
        // 按小部件 ID 查询，且便签父文件夹不是回收站，避免展示已删除的便签
        return context.getContentResolver().query(Notes.CONTENT_NOTE_URI,
                PROJECTION,
                NoteColumns.WIDGET_ID + "=? AND " + NoteColumns.PARENT_ID + "<>?",
                new String[] { String.valueOf(widgetId), String.valueOf(Notes.ID_TRASH_FOLER) },
                null);
    }

    /**
     * 功能说明：刷新指定小部件的显示内容（子类调用的公共入口，默认非隐私模式）
     * @param context 上下文环境
     * @param appWidgetManager 小部件管理器
     * @param appWidgetIds 需要刷新的小部件 ID 数组
     */
    protected void update(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        // 调用私有重载方法，默认不启用隐私模式
        update(context, appWidgetManager, appWidgetIds, false);
    }

    /**
     * 功能说明：按隐私模式设置逐个刷新小部件：查询绑定便签的摘要与背景色，构建 RemoteViews 并设置点击跳转行为
     * @param context 上下文环境
     * @param appWidgetManager 小部件管理器
     * @param appWidgetIds 需要刷新的小部件 ID 数组
     * @param privacyMode 是否处于隐私（访客）模式，隐私模式下不显示便签内容
     */
    private void update(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds,
            boolean privacyMode) {
        // 逐个刷新每个小部件实例
        for (int i = 0; i < appWidgetIds.length; i++) {
            // 跳过无效 ID，避免对已删除的小部件做空操作
            if (appWidgetIds[i] != AppWidgetManager.INVALID_APPWIDGET_ID) {
                // 取默认背景作为无内容时的兜底背景
                int bgId = ResourceParser.getDefaultBgId(context);
                // 摘要先置空，查询成功后再填充
                String snippet = "";
                // 构造点击小部件后跳转编辑界面的意图
                Intent intent = new Intent(context, NoteEditActivity.class);
                // 若编辑界面已在任务栈顶则复用，避免重复创建
                intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                // 携带小部件 ID，编辑界面据此回写便签与小部件的绑定关系
                intent.putExtra(Notes.INTENT_EXTRA_WIDGET_ID, appWidgetIds[i]);
                // 携带小部件类型（2x/4x），便于区分尺寸
                intent.putExtra(Notes.INTENT_EXTRA_WIDGET_TYPE, getWidgetType());

                // 查询绑定到该小部件的便签数据
                Cursor c = getNoteWidgetInfo(context, appWidgetIds[i]);
                if (c != null && c.moveToFirst()) {
                    // 同一小部件 ID 绑定多条便签属于异常数据，记日志并跳过刷新
                    if (c.getCount() > 1) {
                        Log.e(TAG, "Multiple message with same widget id:" + appWidgetIds[i]);
                        c.close();
                        return;
                    }
                    // 读取摘要文本
                    snippet = c.getString(COLUMN_SNIPPET);
                    // 使用便签自身的背景色
                    bgId = c.getInt(COLUMN_BG_COLOR_ID);
                    // 携带便签 ID，点击后直接打开对应便签
                    intent.putExtra(Intent.EXTRA_UID, c.getLong(COLUMN_ID));
                    // 以查看模式打开便签
                    intent.setAction(Intent.ACTION_VIEW);
                } else {
                    // 没有绑定便签时显示"暂无内容"占位文案
                    snippet = context.getResources().getString(R.string.widget_havenot_content);
                    // 点击小部件进入新建便签流程
                    intent.setAction(Intent.ACTION_INSERT_OR_EDIT);
                }

                // 查询结束，关闭游标释放资源
                if (c != null) {
                    c.close();
                }

                // 构建远程视图，用于跨进程更新桌面小部件
                RemoteViews rv = new RemoteViews(context.getPackageName(), getLayoutId());
                // 按背景色 ID 设置小部件背景图片
                rv.setImageViewResource(R.id.widget_bg_image, getBgResourceId(bgId));
                // 把背景 ID 传给编辑界面，保证编辑时背景一致
                intent.putExtra(Notes.INTENT_EXTRA_BACKGROUND_ID, bgId);
                /**
                 * Generate the pending intent to start host for the widget
                 */
                PendingIntent pendingIntent = null;
                if (privacyMode) {
                    // 隐私模式下用提示文案代替便签内容，保护用户隐私
                    rv.setTextViewText(R.id.widget_text,
                            context.getString(R.string.widget_under_visit_mode));
                    // 隐私模式下不允许直接查看便签，改为跳转便签列表
                    pendingIntent = PendingIntent.getActivity(context, appWidgetIds[i], new Intent(
                            context, NotesListActivity.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                } else {
                    // 正常模式显示便签摘要，点击直接打开对应便签
                    // 小部件是纯文本，图片占位符替换成可读文字
                    rv.setTextViewText(R.id.widget_text, DataUtils.stripImagePlaceholders(snippet));
                    pendingIntent = PendingIntent.getActivity(context, appWidgetIds[i], intent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                }

                // 把点击事件绑定到文本控件上
                rv.setOnClickPendingIntent(R.id.widget_text, pendingIntent);
                // 提交刷新，使小部件界面立即生效
                appWidgetManager.updateAppWidget(appWidgetIds[i], rv);
            }
        }
    }

    /**
     * 功能说明：根据背景色 ID 返回对应尺寸小部件的背景图片资源
     * @param bgId 背景色 ID
     * @return 背景图片资源 ID
     */
    protected abstract int getBgResourceId(int bgId);

    /**
     * 功能说明：返回对应尺寸小部件使用的布局资源
     * @return 布局资源 ID
     */
    protected abstract int getLayoutId();

    /**
     * 功能说明：返回小部件的类型标识（2x 或 4x）
     * @return 小部件类型常量
     */
    protected abstract int getWidgetType();
}
