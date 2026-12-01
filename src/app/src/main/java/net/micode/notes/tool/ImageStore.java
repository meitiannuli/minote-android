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

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;
import android.util.Log;

import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.DataColumns;
import net.micode.notes.data.Notes.ImageNote;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 类名：ImageStore
 * 功能：便签图片的落盘与附件行读写：把选中的图片复制进应用私有目录、按需解码、维护 data 表中的图片附件行
 * 所属模块：net.micode.notes.tool（工具层）
 */
public class ImageStore {
    /** 日志标签 */
    private static final String TAG = "ImageStore";

    /** 图片相对路径的前缀（相对 filesDir） */
    private static final String DIR = "images";

    /** 导入时允许的最大边长 */
    private static final int MAX_EDGE = 1600;

    /** 导入时的 JPEG 压缩质量 */
    private static final int JPEG_QUALITY = 85;

    /**
     * 类名：Attachment
     * 功能：一条图片附件行的数据快照
     */
    public static class Attachment {
        /** data 表中的行 ID */
        public long id;
        /** 相对路径 */
        public String path;
        /** 宽度（像素） */
        public int width;
        /** 高度（像素） */
        public int height;
        /** 在正文中的字符偏移 */
        public int offset;
    }

    /**
     * 类名：Imported
     * 功能：导入结果：落盘后的相对路径与解码得到的宽高
     */
    public static class Imported {
        /** 相对路径 */
        public String path;
        /** 宽度（像素） */
        public int width;
        /** 高度（像素） */
        public int height;
    }

    /**
     * 功能说明：返回图片目录，不存在时创建
     * @param context 上下文
     * @return 图片目录
     */
    public static File imageDir(Context context) {
        File dir = new File(context.getFilesDir(), DIR);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    /**
     * 功能说明：把选中的图片复制进应用私有目录，同时按 EXIF 方向纠正并压缩到最大边长 1600px
     * @param context 上下文
     * @param uri 用户通过系统文件选择器选中的图片 Uri
     * @return 导入结果；失败返回 null
     */
    public static Imported importFrom(Context context, Uri uri) {
        if (uri == null) {
            return null;
        }
        InputStream input = null;
        try {
            // 先只读图片尺寸，计算合适的采样率
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            input = context.getContentResolver().openInputStream(uri);
            BitmapFactory.decodeStream(input, null, bounds);
            closeQuietly(input);
            input = null;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                Log.e(TAG, "Invalid image bounds");
                return null;
            }

            int sample = 1;
            while (Math.max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            input = context.getContentResolver().openInputStream(uri);
            Bitmap bitmap = BitmapFactory.decodeStream(input, null, options);
            closeQuietly(input);
            input = null;
            if (bitmap == null) {
                Log.e(TAG, "Decode image failed");
                return null;
            }

            // 纠正拍摄方向，再等比缩放到最大边长
            bitmap = rotate(bitmap, readRotation(context, uri));
            bitmap = scaleDown(bitmap, MAX_EDGE);

            File dir = imageDir(context);
            String name = "img_" + System.currentTimeMillis() + "_"
                    + Integer.toHexString(new Random().nextInt(0xFFFF)) + ".jpg";
            File tmp = new File(dir, name + ".tmp");
            File dest = new File(dir, name);
            FileOutputStream output = new FileOutputStream(tmp);
            bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output);
            output.flush();
            output.close();
            if (!tmp.renameTo(dest)) {
                tmp.delete();
                Log.e(TAG, "Rename image file failed");
                return null;
            }

            Imported imported = new Imported();
            imported.path = DIR + "/" + name;
            imported.width = bitmap.getWidth();
            imported.height = bitmap.getHeight();
            bitmap.recycle();
            return imported;
        } catch (Exception e) {
            Log.e(TAG, "Import image failed: " + e);
            return null;
        } finally {
            closeQuietly(input);
        }
    }

    /**
     * 功能说明：按目标宽度解码图片（自动计算采样率），用于编辑页缩略显示
     * @param context 上下文
     * @param relativePath 相对路径
     * @param reqWidth 期望宽度（像素）
     * @return 解码后的位图；文件不存在或解码失败返回 null
     */
    public static Bitmap decode(Context context, String relativePath, int reqWidth) {
        File file = new File(context.getFilesDir(), relativePath);
        if (!file.exists()) {
            return null;
        }
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        int sample = 1;
        if (bounds.outWidth > 0) {
            while (bounds.outWidth / (sample * 2) >= reqWidth) {
                sample *= 2;
            }
        }
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return BitmapFactory.decodeFile(file.getAbsolutePath(), options);
    }

    /**
     * 功能说明：删除磁盘上的图片文件
     * @param context 上下文
     * @param relativePath 相对路径
     */
    public static void deleteFile(Context context, String relativePath) {
        if (relativePath == null) {
            return;
        }
        File file = new File(context.getFilesDir(), relativePath);
        if (file.exists() && !file.delete()) {
            Log.e(TAG, "Delete image file failed: " + relativePath);
        }
    }

