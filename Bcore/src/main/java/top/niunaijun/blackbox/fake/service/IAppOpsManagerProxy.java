package top.niunaijun.blackbox.fake.service;

import android.app.AppOpsManager;
import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.app.BRAppOpsManager;
import black.android.content.AttributionSourceStateContext;
import black.android.content.BRAttributionSource;
import black.android.content.BRAttributionSourceState;
import black.android.os.BRServiceManager;
import black.com.android.internal.app.BRIAppOpsServiceStub;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.entity.pm.AppOpsGroupMapper;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.MethodParameterUtils;
import top.niunaijun.blackbox.utils.Slog;


public class IAppOpsManagerProxy extends BinderInvocationStub {
    public IAppOpsManagerProxy() {
        super(BRServiceManager.get().getService(Context.APP_OPS_SERVICE));
    }

    @Override
    protected Object getWho() {
        IBinder call = BRServiceManager.get().getService(Context.APP_OPS_SERVICE);
        return BRIAppOpsServiceStub.get().asInterface(call);
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        if (BRAppOpsManager.get(null)._check_mService() != null) {
            AppOpsManager appOpsManager = (AppOpsManager) BlackBoxCore.getContext().getSystemService(Context.APP_OPS_SERVICE);
            try {
                BRAppOpsManager.get(appOpsManager)._set_mService(getProxyInvocation());
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        replaceSystemService(Context.APP_OPS_SERVICE);
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        String methodName = method.getName();
        String op = methodName.equals("noteProxyOperationWithState") ? getOpPublicName((int) args[0]) : null;
        if ("android:write_external_storage".equals(op) && "com.xiaomi.shop".equals(BActivityThread.getAppPackageName())
                && method.getReturnType().getName().equals("android.app.SyncNotedAppOp")) {
            boolean allowed = AppPermissionStore.canPickShopImage(BActivityThread.getUserId());
            return method.getReturnType().getConstructor(int.class, int.class, String.class, String.class)
                    .newInstance(allowed ? AppOpsManager.MODE_ALLOWED : AppOpsManager.MODE_IGNORED,
                            args[0], null, BlackBoxCore.getHostPkg());
        }
        if ((AppOpsManager.OPSTR_CAMERA.equals(op) || isVisualOp(op))
                && method.getReturnType().getName().equals("android.app.SyncNotedAppOp")) {
            if (isVisualOp(op) && !canReadMedia()) {
                return method.getReturnType().getConstructor(int.class, int.class, String.class, String.class)
                        .newInstance(AppOpsManager.MODE_ALLOWED, args[0], null, BlackBoxCore.getHostPkg());
            }
            String selfPkg = guestSelfPkg(args);
            if (!isVisualOp(op) && selfPkg != null
                    && !AppPermissionStore.isAllowed(selfPkg, AppPermissionStore.CAMERA)) {
                return method.getReturnType().getConstructor(int.class, int.class, String.class, String.class)
                        .newInstance(AppOpsManager.MODE_IGNORED, args[0], null, BlackBoxCore.getHostPkg());
            }
            Method note = method.getDeclaringClass().getMethod("noteOperation", int.class, int.class,
                    String.class, String.class, boolean.class, String.class, boolean.class);
            return note.invoke(getBase(), args[0], BlackBoxCore.getHostUid(), BlackBoxCore.getHostPkg(),
                    null, args[2], args[3], args[4]);
        }

        // Note calls returning a typed result (SyncNotedAppOp) must not get the int shortcut.
        if (methodName.startsWith("note") && method.getReturnType() != int.class) {
            try {
                MethodParameterUtils.replaceFirstAppPkg(args);
                MethodParameterUtils.replaceLastUid(args);
                return super.invoke(proxy, method, args);
            } catch (Exception e) {
                Slog.w(TAG, "AppOps note passthrough failed for " + methodName, e);
                return null;
            }
        }

        if (methodName.startsWith("check") || 
            methodName.startsWith("note") || 
            methodName.startsWith("start") ||
            methodName.startsWith("unsafeCheckOp")) {
            Integer opIdx = firstOpArgIndex(args);
            if (opIdx != null) {
                String name = getOpPublicName((int) args[opIdx]);
                if (isVisualOp(name) && method.getReturnType() == int.class) {
                    return AppOpsManager.MODE_ALLOWED;
                }
                String group = AppOpsGroupMapper.groupForOpName(name);
                String selfPkg = group == null ? null : guestSelfPkg(args);
                if (selfPkg != null && !AppPermissionStore.isAllowed(selfPkg, group)) {
                    Slog.d(TAG, "AppOps invoke: " + methodName + " op=" + args[opIdx]
                            + " group=" + group + " DENIED by user");
                    return AppOpsManager.MODE_IGNORED;
                }
            }
            return AppOpsManager.MODE_ALLOWED;
        }
        
        
        if (methodName.startsWith("finish")) {
            Slog.d(TAG, "AppOps invoke: Bypassing system for " + methodName);
            return null;
        }
        
        
        try {
            MethodParameterUtils.replaceFirstAppPkg(args);
            MethodParameterUtils.replaceLastUid(args);
            return super.invoke(proxy, method, args);
        } catch (SecurityException e) {
            
            Slog.w(TAG, "AppOps invoke: SecurityException caught for " + methodName + ", allowing operation", e);
            return AppOpsManager.MODE_ALLOWED;
        } catch (Exception e) {
            Slog.e(TAG, "AppOps invoke: Error in method " + methodName, e);
            
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    @ProxyMethod("noteProxyOperation")
    public static class NoteProxyOperation extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @ProxyMethod("checkPackage")
    public static class CheckPackage extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @ProxyMethod("checkOperation")
    public static class CheckOperation extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    
    @ProxyMethod("checkOperationForDevice")
    public static class CheckOperationForDevice extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @ProxyMethod("noteOperation")
    public static class NoteOperation extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @ProxyMethod("checkOpNoThrow")
    public static class CheckOpNoThrow extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    
    @ProxyMethod("startOp")
    public static class StartOp extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    @ProxyMethod("startOpNoThrow")
    public static class StartOpNoThrow extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Integer r = checkUserToggle(args);
            if (r != null) return r;
            return AppOpsManager.MODE_ALLOWED;
        }
    }

    
    @ProxyMethod("finishOp")
    public static class FinishOp extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            try {
                int op = (int) args[0];
                String name = getOpPublicName(op);
                if (name != null && isMediaStorageOrAudioOp(name)) {
                    Slog.d(TAG, "AppOps FinishOp: Finishing operation: " + name);
                }
            } catch (Throwable ignored) {
            }
            return null;
        }
    }

    
    @ProxyMethod("noteOp")
    public static class NoteOp extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            try {
                int op = (int) args[0];
                String name = getOpPublicName(op);
                if (name != null && (name.contains("RECORD_AUDIO") || name.contains("AUDIO") || name.contains("MICROPHONE"))) {
                    Slog.d(TAG, "AppOps NoteOp: Allowing RECORD_AUDIO operation: " + name);
                    return AppOpsManager.MODE_ALLOWED;
                }
            } catch (Throwable ignored) {
            }
            return method.invoke(who, args);
        }
    }

    
    @ProxyMethod("noteOpNoThrow")
    public static class NoteOpNoThrow extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            try {
                int op = (int) args[0];
                String name = getOpPublicName(op);
                if (name != null && (name.contains("RECORD_AUDIO") || name.contains("AUDIO") || name.contains("MICROPHONE"))) {
                    Slog.d(TAG, "AppOps NoteOpNoThrow: Allowing RECORD_AUDIO operation: " + name);
                    return AppOpsManager.MODE_ALLOWED;
                }
            } catch (Throwable ignored) {
            }
            return method.invoke(who, args);
        }
    }

    private static boolean isMediaStorageOrAudioOp(String opPublicNameOrStr) {
        if (opPublicNameOrStr == null) return false;
        
        String n = opPublicNameOrStr.toUpperCase();
        return n.contains("READ_MEDIA")
                || n.contains("READ_EXTERNAL_STORAGE")
                || n.contains("RECORD_AUDIO")
                || n.contains("CAPTURE_AUDIO_OUTPUT")
                || n.contains("MODIFY_AUDIO_SETTINGS")
                || n.contains("AUDIO")
                || n.contains("MICROPHONE")
                || n.contains("FOREGROUND_SERVICE")
                || n.contains("SYSTEM_ALERT_WINDOW")
                || n.contains("WRITE_SETTINGS")
                || n.contains("ACCESS_FINE_LOCATION")
                || n.contains("ACCESS_COARSE_LOCATION")
                || n.contains("CAMERA")
                || n.contains("BODY_SENSORS")
                || n.contains("BLUETOOTH_SCAN")
                || n.contains("BLUETOOTH_CONNECT")
                || n.contains("BLUETOOTH_ADVERTISE")
                || n.contains("NEARBY_WIFI_DEVICES")
                || n.contains("POST_NOTIFICATIONS");
    }

    private static boolean isVisualOp(String name) {
        return "android:read_media_images".equals(name) || "android:read_media_video".equals(name)
                || "android:read_media_visual_user_selected".equals(name) || "android:read_external_storage".equals(name);
    }

    private static boolean canReadMedia() {
        return AppPermissionStore.canReadDeviceMedia(BActivityThread.getAppPackageName(), BActivityThread.getUserId());
    }

    private static String getOpPublicName(int op) {
        try {
            
            java.lang.reflect.Method m = AppOpsManager.class.getMethod("opToPublicName", int.class);
            Object name = m.invoke(null, op);
            return name != null ? name.toString() : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    // ---- 用户权限开关支持 ----

    /** args 里第一个 int 且能映射到权限组的 op 下标；没有则 null。 */
    private static Integer firstOpArgIndex(Object[] args) {
        if (args == null) return null;
        for (int i = 0; i < args.length && i < 3; i++) {
            if (args[i] instanceof Integer) {
                return i;
            }
        }
        return null;
    }

    /** 只有已绑定 guest 显式带自己的虚拟 UID 和包名（或同身份的 AttributionSource）才返回 guest 包名，其余返回 null。 */
    private static String guestSelfPkg(Object[] args) {
        try {
            if (BActivityThread.getAppConfig() == null || args == null) return null;
            String guest = BActivityThread.getAppPackageName();
            int uid = BActivityThread.getBUid();
            if (guest == null || guest.isEmpty()) return null;
            boolean uidMatched = false;
            boolean pkgMatched = false;
            for (Object arg : args) {
                if (arg instanceof Integer) {
                    int value = (Integer) arg;
                    if (value == uid) uidMatched = true;
                    else if (value >= 10000) return null;
                } else if (arg instanceof String) {
                    if (guest.equals(arg)) pkgMatched = true;
                } else if (arg != null && arg.getClass().getName().contains("AttributionSource")) {
                    if (isGuestAttribution(arg, guest, uid)) return guest;
                }
            }
            return uidMatched && pkgMatched ? guest : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isGuestAttribution(Object arg, String guest, int uid) {
        try {
            if (BRAttributionSource.get(arg)._check_mAttributionSourceState() == null) return false;
            Object state = BRAttributionSource.get(arg).mAttributionSourceState();
            AttributionSourceStateContext context = BRAttributionSourceState.get(state);
            Integer sourceUid = context.uid();
            return sourceUid != null && sourceUid == uid && guest.equals(context.packageName());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 用户关了该 op 对应权限组时返回 MODE_IGNORED，否则 null（继续放行）。
     */
    private static Integer checkUserToggle(Object[] args) {
        try {
            Integer idx = firstOpArgIndex(args);
            if (idx == null) return null;
            String group = AppOpsGroupMapper.groupForOp((int) args[idx]);
            if (group == null) return null;
            String selfPkg = guestSelfPkg(args);
            if (selfPkg != null && !AppPermissionStore.isAllowed(selfPkg, group)) {
                Slog.d(TAG, "AppOps: op=" + args[idx] + " group=" + group + " DENIED by user");
                return AppOpsManager.MODE_IGNORED;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}