package top.niunaijun.blackbox.fake.device;

import android.os.Build;
import android.text.TextUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import top.niunaijun.blackbox.utils.Slog;

public final class DeviceBuildSpoofer {
    private static final String TAG = "DeviceBuildSpoofer";

    private DeviceBuildSpoofer() {
    }

    public static void apply(DeviceSpoofProfile profile) {
        if (profile == null) {
            return;
        }
        setStaticStringField("MANUFACTURER", profile.manufacturer);
        setStaticStringField("BRAND", profile.brand);
        setStaticStringField("MODEL", profile.model);
        setStaticStringField("DEVICE", profile.device);
        setStaticStringField("PRODUCT", profile.product);
        setStaticStringField("FINGERPRINT", profile.fingerprint);
        setStaticStringField("SERIAL", profile.serial);
    }

    private static void setStaticStringField(String fieldName, String value) {
        if (TextUtils.isEmpty(value)) {
            return;
        }
        try {
            Field field = Build.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            try {
                field.set(null, value);
                return;
            } catch (Throwable ignored) {
            }

            Object unsafe = getUnsafe();
            if (unsafe == null) {
                throw new IllegalStateException("Unsafe unavailable for " + fieldName);
            }
            Class<?> type = unsafe.getClass();
            Object base;
            long offset;
            try {
                base = type.getMethod("staticFieldBase", Field.class).invoke(unsafe, field);
                offset = ((Number) type.getMethod("staticFieldOffset", Field.class).invoke(unsafe, field)).longValue();
            } catch (NoSuchMethodException missingStaticAccess) {
                // ART stores static fields on the declaring Class. Some Android
                // releases expose the offset only through java.lang.reflect.Field.
                Method getOffset = Field.class.getDeclaredMethod("getOffset");
                getOffset.setAccessible(true);
                base = field.getDeclaringClass();
                offset = ((Number) getOffset.invoke(field)).longValue();
            }
            Object current = field.get(null);
            if (value.equals(current)) return;
            if (offset <= 0 || current == null || type.getMethod("getObject", Object.class, long.class)
                    .invoke(unsafe, base, offset) != current) {
                throw new IllegalStateException("Cannot verify static field location");
            }
            type.getMethod("putObject", Object.class, long.class, Object.class).invoke(unsafe, base, offset, value);
            if (!value.equals(field.get(null))) throw new IllegalStateException("Build value unchanged");
        } catch (Throwable e) {
            Slog.w(TAG, "Unable to spoof Build." + fieldName + ": " + e.getMessage());
        }
    }

    private static Object getUnsafe() {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable e) {
            Slog.w(TAG, "Unable to access Unsafe: " + e.getMessage());
            return null;
        }
    }
}
