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

// Run with app_process on an isolated Android test device, with test dex and release APK on CLASSPATH.
public final class ProcessDeathTest {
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
        info.packageName = "test.guest";
        ProcessRecord dead = new ProcessRecord(info, info.packageName) {
            @Override public void kill() { throw new AssertionError("Signalled a dead process"); }
        };
        dead.buid = 10001;
        dead.pid = 12345;
        dead.bpid = 2;
        Field pids = BProcessManagerService.class.getDeclaredField("mPidsSelfLocked");
        pids.setAccessible(true);
        ((List<ProcessRecord>) pids.get(service)).add(dead);
        Field processes = BProcessManagerService.class.getDeclaredField("mProcessMap");
        processes.setAccessible(true);
        Map<Integer, Map<String, ProcessRecord>> map =
                (Map<Integer, Map<String, ProcessRecord>>) processes.get(service);
        Map<String, ProcessRecord> records = new HashMap<>();
        records.put(dead.processName, dead);
        map.put(dead.buid, records);
        File proc = BEnvironment.getProcDir(dead.bpid);
        if (!proc.isDirectory() || service.findProcessByPid(dead.pid) != dead) {
            throw new AssertionError("Invalid process fixture");
        }
        service.onProcessDie(dead);
        if (service.findProcessByPid(dead.pid) != null || !map.isEmpty() || proc.exists()) {
            throw new AssertionError("Death did not clean up process records");
        }
        BPackageManagerService packages = BPackageManagerService.get();
        Field installed = BPackageManagerService.class.getDeclaredField("mPackages");
        installed.setAccessible(true);
        BPackageSettings settings = new BPackageSettings();
        settings.appId = dead.buid;
        ((Map<String, BPackageSettings>) installed.get(packages)).put(info.packageName, settings);
        int[] stops = {0};
        ProcessRecord running = new ProcessRecord(info, info.packageName) {
            @Override public void kill() { stops[0]++; }
        };
        running.pid = 12346;
        running.buid = settings.appId;
        ((List<ProcessRecord>) pids.get(service)).add(running);
        records.put(running.processName, running);
        map.put(running.buid, records);
        packages.stopPackage(info.packageName, 0);
        service.onProcessDie(running);
        if (stops[0] != 1 || service.findProcessByPid(running.pid) != null || !map.isEmpty()) {
            throw new AssertionError("Explicit stop must signal once and clean up");
        }
        System.out.println("PASS process death cleanup without signalling the old PID and explicit stop exactly once");
    }
}
