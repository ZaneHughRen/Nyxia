package top.niunaijun.blackbox.files;

import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLConnection;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import top.niunaijun.blackbox.core.env.BEnvironment;

public final class SpaceFileStore {
    private static final int MAX_DEPTH = 12;
    private static final int MAX_FILES = 5000;
    private static final boolean ANDROID = "Dalvik".equals(System.getProperty("java.vm.name"));
    private final File root;

    public enum Category { ALL, DOWNLOADS, IMAGES, VIDEOS, AUDIO, DOCUMENTS, ARCHIVES, APKS }
    public enum SortOrder { RECENT, NAME, SIZE }

    public static final class Entry {
        public final String relativePath;
        public final String name;
        public final String mimeType;
        public final long size;
        public final long modified;
        public final boolean directory;

        private Entry(File file, String path) {
            relativePath = path;
            name = file.getName();
            directory = file.isDirectory();
            mimeType = directory ? "inode/directory" : SpaceFileStore.mimeType(name);
            size = directory ? 0 : file.length();
            modified = file.lastModified();
        }
    }

    public SpaceFileStore(File root) throws IOException {
        this.root = root.getAbsoluteFile();
        if (this.root.getParentFile() == null) throw new IOException("Invalid space root");
        checkPath(this.root);
        if (!this.root.isDirectory() && !this.root.mkdirs() && !this.root.isDirectory()) {
            throw new IOException("Cannot create space root");
        }
        checkPath(this.root);
    }

    public static SpaceFileStore forUser(int userId) throws IOException {
        if (userId < 0) throw new IOException("Invalid space");
        File dir = BEnvironment.getExternalUserDir(userId);
        if (!dir.isAbsolute()) throw new IOException("External storage unavailable");
        return new SpaceFileStore(dir);
    }

    public File root() {
        return root;
    }

    private static boolean isLink(File file) throws IOException {
        if (!ANDROID) return Files.isSymbolicLink(file.toPath());
        try {
            return OsConstants.S_ISLNK(Os.lstat(file.getPath()).st_mode);
        } catch (ErrnoException e) {
            if (e.errno == OsConstants.ENOENT) return false;
            throw new IOException(e);
        }
    }

    // Check each component before descending, including dangling and in-space links.
    private static void checkPath(File file) throws IOException {
        if (isLink(file) || !file.equals(file.getCanonicalFile())) {
            throw new IOException("Unsafe space path");
        }
    }

    private boolean allowed(File parent, String name) {
        return !name.isEmpty() && !name.startsWith(".") && name.indexOf('\0') < 0
                && name.indexOf('\\') < 0 && name.indexOf('/') < 0
                && !(parent.equals(root) && name.equalsIgnoreCase("Android"));
    }

    // Only user-facing download folders in app-specific external storage are indexed.
    private static final String[] DOWNLOAD_DIRS = {"Download", "Downloads", "Tencent/QQfile_recv", "Tencent/MicroMsg/Download"};

    private static boolean isAppDownload(String path) {
        String[] parts = path.split("/", 5);
        if (parts.length != 5 || !parts[0].equals("Android") || !parts[1].equals("data")
                || !parts[2].matches("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)+") || !parts[3].equals("files")) return false;
        for (String name : DOWNLOAD_DIRS) {
            if (parts[4].equals(name) || parts[4].startsWith(name + "/")) return true;
        }
        return false;
    }

    public File resolve(String relativePath) throws IOException {
        checkPath(root);
        File current = root;
        if (relativePath.isEmpty()) return current;
        if (relativePath.matches("^[A-Za-z]:/.*")) throw new IOException("Absolute path");
        for (String part : relativePath.split("/", -1)) {
            if (!allowed(current, part) && !(current.equals(root) && isAppDownload(relativePath))) {
                throw new IOException("Invalid space path");
            }
            current = new File(current, part);
            checkPath(current);
        }
        return current;
    }

