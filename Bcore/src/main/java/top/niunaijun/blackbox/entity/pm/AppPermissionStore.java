package top.niunaijun.blackbox.entity.pm;

import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import top.niunaijun.blackbox.core.env.BEnvironment;

/**
 * 每个访客应用的权限开关存储。
 *
 * JSON 结构：{"tv.danmaku.bili": {"location": false, "camera": true, ...}}
 * 文件路径：BEnvironment.getDataDir() 的上级，即宿主私有目录下的 app_permissions.json
 *
 * 读取带 mtime 缓存：设置页改完写文件，访客进程下次 check 时自动重载，
 * 不需要跨进程通知。
 *
 * 默认（文件不存在或包名没有记录）= 全部允许，保持 BlackBox 原行为。
 */
public class AppPermissionStore {

    private static final String TAG = "AppPermissionStore";

    // 六个权限组。键名同时是 JSON 里的键。
    public static final String LOCATION = "location";
    public static final String CAMERA = "camera";
    public static final String MICROPHONE = "microphone";
    public static final String MEDIA = "media";        // 相册/图片视频
    public static final String NOTIFICATION = "notification";
    public static final String STORAGE_WRITE = "storage_write"; // 外部存储写入
    public static final String CLIPBOARD = "clipboard";          // 剪贴板

    // Legacy "media" allowed the sandbox gallery only. Never migrate it to device access.
    public static String deviceMediaKey(int userId) {
        return "device_media_" + userId;
    }

    public static boolean canReadDeviceMedia(String packageName, int userId) {
        if (packageName == null) return false;
        JSONObject permissions = getForPackage(packageName);
        return permissions != null && Boolean.TRUE.equals(permissions.opt(deviceMediaKey(userId)));
    }

    // Mi Shop checks legacy write access even for picking a single image. Only
    // report sandbox writes here. Device media stays read-only in the provider.
    public static boolean canPickShopImage(int userId) {
        return canReadDeviceMedia("com.xiaomi.shop", userId) && isAllowed("com.xiaomi.shop", STORAGE_WRITE);
    }

    public static boolean isVisualRead(String permission) {
        return android.Manifest.permission.READ_EXTERNAL_STORAGE.equals(permission)
                || android.Manifest.permission.READ_MEDIA_IMAGES.equals(permission)
                || android.Manifest.permission.READ_MEDIA_VIDEO.equals(permission)
                || android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED.equals(permission);
    }

    private static JSONObject sCache;
    private static long sCacheMtime = -1;
    private static long sCacheLength = -1;
    private static final Object sLock = new Object();

    private static File file() {
        // 存在宿主私有目录 files/ 下（sVirtualRoot 的上层是宿主 data dir），
        // 设置页（宿主进程）和访客 hook（各自进程）都走同一份。
        File f = new File(BEnvironment.getAppRootDir().getParentFile().getParentFile(), "app_permissions.json");
        File parent = f.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        return f;
    }

    private static void reloadIfNeededLocked() {
        File f = file();
        boolean exists = f.exists();
        long mtime = exists ? f.lastModified() : -1;
        long length = exists ? f.length() : -1;
        if (sCache != null && mtime == sCacheMtime && length == sCacheLength) {
            return;
        }
        if (!exists) {
            sCache = new JSONObject();
            sCacheMtime = -1;
            sCacheLength = -1;
            return;
        }
        if (f.isFile() && length == 0) {
            sCache = new JSONObject();
            sCacheMtime = mtime;
            sCacheLength = 0;
            return;
        }
        try {
            byte[] bytes = readAll(f);
            JSONObject parsed = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            sCache = parsed;
            sCacheMtime = mtime;
            sCacheLength = length;
        } catch (Exception e) {
            Log.w(TAG, "reload failed: " + e.getMessage());
            // 保留最后有效快照，不把损坏文件解析成空权限；记住该版本避免重复解析，
            // 文件被修复（原子替换后 mtime/长度变化）会再次重载。
            if (sCache == null) {
                sCache = new JSONObject();
            }
            sCacheMtime = mtime;
            sCacheLength = length;
        }
    }

    private static byte[] readAll(File f) throws Exception {
        try (InputStream in = new FileInputStream(f);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    /** 该应用该权限组是否被用户允许。默认 true。 */
    public static boolean isAllowed(String packageName, String group) {
        if (packageName == null || group == null) {
            return true;
        }
        synchronized (sLock) {
            reloadIfNeededLocked();
            try {
                if (!sCache.has(packageName)) {
                    return true;
                }
                JSONObject perms = sCache.getJSONObject(packageName);
                if (!perms.has(group)) {
                    return true;
                }
                return perms.getBoolean(group);
            } catch (Exception e) {
                return true;
            }
        }
    }

    /** 写入单个应用的一个权限组。返回是否已写入磁盘，失败时内存与文件都保持原值。 */
    public static boolean setAllowed(String packageName, String group, boolean allowed) {
        synchronized (sLock) {
            reloadIfNeededLocked();
            try {
                JSONObject updated = new JSONObject(sCache.toString());
                JSONObject perms = updated.has(packageName)
                        ? updated.getJSONObject(packageName) : new JSONObject();
                perms.put(group, allowed);
                updated.put(packageName, perms);
                return saveLocked(updated);
            } catch (Exception e) {
                Log.w(TAG, "setAllowed failed: " + e.getMessage());
                return false;
            }
        }
    }

    /** 读单个应用的全部开关（UI 展示用）。返回 null 表示全是默认。 */
    public static JSONObject getForPackage(String packageName) {
        synchronized (sLock) {
            reloadIfNeededLocked();
            try {
                return sCache.has(packageName) ? sCache.getJSONObject(packageName) : null;
            } catch (Exception e) {
                return null;
            }
        }
    }

    private static boolean saveLocked(JSONObject snapshot) {
        File target = file();
        File dir = target.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory())) {
            Log.w(TAG, "save failed: no parent directory");
            return false;
        }
        File tmp = null;
        try {
            tmp = File.createTempFile(target.getName() + ".", ".tmp", dir);
            byte[] data = snapshot.toString().getBytes(StandardCharsets.UTF_8);
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(data);
                out.flush();
                out.getFD().sync();
            }
            if (!tmp.renameTo(target)) {
                Log.w(TAG, "save failed: rename failed");
                return false;
            }
            tmp = null;
            sCache = snapshot;
            sCacheMtime = target.lastModified();
            sCacheLength = target.length();
            return true;
        } catch (Exception e) {
            Log.w(TAG, "save failed: " + e.getMessage());
            return false;
        } finally {
            if (tmp != null && tmp.exists()) {
                //noinspection ResultOfMethodCallIgnored
                tmp.delete();
            }
        }
    }
}
