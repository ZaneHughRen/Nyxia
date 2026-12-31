package top.niunaijun.blackbox.core.system;

import android.app.Application;
import android.content.BroadcastReceiver;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.os.Looper;

import java.io.File;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.core.env.BEnvironment;
import top.niunaijun.blackbox.core.system.pm.BPackageManagerService;
import top.niunaijun.blackbox.core.system.pm.BPackageSettings;
import top.niunaijun.blackbox.core.system.user.BUserHandle;

// Run with app_process on an isolated Android test device, with test dex and release APK on CLASSPATH.
public final class ProcessDeathTest {
    private static final String PKG = "test.guest";
    private static final int APP_ID = 10001;

    private static List<ProcessRecord> pids;
    private static Map<Integer, Map<String, ProcessRecord>> map;

    private static final class TestRecord extends ProcessRecord {
        final File proc;
        int kills;

        TestRecord(ApplicationInfo info, String processName, int bpid) {
            super(info, processName);
            this.proc = new File(BEnvironment.getProcDir(), Integer.toString(bpid));
            this.proc.mkdirs();
        }

        @Override public void kill() { kills++; }
    }

    @SuppressWarnings("unchecked")
    public static void main(String[] args) throws Exception {
        if (Looper.getMainLooper() == null) Looper.prepareMainLooper();
        File root = new File("/data/local/tmp/nyxia-death-" + System.nanoTime());
        Field context = BlackBoxCore.class.getDeclaredField("sContext");
        context.setAccessible(true);
        context.set(null, new Application() {
            @Override public File getCacheDir() { return new File(root, "cache"); }
            @Override public File getExternalFilesDir(String type) { return new File(root, type); }
            @Override public Object getSystemService(String name) { return null; }
            @Override public Intent registerReceiver(BroadcastReceiver receiver, IntentFilter filter) { return null; }
        });
        BProcessManagerService service = BProcessManagerService.get();
        ApplicationInfo info = new ApplicationInfo();
        info.packageName = PKG;

        Field pidsField = BProcessManagerService.class.getDeclaredField("mPidsSelfLocked");
        pidsField.setAccessible(true);
        pids = (List<ProcessRecord>) pidsField.get(service);
        Field processes = BProcessManagerService.class.getDeclaredField("mProcessMap");
        processes.setAccessible(true);
        map = (Map<Integer, Map<String, ProcessRecord>>) processes.get(service);

        BPackageManagerService packages = BPackageManagerService.get();
        Field installed = BPackageManagerService.class.getDeclaredField("mPackages");
        installed.setAccessible(true);
        BPackageSettings settings = new BPackageSettings();
        settings.appId = APP_ID;
        ((Map<String, BPackageSettings>) installed.get(packages)).put(PKG, settings);

        // Death cleanup without signalling the old PID.
        TestRecord dead = record(info, PKG, 0, 12345, 2);
        service.onProcessDie(dead);
        if (dead.kills != 0 || service.findProcessByPid(dead.pid) != null || !map.isEmpty()
                || procSlot(2).exists()) {
            throw new AssertionError("Death did not clean up process records");
        }

        // Explicit stop signals once, then late death cleans up remaining state.
        TestRecord running = record(info, PKG, 0, 12346, 3);
        packages.stopPackage(PKG, 0);
        if (running.kills != 1 || service.findProcessByPid(running.pid) != null
                || !map.isEmpty() || !procSlot(3).isDirectory()) {
            throw new AssertionError("Explicit stop must signal once and remove record");
        }
        service.onProcessDie(running);
        if (running.kills != 1 || service.findProcessByPid(running.pid) != null || !map.isEmpty()
                || procSlot(3).exists()) {
            throw new AssertionError("Explicit stop late death must not signal again and must clean up");
        }

        // Stopping one space must not touch another space with the same appId.
        TestRecord user0 = record(info, PKG, 0, 13001, 4);
        TestRecord user1 = record(info, PKG, 1, 13002, 5);
        if (map.get(BUserHandle.getUid(0, APP_ID)) == null || map.get(BUserHandle.getUid(1, APP_ID)) == null) {
            throw new AssertionError("Cross-space fixture keys missing");
        }
        packages.stopPackage(PKG, 1);
        if (user1.kills != 1 || user0.kills != 0
                || map.get(BUserHandle.getUid(0, APP_ID)) == null
                || service.findProcessByPid(user0.pid) != user0
                || service.findProcessByPid(user1.pid) != null) {
            throw new AssertionError("Stopping user 1 affected user 0 process");
        }
        service.onProcessDie(user1);
        if (service.findProcessRecord(PKG, PKG, 0) != user0
                || service.findProcessByPid(user0.pid) != user0
                || user0.kills != 0
                || procSlot(5).exists()
                || !procSlot(4).isDirectory()) {
            throw new AssertionError("Late death in user 1 removed user 0 state");
        }
        service.onProcessDie(user0);
        if (!map.isEmpty() || !pids.isEmpty() || procSlot(4).exists()) {
            throw new AssertionError("User 0 death did not clean up");
        }

        // Late death callback from a replaced process on the same bpid slot must keep the restart.
        TestRecord old = record(info, PKG, 0, 14001, 6);
        TestRecord restarted = record(info, PKG, 0, 14002, 6);
        service.onProcessDie(old);
        if (service.findProcessRecord(PKG, PKG, 0) != restarted
                || service.findProcessByPid(restarted.pid) != restarted
                || service.findProcessByPid(old.pid) != null
                || old.kills != 0 || restarted.kills != 0
                || !procSlot(6).isDirectory()) {
            throw new AssertionError("Late death removed restarted process or its proc slot");
        }
        service.onProcessDie(restarted);
        if (!map.isEmpty() || !pids.isEmpty() || procSlot(6).exists()) {
            throw new AssertionError("Restarted process death did not clean up");
        }

        // Late death of a replaced process with a different slot must free only the old slot.
        TestRecord oldOther = record(info, PKG, 0, 14101, 10);
        TestRecord restartedOther = record(info, PKG, 0, 14102, 11);
        service.onProcessDie(oldOther);
        if (service.findProcessRecord(PKG, PKG, 0) != restartedOther
                || service.findProcessByPid(restartedOther.pid) != restartedOther
                || oldOther.kills != 0 || restartedOther.kills != 0
                || procSlot(10).exists()
                || !procSlot(11).isDirectory()) {
            throw new AssertionError("Late death of replaced process leaked its own proc slot");
        }
        service.onProcessDie(restartedOther);
        if (!map.isEmpty() || !pids.isEmpty() || procSlot(11).exists()) {
            throw new AssertionError("Restarted process on new slot did not clean up");
        }

        // Late death of another process sharing the bpid slot must keep the live proc and record.
        TestRecord oldSlot = record(info, PKG + ":old", 0, 14003, 7);
        TestRecord liveSlot = record(info, PKG + ":new", 0, 14004, 7);
        service.onProcessDie(oldSlot);
        Map<String, ProcessRecord> user0Records = map.get(BUserHandle.getUid(0, APP_ID));
        if (user0Records == null || user0Records.get(PKG + ":new") != liveSlot
                || oldSlot.kills != 0 || liveSlot.kills != 0
                || !procSlot(7).isDirectory()) {
            throw new AssertionError("Late death removed a live process sharing the bpid slot");
        }
        service.onProcessDie(liveSlot);
        if (!map.isEmpty() || !pids.isEmpty() || procSlot(7).exists()) {
            throw new AssertionError("Slot process death did not clean up");
        }

        // killAllByPackageName must clear map entries in every space.
        TestRecord all0 = record(info, PKG, 0, 15001, 8);
        TestRecord all2 = record(info, PKG, 2, 15002, 9);
        service.killAllByPackageName(PKG);
        if (all0.kills != 1 || all2.kills != 1 || !map.isEmpty() || !pids.isEmpty()) {
            throw new AssertionError("killAllByPackageName left stale records across spaces");
        }
        service.onProcessDie(all0);
        service.onProcessDie(all2);
        if (all0.kills != 1 || all2.kills != 1 || procSlot(8).exists() || procSlot(9).exists()) {
            throw new AssertionError("killAllByPackageName death cleanup left proc slots");
        }

        System.out.println("PASS process death cleanup across spaces, late callbacks, explicit stop and killAll");
    }

    private static File procSlot(int bpid) {
        return new File(BEnvironment.getProcDir(), Integer.toString(bpid));
    }

    private static TestRecord record(ApplicationInfo info, String processName, int userId,
                                     int pid, int bpid) {
        TestRecord record = new TestRecord(info, processName, bpid);
        record.buid = APP_ID;
        record.userId = userId;
        record.pid = pid;
        record.bpid = bpid;
        synchronized (pids) {
            pids.add(record);
        }
        int key = BUserHandle.getUid(userId, APP_ID);
        synchronized (map) {
            Map<String, ProcessRecord> records = map.get(key);
            if (records == null) {
                records = new HashMap<>();
                map.put(key, records);
            }
            records.put(processName, record);
        }
        if (!record.proc.isDirectory()) {
            throw new AssertionError("Failed to create proc slot");
        }
        return record;
    }
}
