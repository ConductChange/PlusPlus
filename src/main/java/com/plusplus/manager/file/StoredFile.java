package com.plusplus.manager.file;

import com.plusplus.api.DataFile;
import com.plusplus.util.FileUtil;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

final class StoredFile implements DataFile {

    private final Path path;
    private final Executor files;
    private final Map<Path, DataFile> owner;
    private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

    StoredFile(Path path, Executor files, Map<Path, DataFile> owner) {
        this.path = path;
        this.files = files;
        this.owner = owner;
    }

    @Override
    public String name() {
        return path.getFileName().toString();
    }

    @Override
    public InputStream read() throws IOException {
        CompletableFuture<Void> pending;
        synchronized (this) {
            pending = last;
        }
        try {
            pending.exceptionally(failed -> null).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        }
        try {
            return new BufferedInputStream(Files.newInputStream(path), FileUtil.BUFFER);
        } catch (NoSuchFileException e) {
            return null;
        }
    }

    @Override
    public CompletableFuture<Void> write(Body body) {
        return queue(() -> FileUtil.writeAtomic(path, body));
    }

    @Override
    public CompletableFuture<Void> append(byte[] data) {
        return queue(() -> FileUtil.append(path, data));
    }

    @Override
    public CompletableFuture<Void> delete() {
        CompletableFuture<Void> done = queue(() -> Files.deleteIfExists(path));
        done.thenRun(() -> {
            synchronized (this) {
                if (last == done) {
                    owner.remove(path, this);
                }
            }
        });
        return done;
    }

    private synchronized CompletableFuture<Void> queue(Task task) {
        CompletableFuture<Void> previous = last;
        CompletableFuture<Void> done = new CompletableFuture<>();
        Runnable run = () -> {
            try {
                Files.createDirectories(path.getParent());
                task.run();
                done.complete(null);
            } catch (IOException | RuntimeException | Error e) {
                done.completeExceptionally(e);
            }
        };
        try {
            files.execute(run);
        } catch (RejectedExecutionException e) {
            previous.whenComplete((ignored, error) -> run.run());
        }
        last = done;
        return done;
    }

    private interface Task {

        void run() throws IOException;
    }
}
