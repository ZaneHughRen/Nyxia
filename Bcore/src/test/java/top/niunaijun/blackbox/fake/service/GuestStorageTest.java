package top.niunaijun.blackbox.fake.service;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.os.Binder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Parcelable;
import android.os.Process;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.app.configuration.ClientConfiguration;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;
import top.niunaijun.blackbox.proxy.record.ProxyActivityRecord;

// Run with app_process on an isolated Android test device, with the test dex and release APK on CLASSPATH.
public final class GuestStorageTest {
    private static final String READ = Manifest.permission.READ_EXTERNAL_STORAGE;
    private static final String WRITE = Manifest.permission.WRITE_EXTERNAL_STORAGE;
    private static final String PKG = "com.ishansong";
    private static final int UID = 10002;
    private static int reads;

    public static void main(String[] args) throws Throwable {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        File root = new File("/data/local/tmp/nyxia-test-" + System.nanoTime());
        Application app = new Application() {
            @Override public File getCacheDir() { return new File(root, "cache"); }
            @Override public File getExternalFilesDir(String type) { return new File(root, type); }
            @Override public ClassLoader getClassLoader() { return GuestStorageTest.class.getClassLoader(); }
        };
        set(BlackBoxCore.class, null, "sContext", app);
        set(BlackBoxCore.class, BlackBoxCore.get(), "mClientConfiguration", new ClientConfiguration() {
            @Override public String getHostPackageName() { return "dev.nyxia.app"; }
        });
        AppConfig config = new AppConfig();
        config.packageName = PKG;
        config.buid = UID;
        config.userId = 3;
        BActivityThread thread = BActivityThread.currentActivityThread();
        set(BActivityThread.class, thread, "mInitialApplication", app);
        set(BActivityThread.class, thread, "mAppConfig", config);
        BActivityThread.AppBindData data = new BActivityThread.AppBindData();
        set(BActivityThread.AppBindData.class, data, "permissions", Arrays.asList(READ, WRITE));
        set(BActivityThread.class, thread, "mBoundApplication", data);
        checkStorage(config, data);
        checkPermissionAttribution(config, thread);
        checkLaunch();
        System.out.println("PASS guest storage and activity extras");
        System.exit(0);
    }

    private static void set(Class<?> type, Object receiver, String field, Object value) throws Exception {
        Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.set(receiver, value);
    }

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    public static final class Host {
        int result;
        int calls;
        public int checkPermissionForDevice(String permission, int pid, int uid, int deviceId) {
            check(pid == Process.myPid() && uid == Process.myUid() && deviceId == 7, "host UID or device");
            calls++;
            return result;
        }
        public int checkPermission(String permission, String pkg, int user) {
            check("dev.nyxia.app".equals(pkg) && user == BlackBoxCore.getHostUserId(), "host package or user");
            return result;
        }
        int checkedUid;
        public int checkUidPermission(String permission, int uid) {
            checkedUid = uid;
            return result;
        }
    }

