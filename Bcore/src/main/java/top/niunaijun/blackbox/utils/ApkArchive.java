package top.niunaijun.blackbox.utils;

import java.io.File;
import java.io.IOException;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ApkArchive {
    private ApkArchive() {}

    public static boolean isApksBundle(File file) {
        try (ZipFile zip = new ZipFile(file)) {
            // A standalone APK may contain plugin APKs, even before its own manifest.
            if (zip.getEntry("AndroidManifest.xml") != null) return false;
            if (file.getName().toLowerCase(Locale.ROOT).endsWith(".apks")) return true;

            // Document providers can drop the bundle extension when staging a URI.
            Enumeration<? extends ZipEntry> entries = zip.entries();
            int apkCount = 0;
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (!entry.isDirectory() && entry.getName().toLowerCase(Locale.ROOT).endsWith(".apk")) {
                    if (++apkCount >= 2) return true;
                }
            }
        } catch (IOException ignored) {
            // Let the package parser report an unreadable archive.
        }
        return false;
    }
}
