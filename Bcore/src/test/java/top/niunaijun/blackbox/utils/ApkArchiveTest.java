package top.niunaijun.blackbox.utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

// Standalone JVM regression test, no Android runtime required.
public final class ApkArchiveTest {
    public static void main(String[] args) throws IOException {
        check(false, "plain.apk", "AndroidManifest.xml", "classes.dex");
        check(false, "base.apk", "assets/NowPluginManager.apk", "assets/other.apk", "AndroidManifest.xml");
        check(false, "staged.apks", "AndroidManifest.xml", "assets/base.apk", "assets/config.en.apk");
        check(true, "bundle.apks", "base.apk", "split_config.en.apk");
        check(true, "single.apks", "universal.apk");
        check(true, "staged.apk", "toc.pb", "splits/base-master.apk", "splits/base-en.apk");
        check(false, "single.apk", "assets/plugin.apk");
        File corrupt = File.createTempFile("truncated-", ".apks");
        corrupt.deleteOnExit();
        if (ApkArchive.isApksBundle(corrupt)) throw new AssertionError("Invalid ZIP treated as APKS");
    }

    private static void check(boolean expected, String name, String... entries) throws IOException {
        File archive = File.createTempFile("test-", name);
        archive.deleteOnExit();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(archive))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                zip.closeEntry();
            }
        }
        if (ApkArchive.isApksBundle(archive) != expected) {
            throw new AssertionError(name + ": expected isApksBundle=" + expected);
        }
    }
}
