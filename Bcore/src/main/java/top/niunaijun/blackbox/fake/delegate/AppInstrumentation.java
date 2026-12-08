package top.niunaijun.blackbox.fake.delegate;

import android.app.Activity;
import android.app.Application;
import android.app.Instrumentation;
import android.content.AttributionSource;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Build;
import android.os.PersistableBundle;
import android.os.Process;
import android.text.TextUtils;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import black.android.app.BRActivity;
import black.android.app.BRActivityThread;
import black.android.app.BRContextImpl;
import black.android.app.BRContextImplKitkat;
import top.niunaijun.blackbox.BlackBoxCore;
import top.niunaijun.blackbox.app.BActivityThread;
import top.niunaijun.blackbox.fake.hook.HookManager;
import top.niunaijun.blackbox.fake.hook.IInjectHook;
import top.niunaijun.blackbox.fake.service.HCallbackProxy;
import top.niunaijun.blackbox.fake.service.IActivityClientProxy;
import top.niunaijun.blackbox.fake.view.SafeResources;
import top.niunaijun.blackbox.utils.HackAppUtils;
import top.niunaijun.blackbox.utils.compat.ActivityCompat;
import top.niunaijun.blackbox.utils.compat.ActivityManagerCompat;
import top.niunaijun.blackbox.utils.compat.ContextCompat;

public final class AppInstrumentation extends BaseInstrumentationDelegate implements IInjectHook {

    private static final String TAG = AppInstrumentation.class.getSimpleName();
    private static final Set<String> sForcePlainApplicationPackages = ConcurrentHashMap.newKeySet();

    private static AppInstrumentation sAppInstrumentation;

    public static AppInstrumentation get() {
        if (sAppInstrumentation == null) {
            synchronized (AppInstrumentation.class) {
                if (sAppInstrumentation == null) {
                    sAppInstrumentation = new AppInstrumentation();
                }
            }
        }
        return sAppInstrumentation;
    }

    public AppInstrumentation() {
    }