    /**
     * 功能说明：向 data 表插入一条图片附件行
     * @param resolver 内容解析器
     * @param noteId 所属便签 ID
     * @param imported 导入结果
     * @param offset 正文中的字符偏移
     * @return 新行 ID；失败返回 -1
     */
    public static long insertAttachment(ContentResolver resolver, long noteId, Imported imported,
            int offset) {
        ContentValues values = new ContentValues();
        values.put(DataColumns.MIME_TYPE, ImageNote.CONTENT_ITEM_TYPE);
        values.put(DataColumns.NOTE_ID, noteId);
        values.put(ImageNote.PATH, imported.path);
        values.put(ImageNote.WIDTH, imported.width);
        values.put(ImageNote.HEIGHT, imported.height);
        values.put(ImageNote.OFFSET, offset);
        Uri uri = resolver.insert(Notes.CONTENT_DATA_URI, values);
        if (uri == null) {
            return -1;
        }
        try {
            return Long.parseLong(uri.getLastPathSegment());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /**
     * 功能说明：更新图片在正文中的字符偏移
     * @param resolver 内容解析器
     * @param attachmentId 附件行 ID
     * @param offset 新的字符偏移
     */
    public static void updateOffset(ContentResolver resolver, long attachmentId, int offset) {
        ContentValues values = new ContentValues();
        values.put(ImageNote.OFFSET, offset);
        resolver.update(Notes.CONTENT_DATA_URI, values, DataColumns.ID + "=?", new String[] {
            String.valueOf(attachmentId)
        });
    }

    /**
     * 功能说明：删除某条便签的全部图片文件（数据库行由删除便签时的级联触发器处理）
     * @param context 上下文
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     */
    public static void deleteNoteFiles(Context context, ContentResolver resolver, long noteId) {
        for (Attachment attachment : query(resolver, noteId)) {
            deleteFile(context, attachment.path);
        }
    }

    /**
     * 功能说明：删除一条图片附件行
     * @param resolver 内容解析器
     * @param attachmentId 附件行 ID
     */
    public static void deleteAttachment(ContentResolver resolver, long attachmentId) {
        resolver.delete(Notes.CONTENT_DATA_URI, DataColumns.ID + "=?", new String[] {
            String.valueOf(attachmentId)
        });
    }

    /**
     * 功能说明：查询某条便签的全部图片附件，按字符偏移升序
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return 附件列表；查询失败返回空列表
     */
    public static List<Attachment> query(ContentResolver resolver, long noteId) {
        List<Attachment> result = new ArrayList<Attachment>();
        if (noteId <= 0) {
            return result;
        }
        Cursor cursor = resolver.query(Notes.CONTENT_DATA_URI, new String[] {
                DataColumns.ID, ImageNote.PATH, ImageNote.WIDTH, ImageNote.HEIGHT, ImageNote.OFFSET
        }, DataColumns.NOTE_ID + "=? AND " + DataColumns.MIME_TYPE + "=?", new String[] {
                String.valueOf(noteId), ImageNote.CONTENT_ITEM_TYPE
        }, ImageNote.OFFSET + " ASC");
        if (cursor == null) {
            return result;
        }
        try {
            while (cursor.moveToNext()) {
                Attachment attachment = new Attachment();
                attachment.id = cursor.getLong(0);
                attachment.path = cursor.getString(1);
                attachment.width = cursor.getInt(2);
                attachment.height = cursor.getInt(3);
                attachment.offset = cursor.getInt(4);
                result.add(attachment);
            }
        } finally {
            cursor.close();
        }
        return result;
    }

    /**
     * 功能说明：统计某条便签的图片数量
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @return 图片数量
     */
    public static int count(ContentResolver resolver, long noteId) {
        return query(resolver, noteId).size();
    }

    /**
     * 功能说明：更新便签的“是否带附件”标记，供列表角标使用
     * @param resolver 内容解析器
     * @param noteId 便签 ID
     * @param hasAttachment 是否有附件
     */
    public static void setHasAttachment(ContentResolver resolver, long noteId, boolean hasAttachment) {
        if (noteId <= 0) {
            return;
        }
        ContentValues values = new ContentValues();
        values.put(Notes.NoteColumns.HAS_ATTACHMENT, hasAttachment ? 1 : 0);
        resolver.update(Notes.CONTENT_NOTE_URI, values, Notes.NoteColumns.ID + "=?", new String[] {
            String.valueOf(noteId)
        });
    }

    /**
     * 功能说明：读取图片的 EXIF 方向并换算成旋转角度
     * @param context 上下文
     * @param uri 图片 Uri
     * @return 旋转角度（0/90/180/270）
     */
    private static int readRotation(Context context, Uri uri) {
        InputStream input = null;
        try {
            input = context.getContentResolver().openInputStream(uri);
            if (input == null) {
                return 0;
            }
            ExifInterface exif = new ExifInterface(input);
            int orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    return 90;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    return 180;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    return 270;
                default:
                    return 0;
            }
        } catch (Exception e) {
            return 0;
        } finally {
            closeQuietly(input);
        }
    }

    /**
     * 功能说明：按角度旋转位图
     * @param bitmap 原始位图
     * @param degree 旋转角度
     * @return 旋转后的位图；角度为 0 时返回原图
     */
    private static Bitmap rotate(Bitmap bitmap, int degree) {
        if (degree == 0 || bitmap == null) {
            return bitmap;
        }
        Matrix matrix = new Matrix();
        matrix.postRotate(degree);
        Bitmap rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(),
                bitmap.getHeight(), matrix, true);
        if (rotated != bitmap) {
            bitmap.recycle();
        }
        return rotated;
    }

    /**
     * 功能说明：长边超过上限时等比缩小
     * @param bitmap 原始位图
     * @param maxEdge 最大边长
     * @return 缩放后的位图；未超限时返回原图
     */
    private static Bitmap scaleDown(Bitmap bitmap, int maxEdge) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int edge = Math.max(width, height);
        if (edge <= maxEdge) {
            return bitmap;
        }
        float ratio = (float) maxEdge / edge;
        Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(width * ratio)),
                Math.max(1, Math.round(height * ratio)), true);
        if (scaled != bitmap) {
            bitmap.recycle();
        }
        return scaled;
    }

    /**
     * 功能说明：安静地关闭输入流
     * @param input 输入流
     */
    private static void closeQuietly(InputStream input) {
        if (input != null) {
            try {
                input.close();
            } catch (Exception e) {
                // 忽略关闭异常
            }
        }
    }
}