    public File ensureDirectory(String relativeDir) throws IOException {
        File dir = resolve(relativeDir);
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) {
            throw new IOException("Cannot create directory");
        }
        return resolve(relativeDir);
    }

    /** Missing directories are empty. Existing non-directories and unreadable directories fail. */
    public List<Entry> listDirectory(String relativeDir) throws IOException {
        File dir = resolve(relativeDir);
        List<Entry> entries = new ArrayList<>();
        if (!dir.exists()) return entries;
        scan(dir, relativeDir, 0, false, entries);
        Collections.sort(entries, (a, b) -> a.directory == b.directory ? byName(a, b) : a.directory ? -1 : 1);
        return entries;
    }

    private void scan(File dir, String path, int depth, boolean recursive, List<Entry> entries) throws IOException {
        checkPath(dir);
        File[] children = dir.listFiles();
        if (children == null) throw new IOException("Cannot list directory");
        for (File child : children) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            if (recursive && entries.size() >= MAX_FILES) break;
            String name = child.getName();
            if (!allowed(dir, name)) continue;
            try {
                checkPath(child);
            } catch (IOException unsafe) {
                continue;
            }
            String relative = path.isEmpty() ? name : path + "/" + name;
            if (recursive && child.isDirectory()) {
                if (depth < MAX_DEPTH) {
                    try {
                        scan(child, relative, depth + 1, true, entries);
                    } catch (java.io.InterruptedIOException interrupted) {
                        throw interrupted;
                    } catch (IOException ignored) {
                        // A directory may disappear or be unreadable while we scan.
                    }
                }
            } else if (child.isDirectory() || child.isFile()) {
                entries.add(new Entry(child, relative));
            }
        }
    }

    private static int byName(Entry a, Entry b) {
        int comparison = a.name.compareToIgnoreCase(b.name);
        return comparison != 0 ? comparison : a.relativePath.compareTo(b.relativePath);
    }

    private void scanAppDownloads(List<Entry> files) throws IOException {
        File data = new File(root, "Android/data");
        if (!data.isDirectory() || !data.equals(data.getCanonicalFile())) return;
        String[] packages = data.list();
        if (packages == null) return;
        for (String pkg : packages) {
            for (String name : DOWNLOAD_DIRS) {
                if (files.size() >= MAX_FILES || Thread.currentThread().isInterrupted()) return;
                String path = "Android/data/" + pkg + "/files/" + name;
                if (!new File(root, path).isDirectory()) continue;
                try {
                    scan(resolve(path), path, 0, true, files);
                } catch (IOException ignored) {
                    // An app may have removed its directory while we enumerated it.
                }
            }
        }
    }

    public static boolean relatesToApp(String path, String packageName) {
        String lower = path.toLowerCase(Locale.ROOT);
        String pkg = packageName.toLowerCase(Locale.ROOT);
        if (lower.startsWith("android/data/")) return lower.startsWith("android/data/" + pkg + "/");
        String leaf = pkg.substring(pkg.lastIndexOf('.') + 1);
        for (String part : lower.split("/")) {
            if (part.equals(pkg) || part.startsWith(pkg + "_")) return true;
            if (pkg.equals("com.tencent.mobileqq") && (part.equals("qq") || part.equals("qqfile_recv"))) return true;
            if (pkg.equals("com.tencent.mm") && (part.equals("micromsg") || part.equals("wechat") || part.equals("weixin"))) return true;
            if (leaf.length() >= 3 && !leaf.equals("app") && !leaf.equals("android") && part.equals(leaf)) return true;
        }
        return false;
    }

    /** Scan at most 5000 files before filtering. Nonpositive limits return all matches within that scan. */
    public List<Entry> query(Category category, String search, SortOrder order, int limit) throws IOException {
        List<Entry> files = new ArrayList<>();
        scanAppDownloads(files);
        scan(root, "", 0, true, files);
        String term = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        List<Entry> matches = new ArrayList<>();
        for (Entry entry : files) {
            if (entry.relativePath.toLowerCase(Locale.ROOT).contains(term) && matches(entry, category)) {
                matches.add(entry);
            }
        }
        Comparator<Entry> comparator = (a, b) -> {
            int result = order == SortOrder.SIZE ? Long.compare(b.size, a.size)
                    : order == SortOrder.RECENT ? Long.compare(b.modified, a.modified) : 0;
            return result == 0 ? byName(a, b) : result;
        };
        Collections.sort(matches, comparator);
        if (limit > 0 && matches.size() > limit) matches.subList(limit, matches.size()).clear();
        return matches;
    }

    private static boolean matches(Entry entry, Category category) {
        String ext = extension(entry.name);
        switch (category) {
            case DOWNLOADS:
                String[] parts = entry.relativePath.split("/");
                for (int i = 0; i < parts.length - 1; i++) {
                    if (parts[i].equalsIgnoreCase("download") || parts[i].equalsIgnoreCase("downloads")
                            || parts[i].equalsIgnoreCase("QQfile_recv")) return true;
                }
                return false;
            case IMAGES: return entry.mimeType.startsWith("image/");
            case VIDEOS: return entry.mimeType.startsWith("video/");
            case AUDIO: return entry.mimeType.startsWith("audio/");
            case DOCUMENTS: return entry.mimeType.startsWith("text/") || ext.matches("pdf|docx?|xlsx?|pptx?|txt|md|csv|rtf|epub");
            case ARCHIVES: return ext.matches("zip|rar|7z|tar|gz|bz2|xz");
            case APKS: return ext.matches("apk|apks|xapk");
            default: return true;
        }
    }

    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    public static String mimeType(String fileName) {
        String ext = extension(fileName);
        switch (ext) {
            case "jpg": case "jpeg": return "image/jpeg";
            case "png": case "gif": case "webp": case "bmp": case "heic": case "heif": return "image/" + ext;
            case "mp4": case "webm": return "video/" + ext;
            case "mkv": return "video/x-matroska";
            case "mov": return "video/quicktime";
            case "avi": return "video/x-msvideo";
            case "3gp": return "video/3gpp";
            case "mp3": return "audio/mpeg";
            case "m4a": return "audio/mp4";
            case "flac": case "wav": case "aac": case "ogg": return "audio/" + ext;
            case "txt": return "text/plain";
            case "md": return "text/markdown";
            case "csv": return "text/csv";
            case "pdf": case "rtf": case "zip": return "application/" + ext;
            case "epub": return "application/epub+zip";
            case "doc": return "application/msword";
            case "xls": return "application/vnd.ms-excel";
            case "ppt": return "application/vnd.ms-powerpoint";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "xlsx": return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case "pptx": return "application/vnd.openxmlformats-officedocument.presentationml.presentation";
            case "rar": return "application/vnd.rar";
            case "7z": return "application/x-7z-compressed";
            case "tar": case "xz": return "application/x-" + ext;
            case "gz": return "application/gzip";
            case "bz2": return "application/x-bzip2";
            case "apk": return "application/vnd.android.package-archive";
            case "apks": case "xapk": return "application/zip";
            default:
                String type = URLConnection.guessContentTypeFromName("file." + ext);
                return type == null ? "application/octet-stream" : type;
        }
    }

    public File importFile(String relativeDir, String displayName, InputStream input) throws IOException {
        File dir = resolve(relativeDir);
        List<File> createdDirs = new ArrayList<>();
        for (File probe = dir; probe != null && !probe.equals(root) && !probe.exists(); probe = probe.getParentFile()) {
            createdDirs.add(probe);
        }
        File temp = null;
        boolean imported = false;
        try {
            dir = ensureDirectory(relativeDir);
            String name = displayName == null ? "" : displayName.replaceAll("[\\p{Cc}/\\\\:*?\"<>|]", "_")
                    .trim().replaceFirst("^[.\\s]+", "");
            if (name.isEmpty()) name = "file";
            if (!allowed(dir, name)) name = "_" + name;
            int dot = name.lastIndexOf('.');
            String base = dot < 0 ? name : name.substring(0, dot);
            String suffix = dot < 0 ? "" : name.substring(dot);
            temp = File.createTempFile(".import-", ".tmp", dir);
            checkPath(temp);
            try (FileOutputStream out = new FileOutputStream(temp)) {
                transfer(input, out);
            }
            resolve(relativeDir);
            checkPath(temp);
            for (int i = 0; ; i++) {
                File target = new File(dir, i == 0 ? name : base + " (" + i + ")" + suffix);
                if (isLink(target)) continue;
                checkPath(target);
                if (!target.createNewFile()) continue;
                if (temp.renameTo(target)) {
                    imported = true;
                    return target;
                }
                target.delete();
                throw new IOException("Cannot finish import");
            }
        } finally {
            try {
                if (temp != null && dir.equals(dir.getCanonicalFile()) && temp.exists()) temp.delete();
            } finally {
                if (!imported) {
                    for (File created : createdDirs) {
                        if (created.isDirectory() && !created.delete()) break;
                    }
                }
            }
        }
    }

    private static void transfer(InputStream input, OutputStream output) throws IOException {
        byte[] buffer = new byte[32768];
        int count;
        while ((count = input.read(buffer)) != -1) {
            if (Thread.currentThread().isInterrupted()) throw new java.io.InterruptedIOException();
            output.write(buffer, 0, count);
        }
    }

    public void copyTo(String relativePath, OutputStream output) throws IOException {
        File source = resolve(relativePath);
        if (!source.isFile()) throw new IOException("Expected a file");
        try (FileInputStream input = new FileInputStream(source)) {
            transfer(input, output);
        }
    }

    public void delete(String relativePath) throws IOException {
        File target = resolve(relativePath);
        if (target.equals(root)) throw new IOException("Cannot delete space root");
        if (!target.isFile() || !target.delete()) throw new IOException("Cannot delete file");
    }
}
