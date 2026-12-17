package top.niunaijun.blackbox.fake.service;

import android.Manifest;
import android.content.pm.PackageManager;
import android.os.Process;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;

import top.niunaijun.blackbox.entity.pm.AppPermissionStore;

final class GuestPermission {
    private static boolean needsHostCheck(Object permission) {
        return Manifest.permission.CAMERA.equals(permission)
                || Manifest.permission.INTERNET.equals(permission)
                || Manifest.permission.ACCESS_NETWORK_STATE.equals(permission);
    }

    static boolean isSelfCheck(Object[] args) {
        return needsHostCheck(args[0]) && (int) args[1] == Process.myPid()
                && BActivityThread.getAppConfig() != null && (int) args[2] == BActivityThread.getBUid();
    }

    static boolean isGuestPackageCheck(Object[] args) {
        return needsHostCheck(args[0]) && BActivityThread.getAppConfig() != null
                && args[1] instanceof String && args[1].equals(BActivityThread.getAppPackageName())
                && (args.length < 3 || Integer.valueOf(BActivityThread.getUserId()).equals(args[args.length - 1])
                || Integer.valueOf(BlackBoxCore.getHostUserId()).equals(args[args.length - 1]));
    }

    static Object checkUid(Object who, Method method, Object[] args) throws Throwable {
        if (needsHostCheck(args[0]) && BActivityThread.getAppConfig() != null
                && Integer.valueOf(BActivityThread.getBUid()).equals(args[1])) {
            return check(who, method, args, 1);
        }
        return invoke(who, method, args);
    }

    static Object check(Object who, Method method, Object[] args, int identityIndex) throws Throwable {
        boolean camera = Manifest.permission.CAMERA.equals(args[0]);
        if (!BActivityThread.declaresPermission((String) args[0])) {
            if (camera) android.util.Log.w("NyxiaCamera", "Camera not declared by " + BActivityThread.getAppPackageName());
            return PackageManager.PERMISSION_DENIED;
        }
        if (camera && !AppPermissionStore.isAllowed(BActivityThread.getAppPackageName(), AppPermissionStore.CAMERA)) {
            android.util.Log.w("NyxiaCamera", "Disabled for " + BActivityThread.getAppPackageName());
            return PackageManager.PERMISSION_DENIED;
        }
        if (args[identityIndex] instanceof String) {
            args[identityIndex] = BlackBoxCore.getHostPkg();
            if (args.length >= 3) args[args.length - 1] = BlackBoxCore.getHostUserId();
        } else {
            args[identityIndex] = BlackBoxCore.getHostUid();
        }
        Object result = invoke(who, method, args);
        if (camera && !Integer.valueOf(PackageManager.PERMISSION_GRANTED).equals(result)) {
            android.util.Log.w("NyxiaCamera", "Host permission denied for " + BActivityThread.getAppPackageName());
        }
        return result;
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
