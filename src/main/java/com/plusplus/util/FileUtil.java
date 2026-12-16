package com.plusplus.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;

public final class FileUtil {

    private FileUtil() {
    }

    public static void writeAtomic(Path file, byte[] data) throws IOException {
        writeAtomic(file, out -> out.write(data));
    }

    public static void writeAtomic(Path file, ByteArrayOutputStream... parts) throws IOException {
        writeAtomic(file, out -> {
            for (ByteArrayOutputStream part : parts) {
                part.writeTo(out);
            }
        });
    }

    private static void writeAtomic(Path file, Body body) throws IOException {
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (FileChannel channel = FileChannel.open(tmp, StandardOpenOption.CREATE,
                StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            body.writeTo(Channels.newOutputStream(channel));
            channel.force(false);
        }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private interface Body {

        void writeTo(OutputStream out) throws IOException;
    }
}
