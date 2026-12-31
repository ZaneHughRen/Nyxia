package top.niunaijun.blackbox.files;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import top.niunaijun.blackbox.files.SpaceFileStore.Category;
import top.niunaijun.blackbox.files.SpaceFileStore.Entry;
import top.niunaijun.blackbox.files.SpaceFileStore.SortOrder;

public final class SpaceFileStoreTest {
    private interface Operation {
        void run() throws IOException;
    }

    private static void reject(Operation operation) throws IOException {
        try {
            operation.run();
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("Expected IOException");
    }

    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws IOException {
        Path temp = Files.createTempDirectory("nyxia-space-").toRealPath();
        try {
            SpaceFileStore store = new SpaceFileStore(temp.resolve("space").toFile());
            Path root = store.root().toPath();
            check(store.resolve("").equals(store.root()), "root");
            check(store.listDirectory("missing").isEmpty(), "missing folder");
            String[] paths = {"z.JPG", "B/dOwNlOaDs/nested/c.mkv", "a/Download/b.flac", "A.docx", "z.7z", "d.xapk", "download", ".secret", ".private/h.jpg", "Android/data/pkg/a.apk", "B/.tmp"};
            for (int i = 0; i < paths.length; i++) {
                Path path = root.resolve(paths[i]);
                Files.createDirectories(path.getParent());
                Files.write(path, new byte[i == 0 ? 100 : i]);
                check(path.toFile().setLastModified(1700000000000L + i * 5000L), "timestamp");
            }
            List<Entry> items = store.listDirectory("");
            check(items.size() == 7 && items.get(0).directory && items.get(0).name.equals("a")
                    && items.get(1).name.equals("B") && items.get(2).name.equals("A.docx"), "listing");
            for (Category category : Category.values()) {
                int expected = category == Category.ALL ? 7 : category == Category.DOWNLOADS ? 2 : 1;
                check(store.query(category, "  ", SortOrder.NAME, 0).size() == expected, category.name());
            }
            check(store.query(Category.ALL, "DoWnLoAdS/NEST", SortOrder.NAME, 1).get(0).relativePath.equals(paths[1]), "path search");
            String[] first = {"download", "A.docx", "z.JPG"};
            for (SortOrder order : SortOrder.values()) {
                List<Entry> result = store.query(Category.ALL, null, order, 2);
                check(result.size() == 2 && result.get(0).name.equals(first[order.ordinal()]), order.name());
            }
            check(SpaceFileStore.mimeType("unknown.zzzzzzz").equals("application/octet-stream"), "unknown type");
            for (String path : new String[]{"..", "a/../B", "/tmp", "a\0b", "a\\..\\B", "C:/tmp", ".private", "Android/data", "a//b"}) {
                reject(() -> store.resolve(path));
            }
            reject(() -> store.delete(""));
            reject(() -> store.delete("."));
            reject(() -> store.copyTo("Android/data/pkg/a.apk", new ByteArrayOutputStream()));
            System.out.println("PASS listing, categories, search, sorting, path isolation");

            byte[] bytes = new byte[100003];
            Arrays.fill(bytes, (byte) 42);
            ByteArrayInputStream input = new ByteArrayInputStream(bytes) {
                @Override public void close() { throw new AssertionError("closed input"); }
            };
            ByteArrayOutputStream output = new ByteArrayOutputStream() {
                @Override public void close() { throw new AssertionError("closed output"); }
            };
            File sanitized = store.importFile("in/sub", "../.bad\\na\0me:*.txt", input);
            check(sanitized.getParentFile().equals(store.resolve("in/sub")) && !sanitized.isHidden()
                    && !sanitized.getName().matches(".*[\\\\:*\\p{Cc}].*"), "sanitize");
            store.copyTo("in/sub/" + sanitized.getName(), output);
            check(Arrays.equals(output.toByteArray(), bytes), "stream copy");
            File duplicate = store.importFile("in/sub", sanitized.getName(), input);
            check(duplicate.getName().equals(sanitized.getName().replace(".txt", " (1).txt"))
                    && sanitized.length() == bytes.length && duplicate.length() == 0, "collision");
            check(store.importFile("in", " ... ", input).getName().equals("file"), "empty name");
            reject(() -> store.importFile("in", "partial", new InputStream() {
                @Override public int read() throws IOException { throw new IOException("interrupted"); }
            }));
            check(store.resolve("in").list().length == 2, "temp cleanup");
            reject(() -> store.delete("in"));
            check(sanitized.isFile(), "directory contents intact");
            store.delete("in/sub/" + duplicate.getName());
            check(!duplicate.exists() && sanitized.isFile(), "delete only selected file");
            for (File file : new File[]{sanitized, store.resolve("in/file")}) Files.delete(file.toPath());
            Files.delete(root.resolve("in/sub"));
            Files.delete(root.resolve("in"));
            System.out.println("PASS streaming, names, collisions, failure cleanup, file-only deletion");

            SpaceFileStore cleanup = new SpaceFileStore(temp.resolve("cleanup").toFile());
            reject(() -> cleanup.importFile("new/sub", "partial", new InputStream() {
                @Override public int read() throws IOException { throw new IOException("interrupted"); }
            }));
            check(!cleanup.root().toPath().resolve("new").toFile().exists(), "created folder rollback");
            File kept = cleanup.importFile("fresh/dir", "keep.txt", new ByteArrayInputStream(bytes));
            check(kept.isFile() && kept.length() == bytes.length, "created folders kept on success");
            System.out.println("PASS failed import removes created folders");

            Path outside = Files.createDirectory(temp.resolve("outside"));
            Files.write(outside.resolve("keep"), bytes);
            try {
                Files.createSymbolicLink(root.resolve("link"), outside);
            } catch (UnsupportedOperationException | IOException unavailable) {
                System.out.println("SKIP symlinks: " + unavailable);
            }
            if (Files.isSymbolicLink(root.resolve("link"))) {
                Files.createSymbolicLink(root.resolve("loop"), root);
                Files.createSymbolicLink(root.resolve("inner"), root.resolve("a"));
                Files.createSymbolicLink(root.resolve("broken"), outside.resolve("absent"));
                for (String path : new String[]{"link", "loop", "inner", "broken"}) reject(() -> store.resolve(path));
                reject(() -> store.ensureDirectory("link/new"));
                reject(() -> store.copyTo("link/keep", output));
                reject(() -> store.delete("link/keep"));
                reject(() -> store.importFile("link", "bad", input));
                check(store.listDirectory("").size() == 7 && store.query(Category.ALL, "", SortOrder.NAME, 0).size() == 7, "skip links");
                check(store.importFile("", "broken", input).getName().equals("broken (1)"), "link collision");
                Files.createSymbolicLink(store.ensureDirectory("tree").toPath().resolve("alias"), outside);
                reject(() -> store.delete("tree"));
                check(Arrays.equals(bytes, Files.readAllBytes(outside.resolve("keep"))) && outside.toFile().list().length == 1, "outside intact");
                System.out.println("PASS symlink isolation and cycles");
            }
            SpaceFileStore partial = new SpaceFileStore(temp.resolve("partial").toFile());
            Path partialRoot = partial.root().toPath();
            Files.write(partialRoot.resolve("visible.txt"), bytes);
            Path locked = Files.createDirectory(partialRoot.resolve("locked"));
            Files.write(locked.resolve("hidden.txt"), bytes);
            boolean lockedOut = locked.toFile().setReadable(false, false) && locked.toFile().listFiles() == null;
            try {
                if (lockedOut) {
                    check(partial.query(Category.ALL, "", SortOrder.NAME, 0).size() == 1, "skip unreadable folder");
                    check(partial.query(Category.ALL, "hidden", SortOrder.NAME, 0).isEmpty(), "unreadable contents hidden");
                    reject(() -> partial.listDirectory("locked"));
                    System.out.println("PASS unreadable subdirectory does not fail scan");
                } else {
                    System.out.println("SKIP unreadable subdirectory: permissions did not block listing");
                }
            } finally {
                locked.toFile().setReadable(true, false);
            }
            String qq = "com.tencent.mobileqq";
            String wechat = "com.tencent.mm";
            String receive = "Android/data/" + qq + "/files/Tencent/QQfile_recv/report.pdf";
            Files.createDirectories(root.resolve(receive).getParent());
            Files.write(root.resolve(receive), bytes);
            Path privateFile = root.resolve("Android/data/" + qq + "/files/session.txt");
            Files.write(privateFile, bytes);
            reject(() -> store.resolve(root.relativize(privateFile).toString()));
            reject(() -> store.resolve("Android/data/" + qq + "/files/Download/../session.txt"));
            check(store.query(Category.DOWNLOADS, "report", SortOrder.NAME, 0).size() == 1, "QQ download found");
            check(store.query(Category.ALL, "session", SortOrder.NAME, 0).isEmpty(), "no private sibling");
            check(SpaceFileStore.relatesToApp(receive, qq) && !SpaceFileStore.relatesToApp(receive, wechat), "package scope");
            check(SpaceFileStore.relatesToApp("Tencent/MicroMsg/Download/f.txt", wechat)
                    && !SpaceFileStore.relatesToApp("Tencent/MicroMsg/Download/f.txt", qq), "vendor is not app");
            SpaceFileStore second = new SpaceFileStore(temp.resolve("second").toFile());
            check(second.query(Category.ALL, "", SortOrder.NAME, 0).isEmpty(), "space isolation");
            System.out.println("PASS app downloads, private siblings, app matching and space isolation");
            Path level = root;
            for (int i = 0; i < 12; i++) level = Files.createDirectory(level.resolve("depth"));
            Files.createFile(level.resolve("boundary"));
            Files.createFile(Files.createDirectory(level.resolve("deep")).resolve("boundary"));
            check(store.query(Category.ALL, "boundary", SortOrder.NAME, -1).size() == 1, "depth");
            SpaceFileStore large = new SpaceFileStore(temp.resolve("large").toFile());
            for (int i = 0; i < 5001; i++) Files.createFile(large.root().toPath().resolve("item" + i));
            check(large.query(Category.ALL, "", SortOrder.SIZE, 9999).size() == 5000, "file limit");
            System.out.println("PASS depth 12 and file cap 5000");
        } finally {
            try (Stream<Path> paths = Files.walk(temp)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toArray(Path[]::new)) Files.delete(path);
            }
        }
    }
}
