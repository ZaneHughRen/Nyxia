package top.niunaijun.blackbox.media;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.os.Binder;
import android.os.Process;
import android.os.RemoteException;
import android.util.Log;

import java.io.FileNotFoundException;
import java.util.List;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.provider.OpenableColumns;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class BlackBoxMediaProvider extends ContentProvider {
    public static final String METHOD_RESCAN = "rescan";
    public static final String EXTRA_USER_ID = "user_id";

    @Override
    public boolean onCreate() {
        return true;
    }

    // Resolve the guest from Binder, never from a package name supplied by the caller.
    private Uri deviceUri(Uri uri) {
        if (Binder.getCallingPid() == Process.myPid()) return null;
        List<String> path = uri.getPathSegments();
        // A picker URI grants access to one selected item. Preserve its full
        // provider path so Android can enforce the original URI grant.
        boolean picker = path.size() == 5 && "picker".equals(path.get(0)) && path.get(1).matches("[0-9]+")
                && path.get(2).matches("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+") && "media".equals(path.get(3))
                && path.get(4).matches("[0-9]+");
        if (!picker) {
            if (path.size() < 2 || !("external".equals(path.get(0)) || "external_primary".equals(path.get(0)))) return null;
            boolean files = "file".equals(path.get(1));
            int base = files ? 2 : 3;
            if (!files && (path.size() < 3 || !"media".equals(path.get(2))
                    || !("images".equals(path.get(1)) || "video".equals(path.get(1))))) return null;
            if (path.size() != base && !(path.size() == base + 1 && path.get(base).matches("[0-9]+"))) return null;
        }
        int userId = BlackBoxMediaContract.getUserId(uri);
        try {
            String pkg = BlackBoxCore.getBActivityManager().getPackageForPid(Binder.getCallingPid(), userId);
            if (picker && (!"com.xiaomi.shop".equals(pkg) || !AppPermissionStore.canPickShopImage(userId))) return null;
            if (!picker && !AppPermissionStore.canReadDeviceMedia(pkg, userId)) return null;
        } catch (RemoteException e) {
            return null;
        }
        Uri.Builder result = new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(MediaStore.AUTHORITY);
        for (String part : path) result.appendPath(part);
        return result.build();
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri,
                        @Nullable String[] projection,
                        @Nullable String selection,
                        @Nullable String[] selectionArgs,
                        @Nullable String sortOrder) {
        if (DocumentPickerActivity.isSelection(uri)) {
            Uri selected = DocumentPickerActivity.resolve(uri);
            if (selected == null) return null;
            String[] fields = {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
            String[] columns = projection != null ? projection : fields;
            MatrixCursor result = new MatrixCursor(columns);
            long token = Binder.clearCallingIdentity();
            try (Cursor cursor = getContext().getContentResolver().query(selected, fields, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    MatrixCursor.RowBuilder row = result.newRow();
                    for (String column : columns) {
                        int index = cursor.getColumnIndex(column);
                        if (index < 0 || cursor.isNull(index)) row.add(null);
                        else if (OpenableColumns.SIZE.equals(column)) row.add(cursor.getLong(index));
                        else row.add(cursor.getString(index));
                    }
                }
                return result;
            } catch (RuntimeException e) {
                return null;
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        Uri device = deviceUri(uri);
        if (device != null) {
            long token = Binder.clearCallingIdentity();
            try {
                String filter = selection;
                if ("file".equals(device.getPathSegments().get(1))) {
                    // Apps often query the combined Files collection for a mixed gallery.
                    filter = "media_type IN (1,3)";
                    if (selection != null && !selection.trim().isEmpty()) filter += " AND (" + selection + ")";
                }
                return getContext().getContentResolver().query(device, projection, filter, selectionArgs, sortOrder);
            } catch (SecurityException | IllegalArgumentException e) {
                Log.w("NyxiaMedia", "Device media query rejected: " + e.getClass().getSimpleName());
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        return BlackBoxMediaStore.query(BlackBoxMediaContract.getUserId(uri), uri, projection, selection, selectionArgs, sortOrder);
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        if (DocumentPickerActivity.isSelection(uri)) {
            Uri selected = DocumentPickerActivity.resolve(uri);
            if (selected == null) return null;
            long token = Binder.clearCallingIdentity();
            try {
                return getContext().getContentResolver().getType(selected);
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        Uri device = deviceUri(uri);
        if (device != null) {
            String type = getContext().getContentResolver().getType(device);
            if (BlackBoxMediaContract.isSupportedMime(type)) return type;
        }
        return BlackBoxMediaStore.getType(BlackBoxMediaContract.getUserId(uri), uri);
    }

    @Nullable
    @Override
    public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) {
        if (DocumentPickerActivity.isSelection(uri)) return null;
        try {
            Uri insertedUri = BlackBoxMediaStore.insert(BlackBoxMediaContract.getUserId(uri), uri, values != null ? values : new ContentValues());
            notifyMediaChange(uri);
            return insertedUri;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) {
        if (DocumentPickerActivity.isSelection(uri)) return 0;
        int deleted = BlackBoxMediaStore.delete(BlackBoxMediaContract.getUserId(uri), uri, selection, selectionArgs);
        if (deleted > 0) {
            notifyMediaChange(uri);
        }
        return deleted;
    }

    @Override
    public int update(@NonNull Uri uri,
                      @Nullable ContentValues values,
                      @Nullable String selection,
                      @Nullable String[] selectionArgs) {
        if (DocumentPickerActivity.isSelection(uri)) return 0;
        int updated = BlackBoxMediaStore.update(BlackBoxMediaContract.getUserId(uri), uri, values != null ? values : new ContentValues(), selection, selectionArgs);
        if (updated > 0) {
            notifyMediaChange(uri);
        }
        return updated;
    }

    @Nullable
    @Override
    public AssetFileDescriptor openTypedAssetFile(@NonNull Uri uri, @NonNull String mimeTypeFilter,
                                                  @Nullable Bundle opts) throws FileNotFoundException {
        boolean picked = DocumentPickerActivity.isSelection(uri);
        Uri device = picked ? DocumentPickerActivity.resolve(uri) : deviceUri(uri);
        if (device != null && (picked || device.getLastPathSegment().matches("[0-9]+"))) {
            long token = Binder.clearCallingIdentity();
            try {
                // Thumbnails are requested as image/* even for videos. Only the system
                // MediaProvider can decode a frame, so hand the request to it.
                return getContext().getContentResolver()
                        .openTypedAssetFileDescriptor(device, mimeTypeFilter, opts);
            } catch (FileNotFoundException | SecurityException e) {
                Log.w("NyxiaMedia", "Device thumbnail unavailable: " + e.getClass().getSimpleName());
                return null;
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        return super.openTypedAssetFile(uri, mimeTypeFilter, opts);
    }

    @Nullable
    @Override
    public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) {
        if (DocumentPickerActivity.isSelection(uri)) {
            if (!"r".equals(mode)) return null;
            Uri selected = DocumentPickerActivity.resolve(uri);
            if (selected == null) return null;
            long token = Binder.clearCallingIdentity();
            try {
                return getContext().getContentResolver().openFileDescriptor(selected, "r");
            } catch (FileNotFoundException | SecurityException e) {
                return null;
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        Uri device = "r".equals(mode) ? deviceUri(uri) : null;
        if (device != null && device.getLastPathSegment().matches("[0-9]+")) {
            long token = Binder.clearCallingIdentity();
            try {
                ContentResolver resolver = getContext().getContentResolver();
                if (BlackBoxMediaContract.isSupportedMime(resolver.getType(device))) {
                    return resolver.openFileDescriptor(device, "r");
                }
            } catch (FileNotFoundException | SecurityException e) {
                Log.w("NyxiaMedia", "Device media unavailable: " + e.getClass().getSimpleName());
            } finally {
                Binder.restoreCallingIdentity(token);
            }
        }
        try {
            return BlackBoxMediaStore.openFile(BlackBoxMediaContract.getUserId(uri), uri, mode);
        } catch (Exception e) {
            return null;
        }
    }

    @Nullable
    @Override
    public Bundle call(@NonNull String method, @Nullable String arg, @Nullable Bundle extras) {
        if (METHOD_RESCAN.equals(method)) {
            int userId = extras != null ? extras.getInt(EXTRA_USER_ID, 0) : 0;
            BlackBoxMediaStore.rescanUser(userId);
            Bundle result = new Bundle();
            result.putBoolean("success", true);
            return result;
        }
        return super.call(method, arg, extras);
    }

    private void notifyMediaChange(Uri privateUri) {
        if (getContext() == null) {
            return;
        }
        getContext().getContentResolver().notifyChange(privateUri, null);
        Uri publicUri = BlackBoxMediaContract.toPublicUri(privateUri);
        getContext().getContentResolver().notifyChange(publicUri, null);
        getContext().getContentResolver().notifyChange(MediaStore.Files.getContentUri("external"), null);
        getContext().getContentResolver().notifyChange(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, null);
        getContext().getContentResolver().notifyChange(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, null);
    }
}
