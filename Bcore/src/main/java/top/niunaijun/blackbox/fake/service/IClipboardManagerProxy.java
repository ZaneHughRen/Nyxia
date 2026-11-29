package top.niunaijun.blackbox.fake.service;

import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.entity.pm.AppPermissionStore;
import top.niunaijun.blackbox.utils.Slog;

/**
 * 剪贴板隔离。
 *
 * 设置项（宿主 UI，SharedPreferences）：allow_share_clipboard，默认 true = 与宿主共享。
 * 关闭后：guest 读剪贴板拿到空内容，guest 写剪贴板直接丢弃（不影响宿主）。
 *
 * 每应用级别：AppPermissionStore 里新增 "clipboard" 组——关闭后该应用读/写都被拦，
 * 与全局共享开关是 AND 关系（全局关 = 全部应用都不共享；全局开 = 再看每个应用的开关）。
 */
public class IClipboardManagerProxy extends BinderInvocationStub {
    public static final String TAG = "IClipboardManagerProxy";

    private static final String PREF_SHARE = "allow_share_clipboard";

    public IClipboardManagerProxy() {
        super(BRServiceManager.get().getService(Context.CLIPBOARD_SERVICE));
    }

    @Override
    protected Object getWho() {
        IBinder binder = BRServiceManager.get().getService(Context.CLIPBOARD_SERVICE);
        if (binder == null) {
            Slog.e(TAG, "Failed to get CLIPBOARD_SERVICE binder");
            return null;
        }
        try {
            return top.niunaijun.blackbox.utils.Reflector
                    .on("android.content.IClipboard$Stub")
                    .call("asInterface", binder);
        } catch (Exception e) {
            Slog.e(TAG, "IClipboard asInterface failed", e);
            return null;
        }
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    /** 全局共享开关（设置页）。默认 true。宿主 app 写，guest 进程读（MULTI_PROCESS）。 */
    public static boolean isGlobalShareEnabled() {
        try {
            Context context = BlackBoxCore.getContext();
            return context.getSharedPreferences("CompatRules",
                    Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS)
                    .getBoolean(PREF_SHARE, true);
        } catch (Throwable t) {
            return true;
        }
    }

    /** 当前应用是否允许使用剪贴板（全局开关 AND 应用开关）。 */
    public static boolean isClipboardAllowed() {
        if (!isGlobalShareEnabled()) {
            return false;
        }
        try {
            String pkg = BlackBoxCore.get().getCurrentAppPackage();
            return AppPermissionStore.isAllowed(pkg, AppPermissionStore.CLIPBOARD);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean isWriteMethod(String name) {
        return name.equals("setPrimaryClip")
                || name.equals("setPrimaryClipAsPackage")
                || name.startsWith("setPrimaryClip");
    }

    @ProxyMethod("getPrimaryClip")
    public static class GetPrimaryClip extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                Slog.d(TAG, "Clipboard: blocked read (not allowed)");
                return null;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("getPrimaryClipCompat")
    public static class GetPrimaryClipCompat extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                return null;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("setPrimaryClip")
    public static class SetPrimaryClip extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                Slog.d(TAG, "Clipboard: blocked write (not allowed)");
                return null;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("setPrimaryClipAsPackage")
    public static class SetPrimaryClipAsPackage extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                return null;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("hasPrimaryClip")
    public static class HasPrimaryClip extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                return false;
            }
            return method.invoke(who, args);
        }
    }

    @ProxyMethod("getPrimaryClipDescription")
    public static class GetPrimaryClipDescription extends MethodHook {
        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            if (!isClipboardAllowed()) {
                return null;
            }
            return method.invoke(who, args);
        }
    }
}
