package com.plusplus.manager.config;

import com.plusplus.api.Config;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

public final class ConfigManager {

    private final Executor io;
    private final Map<Plugin, Map<String, Config>> configs = new ConcurrentHashMap<>();

    public ConfigManager(Executor io) {
        this.io = io;
    }

    public Config get(Plugin plugin, String name) {
        return configs.computeIfAbsent(plugin, key -> new ConcurrentHashMap<>())
                .computeIfAbsent(name, key -> new ConfigFile(plugin, key, io));
    }

    public int reload(String pluginName) {
        int failed = 0;
        for (Map.Entry<Plugin, Map<String, Config>> entry : configs.entrySet()) {
            if (pluginName != null && !entry.getKey().getName().equalsIgnoreCase(pluginName)) {
                continue;
            }
            for (Config config : entry.getValue().values()) {
                if (!config.reload()) {
                    failed++;
                }
            }
        }
        return failed;
    }

    public String find(String pluginName) {
        for (Plugin plugin : configs.keySet()) {
            if (plugin.getName().equalsIgnoreCase(pluginName)) {
                return plugin.getName();
            }
        }
        return null;
    }

    public void remove(Plugin plugin) {
        configs.remove(plugin);
    }
}
