package top.niunaijun.blackbox.fake.service;

import android.app.Application;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Binder;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;

import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;

// Run with app_process on an isolated Android test device, with the test dex and release APK on CLASSPATH.
public final class ClipboardIsolationTest {
    private static final String PKG = "com.ishansong";
    private static final String HOST = "dev.nyxia.app";
    private static final String OTHER = "com.other.app";
    private static final int UID = 10002;

    public static void main(String[] args) throws Throwable {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        File root = new File("/data/local/tmp/nyxia-clip-test-" + System.nanoTime());
        final FakePrefs prefs = new FakePrefs();
        Application app = new Application() {
            @Override public File getCacheDir() { return new File(root, "cache"); }
            @Override public File getExternalFilesDir(String type) { return new File(root, type); }
            @Override public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
            @Override public ClassLoader getClassLoader() { return ClipboardIsolationTest.class.getClassLoader(); }
        };
        set(BlackBoxCore.class, null, "sContext", app);
        BlackBoxCore core = BlackBoxCore.get();
        set(BlackBoxCore.class, core, "mClientConfiguration", new ClientConfiguration() {
            @Override public String getHostPackageName() { return HOST; }
        });
        set(BlackBoxCore.class, core, "mCurrentAppPackage", HOST);
        setProcessType(core, "BAppClient");
        AppConfig config = new AppConfig();
        config.packageName = PKG;
        config.buid = UID;
        config.userId = 3;
        BActivityThread thread = BActivityThread.currentActivityThread();
        set(BActivityThread.class, thread, "mInitialApplication", app);
        set(BActivityThread.class, thread, "mAppConfig", config);

        Map<String, IBinder> cache = BRServiceManager.get().sCache();
        check(cache != null, "ServiceManager cache");
        FakeClipboardBinder binder = new FakeClipboardBinder();
        cache.put(Context.CLIPBOARD_SERVICE, binder);
        IClipboardManagerProxy proxy = new IClipboardManagerProxy();
        proxy.injectHook();
        check(cache.get(Context.CLIPBOARD_SERVICE) == proxy, "clipboard service replaced");
        check(BRServiceManager.get().getService(Context.CLIPBOARD_SERVICE) == proxy, "lookup returns proxy");
        Object client = asInterface(proxy);
        check(client != null, "asInterface on proxy");

        ClipData clip = ClipData.newPlainText("fixture", "secret");
        binder.clip = clip;

        prefs.share = true;
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, true);
        expectAllowed(client, binder, clip);

        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, false);
        expectBlocked(client, binder, clip);

        prefs.share = false;
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, true);
        expectBlocked(client, binder, clip);

        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, false);
        expectBlocked(client, binder, clip);

        // Per-app switch must follow the guest package, not the host/current package.
        prefs.share = true;
        AppPermissionStore.setAllowed(HOST, AppPermissionStore.CLIPBOARD, false);
        AppPermissionStore.setAllowed(OTHER, AppPermissionStore.CLIPBOARD, false);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, true);
        expectAllowed(client, binder, clip);

        // Host and server processes must not be gated by the guest switch.
        setProcessType(core, "Main");
        prefs.share = false;
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.CLIPBOARD, false);
        expectAllowed(client, binder, clip);
        check(cache.get(Context.CLIPBOARD_SERVICE) == proxy, "service stays registered");
        System.out.println("PASS clipboard isolation service registration and permission combinations");
        System.exit(0);
    }

    private static void setProcessType(BlackBoxCore core, String name) throws Exception {
        Class<?> type = Class.forName("top.niunaijun.blackbox.BlackBoxCore$ProcessType");
        set(BlackBoxCore.class, core, "mProcessType", Enum.valueOf((Class) type, name));
    }

    private static Object asInterface(IBinder binder) throws Exception {
        Class<?> stub = Class.forName("android.content.IClipboard$Stub");
        Method m = stub.getMethod("asInterface", IBinder.class);
        return m.invoke(null, binder);
    }

    private static void expectAllowed(Object client, FakeClipboardBinder binder, ClipData clip) throws Throwable {
        int before = binder.calls;
        Object read = call(client, "getPrimaryClip", null);
        check(read instanceof ClipData && "secret".equals(((ClipData) read).getItemAt(0).getText().toString()),
                "allowed read");
        check(binder.calls == before + 1, "allowed read single pass");
        if (hasMethod("getPrimaryClipAsPackage")) {
            before = binder.calls;
            check(call(client, "getPrimaryClipAsPackage", null) instanceof ClipData, "allowed read as package");
            check(binder.calls == before + 1, "allowed read as package single pass");
        }
        if (hasMethod("getPrimaryClipSource")) {
            before = binder.calls;
            Object source = call(client, "getPrimaryClipSource", null);
            Class<?> rt = findMethod("getPrimaryClipSource").getReturnType();
            check(rt != String.class || "fixture-source".equals(source), "allowed source");
            check(rt != ClipData.class || source instanceof ClipData, "allowed source clip");
            check(binder.calls == before + 1, "allowed source single pass");
        }
        before = binder.calls;
        check(call(client, "getPrimaryClipDescription", null) != null, "allowed description");
        check(binder.calls == before + 1, "allowed description single pass");
        before = binder.calls;
        check(Boolean.TRUE.equals(call(client, "hasPrimaryClip", null)), "allowed hasPrimaryClip");
        check(binder.calls == before + 1, "allowed hasPrimaryClip single pass");
        if (hasMethod("hasClipboardText")) {
            before = binder.calls;
            check(Boolean.TRUE.equals(call(client, "hasClipboardText", null)), "allowed hasClipboardText");
            check(binder.calls == before + 1, "allowed hasClipboardText single pass");
        }
        before = binder.calls;
        call(client, "setPrimaryClip", clip);
        check(binder.calls == before + 1, "allowed write single pass");
        if (hasMethod("setPrimaryClipAsPackage")) {
            before = binder.calls;
            call(client, "setPrimaryClipAsPackage", clip);
            check(binder.calls == before + 1, "allowed write as package single pass");
        }
        before = binder.calls;
        call(client, "clearPrimaryClip", null);
        check(binder.calls == before + 1, "allowed clear single pass");
        if (hasMethod("removePrimaryClipChangedListener")) {
            before = binder.calls;
            call(client, "removePrimaryClipChangedListener", null);
            check(binder.calls == before + 1, "remove listener not blocked");
        }
    }

    private static void expectBlocked(Object client, FakeClipboardBinder binder, ClipData clip) throws Throwable {
        int before = binder.calls;
        check(call(client, "getPrimaryClip", null) == null, "blocked read");
        if (hasMethod("getPrimaryClipAsPackage")) {
            check(call(client, "getPrimaryClipAsPackage", null) == null, "blocked read as package");
        }
        if (hasMethod("getPrimaryClipSource")) {
            Object source = call(client, "getPrimaryClipSource", null);
            Class<?> rt = findMethod("getPrimaryClipSource").getReturnType();
            check(rt == boolean.class ? Boolean.FALSE.equals(source) : source == null, "blocked source");
        }
        check(call(client, "getPrimaryClipDescription", null) == null, "blocked description");
        check(Boolean.FALSE.equals(call(client, "hasPrimaryClip", null)), "blocked hasPrimaryClip");
        if (hasMethod("hasClipboardText")) {
            check(Boolean.FALSE.equals(call(client, "hasClipboardText", null)), "blocked hasClipboardText");
        }
        call(client, "setPrimaryClip", clip);
        if (hasMethod("setPrimaryClipAsPackage")) {
            call(client, "setPrimaryClipAsPackage", clip);
        }
        call(client, "clearPrimaryClip", null);
        check(binder.calls == before, "blocked calls did not reach service");
        if (hasMethod("removePrimaryClipChangedListener")) {
            call(client, "removePrimaryClipChangedListener", null);
            check(binder.calls == before + 1, "remove listener still reaches service");
        }
    }

    private static Method findMethod(String name) throws Exception {
        Class<?> iface = Class.forName("android.content.IClipboard");
        for (Method m : iface.getMethods()) {
            if (m.getName().equals(name)) return m;
        }
        return null;
    }

    private static boolean hasMethod(String name) throws Exception {
        return findMethod(name) != null;
    }

    private static Object call(Object service, String name, ClipData clip) throws Throwable {
        Method target = findMethod(name);
        check(target != null, "IClipboard method " + name);
        Class<?>[] types = target.getParameterTypes();
        Object[] args = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            if (types[i] == ClipData.class) args[i] = clip;
            else if (types[i] == String.class) args[i] = "com.test";
            else if (types[i] == int.class) args[i] = 0;
            else if (types[i] == boolean.class) args[i] = false;
        }
        try {
            return target.invoke(service, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private static void set(Class<?> type, Object receiver, String field, Object value) throws Exception {
        Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(receiver, value);
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    public static final class FakeClipboardBinder extends Binder {
        int calls;
        ClipData clip;

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            calls++;
            if (reply != null) {
                reply.writeInt(0);
                if (code == code("getPrimaryClip") || code == code("getPrimaryClipAsPackage")) {
                    if (clip != null) {
                        reply.writeInt(1);
                        clip.writeToParcel(reply, 0);
                    } else {
                        reply.writeInt(0);
                    }
                } else if (code == code("getPrimaryClipSource")) {
                    Class<?> rt = returnType("getPrimaryClipSource");
                    if (rt == String.class) {
                        reply.writeString("fixture-source");
                    } else if (rt == ClipData.class && clip != null) {
                        reply.writeInt(1);
                        clip.writeToParcel(reply, 0);
                    } else {
                        reply.writeInt(0);
                    }
                } else if (code == code("getPrimaryClipDescription")) {
                    if (clip != null) {
                        reply.writeInt(1);
                        clip.getDescription().writeToParcel(reply, 0);
                    } else {
                        reply.writeInt(0);
                    }
                } else if (code == code("hasPrimaryClip") || code == code("hasClipboardText")) {
                    reply.writeInt(1);
                }
            }
            return true;
        }

        private static Class<?> returnType(String name) {
            try {
                Method m = findMethod(name);
                return m == null ? null : m.getReturnType();
            } catch (Exception e) {
                return null;
            }
        }

        private static int code(String name) {
            try {
                Field f = Class.forName("android.content.IClipboard$Stub")
                        .getDeclaredField("TRANSACTION_" + name);
                f.setAccessible(true);
                return f.getInt(null);
            } catch (Exception e) {
                return -1;
            }
        }
    }

    public static final class FakePrefs implements SharedPreferences {
        boolean share = true;

        @Override public Map<String, ?> getAll() { return null; }
        @Override public String getString(String key, String defValue) { return defValue; }
        @Override public Set<String> getStringSet(String key, Set<String> defValues) { return defValues; }
        @Override public int getInt(String key, int defValue) { return defValue; }
        @Override public long getLong(String key, long defValue) { return defValue; }
        @Override public float getFloat(String key, float defValue) { return defValue; }
        @Override public boolean getBoolean(String key, boolean defValue) {
            return "allow_share_clipboard".equals(key) ? share : defValue;
        }
        @Override public boolean contains(String key) { return false; }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        @Override
        public Editor edit() {
            return new Editor() {
                @Override public Editor putString(String key, String value) { return this; }
                @Override public Editor putStringSet(String key, Set<String> values) { return this; }
                @Override public Editor putInt(String key, int value) { return this; }
                @Override public Editor putLong(String key, long value) { return this; }
                @Override public Editor putFloat(String key, float value) { return this; }
                @Override public Editor putBoolean(String key, boolean value) {
                    if ("allow_share_clipboard".equals(key)) share = value;
                    return this;
                }
                @Override public Editor remove(String key) { return this; }
                @Override public Editor clear() { return this; }
                @Override public boolean commit() { return true; }
                @Override public void apply() {}
            };
        }
    }
}
