package top.niunaijun.blackbox.fake.service;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Process;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;

// WebView checks these normal permissions before enabling network loads.
final class NetworkPermission {
    private static boolean isNetwork(Object permission) {
        return Manifest.permission.INTERNET.equals(permission)
                || Manifest.permission.ACCESS_NETWORK_STATE.equals(permission);
    }

    static boolean isSelfCheck(Object[] args) {
        return isNetwork(args[0]) && (int) args[1] == Process.myPid()
                && BActivityThread.getAppConfig() != null && (int) args[2] == BActivityThread.getBUid();
    }

    static boolean isGuestPackageCheck(Object[] args) {
        return isNetwork(args[0]) && BActivityThread.getAppConfig() != null
                && args[1] instanceof String && args[1].equals(BActivityThread.getAppPackageName())
                && (args.length < 3 || Integer.valueOf(BActivityThread.getUserId()).equals(args[args.length - 1])
                || Integer.valueOf(BlackBoxCore.getHostUserId()).equals(args[args.length - 1]));
    }

    static Object checkUid(Object who, Method method, Object[] args) throws Throwable {
        if (isNetwork(args[0]) && BActivityThread.getAppConfig() != null
                && Integer.valueOf(BActivityThread.getBUid()).equals(args[1])) {
            return check(who, method, args, 1);
        }
        return invoke(who, method, args);
    }

    static Object check(Object who, Method method, Object[] args, int identityIndex) throws Throwable {
        if (!BActivityThread.declaresPermission((String) args[0])) return PackageManager.PERMISSION_DENIED;
        if (args[identityIndex] instanceof String) {
            args[identityIndex] = BlackBoxCore.getHostPkg();
            if (args.length >= 3) args[args.length - 1] = BlackBoxCore.getHostUserId();
        } else {
            args[identityIndex] = BlackBoxCore.getHostUid();
        }
        return invoke(who, method, args);
    }

    private static Object invoke(Object who, Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(who, args);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof SecurityException) return PackageManager.PERMISSION_DENIED;
            throw e.getCause();
        }
    }
}
