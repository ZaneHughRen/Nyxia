package top.niunaijun.blackbox.utils;

import java.io.File;
import java.lang.reflect.Field;

import top.niunaijun.blackbox.app.configuration.ClientConfiguration;

// Standalone JVM regression test. Run with android.jar on the classpath (its stubs throw),
// proving diagnostics failures still delegate once and no real process is killed or network hit.
public final class CrashHandlerChainTest {
    public static void main(String[] args) throws Exception {
        ClientConfiguration config = new ClientConfiguration() {
            @Override
            public String getHostPackageName() {
                return "dev.nyxia.app";
            }
        };
        if (config.getLogSenderChatId() != null) {
            throw new AssertionError("default crash log upload recipient must be empty");
        }

        Thread.UncaughtExceptionHandler original = Thread.getDefaultUncaughtExceptionHandler();
        try {
            CountingHandler root = new CountingHandler();
            Thread.setDefaultUncaughtExceptionHandler(root);

            SimpleCrashFix.installGlobalExceptionHandler();
            NativeCrashPrevention.installSignalHandlers();
            CrashMonitor.installGlobalCrashHandlers();
            Thread.UncaughtExceptionHandler installed = Thread.getDefaultUncaughtExceptionHandler();

            // Re-installing must not wrap the chain a second time.
            CrashMonitor.installGlobalCrashHandlers();
            NativeCrashPrevention.installSignalHandlers();
            SimpleCrashFix.installGlobalExceptionHandler();
            if (Thread.getDefaultUncaughtExceptionHandler() != installed) {
                throw new AssertionError("Repeated install replaced the handler chain");
            }

            Field envField = CrashMonitor.class.getDeclaredField("sEnvironment");
            envField.setAccessible(true);
            Object defaultEnv = envField.get(null);
            final int[] terminations = {0};
            final String[] guestTerminationArgs = new String[2];
            envField.set(null, new CrashMonitor.CrashEnvironment() {
                private String seenPackage;
                private String seenHost;

                @Override
                public String currentPackageName() {
                    seenPackage = "guest.pkg";
                    return seenPackage;
                }

                @Override
                public String hostPackageName() {
                    seenHost = "dev.nyxia.app";
                    return seenHost;
                }

                @Override
                public File crashLogDir() {
                    return null;
                }

                @Override
                public void terminateGuestProcess() {
                    terminations[0]++;
                    guestTerminationArgs[0] = seenPackage;
                    guestTerminationArgs[1] = seenHost;
                }
            });

            Thread thread = Thread.currentThread();
            installed.uncaughtException(thread, new RuntimeException("Context"));
            if (root.calls != 1) {
                throw new AssertionError("guest crash delegated " + root.calls + " times");
            }
            if (terminations[0] != 1) {
                throw new AssertionError("guest termination ran " + terminations[0] + " times");
            }
            if (!"guest.pkg".equals(guestTerminationArgs[0])
                    || !"dev.nyxia.app".equals(guestTerminationArgs[1])) {
                throw new AssertionError("guest termination used unexpected arguments: "
                        + guestTerminationArgs[0] + " / " + guestTerminationArgs[1]);
            }

            final String[] hostSeen = new String[2];
            envField.set(null, new CrashMonitor.CrashEnvironment() {
                @Override
                public String currentPackageName() {
                    hostSeen[0] = "dev.nyxia.app";
                    return hostSeen[0];
                }

                @Override
                public String hostPackageName() {
                    hostSeen[1] = "dev.nyxia.app";
                    return hostSeen[1];
                }

                @Override
                public File crashLogDir() {
                    return null;
                }

                @Override
                public void terminateGuestProcess() {
                    terminations[0]++;
                }
            });
            installed.uncaughtException(thread, new IllegalStateException("plain crash"));
            if (root.calls != 2) {
                throw new AssertionError("host crash delegated " + (root.calls - 1) + " times");
            }
            if (terminations[0] != 1) {
                throw new AssertionError("host crash must not terminate guest process");
            }
            if (!"dev.nyxia.app".equals(hostSeen[0]) || !"dev.nyxia.app".equals(hostSeen[1])) {
                throw new AssertionError("host check used unexpected arguments: "
                        + hostSeen[0] + " / " + hostSeen[1]);
            }

            // Default environment in a host process: Android stubs make diagnostics throw,
            // so delegation must still happen exactly once.
            envField.set(null, defaultEnv);
            installed.uncaughtException(thread, new RuntimeException("Context"));
            if (root.calls != 3) {
                throw new AssertionError("default-env host crash delegated " + (root.calls - 2) + " times");
            }
            if (terminations[0] != 1) {
                throw new AssertionError("default-env host crash terminated guest process");
            }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original);
        }
        System.out.println("PASS crash handler chain delegates once without upload or process kill");
    }

    private static final class CountingHandler implements Thread.UncaughtExceptionHandler {
        int calls;

        @Override
        public void uncaughtException(Thread thread, Throwable throwable) {
            calls++;
            throw new RuntimeException("previous handler failure");
        }
    }
}
