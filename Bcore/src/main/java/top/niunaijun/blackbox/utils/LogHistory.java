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
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            synchronized (LogHistory.class) {
                if (current.length() + count > LIMIT) {
                    // Rotation is best-effort: a failed rename must not stop log capture.
                    if (!current.renameTo(previous)) {
                        previous.delete();
                        if (!current.renameTo(previous)) current.delete();
                    }
                }
                // clear() can delete the active file between chunks.
                try (FileOutputStream out = new FileOutputStream(current, true)) {
                    out.write(buffer, 0, count);
                }
            }
        }
    }

    public synchronized static boolean clear(File cache) {
        LogHistory history = new LogHistory(cache);
        boolean currentRemoved = !history.current.exists() || history.current.delete();
        boolean previousRemoved = !history.previous.exists() || history.previous.delete();
        return currentRemoved && previousRemoved;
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