    private static void checkStorage(AppConfig config, BActivityThread.AppBindData data) throws Throwable {
        Host host = new Host();
        Method device = Host.class.getMethod("checkPermissionForDevice", String.class, int.class, int.class, int.class);
        IActivityManagerProxy.CheckPermissionForDevice hook = new IActivityManagerProxy.CheckPermissionForDevice();
        Object[] write = {WRITE, Process.myPid(), UID, 7};
        Object[] read = {READ, Process.myPid(), UID, 7};
        check(!GuestPermission.isSelfCheck(new Object[]{WRITE, -1, UID, 7}), "foreign PID");
        check(!GuestPermission.isSelfCheck(new Object[]{WRITE, Process.myPid(), UID + 1, 7}), "foreign UID");
        check(!GuestPermission.isGuestPackageCheck(new Object[]{WRITE, PKG, 42}), "foreign user");
        check(!GuestPermission.isGuestPackageCheck(new Object[]{WRITE, "other", 3}), "foreign package");
        check(hook.hook(host, device, write.clone()).equals(0), "granted write");
        host.result = -1;
        check(hook.hook(host, device, write.clone()).equals(-1), "host denied write");
        check(hook.hook(host, device, read.clone()).equals(0) && host.calls == 2, "private gallery");
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.deviceMediaKey(3), true);
        check(hook.hook(host, device, read.clone()).equals(-1) && host.calls == 3, "host denied real media");
        host.result = 0;
        Method pkg = Host.class.getMethod("checkPermission", String.class, String.class, int.class);
        Object[] self = {WRITE, PKG, 3};
        check(GuestPermission.isGuestPackageCheck(self) && GuestPermission.check(host, pkg, self, 1).equals(0), "package");
        Method uid = Host.class.getMethod("checkUidPermission", String.class, int.class);
        check(GuestPermission.checkUid(host, uid, new Object[]{WRITE, UID}).equals(0)
                && host.checkedUid == Process.myUid(), "UID");
        check(GuestPermission.checkUid(host, uid, new Object[]{WRITE, UID + 1}).equals(0)
                && host.checkedUid == UID + 1, "other UID");
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.STORAGE_WRITE, false);
        check(hook.hook(host, device, write.clone()).equals(-1) && host.calls == 3, "guest blocked write");
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.STORAGE_WRITE, true);
        set(BActivityThread.AppBindData.class, data, "permissions", Arrays.asList(READ));
        check(hook.hook(host, device, write.clone()).equals(-1) && host.calls == 3, "undeclared write");
        set(BActivityThread.AppBindData.class, data, "permissions", Arrays.asList(WRITE));
        check(hook.hook(host, device, read.clone()).equals(-1) && host.calls == 3, "undeclared device read");
        config.userId = 4;
        check(hook.hook(host, device, read.clone()).equals(0) && host.calls == 3, "other space private gallery");
        config.packageName = "com.xiaomi.shop";
        config.userId = 3;
        check(hook.hook(host, device, write.clone()).equals(-1), "Mi Shop isolated");
        AppPermissionStore.setAllowed(config.packageName, AppPermissionStore.deviceMediaKey(3), true);
        check(hook.hook(host, device, write.clone()).equals(0), "Mi Shop picker");
        config.packageName = PKG;
        System.out.println("PASS host grant/deny, virtual identity, user switch, declaration and private media");
    }

    public static final class Item implements Parcelable {
        final String value;
        Item(String value) { this.value = value; }
        @Override public int describeContents() { return 0; }
        @Override public void writeToParcel(Parcel dest, int flags) { dest.writeString(value); }
        public static final Creator<Item> CREATOR = new Creator<Item>() {
            @Override public Item createFromParcel(Parcel in) { reads++; return new Item(in.readString()); }
            @Override public Item[] newArray(int size) { return new Item[size]; }
        };
    }

    private static Intent roundTrip(Intent intent) {
        Parcel parcel = Parcel.obtain();
        try {
            intent.writeToParcel(parcel, 0);
            parcel.setDataPosition(0);
            return Intent.CREATOR.createFromParcel(parcel);
        } finally {
            parcel.recycle();
        }
    }

    public static final class PermissionHost {
        int result = PackageManager.PERMISSION_GRANTED;
        int calls;
        public int checkPermission(String permission, String pkg, int user) { calls++; return result; }
        public int checkSelfPermission(String permission, String pkg, int user) { calls++; return result; }
    }

    private static final Method GUEST_SELF_PKG;
    static {
        try {
            GUEST_SELF_PKG = IAppOpsManagerProxy.class.getDeclaredMethod("guestSelfPkg", Object[].class);
            GUEST_SELF_PKG.setAccessible(true);
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static String guestSelfPkg(Object[] args) throws Exception {
        return (String) GUEST_SELF_PKG.invoke(null, (Object) args);
    }

    private static void checkPermissionAttribution(AppConfig config, BActivityThread thread) throws Throwable {
        String location = Manifest.permission.ACCESS_FINE_LOCATION;
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.LOCATION, false);
        AppPermissionStore.setAllowed("com.other", AppPermissionStore.LOCATION, false);
        PermissionHost host = new PermissionHost();
        Method check = PermissionHost.class.getMethod("checkPermission", String.class, String.class, int.class);
        IPackageManagerProxy.SimpleAudioPermissionHook hook = new IPackageManagerProxy.SimpleAudioPermissionHook();
        Object[] self = {location, PKG, 3};
        check(hook.hook(host, check, self.clone()).equals(PackageManager.PERMISSION_DENIED) && host.calls == 0,
                "guest self user toggle denied");
        Object[] otherPkg = {location, "com.other", 3};
        check(hook.hook(host, check, otherPkg.clone()).equals(PackageManager.PERMISSION_GRANTED) && host.calls == 1,
                "third-party package does not use guest toggle");
        Object[] otherUser = {location, PKG, 42};
        check(hook.hook(host, check, otherUser.clone()).equals(PackageManager.PERMISSION_GRANTED) && host.calls == 2,
                "other user does not use guest toggle");
        AppPermissionStore.setAllowed("dev.nyxia.app", AppPermissionStore.LOCATION, false);
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.LOCATION, true);
        check(hook.hook(host, check, self.clone()).equals(PackageManager.PERMISSION_GRANTED) && host.calls == 3,
                "guest self uses guest package not host");
        AppPermissionStore.setAllowed(PKG, AppPermissionStore.LOCATION, false);
        set(BActivityThread.class, thread, "mAppConfig", null);
        check(hook.hook(host, check, self.clone()).equals(PackageManager.PERMISSION_GRANTED) && host.calls == 4,
                "unbound process does not use guest toggle");
        set(BActivityThread.class, thread, "mAppConfig", config);
        Method selfMethod = PermissionHost.class.getMethod("checkSelfPermission", String.class, String.class, int.class);
        IPackageManagerProxy.CheckSelfPermission selfHook = new IPackageManagerProxy.CheckSelfPermission();
        check(selfHook.hook(host, selfMethod, self.clone()).equals(PackageManager.PERMISSION_DENIED) && host.calls == 4,
                "checkSelfPermission guest denied");
        check(selfHook.hook(host, selfMethod, otherPkg.clone()).equals(PackageManager.PERMISSION_GRANTED) && host.calls == 5,
                "checkSelfPermission third-party allowed");

        check(PKG.equals(guestSelfPkg(new Object[]{1, UID, PKG})), "appops self");
        check(guestSelfPkg(new Object[]{1, UID, "com.other"}) == null, "appops other package same uid");
        check(guestSelfPkg(new Object[]{1, 10123, PKG}) == null, "appops other virtual uid");
        if (BlackBoxCore.getHostUid() != UID) {
            check(guestSelfPkg(new Object[]{1, BlackBoxCore.getHostUid(), PKG}) == null,
                    "appops host uid is not guest identity");
        }
        check(PKG.equals(guestSelfPkg(new Object[]{1, "tag", UID, PKG, false, "msg", false})),
                "appops multi-arg self");
        check(guestSelfPkg(new Object[]{1, "tag", UID, "com.other", false, "msg", false}) == null,
                "appops multi-arg other package");
        set(BActivityThread.class, thread, "mAppConfig", null);
        check(guestSelfPkg(new Object[]{1, UID, PKG}) == null, "appops service process");
        set(BActivityThread.class, thread, "mAppConfig", config);
        System.out.println("PASS permission attribution for self, third-party package, other UID and unbound process");
    }

    private static void checkLaunch() {
        ArrayList<Item> permissions = new ArrayList<>();
        permissions.add(new Item(WRITE));
        Intent target = new Intent().putParcelableArrayListExtra("permission_list", permissions)
                .putExtra("auth_params", new Item("auth")).putExtra("type", Item.class);
        Intent shadow = new Intent();
        Binder binder = new Binder();
        ActivityInfo activity = new ActivityInfo();
        activity.applicationInfo = new android.content.pm.ApplicationInfo();
        activity.applicationInfo.packageName = PKG;
        ProxyActivityRecord.saveStub(shadow, roundTrip(target), activity, binder, 3);
        ProxyActivityRecord record = ProxyActivityRecord.create(roundTrip(shadow));
        check(record.mActivityRecord == binder && record.mUserId == 3, "activity token and space");
        BActivityThread.prepareActivityIntent(record.mTarget);
        check(reads == 0, "early Parcelable decoding");
        ArrayList<Item> received = record.mTarget.getParcelableArrayListExtra("permission_list");
        Item auth = record.mTarget.getParcelableExtra("auth_params");
        check(received.size() == 1 && WRITE.equals(received.get(0).value), "permissions");
        check("auth".equals(auth.value) && record.mTarget.getSerializableExtra("type") == Item.class, "auth and class");
        check(reads == 2, "each Parcelable decoded once");
        System.out.println("PASS lazy Android Parcel round trip, custom list, auth, Class and Binder");
    }
}
