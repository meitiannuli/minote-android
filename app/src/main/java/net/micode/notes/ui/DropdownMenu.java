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
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.Button;
import android.widget.PopupMenu;
import android.widget.PopupMenu.OnMenuItemClickListener;

import net.micode.notes.R;

/**
 * 类名：DropdownMenu
 * 功能：下拉菜单控件，把按钮与弹出菜单绑定，点击按钮弹出菜单并转发菜单项点击事件
 * 所属模块：net.micode.notes.ui（界面层）
 * 来源：小米便签（MiCode/Notes）开源项目
 */
public class DropdownMenu {
    /** 触发下拉菜单的按钮，同时用于显示当前选中项的标题 */
    private Button mButton;
    /** 锚定在按钮上的弹出菜单 */
    private PopupMenu mPopupMenu;
    /** 弹出菜单的内容对象，用于按 id 查找菜单项 */
    private Menu mMenu;

    /**
     * 功能说明：构造下拉菜单：给按钮设置下拉图标、填充菜单资源并绑定弹出逻辑
     * @param context 上下文
     * @param button 用于弹出菜单的按钮
     * @param menuId 菜单资源 id，决定下拉菜单包含哪些菜单项
     */
    public DropdownMenu(Context context, Button button, int menuId) {
        mButton = button;
        // 给按钮换上带下拉箭头的图标背景
        mButton.setBackgroundResource(R.drawable.dropdown_icon);
        // 创建锚定在该按钮上的弹出菜单
        mPopupMenu = new PopupMenu(context, mButton);
        // 拿到菜单对象，便于后续查找和操作菜单项
        mMenu = mPopupMenu.getMenu();
        // 把菜单资源填充进弹出菜单
        mPopupMenu.getMenuInflater().inflate(menuId, mMenu);
        mButton.setOnClickListener(new OnClickListener() {
            /** 功能说明：点击按钮时弹出下拉菜单 */
            public void onClick(View v) {
                mPopupMenu.show();
            }
        });
    }

    /**
     * 功能说明：注册菜单项点击监听器，把用户的选择交给外部处理
     * @param listener 菜单项点击监听器
     */
    public void setOnDropdownMenuItemClickListener(OnMenuItemClickListener listener) {
        // 空值保护：菜单尚未初始化时忽略本次注册
        if (mPopupMenu != null) {
            mPopupMenu.setOnMenuItemClickListener(listener);
        }
    }

    /**
     * 功能说明：按 id 查找菜单项，便于外部修改菜单项状态
     * @param id 菜单项 id
     * @return 找到的菜单项；不存在时返回 null
     */
    public MenuItem findItem(int id) {
        return mMenu.findItem(id);
    }

    /**
     * 功能说明：设置按钮上显示的标题文字
     * @param title 要显示的标题
     */
    public void setTitle(CharSequence title) {
        mButton.setText(title);
    }
}
