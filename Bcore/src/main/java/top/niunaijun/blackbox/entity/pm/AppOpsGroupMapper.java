package top.niunaijun.blackbox.entity.pm;

import android.app.AppOpsManager;

/**
 * AppOps op 编号 → AppPermissionStore 权限组的映射。
 *
 * op 编号每个 Android 版本都可能变，所以全部通过 opToPublicName 反射拿名字，
 * 再按名字前缀归组。不在任何组里的 op 一律返回 null = 走原逻辑放行。
 */
public final class AppOpsGroupMapper {

    private AppOpsGroupMapper() {
    }

    /** 返回权限组键（AppPermissionStore 的常量），null 表示该 op 不归任何组管。 */
    public static String groupForOp(int op) {
        String name = opName(op);
        if (name == null) {
            return null;
        }
        return groupForOpName(name);
    }

    public static String groupForOpName(String name) {
        if (name == null) return null;
        String u = name.toUpperCase();

        // 位置：FINE/COARSE LOCATION、GPS
        if (u.contains("COARSE_LOCATION") || u.contains("FINE_LOCATION")
                || u.equals("GPS") || u.contains("FUSED_LOCATION")) {
            return AppPermissionStore.LOCATION;
        }
        // 相机
        if (u.contains("CAMERA")) {
            return AppPermissionStore.CAMERA;
        }
        // 麦克风
        if (u.contains("RECORD_AUDIO") || u.contains("MICROPHONE") || u.equals("AUDIO_RECORDING")) {
            return AppPermissionStore.MICROPHONE;
        }
        // 相册/媒体读取
        if (u.contains("READ_MEDIA") || u.contains("READ_EXTERNAL_STORAGE")
                || u.contains("READ_CONTACTS") || u.equals("READ_CLIPBOARD")) {
            return AppPermissionStore.MEDIA;
        }
        // 通知
        if (u.contains("POST_NOTIFICATION")) {
            return AppPermissionStore.NOTIFICATION;
        }
        // 外部存储写入
        if (u.contains("WRITE_EXTERNAL_STORAGE")) {
            return AppPermissionStore.STORAGE_WRITE;
        }
        return null;
    }

    private static String opName(int op) {
        try {
            java.lang.reflect.Method m = AppOpsManager.class.getMethod("opToPublicName", int.class);
            Object n = m.invoke(null, op);
            return n != null ? n.toString() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
