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

import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.style.ImageSpan;

/**
 * 类名：NoteImageSpan
 * 功能：正文内嵌图片使用的 ImageSpan，额外记录附件行 ID 与文件路径，便于保存对账与删除
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class NoteImageSpan extends ImageSpan {
    /** 对应的 data 表附件行 ID；插入后尚未落库时为 0 */
    private final long mAttachmentId;

    /** 图片的相对路径 */
    private final String mPath;

    /**
     * 功能说明：构造图片 span，按位图原始像素尺寸显示
     * @param bitmap 已解码的位图
     * @param attachmentId 附件行 ID，未落库时传 0
     * @param path 图片相对路径
     */
    public NoteImageSpan(Bitmap bitmap, long attachmentId, String path) {
        super(buildDrawable(bitmap), ALIGN_BOTTOM);
        mAttachmentId = attachmentId;
        mPath = path;
    }

    /**
     * 功能说明：获取附件行 ID
     * @return 附件行 ID
     */
    public long getAttachmentId() {
        return mAttachmentId;
    }

    /**
     * 功能说明：获取图片相对路径
     * @return 相对路径
     */
    public String getPath() {
        return mPath;
    }

    /**
     * 功能说明：把位图包装成 drawable，并显式设置 bounds，避免不同密度下被缩放
     * @param bitmap 位图
     * @return drawable
     */
    private static Drawable buildDrawable(Bitmap bitmap) {
        BitmapDrawable drawable = new BitmapDrawable(Resources.getSystem(), bitmap);
        drawable.setBounds(0, 0, bitmap.getWidth(), bitmap.getHeight());
        return drawable;
    }
}
