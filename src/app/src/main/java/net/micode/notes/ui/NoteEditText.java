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
import android.graphics.Rect;
import android.text.Layout;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.URLSpan;
import android.util.AttributeSet;
import android.util.Log;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.MenuItem;
import android.view.MenuItem.OnMenuItemClickListener;
import android.view.ViewConfiguration;
import android.widget.EditText;

import net.micode.notes.R;

import java.util.HashMap;
import java.util.Map;

/**
 * 类名：NoteEditText
 * 功能：便签编辑使用的自定义文本控件，在 EditText 基础上增加清单项联动、链接菜单等能力
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class NoteEditText extends EditText {
    /** 日志标签，打印日志时用于标识来源为便签编辑文本控件 */
    private static final String TAG = "NoteEditText";
    /** 该编辑项在清单列表中的序号 */
    private int mIndex;
    /** 按下删除键时光标所在位置，用于判断删除是否会清空整个编辑项 */
    private int mSelectionStartBeforeDelete;

    /** 按下点坐标，用于判断是否为横向拖拽选字 */
    private float mDownX;
    private float mDownY;

    /** 拖拽起点对应的字符偏移 */
    private int mDragAnchor = -1;

    /** 是否正在拖拽选区 */
    private boolean mDragSelecting;

    /** 电话链接的协议前缀 */
    private static final String SCHEME_TEL = "tel:" ;
    /** 网页链接的协议前缀 */
    private static final String SCHEME_HTTP = "http:" ;
    /** 邮件链接的协议前缀 */
    private static final String SCHEME_EMAIL = "mailto:" ;

    /** 链接协议前缀到对应菜单文案资源的映射表，用于长按链接弹出“打电话/打开网页/发邮件”菜单 */
    private static final Map<String, Integer> sSchemaActionResMap = new HashMap<String, Integer>();
    // 静态代码块：初始化协议前缀与菜单文案资源的映射
    static {
        sSchemaActionResMap.put(SCHEME_TEL, R.string.note_link_tel);
        sSchemaActionResMap.put(SCHEME_HTTP, R.string.note_link_web);
        sSchemaActionResMap.put(SCHEME_EMAIL, R.string.note_link_email);
    }

    /**
     * 功能说明：编辑项文本变化监听接口，由 NoteEditActivity 实现以联动处理清单项的增删
     * Call by the {@link NoteEditActivity} to delete or add edit text
     */
    public interface OnTextViewChangeListener {
        /**
         * 功能说明：当前编辑项被删除键清空时回调，请求删除该项
         * Delete current edit text when {@link KeyEvent#KEYCODE_DEL} happens
         * and the text is null
         * @param index 待删除项的序号
         * @param text 被删除项中原有的文本
         */
        void onEditTextDelete(int index, String text);

        /**
         * 功能说明：当前编辑项中按下回车时回调，请求在该项后插入新项
         * Add edit text after current edit text when {@link KeyEvent#KEYCODE_ENTER}
         * happen
         * @param index 当前项的序号
         * @param text 回车处之后的文本，将作为新项内容
         */
        void onEditTextEnter(int index, String text);

        /**
         * 功能说明：编辑项内容有变化时回调，用于按内容有无控制勾选框显示
         * Hide or show item option when text change
         * @param index 发生变化的项序号
         * @param hasText 该项当前是否有文本内容
         */
        void onTextChange(int index, boolean hasText);
    }

    /** 文本变化监听器，由 NoteEditActivity 设置，用于联动处理清单项 */
    private OnTextViewChangeListener mOnTextViewChangeListener;

    /**
     * 功能说明：仅含上下文的构造方法，初始化默认序号为 0
     * @param context 上下文环境
     */
    public NoteEditText(Context context) {
        super(context, null);
        // 默认序号为 0，后续由宿主设置真实序号
        mIndex = 0;
    }

    /**
     * 功能说明：设置该编辑项在清单列表中的序号
     * @param index 新的序号
     */
    public void setIndex(int index) {
        mIndex = index;
    }

    /**
     * 功能说明：设置文本变化监听器，宿主界面借此处理清单项的增删
     * @param listener 监听器实例，可为 null（null 时相关联动被禁用）
     */
    public void setOnTextViewChangeListener(OnTextViewChangeListener listener) {
        mOnTextViewChangeListener = listener;
    }

    /**
     * 功能说明：供布局文件解析使用的构造方法，采用系统默认的编辑框样式
     * @param context 上下文环境
     * @param attrs 布局文件中声明的属性集合
     */
    public NoteEditText(Context context, AttributeSet attrs) {
        super(context, attrs, android.R.attr.editTextStyle);
    }

    /**
     * 功能说明：带自定义样式的构造方法，供代码或布局中指定样式时使用
     * @param context 上下文环境
     * @param attrs 布局文件中声明的属性集合
     * @param defStyle 默认样式资源 id
     */
    public NoteEditText(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        // TODO Auto-generated constructor stub
    }

    /**
     * 功能说明：在系统选区逻辑之上补充“按住横向拖动即选字”的鼠标/触屏行为：
     * 纵向拖动仍然交给父容器滚动，避免影响正常滚动
     * @param event 触摸事件
     * @return true 表示事件已被本控件消费
     */
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (getLayout() == null) {
            return super.onTouchEvent(event);
        }
        final int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mDownX = event.getX();
                mDownY = event.getY();
                mDragSelecting = false;
                mDragAnchor = getOffsetForPosition(mDownX, mDownY);
                // 已有选区时，从靠近按下点的一端开始扩展
                int selStart = getSelectionStart();
                int selEnd = getSelectionEnd();
                if (selStart >= 0 && selEnd >= 0 && selStart != selEnd) {
                    mDragAnchor = Math.abs(mDragAnchor - selStart) <= Math.abs(mDragAnchor - selEnd)
                            ? selStart : selEnd;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = Math.abs(event.getX() - mDownX);
                float dy = Math.abs(event.getY() - mDownY);
                // 只接管“横向为主”的拖动
                if (dx > slop * 2 && (dx > dy * 1.5f || mDragSelecting)) {
                    int offset = getOffsetForPosition(event.getX(), event.getY());
                    if (mDragAnchor < 0) {
                        mDragAnchor = offset;
                    }
                    mDragSelecting = true;
                    setSelection(Math.min(mDragAnchor, offset), Math.max(mDragAnchor, offset));
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean wasSelecting = mDragSelecting;
                mDragSelecting = false;
                if (wasSelecting) {
                    return true;
                }
                break;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }
    /**
     * 功能说明：按键按下时的处理：记录删除键按下时的光标位置，为回车/删除的联动做准备
     * @param keyCode 按键码
     * @param event 按键事件
     * @return true 表示事件已处理；有监听器时回车返回 false，让联动逻辑在按键抬起时统一处理
     */
    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER:
                // 设置了监听器时不在按下阶段处理回车，交由 onKeyUp 统一处理
                if (mOnTextViewChangeListener != null) {
                    return false;
                }
                break;
            case KeyEvent.KEYCODE_DEL:
                // 记录删除前光标位置，供抬起时判断是否清空整项
                mSelectionStartBeforeDelete = getSelectionStart();
                break;
            default:
                break;
        }
        return super.onKeyDown(keyCode, event);
    }

    /**
     * 功能说明：按键抬起时的处理：删除键清空当前项时通知删除该项，回车则拆分出新项
     * @param keyCode 按键码
     * @param event 按键事件
     * @return true 表示事件已被消费
     */
    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        switch(keyCode) {
            case KeyEvent.KEYCODE_DEL:
                if (mOnTextViewChangeListener != null) {
                    // 光标已在最前且删除键按下前就在最前、且不是第一项：整项将被清空，通知宿主删除并合并
                    if (0 == mSelectionStartBeforeDelete && mIndex != 0) {
                        mOnTextViewChangeListener.onEditTextDelete(mIndex, getText().toString());
                        return true;
                    }
                } else {
                    Log.d(TAG, "OnTextViewChangeListener was not seted");
                }
                break;
            case KeyEvent.KEYCODE_ENTER:
                if (mOnTextViewChangeListener != null) {
                    // 把光标后的文本截出作为新项内容，当前项只保留光标前的部分
                    int selectionStart = getSelectionStart();
                    String text = getText().subSequence(selectionStart, length()).toString();
                    setText(getText().subSequence(0, selectionStart));
                    mOnTextViewChangeListener.onEditTextEnter(mIndex + 1, text);
                } else {
                    Log.d(TAG, "OnTextViewChangeListener was not seted");
                }
                break;
            default:
                break;
        }
        return super.onKeyUp(keyCode, event);
    }

    /**
     * 功能说明：焦点变化时通知宿主该项是否有内容，用于控制勾选框的显示
     * @param focused 是否获得焦点
     * @param direction 焦点移动方向
     * @param previouslyFocusedRect 此前焦点视图的区域
     */
    @Override
    protected void onFocusChanged(boolean focused, int direction, Rect previouslyFocusedRect) {
        if (mOnTextViewChangeListener != null) {
            // 失焦且内容为空时隐藏勾选框，否则显示
            if (!focused && TextUtils.isEmpty(getText())) {
                mOnTextViewChangeListener.onTextChange(mIndex, false);
            } else {
                mOnTextViewChangeListener.onTextChange(mIndex, true);
            }
        }
        super.onFocusChanged(focused, direction, previouslyFocusedRect);
    }

    /** 选区变化监听器，由宿主设置，用于显示或隐藏格式工具条 */
    private OnSelectionChangedListener mSelectionChangedListener;

    /**
     * 接口名：OnSelectionChangedListener
     * 功能：选区变化回调，宿主据此决定是否显示“全选/复制/粘贴/颜色/字号”工具条
     */
    public interface OnSelectionChangedListener {
        /**
         * 功能说明：选区发生变化
         * @param start 选区起点
         * @param end 选区终点
         */
        void onSelectionChanged(int start, int end);
    }

    /**
     * 功能说明：设置选区变化监听器
     * @param listener 监听器，可为 null
     */
    public void setOnSelectionChangedListener(OnSelectionChangedListener listener) {
        mSelectionChangedListener = listener;
    }

    /**
     * 功能说明：选区变化时转发给宿主
     * @param selStart 选区起点
     * @param selEnd 选区终点
     */
    @Override
    protected void onSelectionChanged(int selStart, int selEnd) {
        super.onSelectionChanged(selStart, selEnd);
        if (mSelectionChangedListener != null) {
            mSelectionChangedListener.onSelectionChanged(selStart, selEnd);
        }
    }

    /**
     * 功能说明：长按文本时创建上下文菜单；若选中区域恰为一个链接，则提供“打电话/打开网页/发邮件”等菜单项
     * @param menu 待填充的上下文菜单
     */
    @Override
    protected void onCreateContextMenu(ContextMenu menu) {
        if (getText() instanceof Spanned) {
            int selStart = getSelectionStart();
            int selEnd = getSelectionEnd();

            int min = Math.min(selStart, selEnd);
            int max = Math.max(selStart, selEnd);

            // 只处理选中区域内恰好包含一个链接的情况
            final URLSpan[] urls = ((Spanned) getText()).getSpans(min, max, URLSpan.class);
            if (urls.length == 1) {
                int defaultResId = 0;
                // 根据链接协议前缀（tel/http/mailto）选择对应的菜单文案
                for(String schema: sSchemaActionResMap.keySet()) {
                    if(urls[0].getURL().indexOf(schema) >= 0) {
                        defaultResId = sSchemaActionResMap.get(schema);
                        break;
                    }
                }

                // 未知协议统一使用“打开链接”文案
                if (defaultResId == 0) {
                    defaultResId = R.string.note_link_other;
                }

                menu.add(0, 0, 0, defaultResId).setOnMenuItemClickListener(
                        new OnMenuItemClickListener() {
                            /**
                             * 功能说明：点击菜单项时触发链接跳转（拨号、打开网页或发邮件）
                             * @param item 被点击的菜单项
                             * @return true 表示事件已处理
                             */
                            public boolean onMenuItemClick(MenuItem item) {
                                // goto a new intent
                                // 触发链接对应的系统跳转
                                urls[0].onClick(NoteEditText.this);
                                return true;
                            }
                        });
            }
        }
        super.onCreateContextMenu(menu);
    }
}
