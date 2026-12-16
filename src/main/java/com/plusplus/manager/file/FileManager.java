package com.plusplus.manager.file;

import com.plusplus.api.DataFile;
import org.bukkit.plugin.Plugin;

import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.regex.Pattern;

public final class FileManager {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9._-]+");

    private final Map<Path, DataFile> files = new ConcurrentHashMap<>();
    private final Path folder;
    private final Executor executor;

    public FileManager(Path folder, Executor executor) {
        this.folder = folder;
        this.executor = executor;
    }

    public DataFile get(Plugin plugin, String name) {
        if (!NAME.matcher(name).matches() || name.startsWith(".")) {
            throw new IllegalArgumentException("Bad file name " + name);
        }
        Path path = folder.resolve(plugin.getName()).resolve(name);
        return files.computeIfAbsent(path, key -> new StoredFile(key, executor, files));
    }
}
