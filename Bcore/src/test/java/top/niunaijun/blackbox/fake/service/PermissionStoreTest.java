package top.niunaijun.blackbox.fake.service;

import android.app.Application;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;

// Run with app_process on an isolated Android test device, with the test dex and release APK on CLASSPATH.
public final class PermissionStoreTest {
    private static final String PKG = "com.test.app";
    private static final String OTHER = "com.other.app";

    public static void main(String[] args) throws Throwable {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        File root = new File("/data/local/tmp/nyxia-perm-test-" + System.nanoTime());
        final File cache = new File(root, "cache");
        final File ext = new File(root, "ext");
        Application app = new Application() {
            @Override public File getCacheDir() { return cache; }
            @Override public File getExternalFilesDir(String type) { return new File(ext, type == null ? "" : type); }
            @Override public ClassLoader getClassLoader() { return PermissionStoreTest.class.getClassLoader(); }
        };
        set(BlackBoxCore.class, null, "sContext", app);
        BlackBoxCore core = BlackBoxCore.get();
        set(BlackBoxCore.class, core, "mClientConfiguration", new ClientConfiguration() {
            @Override public String getHostPackageName() { return "dev.nyxia.app"; }
        });
        File store = new File(root, "blackbox/app_permissions.json");
        File dir = store.getParentFile();
        check(dir != null && (dir.mkdirs() || dir.isDirectory()), "create store dir");
        try {
            checkDefaults(store, dir);
            checkPermissionsAndSpaces(store, dir);
            checkCorruption(store);
            checkMetadataBoundaries(store);
            checkWriteFailure(store, dir);
            checkConcurrentAtomicReplace(store, dir);
            System.out.println("PASS permission store regression");
        } finally {
            deleteRecursively(root);
        }
        System.exit(0);
    }