    @Override
    public void injectHook() {
        try {
            Instrumentation mInstrumentation = getCurrInstrumentation();
            if (mInstrumentation == this || checkInstrumentation(mInstrumentation))
                return;
            mBaseInstrumentation = (Instrumentation) mInstrumentation;
            BRActivityThread.get(BlackBoxCore.mainThread())._set_mInstrumentation(this);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private Instrumentation getCurrInstrumentation() {
        Object currentActivityThread = BlackBoxCore.mainThread();
        return BRActivityThread.get(currentActivityThread).mInstrumentation();
    }

    @Override
    public boolean isBadEnv() {
        return !checkInstrumentation(getCurrInstrumentation());
    }

    private boolean checkInstrumentation(Instrumentation instrumentation) {
        if (instrumentation instanceof AppInstrumentation) {
            return true;
        }
        Class<?> clazz = instrumentation.getClass();
        if (Instrumentation.class.equals(clazz)) {
            return false;
        }
        do {
            assert clazz != null;
            Field[] fields = clazz.getDeclaredFields();
            for (Field field : fields) {
                if (Instrumentation.class.isAssignableFrom(field.getType())) {
                    field.setAccessible(true);
                    try {
                        Object obj = field.get(instrumentation);
                        if ((obj instanceof AppInstrumentation)) {
                            return true;
                        }
                    } catch (Exception e) {
                        return false;
                    }
                }
            }
            clazz = clazz.getSuperclass();
        } while (!Instrumentation.class.equals(clazz));
        return false;
    }

    private void checkHCallback() {
        HookManager.get().checkEnv(HCallbackProxy.class);
    }

    private static boolean sCameraDiagLogged;

    /**
     * Diagnostic (temporary): log the identity the camera stack will see in this guest process:
     * attribution source of the activity and of the application context (the one Camera.open
     * takes), plus what the vivo permission service says. Runs once per process.
     */
    private void cameraDiagnostics(Activity activity) {
        if (sCameraDiagLogged) {
            return;
        }
        sCameraDiagLogged = true;
        try {
            // Patch before reading: the application context is what Camera.open() uses.
            applyHostIdentityToApplication();
            Context appCtx = null;
            try {
                appCtx = ((Application) Class.forName("android.app.ActivityThread")
                        .getMethod("currentApplication").invoke(null)).getApplicationContext();
            } catch (Throwable ignored) {
            }
            Log.i(TAG, "camdiag pkg=" + activity.getPackageName()
                    + " uid=" + Process.myUid()
                    + " hostUid=" + BlackBoxCore.getHostUid()
                    + " hostPkg=" + BlackBoxCore.getHostPkg()
                    + " actAttr=" + describeAttribution(activity)
                    + " appAttr=" + describeAttribution(appCtx));
            try {
                Class<?> vivo = Class.forName("com.vivo.services.security.client.VivoPermissionManager");
                Object r = vivo.getMethod("checkCallingVivoPermission", String.class)
                        .invoke(null, "android.permission.CAMERA");
                Log.i(TAG, "camdiag vivoCheckCallingCamera=" + r);
            } catch (Throwable t) {
                Log.i(TAG, "camdiag vivoCheckCallingCamera unavailable: " + t);
            }
            try {
                Log.i(TAG, "camdiag pmCheck(CAMERA,guest)="
                        + activity.getPackageManager().checkPermission("android.permission.CAMERA",
                        activity.getPackageName())
                        + " pmCheck(CAMERA,host)="
                        + activity.getPackageManager().checkPermission("android.permission.CAMERA",
                        BlackBoxCore.getHostPkg()));
            } catch (Throwable t) {
                Log.i(TAG, "camdiag pmCheck failed: " + t);
            }
            logCameraInitArguments(activity);
        } catch (Throwable t) {
            Log.w(TAG, "camdiag failed", t);
        }
    }

    /**
     * The legacy Camera constructor passes these to native_setup: the camera id, the compat info,
     * shouldForceSlowJpegMode, the attribution parcel and the device policy. Log the ones the
     * sandbox can influence, plus what native would receive for a real Camera.open() call.
     */
    private void logCameraInitArguments(Activity activity) {
        try {
            Context appCtx = activity.getApplicationContext();
            Class<?> cameraClass = Class.forName("android.hardware.Camera");
            Method policyMethod = cameraClass.getDeclaredMethod(
                    "getDevicePolicyFromContext", Context.class);
            policyMethod.setAccessible(true);
            Object policy = policyMethod.invoke(null, appCtx);
            Log.i(TAG, "camdiag native args: devicePolicy=" + policy
                    + " deviceId=" + readDeviceId(activity));

            // Run the legacy init path in isolation so the returned error code is visible instead
            // of the generic "Unknown camera error" the constructor throws.
            Object compat = null;
            try {
                Method rotation = Class.forName("android.hardware.camera2.CameraManager")
                        .getDeclaredMethod("getRotationOverride", Context.class);
                rotation.setAccessible(true);
                compat = rotation.invoke(null, appCtx);
            } catch (Throwable ignored) {
            }
            Object camera = cameraClass.getMethod("openUninitialized").invoke(null);
            Method init = cameraClass.getDeclaredMethod("cameraInit", int.class, Context.class,
                    Class.forName("android.content.res.CameraCompatibilityInfo"));
            init.setAccessible(true);
            Object result = init.invoke(camera, 0, appCtx, compat);
            Log.i(TAG, "camdiag cameraInit(0) errno=" + result + " compat=" + compat);
            if (result instanceof Integer && (Integer) result == 0) {
                try {
                    cameraClass.getMethod("release").invoke(camera);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Log.i(TAG, "camdiag native args unavailable: " + t);
        }
    }

    private static Object readDeviceId(Context context) {
        try {
            Method m = Context.class.getDeclaredMethod("getDeviceId");
            m.setAccessible(true);
            return m.invoke(context);
        } catch (Throwable t) {
            return "n/a:" + t;
        }
    }

    private static String describeAttribution(Context context) {
        if (context == null) {
            return "null-context";
        }
        try {
            AttributionSource as = context.getAttributionSource();
            if (as == null) {
                return "null-attr(" + context.getClass().getSimpleName() + ")";
            }
            Object state = getFieldIfPresent(as, "mAttributionSourceState");
            return "uid=" + as.getUid() + ",pkg=" + as.getPackageName()
                    + ",tag=" + as.getAttributionTag()
                    + (state != null ? ",pid=" + getFieldIfPresent(state, "pid") : "");
        } catch (Throwable t) {
            return "error:" + t;
        }
    }

    private void checkActivity(Activity activity) {
        Log.d(TAG, "callActivityOnCreate: " + activity.getClass().getName());
        HackAppUtils.enableQQLogOutput(activity.getPackageName(), activity.getClassLoader());
        checkHCallback();
        HookManager.get().checkEnv(IActivityClientProxy.class);
        ActivityInfo info = BRActivity.get(activity).mActivityInfo();
        ContextCompat.fix(activity);
        forceActivityContextPackage(activity);
        ensureActivityResourceContext(activity);
        ActivityCompat.fix(activity);
        cameraDiagnostics(activity);
        if (info.theme != 0) {
            activity.getTheme().applyStyle(info.theme, true);
        }
        ActivityManagerCompat.setActivityOrientation(activity, info.screenOrientation);
    }

    private void forceActivityContextPackage(Activity activity) {
        if (activity == null) {
            return;
        }

        String pkg = activity.getPackageName();
        if (pkg == null || pkg.length() == 0) {
            return;
        }

        Context context = activity;
        int deep = 0;
        while (context instanceof ContextWrapper && deep++ < 10) {
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == null || base == context) {
                break;
            }
            context = base;
        }

        try {
            BRContextImpl.get(context)._set_mBasePackageName(pkg);
        } catch (Throwable ignored) {
        }
        try {
            // The real system only knows the host package for this uid, and native
            // attribution (CameraService app-ops, audio, MediaStore) is looked up by the
            // op package name. Reporting the guest package there yields PERMISSION_DENIED
            // or MODE_ERRORED, so report the host package instead.
            BRContextImplKitkat.get(context)._set_mOpPackageName(BlackBoxCore.getHostPkg());
        } catch (Throwable ignored) {
        }
        applyHostAttribution(context);
        applyHostIdentityToApplication();
    }

    private static Object sHostAttributionSource;

    /**
     * Camera.open() and friends take the application context, not the activity one, so the same
     * identity fix has to be applied there as well; otherwise the camera service sees a guest
     * package paired with the host uid and rejects the connection.
     */
    private void applyHostIdentityToApplication() {
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app == null) {
                return;
            }
            applyHostIdentityToChain(app);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to apply host identity to application", t);
        }
    }

    /**
     * Applies the host identity down a ContextWrapper chain. The application's base may itself
     * be a wrapper (see ensureNonNullApplicationContext), so the attribution field has to be
     * looked for on every level instead of only on the innermost context.
     */
    private void applyHostIdentityToChain(Context root) {
        Context cursor = root;
        int deep = 0;
        while (cursor != null && deep++ < 12) {
            try {
                BRContextImplKitkat.get(cursor)._set_mOpPackageName(BlackBoxCore.getHostPkg());
            } catch (Throwable ignored) {
            }
            // The camera service treats a non-default device id as a virtual device client and
            // requires the caller to be its device owner; report the real device (0) instead.
            setFieldIfPresent(cursor, "mDeviceId", 0);
            setFieldIfPresent(cursor, "mIsExplicitDeviceId", false);
            applyHostAttribution(cursor);
            if (!sChainLogged) {
                sChainLogged = true;
                Log.i(TAG, "identity chain level " + deep + ": " + cursor.getClass().getName()
                        + " attr=" + describeAttribution(cursor));
            }

            // Prefer the raw mBase field: getBaseContext() can return null on an Application that
            // has not been attached yet, which would silently stop the walk.
            Object base = getFieldIfPresent(cursor, "mBase");
            if (!(base instanceof Context) || base == cursor) {
                if (!(cursor instanceof ContextWrapper)) {
                    break;
                }
                Context fallback = ((ContextWrapper) cursor).getBaseContext();
                if (fallback == null || fallback == cursor) {
                    break;
                }
                cursor = fallback;
            } else {
                cursor = (Context) base;
            }
        }
    }

    private static boolean sChainLogged;

    /**
     * Camera (and other media stacks) hand Context.getAttributionSource() over to system
     * services, which validate the package name against the calling uid. That object is built
     * once per ContextImpl from the guest package, so replace it with one carrying the host
     * package after fixing the op package name.
     */
    private void applyHostAttribution(Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return;
        }
        try {
            AttributionSource replaced = hostAttributionSource();
            if (replaced == null) {
                return;
            }
            String before = describeAttribution(context);
            boolean ok = setFieldIfPresent(context, "mAttributionSource", replaced);
            if (!sAttributionPatchedLogged) {
                sAttributionPatchedLogged = true;
                Log.i(TAG, "attribution patch on " + context.getClass().getName()
                        + " ok=" + ok
                        + " old=" + before
                        + " target=" + describeAttributionObject(replaced));
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to apply host attribution source", t);
        }
    }

    private static boolean sAttributionPatchedLogged;

    private static AttributionSource hostAttributionSource() {
        try {
            // Must be the real kernel uid of the sandbox process: the camera service and other
            // system services compare it with the Binder caller uid. Process.myUid() is remapped
            // to the guest's virtual uid inside the sandbox, so use the host uid instead.
            int hostUid = BlackBoxCore.getHostUid();
            if (hostUid <= 0) {
                hostUid = Process.myUid();
            }
            AttributionSource.Builder builder = new AttributionSource.Builder(hostUid);
            builder.setPackageName(BlackBoxCore.getHostPkg());
            builder.setPid(Process.myPid());
            sHostAttributionSource = builder.build();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to build host attribution source", t);
        }
        return (AttributionSource) sHostAttributionSource;
    }

    private static String describeAttributionObject(AttributionSource as) {
        try {
            Object state = getFieldIfPresent(as, "mAttributionSourceState");
            return "uid=" + as.getUid() + ",pkg=" + as.getPackageName()
                    + ",tag=" + as.getAttributionTag()
                    + (state != null ? ",pid=" + getFieldIfPresent(state, "pid") : "");
        } catch (Throwable t) {
            return "error:" + t;
        }
    }

    private static Object getFieldIfPresent(Object target, String fieldName) {
        if (target == null) {
            return null;
        }
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(target);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private void ensureActivityResourceContext(Activity activity) {
        if (activity == null) {
            return;
        }

        ApplicationInfo appInfo;
        try {
            appInfo = activity.getApplicationInfo();
        } catch (Throwable ignored) {
            return;
        }

        if (appInfo == null || appInfo.labelRes == 0) {
            return;
        }

        Resources currentRes;
        try {
            currentRes = activity.getResources();
            currentRes.getText(appInfo.labelRes);
            return;
        } catch (Throwable ignored) {
        }

        String pkg = activity.getPackageName();
        if (TextUtils.isEmpty(pkg)) {
            return;
        }

        boolean safeFallbackPkg = sForcePlainApplicationPackages.contains(pkg);
        if (safeFallbackPkg) {
            try {
                Resources safeRes = SafeResources.wrap(activity.getResources());
                forceResourcesOnContextChain(activity, safeRes);
            } catch (Throwable ignored) {
            }
        }

        try {
            Context packageContext = activity.createPackageContext(pkg,
                    Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
            Resources packageRes = packageContext.getResources();
            packageRes.getText(appInfo.labelRes);

            if (safeFallbackPkg) {
                packageRes = SafeResources.wrap(packageRes);
            }

            boolean patched = forceResourcesOnContextChain(activity, packageRes);
            if (patched) {
                Log.w(TAG, "Auto-repaired resource context for pkg=" + pkg + " activity=" + activity.getClass().getName());
            }
        } catch (PackageManager.NameNotFoundException ignored) {
        } catch (Throwable t) {
            Log.w(TAG, "Failed to auto-repair resource context for " + pkg, t);
        }
    }

    private static boolean forceResourcesOnContextChain(Context context, Resources resources) {
        boolean changed = false;
        Context cursor = context;
        int deep = 0;
        while (cursor != null && deep++ < 12) {
            changed |= setFieldIfPresent(cursor, "mResources", resources);
            // Force theme recreation to bind against new Resources implementation.
            changed |= setFieldIfPresent(cursor, "mTheme", null);

            if (cursor instanceof ContextWrapper) {
                Context base = ((ContextWrapper) cursor).getBaseContext();
                if (base == null || base == cursor) {
                    break;
                }
                cursor = base;
            } else {
                break;
            }
        }
        return changed;
    }

    private static boolean setFieldIfPresent(Object target, String fieldName, Object value) {
        if (target == null) {
            return false;
        }

        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return true;
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return false;
            }
        }
        return false;
    }

    @Override
    public Application newApplication(ClassLoader cl, String className, Context context) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        Context safeContext = ensureNonNullApplicationContext(context);
        ContextCompat.fix(safeContext);
        String packageName = resolvePackageName(safeContext);

        if (shouldUsePlainApplicationDirectly(packageName, className)) {
            return createPlainApplication(cl, safeContext, context, packageName, className, "cached-failure-policy", null);
        }

        try {
            Application app = super.newApplication(cl, className, safeContext);
            restoreRealBaseContext(app, safeContext, context);
            return app;
        } catch (Throwable t) {
            if (shouldFallbackToPlainApplication(className, safeContext, t)
                    && !Application.class.getName().equals(className)) {
                if (!TextUtils.isEmpty(packageName)) {
                    sForcePlainApplicationPackages.add(packageName);
                }
                return createPlainApplication(cl, safeContext, context, packageName, className, "auto-detected-init-failure", t);
            }

            if (t instanceof ClassNotFoundException) {
                throw (ClassNotFoundException) t;
            }
            if (t instanceof InstantiationException) {
                throw (InstantiationException) t;
            }
            if (t instanceof IllegalAccessException) {
                throw (IllegalAccessException) t;
            }
            if (t instanceof RuntimeException) {
                throw (RuntimeException) t;
            }
            throw new RuntimeException(t);
        }
    }

