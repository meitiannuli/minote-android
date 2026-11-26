/*
 * 回收站界面：展示已删除便签，支持恢复与彻底删除，超过 30 天自动清理。
 */

package net.micode.notes.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.DialogInterface;
import android.database.Cursor;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.SimpleCursorAdapter;
import android.widget.TextView;
import android.widget.Toast;

import net.micode.notes.R;
import net.micode.notes.data.Notes;
import net.micode.notes.data.Notes.NoteColumns;
import net.micode.notes.tool.ImageStore;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 类名：RecycleBinActivity
 * 功能：回收站页面，列出已删除的便签，点击后可恢复或彻底删除，超过 30 天的记录自动清理
 * 所属模块：net.micode.notes.ui（界面层）
 */
public class RecycleBinActivity extends Activity {
    /** 回收站保留天数 */
    private static final long KEEP_DAYS = 30L;
    /** 一天的毫秒数 */
    private static final long DAY_MS = 24L * 60L * 60L * 1000L;

    /** 已删除便签列表 */
    private ListView mList;
    /** 空列表提示 */
    private TextView mEmpty;
    /** 列表适配器 */
    private SimpleCursorAdapter mAdapter;
    /** 删除时间格式化 */
    private final SimpleDateFormat mDateFormat =
            new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_recycle);
        mList = (ListView) findViewById(R.id.list_recycle);
        mEmpty = (TextView) findViewById(R.id.tv_recycle_empty);
        findViewById(R.id.btn_recycle_back).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                finish();
            }
        });
        findViewById(R.id.btn_recycle_clear).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                confirmClearAll();
            }
        });
        mAdapter = new SimpleCursorAdapter(this, R.layout.recycle_item, null,
                new String[] {
                        NoteColumns.SNIPPET, NoteColumns.MODIFIED_DATE
                }, new int[] {
                        R.id.tv_recycle_title, R.id.tv_recycle_time
                }, 0);
        mAdapter.setViewBinder(new SimpleCursorAdapter.ViewBinder() {
            public boolean setViewValue(View view, Cursor cursor, int columnIndex) {
                if (view.getId() == R.id.tv_recycle_time) {
                    long deletedAt = cursor.getLong(columnIndex);
                    long left = KEEP_DAYS - (System.currentTimeMillis() - deletedAt) / DAY_MS;
                    if (left < 0) {
                        left = 0;
                    }
                    ((TextView) view).setText(getString(R.string.recycle_deleted_at,
                            mDateFormat.format(new Date(deletedAt)), left));
                    return true;
                }
                if (view.getId() == R.id.tv_recycle_title) {
                    String snippet = cursor.getString(columnIndex);
                    if (TextUtils.isEmpty(snippet)) {
                        snippet = getString(R.string.recycle_bin);
                    }
                    ((TextView) view).setText(snippet);
                    return true;
                }
                return false;
            }
        });
        mList.setAdapter(mAdapter);
        mList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                showItemDialog(id);
            }
        });
        loadData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadData();
    }

    @Override
    protected void onDestroy() {
        if (mAdapter != null) {
            mAdapter.changeCursor(null);
        }
        super.onDestroy();
    }

    /**
     * 功能说明：确认并清空整个回收站
     */
    private void confirmClearAll() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.recycle_clear)
                .setMessage(R.string.recycle_clear_confirm)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        clearAll();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * 功能说明：彻底删除回收站里的全部便签及其图片
     */
    private void clearAll() {
        Cursor cursor = getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID
                },
                NoteColumns.PARENT_ID + "=" + Notes.ID_TRASH_FOLER, null, null);
        if (cursor != null) {
            try {
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(0);
                    ImageStore.deleteNoteFiles(this, getContentResolver(), id);
                    getContentResolver().delete(Notes.CONTENT_NOTE_URI,
                            NoteColumns.ID + "=?", new String[] {
                                    String.valueOf(id)
                            });
                }
            } finally {
                cursor.close();
            }
        }
        Toast.makeText(this, R.string.recycle_cleared, Toast.LENGTH_SHORT).show();
        loadData();
    }

    /**
     * 功能说明：先清理超过 30 天的记录，再加载回收站列表
     */
    private void loadData() {
        purgeExpired();
        Cursor cursor = getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID, NoteColumns.SNIPPET, NoteColumns.MODIFIED_DATE
                },
                NoteColumns.PARENT_ID + "=" + Notes.ID_TRASH_FOLER,
                null, NoteColumns.MODIFIED_DATE + " DESC");
        mAdapter.changeCursor(cursor);
        mEmpty.setVisibility(cursor != null && cursor.getCount() > 0 ? View.GONE : View.VISIBLE);
    }

    /**
     * 功能说明：彻底删除超过 30 天的回收站便签，并清理其图片文件
     */
    private void purgeExpired() {
        long cutoff = System.currentTimeMillis() - KEEP_DAYS * DAY_MS;
        Cursor cursor = getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID
                },
                NoteColumns.PARENT_ID + "=" + Notes.ID_TRASH_FOLER + " AND "
                        + NoteColumns.MODIFIED_DATE + "<" + cutoff,
                null, null);
        if (cursor == null) {
            return;
        }
        try {
            while (cursor.moveToNext()) {
                long id = cursor.getLong(0);
                ImageStore.deleteNoteFiles(this, getContentResolver(), id);
                getContentResolver().delete(Notes.CONTENT_NOTE_URI,
                        NoteColumns.ID + "=?", new String[] {
                                String.valueOf(id)
                        });
            }
        } finally {
            cursor.close();
        }
    }

    /**
     * 功能说明：弹出条目操作菜单：恢复或彻底删除
     * @param noteId 便签 ID
     */
    private void showItemDialog(final long noteId) {
        new AlertDialog.Builder(this)
                .setItems(new String[] {
                        getString(R.string.recycle_restore),
                        getString(R.string.recycle_delete_forever)
                }, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) {
                            restoreNote(noteId);
                        } else {
                            confirmDeleteForever(noteId);
                        }
                    }
                }).show();
    }

    /**
     * 功能说明：把便签恢复到根目录
     * @param noteId 便签 ID
     */
    private void restoreNote(long noteId) {
        // 优先恢复到删除前所在的文件夹；文件夹已不存在时回到根目录
        long parent = Notes.ID_ROOT_FOLDER;
        Cursor cursor = getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ORIGIN_PARENT_ID
                }, NoteColumns.ID + "=?", new String[] {
                        String.valueOf(noteId)
                }, null);
        if (cursor != null) {
            if (cursor.moveToFirst()) {
                parent = cursor.getLong(0);
            }
            cursor.close();
        }
        if (parent > 0 && !folderExists(parent)) {
            parent = Notes.ID_ROOT_FOLDER;
        }
        ContentValues values = new ContentValues();
        values.put(NoteColumns.PARENT_ID, parent);
        values.put(NoteColumns.MODIFIED_DATE, System.currentTimeMillis());
        values.put(NoteColumns.LOCAL_MODIFIED, 1);
        getContentResolver().update(Notes.CONTENT_NOTE_URI, values,
                NoteColumns.ID + "=?", new String[] {
                        String.valueOf(noteId)
                });
        Toast.makeText(this, R.string.recycle_restored, Toast.LENGTH_SHORT).show();
        loadData();
    }

    /**
     * 功能说明：判断指定文件夹是否仍然存在（排除回收站自身）
     * @param folderId 文件夹 ID
     * @return true 表示可恢复到此文件夹
     */
    private boolean folderExists(long folderId) {
        if (folderId == Notes.ID_TRASH_FOLER) {
            return false;
        }
        Cursor cursor = getContentResolver().query(Notes.CONTENT_NOTE_URI,
                new String[] {
                        NoteColumns.ID
                },
                NoteColumns.ID + "=? AND " + NoteColumns.TYPE + "=?", new String[] {
                        String.valueOf(folderId), String.valueOf(Notes.TYPE_FOLDER)
                }, null);
        boolean exists = cursor != null && cursor.getCount() > 0;
        if (cursor != null) {
            cursor.close();
        }
        return exists;
    }

    /**
     * 功能说明：弹出彻底删除的二次确认框
     * @param noteId 便签 ID
     */
    private void confirmDeleteForever(final long noteId) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.recycle_delete_forever)
                .setMessage(R.string.recycle_confirm_delete)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface dialog, int which) {
                        deleteForever(noteId);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    /**
     * 功能说明：彻底删除便签及其图片文件
     * @param noteId 便签 ID
     */
    private void deleteForever(long noteId) {
        ImageStore.deleteNoteFiles(this, getContentResolver(), noteId);
        getContentResolver().delete(Notes.CONTENT_NOTE_URI, NoteColumns.ID + "=?",
                new String[] {
                        String.valueOf(noteId)
                });
        Toast.makeText(this, R.string.recycle_deleted, Toast.LENGTH_SHORT).show();
        loadData();
    }
}