    private static void checkDefaults(File store, File dir) throws Exception {
        resetCache();
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "default allow");
        check(AppPermissionStore.getForPackage(PKG) == null, "default package null");
        check(!AppPermissionStore.canReadDeviceMedia(PKG, 3), "default album isolated");
        check(AppPermissionStore.isAllowed(null, AppPermissionStore.CAMERA), "null package default");
        check(AppPermissionStore.isAllowed(PKG, null), "null group default");
        check(!AppPermissionStore.canReadDeviceMedia(null, 3), "null package album isolated");
        check("device_media_3".equals(AppPermissionStore.deviceMediaKey(3)), "device media key format");
        check(!store.exists() && !hasTemp(dir), "no file or temp on first read");
        System.out.println("PASS defaults and isolation semantics");
    }

    private static void checkPermissionsAndSpaces(File store, File dir) throws Exception {
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, false);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.deviceMediaKey(3), true);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.STORAGE_WRITE, false);
        AppPermissionStore.setAllowed(OTHER, AppPermissionStore.NOTIFICATION, false);
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "camera denied");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "space 3 album allowed");
        check(!AppPermissionStore.canReadDeviceMedia(PKG, 4), "space 4 album isolated");
        check(!AppPermissionStore.canReadDeviceMedia(OTHER, 3), "other package album isolated");
        check(!AppPermissionStore.isAllowed(OTHER, AppPermissionStore.NOTIFICATION), "other notification denied");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.NOTIFICATION), "untouched default allowed");
        check(store.isFile(), "store file exists");
        JSONObject disk = new JSONObject(new String(readAll(store), StandardCharsets.UTF_8));
        check(!disk.getJSONObject(PKG).getBoolean(AppPermissionStore.CAMERA), "disk camera false");
        check(disk.getJSONObject(PKG).getBoolean(AppPermissionStore.deviceMediaKey(3)), "disk album true");
        check(!disk.getJSONObject(PKG).getBoolean(AppPermissionStore.STORAGE_WRITE), "disk storage false");
        check(!disk.getJSONObject(OTHER).getBoolean(AppPermissionStore.NOTIFICATION), "disk other false");
        check(!hasTemp(dir), "no temp after normal writes");

        // Fresh cache simulates another process reading the same file.
        resetCache();
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "reload camera denied");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "reload space 3 album");
        check(!AppPermissionStore.canReadDeviceMedia(PKG, 4), "reload space 4 isolated");
        check(!AppPermissionStore.isAllowed(OTHER, AppPermissionStore.NOTIFICATION), "reload other denied");

        AppPermissionStore.setAllowed("com.xiaomi.shop", AppPermissionStore.deviceMediaKey(3), true);
        check(AppPermissionStore.canPickShopImage(3), "shop picker allowed");
        AppPermissionStore.setAllowed("com.xiaomi.shop", AppPermissionStore.STORAGE_WRITE, false);
        check(!AppPermissionStore.canPickShopImage(3), "shop picker blocked by storage write");
        check(AppPermissionStore.canReadDeviceMedia("com.xiaomi.shop", 3), "shop album retained");
        System.out.println("PASS permissions retained, per-space album isolation and JSON format");
    }

    private static void checkCorruption(File store) throws Exception {
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "valid snapshot before corrupt");
        writeRaw(store, "{\"com.test.app\": {\"camera\":");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "corrupt keeps camera denied");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "corrupt keeps album allowed");
        check(!AppPermissionStore.isAllowed(OTHER, AppPermissionStore.NOTIFICATION), "corrupt keeps other denied");
        writeRaw(store, "{\"com.test.app\":{\"camera\":true,\"device_media_3\":true}}");
        check(store.setLastModified(System.currentTimeMillis() + 2000), "advance repaired mtime");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "repaired reload camera true");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "repaired reload album");

        // First run on a corrupt file must default to allowed and recover once repaired.
        resetCache();
        writeRaw(store, "{\"broken\":");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "first corrupt default allow");
        check(AppPermissionStore.getForPackage(PKG) == null, "first corrupt package null");
        check(!AppPermissionStore.canReadDeviceMedia(PKG, 3), "first corrupt album isolated");
        writeRaw(store, "{\"com.test.app\":{\"camera\":false}}");
        check(store.setLastModified(System.currentTimeMillis() + 4000), "advance fixed mtime");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "first corrupt recovers");

        resetCache();
        writeRaw(store, "");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "empty file defaults allowed");
        System.out.println("PASS corrupt file retains last valid snapshot and recovers");
    }

    private static void checkMetadataBoundaries(File store) throws Exception {
        // First read with no file caches empty defaults, then an external writer creates it.
        resetCache();
        check(store.delete(), "remove store for absent boundary");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "absent defaults");
        writeRaw(store, "{\"com.test.app\":{\"camera\":false}}");
        check(store.setLastModified(System.currentTimeMillis() + 8000), "advance created mtime");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "first absent then created reloads");

        // A successful write must leave this process cache aligned with the replaced file.
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, true);
        check(readLong("sCacheMtime") == store.lastModified(), "post-write mtime aligned");
        check(readLong("sCacheLength") == store.length(), "post-write length aligned");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "post-write value visible");

        // Another process rewrites with the same mtime but different length: length must trigger reload.
        writeRaw(store, "{\"com.test.app\":{\"camera\":false}}");
        check(store.setLastModified(System.currentTimeMillis() + 9000), "set base mtime");
        long baseMtime = store.lastModified();
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "load base snapshot");
        writeRaw(store, "{\"com.test.app\":{\"camera\":true,\"notification\":false,\"storage_write\":false}}");
        check(store.setLastModified(baseMtime), "restore same mtime");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "same mtime length diff reloads camera");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.NOTIFICATION), "same mtime length diff reloads notification");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.STORAGE_WRITE), "same mtime length diff reloads storage");

        // Emptying or deleting the file returns to defaults even with a prior valid snapshot.
        writeRaw(store, "{\"com.test.app\":{\"camera\":false}}");
        check(store.setLastModified(baseMtime + 1000), "advance before empty");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "load before empty");
        writeRaw(store, "");
        check(store.setLastModified(baseMtime + 2000), "advance empty mtime");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "emptied file defaults");
        check(AppPermissionStore.getForPackage(PKG) == null, "emptied file package null");
        check(!AppPermissionStore.canReadDeviceMedia(PKG, 3), "emptied file album isolated");

        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, false);
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "write before delete");
        check(store.delete(), "delete store");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "deleted file defaults");
        check(AppPermissionStore.getForPackage(PKG) == null, "deleted file package null");
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, false);
        System.out.println("PASS cache metadata boundaries, same-mtime length reload, empty/deleted defaults");
    }

    private static void checkWriteFailure(File store, File dir) throws Exception {
        resetCache();
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, false);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.deviceMediaKey(3), true);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.STORAGE_WRITE, false);
        byte[] validBytes = readAll(store);

        check(store.delete(), "remove store for failure fixture");
        check(store.mkdir(), "create blocking dir");
        check(new File(store, "block").createNewFile(), "non-empty blocking dir");
        check(!AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, true),
                "failed write reports failure");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "failed write does not fake success");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "failed write keeps last valid album");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.STORAGE_WRITE), "failed write keeps storage false");
        check(store.isDirectory() && new File(store, "block").isFile(), "failed rename leaves target untouched");
        check(!hasTemp(dir), "failed write cleans its temp file");

        deleteRecursively(store);
        writeRaw(store, new String(validBytes, StandardCharsets.UTF_8));
        check(store.setLastModified(System.currentTimeMillis() + 6000), "advance restored mtime");
        check(AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, true),
                "write after failure reports success");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "write after failure succeeds");
        check(AppPermissionStore.canReadDeviceMedia(PKG, 3), "write after failure preserves album");
        check(!AppPermissionStore.isAllowed(PKG, AppPermissionStore.STORAGE_WRITE), "write after failure preserves storage");
        JSONObject disk = new JSONObject(new String(readAll(store), StandardCharsets.UTF_8));
        check(disk.getJSONObject(PKG).getBoolean(AppPermissionStore.CAMERA), "disk updated after recovery");
        check(!hasTemp(dir), "no temp after recovered write");
        System.out.println("PASS write failure keeps last valid snapshot without fake success");
    }

    private static void checkConcurrentAtomicReplace(File store, File dir) throws Exception {
        // A read must not clean up a temp file another process is still writing.
        File inProgress = new File(dir, "app_permissions.json.inprogress.tmp");
        writeRaw(inProgress, "{\"partial\":");
        check(AppPermissionStore.isAllowed(PKG, AppPermissionStore.CAMERA), "read while temp exists");
        AppPermissionStore.getForPackage(PKG);
        AppPermissionStore.canReadDeviceMedia(PKG, 3);
        check(inProgress.isFile() && inProgress.length() == 11, "read leaves in-progress temp alone");
        check(inProgress.delete(), "cleanup temp fixture");
        System.out.println("PASS read operations leave in-progress temp files untouched");

        // Concurrent raw reader sees either old or new complete JSON, never a truncated file.
        final Throwable[] failure = new Throwable[1];
        final AtomicBoolean done = new AtomicBoolean(false);
        Thread reader = new Thread(() -> {
            while (!done.get() && failure[0] == null) {
                try {
                    byte[] bytes = readAll(store);
                    if (bytes.length == 0) throw new AssertionError("observed truncated file");
                    JSONObject obj = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                    if (!obj.has(PKG)) throw new AssertionError("observed incomplete file");
                } catch (Throwable t) {
                    failure[0] = t;
                    return;
                }
            }
        });
        reader.start();
        for (int i = 0; i < 60 && failure[0] == null; i++) {
            AppPermissionStore.setAllowed(PKG, AppPermissionStore.NOTIFICATION, (i & 1) == 0);
            AppPermissionStore.setAllowed(PKG, AppPermissionStore.CAMERA, (i & 1) == 0);
        }
        done.set(true);
        reader.join(5000);
        if (failure[0] != null) throw new AssertionError("reader observed non-atomic write", failure[0]);
        check(!hasTemp(dir), "no temp after concurrent writes");
        System.out.println("PASS concurrent raw reader never sees truncated JSON");
    }

    private static boolean hasTemp(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return false;
        for (File f : files) {
            if (f.getName().endsWith(".tmp")) return true;
        }
        return false;
    }

    private static byte[] readAll(File file) throws Exception {
        try (InputStream in = new FileInputStream(file);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static void writeRaw(File file, String text) throws Exception {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static void deleteRecursively(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) deleteRecursively(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        file.delete();
    }

    private static void resetCache() throws Exception {
        set(AppPermissionStore.class, null, "sCache", null);
        set(AppPermissionStore.class, null, "sCacheMtime", -1L);
        set(AppPermissionStore.class, null, "sCacheLength", -1L);
    }

    private static long readLong(String field) throws Exception {
        java.lang.reflect.Field f = AppPermissionStore.class.getDeclaredField(field);
        f.setAccessible(true);
        return f.getLong(null);
    }

    private static void set(Class<?> type, Object receiver, String field, Object value) throws Exception {
        java.lang.reflect.Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(receiver, value);
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }
}
