package com.plusplus.manager.data;

import com.plusplus.util.Bytes;
import com.plusplus.util.FileUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

final class KeyTable {

    private final Path file;
    private final Path backup;
    private final Logger logger;
    private final Executor io;
    private final Map<String, Integer> ids = new HashMap<>();
    private final List<String> names = new ArrayList<>();
    private int saved;
    private boolean saveQueued;

    KeyTable(Path file, Logger logger, Executor io) throws IOException {
        this.file = file;
        this.backup = file.resolveSibling(file.getFileName() + ".bak");
        this.logger = logger;
        this.io = io;
        if (Files.exists(file)) {
            if (loadMain()) {
                return;
            }
        } else if (Files.exists(backup)) {
            logger.severe(file.getFileName() + " is missing, using " + backup.getFileName());
        } else {
            return;
        }
        recover();
    }

    private boolean loadMain() throws IOException {
        try {
            load(file);
        } catch (Bytes.CorruptException e) {
            if (!Files.exists(backup)) {
                throw new IOException(file.getFileName() + " is corrupt and has no backup", e);
            }
            logger.severe(file.getFileName() + " is corrupt, using " + backup.getFileName());
            return false;
        }
        saved = names.size();
        if (!Files.exists(backup)) {
            Files.copy(file, backup);
        }
        return true;
    }

    private void recover() throws IOException {
        ids.clear();
        names.clear();
        load(backup);
        if (Files.exists(file)) {
            Files.move(file, file.resolveSibling(file.getFileName() + ".corrupt"), StandardCopyOption.REPLACE_EXISTING);
        }
        write(encode());
        saved = names.size();
    }

    synchronized int id(String name) {
        Integer id = ids.get(name);
        if (id != null) {
            return id;
        }
        int next = names.size();
        names.add(name);
        ids.put(name, next);
        flush();
        return next;
    }

    synchronized void flush() {
        if (saved != names.size() && !saveQueued) {
            saveQueued = true;
            io.execute(this::trySave);
        }
    }

    void saveIfNeeded() throws IOException {
        ByteArrayOutputStream out;
        int size;
        synchronized (this) {
            saveQueued = false;
            size = names.size();
            if (saved == size) {
                return;
            }
            out = encode();
        }
        write(out);
        synchronized (this) {
            saved = Math.max(saved, size);
        }
    }

    private void load(Path source) throws IOException {
        Bytes.Reader reader = new Bytes.Reader(Files.readAllBytes(source));
        int count = reader.readVarInt();
        for (int i = 0; i < count; i++) {
            String name = reader.readString();
            ids.put(name, names.size());
            names.add(name);
        }
        if (reader.hasMore()) {
            throw new Bytes.CorruptException("Trailing bytes in " + source.getFileName());
        }
    }

    private void trySave() {
        try {
            saveIfNeeded();
        } catch (IOException e) {
            logger.log(Level.SEVERE, "Failed to save " + file.getFileName(), e);
        }
    }

    private ByteArrayOutputStream encode() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(names.size() * 16 + 4);
        Bytes.writeVarInt(out, names.size());
        for (String name : names) {
            Bytes.writeString(out, name);
        }
        return out;
    }

    private void write(ByteArrayOutputStream out) throws IOException {
        FileUtil.writeAtomic(backup, out);
        FileUtil.writeAtomic(file, out);
    }
}
