package top.niunaijun.blackbox.utils;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Arrays;

// Standalone JVM regression test, no Android runtime required.
public final class BzFileUtilsTest {
    public static void main(String[] args) throws IOException {
        File dir = Files.createTempDirectory("nyxia-write-").toFile();
        try {
            File target = new File(dir, "target.bin");
            byte[] data = {1, 2, 3, 4, 5};
            BzFileUtils.writeToFile(new java.io.ByteArrayInputStream(data), target);
            if (!Arrays.equals(data, Files.readAllBytes(target.toPath()))) {
                throw new AssertionError("Normal write mismatch");
            }

            File empty = new File(dir, "empty.bin");
            BzFileUtils.writeToFile(new java.io.ByteArrayInputStream(new byte[0]), empty);
            if (empty.length() != 0) throw new AssertionError("Empty write should stay empty");

            File partial = new File(dir, "partial.bin");
            try {
                BzFileUtils.writeToFile(new FailingInputStream(), partial);
                throw new AssertionError("writeToFile swallowed input failure");
            } catch (IOException expected) {
                if (partial.length() != 3) throw new AssertionError("Partial output length");
            }
            System.out.println("PASS writeToFile propagates stream failures");
        } finally {
            File[] files = dir.listFiles();
            if (files != null) {
                for (File file : files) file.delete();
            }
            dir.delete();
        }
    }

    private static final class FailingInputStream extends InputStream {
        private int sent;

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            int count = read(one, 0, 1);
            return count < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (sent < 3) {
                int count = Math.min(length, 3 - sent);
                for (int i = 0; i < count; i++) buffer[offset + i] = (byte) (sent + i);
                sent += count;
                return count;
            }
            throw new IOException("simulated read failure");
        }
    }
}
