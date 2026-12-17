package com.plusplus.manager.config;

import com.plusplus.api.Config;
import com.plusplus.util.FileUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.logging.Level;

final class ConfigFile implements Config {

    private final Plugin plugin;
    private final String name;
    private final File file;
    private final Executor io;
    private YamlConfiguration yaml;
    private boolean broken;
    private volatile long version;
    private volatile Snapshot snapshot;

    ConfigFile(Plugin plugin, String name, Executor io) {
        this.plugin = plugin;
        this.name = name;
        this.file = new File(plugin.getDataFolder(), name);
        this.io = io;
        reload();
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public synchronized boolean reload() {
        YamlConfiguration defaults = bundledDefaults();
        if (!file.exists() && defaults != null) {
            plugin.saveResource(name, false);
        }
        YamlConfiguration loaded = new YamlConfiguration();
        boolean failed = false;
        try {
            if (file.exists()) {
                loaded.load(file);
            }
        } catch (IOException | InvalidConfigurationException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load " + name, e);
            if (yaml != null) {
                return false;
            }
            loaded = new YamlConfiguration();
            failed = true;
        }
        if (defaults != null) {
            loaded.setDefaults(defaults);
            loaded.options().copyDefaults(true);
        }
        version++;
        yaml = loaded;
        broken = failed;
        snapshot = new Snapshot(loaded);
        return !failed;
    }

    @Override
    public synchronized void set(String path, Object value) {
        yaml.set(path, value);
        Snapshot current = snapshot;
        boolean leaf = value instanceof String || value instanceof Number || value instanceof Boolean;
        if (current != null && leaf && current.values.containsKey(path) && !current.lists.containsKey(path)) {
            current.values.put(path, value);
        } else {
            snapshot = null;
        }
    }

    @Override
    public void save() {
        String text;
        long current;
        synchronized (this) {
            if (broken) {
                plugin.getLogger().warning(name + " didn't load, not saving it");
                return;
            }
            text = yaml.saveToString();
            current = ++version;
        }
        io.execute(() -> write(text, current));
    }

    @Override
    public boolean has(String path) {
        Snapshot current = snapshot();
        return current.values.containsKey(path) || current.sections.containsKey(path);
    }

    @Override
    public String getString(String path, String def) {
        Object value = snapshot().values.get(path);
        return value == null || value instanceof List ? def : value.toString();
    }

    @Override
    public int getInt(String path, int def) {
        Number value = number(path);
        return value == null ? def : value.intValue();
    }

    @Override
    public long getLong(String path, long def) {
        Number value = number(path);
        return value == null ? def : value.longValue();
    }

    @Override
    public double getDouble(String path, double def) {
        Number value = number(path);
        return value == null ? def : value.doubleValue();
    }

    @Override
    public boolean getBoolean(String path, boolean def) {
        Object value = snapshot().values.get(path);
        return value instanceof Boolean ? (Boolean) value : def;
    }

    @Override
    public List<String> getStringList(String path) {
        List<String> list = snapshot().lists.get(path);
        return list == null ? Collections.emptyList() : list;
    }

    @Override
    public List<?> getList(String path) {
        Object value = snapshot().values.get(path);
        return value instanceof List ? (List<?>) value : Collections.emptyList();
    }

    @Override
    public Set<String> keys(String path) {
        Set<String> keys = snapshot().sections.get(path == null ? "" : path);
        return keys == null ? Collections.emptySet() : keys;
    }

    private Number number(String path) {
        Object value = snapshot().values.get(path);
        if (value instanceof Number) {
            return (Number) value;
        }
        if (value instanceof String) {
            try {
                return Double.valueOf(((String) value).trim());
            } catch (NumberFormatException notANumber) {
                return null;
            }
        }
        return null;
    }

    private Snapshot snapshot() {
        Snapshot current = snapshot;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (snapshot == null) {
                snapshot = new Snapshot(yaml);
            }
            return snapshot;
        }
    }

    private synchronized void write(String text, long current) {
        if (current != version) {
            return;
        }
        try {
            File folder = file.getParentFile();
            if (folder != null && !folder.exists() && !folder.mkdirs()) {
                throw new IOException("Couldn't create " + folder);
            }
            FileUtil.writeAtomic(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Can't save " + name, e);
        }
    }

    private YamlConfiguration bundledDefaults() {
        try (InputStream in = plugin.getResource(name)) {
            if (in == null) {
                return null;
            }
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                return YamlConfiguration.loadConfiguration(reader);
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING, "Couldn't read the default " + name, e);
            return null;
        }
    }

    private static final class Snapshot {

        final Map<String, Object> values = new ConcurrentHashMap<>();
        final Map<String, List<String>> lists = new HashMap<>();
        final Map<String, Set<String>> sections = new HashMap<>();

        Snapshot(ConfigurationSection root) {
            sections.put("", Collections.unmodifiableSet(new LinkedHashSet<>(root.getKeys(false))));
            for (String key : root.getKeys(true)) {
                Object value = root.get(key);
                if (value instanceof ConfigurationSection) {
                    Set<String> children = ((ConfigurationSection) value).getKeys(false);
                    sections.put(key, Collections.unmodifiableSet(new LinkedHashSet<>(children)));
                } else if (value instanceof List) {
                    List<?> raw = (List<?>) value;
                    List<String> strings = new ArrayList<>(raw.size());
                    for (Object element : raw) {
                        strings.add(String.valueOf(element));
                    }
                    values.put(key, Collections.unmodifiableList(new ArrayList<>(raw)));
                    lists.put(key, Collections.unmodifiableList(strings));
                } else if (value != null) {
                    values.put(key, value);
                }
            }
        }
    }
}
