package top.niunaijun.blackbox.entity.pm;

import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.utils.BzFileUtils;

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
        long mtime = f.exists() ? f.lastModified() : -1;
        if (mtime == sCacheMtime && sCache != null) {
            return;
        }
        sCacheMtime = mtime;
        sCache = new JSONObject();
        if (!f.exists()) {
            return;
        }
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int read = in.read(buf);
            if (read > 0) {
                sCache = new JSONObject(new String(buf, 0, read, StandardCharsets.UTF_8));
            }
        } catch (Exception e) {
            Log.w(TAG, "reload failed: " + e.getMessage());
            sCache = new JSONObject();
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

    /** 写入单个应用的一个权限组。设置页调用。 */
    public static void setAllowed(String packageName, String group, boolean allowed) {
        synchronized (sLock) {
            reloadIfNeededLocked();
            try {
                JSONObject perms = sCache.has(packageName)
                        ? sCache.getJSONObject(packageName) : new JSONObject();
                perms.put(group, allowed);
                sCache.put(packageName, perms);
                saveLocked();
                sCacheMtime = file().lastModified();
            } catch (Exception e) {
                Log.w(TAG, "setAllowed failed: " + e.getMessage());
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

    private static void saveLocked() {
        try (FileOutputStream out = new FileOutputStream(file())) {
            out.write(sCache.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.w(TAG, "save failed: " + e.getMessage());
        }
    }
}