    private static Application createPlainApplication(
            ClassLoader cl,
            Context context,
            Context realContext,
            String packageName,
            String originalClassName,
            String reason,
            Throwable error
    ) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        if (error != null) {
            Log.w(TAG, "Application init failed for package=" + packageName
                    + ", class=" + originalClassName
                    + ", switching to plain Application via " + reason, error);
        } else {
            Log.w(TAG, "Using plain Application for package=" + packageName
                    + ", class=" + originalClassName
                    + " due to " + reason);
        }
        Application app = AppInstrumentation.get().superNewApplication(cl, Application.class.getName(), context);
        AppInstrumentation.get().restoreRealBaseContext(app, context, realContext);
        AppInstrumentation.get().installSafeResourcesForPackageContext(packageName, context);
        return app;
    }

    private Application superNewApplication(ClassLoader cl, String className, Context context)
            throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        return super.newApplication(cl, className, context);
    }

    /**
     * {@link #ensureNonNullApplicationContext} may substitute an anonymous ContextWrapper for the
     * real ContextImpl so that getApplicationContext() works during attachBaseContext. Frameworks
     * that reflect private ContextImpl fields through getBaseContext() (e.g. Tencent RFix /
     * Tinker-based hotfix loaders) cannot see fields through that wrapper, so swap the real
     * context back once the application has been attached.
     */
    private void restoreRealBaseContext(Application app, Context usedContext, Context realContext) {
        if (app == null) {
            return;
        }
        if (realContext != null && usedContext != realContext
                && setFieldIfPresent(app, "mBase", realContext)) {
            Log.d(TAG, "Restored real base context for application " + app.getClass().getName());
        }
        applyHostOpPackage(app);
    }

    /**
     * ActivityThread.currentOpPackageName() resolves through the application's op package name,
     * and native attribution checks (CameraService app-ops, audio, MediaStore) are made against
     * it. The guest package is unknown to the real system for the sandbox uid, so report the host
     * package there; getPackageName() still returns the guest package.
     */
    private void applyHostOpPackage(Application app) {
        try {
            Context base = app.getBaseContext();
            if (base != null) {
                BRContextImplKitkat.get(base)._set_mOpPackageName(BlackBoxCore.getHostPkg());
                applyHostAttribution(base);
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed to apply host op package to application", t);
        }
    }

    private static boolean shouldUsePlainApplicationDirectly(String packageName, String className) {
        if (Application.class.getName().equals(className) || TextUtils.isEmpty(packageName)) {
            return false;
        }
        return sForcePlainApplicationPackages.contains(packageName);
    }

    private static String resolvePackageName(Context context) {
        if (context == null) {
            return null;
        }
        try {
            return context.getPackageName();
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean shouldFallbackToPlainApplication(String className, Context context, Throwable t) {
        if (Application.class.getName().equals(className) || isFrameworkApplicationClass(className)) {
            return false;
        }

        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            String msg = cur.getMessage();
            if (cur instanceof NullPointerException && isApplicationAttachFailure(cur)) {
                return true;
            }
            if (msg != null && (msg.contains("Unable to instantiate application")
                    || msg.contains("attachBaseContext")
                    || msg.contains("LoadedApk.mPackageName")
                    || msg.contains("LoadedApk.makeApplication"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFrameworkApplicationClass(String className) {
        return !TextUtils.isEmpty(className) && className.startsWith("android.");
    }

    private static boolean isApplicationAttachFailure(Throwable t) {
        StackTraceElement[] stackTrace = t != null ? t.getStackTrace() : null;
        if (stackTrace == null) {
            return false;
        }
        for (StackTraceElement element : stackTrace) {
            String cls = element.getClassName();
            String method = element.getMethodName();
            if (("android.app.Application".equals(cls) && "attach".equals(method))
                    || ("android.app.LoadedApk".equals(cls) && method != null && method.contains("makeApplication"))
                    || (method != null && method.contains("attachBaseContext"))) {
                return true;
            }
        }
        return false;
    }

    private static Context ensureNonNullApplicationContext(Context context) {
        if (context == null) {
            return null;
        }
        try {
            if (context.getApplicationContext() != null) {
                return context;
            }
        } catch (Throwable ignored) {
        }

        final Context base = context;
        return new android.content.ContextWrapper(base) {
            @Override
            public Context getApplicationContext() {
                try {
                    Context app = base.getApplicationContext();
                    if (app != null) {
                        return app;
                    }
                } catch (Throwable ignored) {
                }
                return this;
            }
        };
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle, PersistableBundle persistentState) {
        checkActivity(activity);
        super.callActivityOnCreate(activity, icicle, persistentState);
    }

    @Override
    public void callActivityOnCreate(Activity activity, Bundle icicle) {
        checkActivity(activity);
        super.callActivityOnCreate(activity, icicle);
    }

    @Override
    public void callApplicationOnCreate(Application app) {
        checkHCallback();
        maybeForceStableLocale(app);
        super.callApplicationOnCreate(app);
    }

    private void maybeForceStableLocale(Application app) {
        if (app == null) {
            return;
        }

        String pkg;
        try {
            pkg = app.getPackageName();
        } catch (Throwable ignored) {
            return;
        }

        if (TextUtils.isEmpty(pkg) || !sForcePlainApplicationPackages.contains(pkg)) {
            return;
        }

        installSafeResourcesForPackageContext(pkg, app.getBaseContext());

        try {
            Resources res = app.getResources();
            if (res == null) {
                return;
            }

            Configuration oldConfig = res.getConfiguration();
            Configuration newConfig = new Configuration(oldConfig);
            Locale stableLocale = Locale.US;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                newConfig.setLocale(stableLocale);
            } else {
                newConfig.locale = stableLocale;
            }
            res.updateConfiguration(newConfig, res.getDisplayMetrics());
            Log.w(TAG, "Applied stable-locale resource fallback for package=" + pkg);
        } catch (Throwable t) {
            Log.w(TAG, "Failed to apply stable-locale resource fallback for package=" + pkg, t);
        }
    }

    private void installSafeResourcesForPackageContext(String pkg, Context context) {
        if (TextUtils.isEmpty(pkg) || context == null) {
            return;
        }
        if (!sForcePlainApplicationPackages.contains(pkg)) {
            return;
        }

        try {
            Resources safe = SafeResources.wrap(context.getResources());
            forceResourcesOnContextChain(context, safe);

            Object loadedApk = extractLoadedApk(context);
            if (loadedApk != null) {
                setFieldIfPresent(loadedApk, "mResources", safe);
            }
            Log.w(TAG, "Installed package-root SafeResources for package=" + pkg + " class=" + safe.getClass().getName());
        } catch (Throwable t) {
            Log.w(TAG, "Failed to install package-root SafeResources for package=" + pkg, t);
        }
    }

    private static Object extractLoadedApk(Context context) {
        Class<?> c = context.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField("mPackageInfo");
                f.setAccessible(true);
                return f.get(context);
            } catch (NoSuchFieldException ignored) {
                c = c.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    public Activity newActivity(ClassLoader cl, String className, Intent intent) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        try {
            return super.newActivity(cl, className, intent);
        } catch (ClassNotFoundException e) {
            return mBaseInstrumentation.newActivity(cl, className, intent);
        }
    }
}
