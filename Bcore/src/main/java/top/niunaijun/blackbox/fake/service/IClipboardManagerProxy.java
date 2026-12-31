package top.niunaijun.blackbox.fake.service;

import android.content.Context;
import android.os.IBinder;

import java.lang.reflect.Method;

import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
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
            Class<?> stub = Class.forName("android.content.IClipboard$Stub");
            Method asInterface = stub.getMethod("asInterface", IBinder.class);
            return asInterface.invoke(null, binder);
        } catch (Throwable e) {
            Slog.e(TAG, "IClipboard asInterface failed", e);
            return null;
        }
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(Context.CLIPBOARD_SERVICE);
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (isClipboardMethod(method.getName())
                && BlackBoxCore.get().isBlackProcess()
                && !isClipboardAllowed()) {
            Slog.d(TAG, "Clipboard: blocked " + method.getName());
            if (method.getReturnType() == boolean.class) {
                return false;
            }
            if (method.getReturnType() == int.class) {
                return 0;
            }
            return null;
        }
        return super.invoke(proxy, method, args);
    }

    private static boolean isClipboardMethod(String name) {
        return name.startsWith("getPrimaryClip")
                || name.startsWith("setPrimaryClip")
                || name.startsWith("clearPrimaryClip")
                || name.startsWith("hasPrimaryClip")
                || name.startsWith("hasClipboardText");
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
            String pkg = BActivityThread.getAppPackageName();
            if (pkg == null) {
                pkg = BlackBoxCore.get().getCurrentAppPackage();
            }
            return AppPermissionStore.isAllowed(pkg, AppPermissionStore.CLIPBOARD);
        } catch (Throwable t) {
            return true;
        }
    }
}
