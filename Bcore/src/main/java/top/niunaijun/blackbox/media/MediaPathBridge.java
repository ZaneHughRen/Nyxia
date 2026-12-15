package top.niunaijun.blackbox.media;

import android.content.ContentUris;
import android.database.Cursor;
import android.database.CursorWrapper;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.util.LruCache;

import java.io.FileDescriptor;
import java.io.IOException;
import java.util.List;

import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;

/** Resolve legacy _data reads through the same provider that authorized the query. */
public final class MediaPathBridge {
    private static final LruCache<String, Uri> paths = new LruCache<>(8192);

    private MediaPathBridge() {}

    public static Cursor wrap(Cursor cursor, Uri source) {
        int data = cursor.getColumnIndex("_data");
        if (data < 0 || !"media".equals(source.getAuthority())) return cursor;
        List<String> parts = source.getPathSegments();
        if (parts.isEmpty()) return cursor;
        boolean item = parts.get(parts.size() - 1).matches("[0-9]+");
        int id = cursor.getColumnIndex("_id");
        if (!item && id < 0) return cursor;
        return new CursorWrapper(cursor) {
            @Override
            public String getString(int column) {
                String value = super.getString(column);
                if (column == data && value != null && (value.startsWith("/storage/emulated/") || value.startsWith("/sdcard/"))
                        && !value.contains("/blackbox/") && !value.contains("/../")) {
                    Uri row = item ? source : ContentUris.withAppendedId(source, super.getLong(id));
                    paths.put(value, row);
                }
                return value;
            }
        };
    }

    // Only read-only opens and metadata checks use a device descriptor.
    public static FileDescriptor open(String path) throws ErrnoException {
        if (!path.startsWith("/storage/emulated/") && !path.startsWith("/sdcard/")) return null;
        Uri row = paths.get(path);
        if (row == null || !AppPermissionStore.canReadDeviceMedia(BActivityThread.getAppPackageName(), BActivityThread.getUserId())) {
            return null;
        }
        try (ParcelFileDescriptor fd = BActivityThread.getApplication().getContentResolver().openFileDescriptor(row, "r")) {
            if (fd != null) return Os.dup(fd.getFileDescriptor());
        } catch (IOException | SecurityException | IllegalArgumentException e) {
            throw new ErrnoException("open", OsConstants.ENOENT, e);
        }
        throw new ErrnoException("open", OsConstants.ENOENT);
    }
}
