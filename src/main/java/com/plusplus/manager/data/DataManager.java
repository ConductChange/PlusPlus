package com.plusplus.manager.data;

import com.plusplus.api.PluginData;
import com.plusplus.util.Bytes;
import com.plusplus.util.FileUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class DataManager {

    public static final UUID GLOBAL = new UUID(0L, 0L);

    private static final int FALSE = 0;
    private static final int TRUE = 1;
    private static final int INT = 2;
    private static final int LONG = 3;
    private static final int DOUBLE = 4;
    private static final int STRING = 5;
    private static final int WHOLE_DOUBLE = 6;
    private static final long STALE_MILLIS = 60_000L;
    private static final long TOUCH_MILLIS = 1000L;

    private final Path root;
    private final Path players;
    private final Logger logger;
    private final ExecutorService io;
    private final Executor saves;
    private final Executor sync;
    private final Predicate<UUID> online;
    private final KeyTable keys;
    private final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, Profile> unsaved = new ConcurrentHashMap<>();
    private final ByteArrayOutputStream head = new ByteArrayOutputStream(8);
    private final ByteArrayOutputStream body = new ByteArrayOutputStream(512);

    public DataManager(Path root, Logger logger, ExecutorService io, Executor saves, Executor sync,
            Predicate<UUID> online) throws IOException {
        this.root = root;
        this.players = root.resolve("players");
        this.logger = logger;
        this.io = io;
        this.saves = saves;
        this.sync = sync;
        this.online = online;
        Files.createDirectories(players);
        this.keys = new KeyTable(root.resolve("keys.dat"), logger, saves);
        profiles.put(GLOBAL, read(GLOBAL));
    }

    public PluginData forPlugin(String pluginName) {
        return new PluginStore(this, pluginName);
    }

    public boolean isLoaded(UUID owner) {
        return profiles.containsKey(owner);
    }

    public void acquire(UUID owner) throws IOException {
        if (profiles.computeIfPresent(owner, (id, current) -> touch(current)) != null) {
            return;
        }
        try {
            io.submit(() -> {
                Profile loaded = read(owner);
                profiles.compute(owner, (id, existing) -> touch(existing != null ? existing : loaded));
                return null;
            }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (RejectedExecutionException e) {
            throw new IOException("Shutting down", e);
        }
    }

    public void release(UUID owner) {
        Profile profile = profiles.computeIfPresent(owner, (id, current) -> touch(current));
        if (profile != null) {
            queueSave(owner, profile);
        }
    }

    public void flush() {
        long stale = System.currentTimeMillis() - STALE_MILLIS;
        for (Map.Entry<UUID, Profile> entry : profiles.entrySet()) {
            UUID id = entry.getKey();
            Profile profile = entry.getValue();
            if (!id.equals(GLOBAL) && profile.touched < stale && !online.test(id)) {
                profiles.computeIfPresent(id, (key, current) -> {
                    saves.execute(() -> write(key, current));
                    return current.touched >= stale ? current : null;
                });
            } else {
                queueSave(id, profile);
            }
        }
        unsaved.forEach(this::queueSave);
        keys.flush();
    }

    public void close() {
        profiles.forEach(this::queueSave);
        unsaved.forEach(this::queueSave);
        keys.flush();
    }

    int keyId(String name) {
        return keys.id(name);
    }

    Object get(UUID owner, int key) {
        Profile profile = profiles.get(owner);
        if (profile == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now - profile.touched > TOUCH_MILLIS) {
            profile.touched = now;
        }
        return profile.values.get(key);
    }

    boolean set(UUID owner, int key, Object value) {
        Profile profile = profiles.get(owner);
        if (profile == null) {
            return false;
        }
        Object previous = value == null ? profile.values.remove(key) : profile.values.put(key, value);
        if (value == null ? previous != null : !value.equals(previous)) {
            changed(owner, profile);
        }
        return true;
    }

    boolean update(UUID owner, int key, UnaryOperator<Object> function) {
        Profile profile = profiles.get(owner);
        if (profile == null) {
            return false;
        }
        boolean[] changed = new boolean[1];
        profile.values.compute(key, (id, current) -> {
            Object next = function.apply(current);
            changed[0] = next == null ? current != null : !next.equals(current);
            return next;
        });
        if (changed[0]) {
            changed(owner, profile);
        }
        return true;
    }

    CompletableFuture<Void> load(UUID owner) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        if (profiles.computeIfPresent(owner, (id, current) -> touch(current)) != null) {
            sync.execute(() -> future.complete(null));
            return future;
        }
        try {
            io.execute(() -> {
                try {
                    Profile loaded = read(owner);
                    profiles.compute(owner, (id, existing) -> touch(existing != null ? existing : loaded));
                    sync.execute(() -> future.complete(null));
                } catch (IOException | RuntimeException e) {
                    sync.execute(() -> future.completeExceptionally(e));
                }
            });
        } catch (RejectedExecutionException e) {
            future.completeExceptionally(e);
        }
        return future;
    }

    private void changed(UUID owner, Profile profile) {
        profile.dirty = true;
        profile.touched = System.currentTimeMillis();
        if (profiles.get(owner) != profile) {
            queueSave(owner, profile);
        }
    }

    private static Profile touch(Profile profile) {
        profile.touched = System.currentTimeMillis();
        return profile;
    }

    private void queueSave(UUID id, Profile profile) {
        if (profile.dirty) {
            saves.execute(() -> write(id, profile));
        }
    }

    private Path file(UUID id) {
        return id.equals(GLOBAL) ? root.resolve("global.dat") : players.resolve(id + ".dat");
    }

    private Profile read(UUID id) throws IOException {
        Profile pending = unsaved.remove(id);
        if (pending != null) {
            return pending;
        }
        Profile profile = new Profile();
        Path file = file(id);
        if (!Files.exists(file)) {
            return profile;
        }
        Bytes.Reader reader = new Bytes.Reader(Files.readAllBytes(file));
        try {
            int count = reader.readVarInt();
            for (int i = 0; i < count; i++) {
                int key = reader.readVarInt();
                profile.values.put(key, readValue(reader));
            }
            if (reader.hasMore()) {
                throw new Bytes.CorruptException("Trailing bytes");
            }
        } catch (Bytes.CorruptException e) {
            throw new IOException(file + " is corrupt", e);
        }
        return profile;
    }

    private synchronized void write(UUID id, Profile profile) {
        if (!profile.dirty) {
            return;
        }
        profile.dirty = false;
        try {
            keys.saveIfNeeded();
            head.reset();
            body.reset();
            int count = 0;
            for (Map.Entry<Integer, Object> entry : profile.values.entrySet()) {
                Bytes.writeVarInt(body, entry.getKey());
                writeValue(body, entry.getValue());
                count++;
            }
            Path file = file(id);
            if (count == 0) {
                Files.deleteIfExists(file);
            } else {
                Bytes.writeVarInt(head, count);
                FileUtil.writeAtomic(file, head, body);
            }
            unsaved.remove(id, profile);
        } catch (IOException | RuntimeException e) {
            profile.dirty = true;
            if (profiles.get(id) != profile) {
                unsaved.put(id, profile);
            }
            logger.log(Level.SEVERE, "Save failed for " + id, e);
        }
    }

    private static Object readValue(Bytes.Reader reader) throws Bytes.CorruptException {
        int type = reader.readByte();
        switch (type) {
            case FALSE:
                return Boolean.FALSE;
            case TRUE:
                return Boolean.TRUE;
            case INT:
                return reader.readSignedVarInt();
            case LONG:
                return reader.readSignedVarLong();
            case DOUBLE:
                return Double.longBitsToDouble(reader.readLong());
            case WHOLE_DOUBLE:
                return (double) reader.readSignedVarLong();
            case STRING:
                return reader.readString();
            default:
                throw new Bytes.CorruptException("Unknown type " + type);
        }
    }

    private static void writeValue(ByteArrayOutputStream out, Object value) throws IOException {
        if (value instanceof Boolean) {
            out.write((Boolean) value ? TRUE : FALSE);
        } else if (value instanceof Integer) {
            out.write(INT);
            Bytes.writeSignedVarInt(out, (Integer) value);
        } else if (value instanceof Long) {
            out.write(LONG);
            Bytes.writeSignedVarLong(out, (Long) value);
        } else if (value instanceof Double) {
            writeDouble(out, (Double) value);
        } else {
            out.write(STRING);
            Bytes.writeString(out, (String) value);
        }
    }

    private static void writeDouble(ByteArrayOutputStream out, double value) throws IOException {
        long whole = (long) value;
        boolean negativeZero = Double.doubleToRawLongBits(value) == Long.MIN_VALUE;
        if (whole == value && Math.abs(whole) < 1L << 53 && !negativeZero) {
            out.write(WHOLE_DOUBLE);
            Bytes.writeSignedVarLong(out, whole);
        } else {
            out.write(DOUBLE);
            Bytes.writeLong(out, Double.doubleToRawLongBits(value));
        }
    }
}
