package top.niunaijun.blackbox.utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

// Standalone JVM regression test, no Android runtime required.
public final class AbiUtilsTest {
    public static void main(String[] args) throws IOException {
        File dir = Files.createTempDirectory("nyxia-abi-").toFile();
        try {
            File arm64 = new File(dir, "arm64.apk");
            writeZip(arm64, "lib/arm64-v8a/libdemo.so");
            check(AbiUtils.isSupport(arm64, true), "64-bit APK supported on 64-bit box");
            check(!AbiUtils.isSupport(arm64, false), "64-bit APK rejected on 32-bit box");

            File arm32 = new File(dir, "arm32.apk");
            writeZip(arm32, "lib/armeabi-v7a/libdemo.so");
            check(AbiUtils.isSupport(arm32, false), "32-bit APK supported on 32-bit box");
            check(!AbiUtils.isSupport(arm32, true), "32-bit APK rejected on 64-bit box");

            File noLib = new File(dir, "nolib.apk");
            writeZip(noLib, "classes.dex");
            AbiUtils empty = new AbiUtils(noLib);
            check(empty.isEmptyAib() && AbiUtils.isSupport(noLib, true) && AbiUtils.isSupport(noLib, false),
                    "APK without native libraries supported");

            File reused = new File(dir, "reused.apk");
            writeZip(reused, "lib/armeabi-v7a/libdemo.so");
            check(!AbiUtils.isSupport(reused, true), "stale check before replacement");
            writeZip(reused, "lib/arm64-v8a/libdemo.so");
            check(AbiUtils.isSupport(reused, true) && !AbiUtils.isSupport(reused, false),
                    "same path is re-inspected after replacement");
            System.out.println("PASS ABI detection and path reuse");
        } finally {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) file.delete();
            }
            dir.delete();
        }
    }

    private static void writeZip(File file, String entryName) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.closeEntry();
        }
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
