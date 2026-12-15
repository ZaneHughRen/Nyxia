package top.niunaijun.blackbox.fake.service.libcore;

import android.os.Process;
import android.system.Os;
import android.system.OsConstants;
import java.io.FileDescriptor;
import top.niunaijun.blackbox.media.MediaPathBridge;

import java.lang.reflect.Method;

import black.libcore.io.BRLibcore;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.core.IOCore;
import top.niunaijun.blackbox.entity.AppConfig;
import top.niunaijun.blackbox.fake.hook.ClassInvocationStub;
import top.niunaijun.blackbox.fake.hook.MethodHook;
import top.niunaijun.blackbox.fake.hook.ProxyMethod;
import top.niunaijun.blackbox.utils.Reflector;


public class OsStub extends ClassInvocationStub {
    public static final String TAG = "OsStub";
    private Object mBase;

    public OsStub() {
        mBase = BRLibcore.get().os();
    }

    @Override
    protected Object getWho() {
        return mBase;
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        BRLibcore.get()._set_os(proxyInvocation);
    }

    @Override
    protected void onBindMethod() {
    }

    @Override
    public boolean isBadEnv() {
        return BRLibcore.get().os() != getProxyInvocation();
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (args != null && args.length > 0 && args[0] instanceof String) {
            String name = method.getName();
            boolean stat = "stat".equals(name) || "lstat".equals(name);
            boolean access = "access".equals(name) && args.length > 1 && args[1] instanceof Integer
                    && ((int) args[1] == OsConstants.F_OK || (int) args[1] == OsConstants.R_OK);
            boolean read = "open".equals(name) && args.length > 1 && args[1] instanceof Integer
                    && ((int) args[1] & (OsConstants.O_ACCMODE | OsConstants.O_CREAT | OsConstants.O_TRUNC
                    | OsConstants.O_APPEND)) == OsConstants.O_RDONLY;
            if (read || stat || access) {
                FileDescriptor fd = MediaPathBridge.open((String) args[0]);
                if (fd != null) {
                    if (read) return fd;
                    try {
                        if (access) return true;
                        Object info = Os.fstat(fd);
                        Reflector.with(info).field("st_uid").set(getFakeUid(-1));
                        return info;
                    } finally {
                        Os.close(fd);
                    }
                }
            }
        }
        if (args != null) {
            for (int i = 0; i < args.length; i++) {
                if (args[i] == null)
                    continue;
                if (args[i] instanceof String && ((String) args[i]).startsWith("/")) {
                    String orig = (String) args[i];
                    args[i] = IOCore.get().redirectPath(orig);



                }
            }
        }
        return super.invoke(proxy, method, args);
    }

    @ProxyMethod("getuid")
    public static class getuid extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            int callUid = (int) method.invoke(who, args);
            return getFakeUid(callUid);
        }
    }

    @ProxyMethod("stat")
    public static class stat extends MethodHook {

        @Override
        protected Object hook(Object who, Method method, Object[] args) throws Throwable {
            Object invoke = null;
            try {
                invoke = method.invoke(who, args);
            } catch (Throwable e) {
                throw e.getCause();
            }
            Reflector.with(invoke).field("st_uid").set(getFakeUid(-1));
            return invoke;
        }
    }

    private static int getFakeUid(int callUid) {
        if (callUid > 0 && callUid <= Process.FIRST_APPLICATION_UID)
            return callUid;

        AppConfig appConfig = BlackBoxCore.getAppConfig();
        if (appConfig != null && appConfig.buid > 0) {
            return appConfig.buid;
        }

        if (BActivityThread.isThreadInit() && BActivityThread.currentActivityThread().isInit()) {
            return BActivityThread.getBAppId();
        } else {
            return BlackBoxCore.getHostUid();
        }
    }
}
