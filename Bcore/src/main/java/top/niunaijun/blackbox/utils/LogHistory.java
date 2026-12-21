package top.niunaijun.blackbox.utils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public final class LogHistory {
    private static final int LIMIT = 2 * 1024 * 1024;
    private final File current;
    private final File previous;

    public LogHistory(File cache) {
        current = new File(cache, "nyxia-current.log");
        previous = new File(cache, "nyxia-previous.log");
    }

    public void record(InputStream input) throws IOException {
        synchronized (LogHistory.class) {
            byte[] buffer = new byte[8192];
            FileOutputStream out = new FileOutputStream(current, true);
            try {
                long size = current.length();
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (size + count > LIMIT) {
                        out.close();
                        if (!current.renameTo(previous)) throw new IOException("Cannot rotate log history");
                        out = new FileOutputStream(current);
                        size = 0;
                    }
                    out.write(buffer, 0, count);
                    size += count;
                }
            } finally {
                out.close();
            }
        }
    }

    public synchronized static boolean clear(File cache) {
        LogHistory history = new LogHistory(cache);
        return !history.current.exists() || history.current.delete()
                ? (!history.previous.exists() || history.previous.delete())
                : false;
    }

    public synchronized static long copyTo(File cache, OutputStream output) throws IOException {
        LogHistory history = new LogHistory(cache);
        byte[] buffer = new byte[8192];
        long total = 0;
        for (File file : new File[]{history.previous, history.current}) {
            if (!file.isFile()) continue;
            try (FileInputStream in = new FileInputStream(file)) {
                int count;
                while ((count = in.read(buffer)) != -1) {
                    output.write(buffer, 0, count);
                    total += count;
                }
            }
        }
        return total;
    }
}
