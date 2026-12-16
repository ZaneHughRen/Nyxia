package top.niunaijun.blackbox.fake.service;

import android.content.Context;

import java.lang.reflect.Method;

import black.android.net.BRIConnectivityManagerStub;
import black.android.os.BRServiceManager;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.BinderInvocationStub;
import top.niunaijun.blackbox.fake.hook.ScanClass;

@ScanClass(VpnCommonProxy.class)
public class IConnectivityManagerProxy extends BinderInvocationStub {
    public IConnectivityManagerProxy() {
        super(BRServiceManager.get().getService(Context.CONNECTIVITY_SERVICE));
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        // Only translate the caller. Network handles, DNS, metering and callback
        // tokens must come from the same system service, including offline results.
        switch (method.getName()) {
            case "requestNetwork":
            case "listenForNetwork":
            case "pendingRequestForNetwork":
            case "pendingListenForNetwork":
            case "getNetworkCapabilities":
            case "getDefaultNetworkCapabilitiesForUser":
            case "registerConnectivityDiagnosticsCallback":
            case "registerNetworkCallback":
            case "registerDefaultNetworkCallback":
            case "getActiveNetwork":
            case "getAllNetworks":
            case "getActiveNetworkInfo":
            case "getNetworkInfo":
            case "getLinkProperties":
                String pkg = BActivityThread.getAppPackageName();
                if (args != null && pkg != null) {
                    for (int i = 0; i < args.length; i++) {
                        if (args[i] instanceof String) {
                            if (pkg.equals(args[i])) args[i] = BlackBoxCore.getHostPkg();
                            break;
                        }
                    }
                }
                break;
        }
        return super.invoke(proxy, method, args);
    }

    @Override
    protected Object getWho() {
        return BRIConnectivityManagerStub.get().asInterface(BRServiceManager.get().getService(Context.CONNECTIVITY_SERVICE));
    }

    @Override
    protected void inject(Object baseInvocation, Object proxyInvocation) {
        replaceSystemService(Context.CONNECTIVITY_SERVICE);
    }

    @Override
    public boolean isBadEnv() {
        return false;
    }
}
