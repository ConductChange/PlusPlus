package com.plusplus;

import com.plusplus.api.Config;
import com.plusplus.api.DataFile;
import com.plusplus.api.MessageBus;
import com.plusplus.api.PluginData;
import com.plusplus.api.PlusPlusApi;
import com.plusplus.listeners.PlayerListener;
import com.plusplus.manager.bus.BusManager;
import com.plusplus.manager.command.CommandManager;
import com.plusplus.manager.config.ConfigManager;
import com.plusplus.manager.data.DataManager;
import com.plusplus.manager.file.FileManager;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

public final class PlusPlus extends JavaPlugin implements PlusPlusApi, Listener {

    private static final int SHUTDOWN_SECONDS = 30;
    private static final int MIN_SAVE_SECONDS = 10;
    private static final int DEFAULT_SAVE_SECONDS = 300;
    private static final long TICKS_PER_SECOND = 20L;

    private final Map<Plugin, PluginData> pluginData = new ConcurrentHashMap<>();
    private final Set<Plugin> users = ConcurrentHashMap.newKeySet();
    private ExecutorService io;
    private ExecutorService fileIo;
    private ConfigManager configs;
    private DataManager data;
    private FileManager files;
    private CommandManager commands;
    private BusManager bus;
    private BukkitTask saveTask;
    private long saveInterval;

    @Override
    public void onEnable() {
        io = thread("PlusPlus-IO");
        fileIo = thread("PlusPlus-Files");
        files = new FileManager(getDataFolder().toPath().resolve("files"), fileIo);
        try {
            data = new DataManager(getDataFolder().toPath().resolve("data"), getLogger(),
                    io, this::runIo, this::runSync, id -> getServer().getPlayer(id) != null);
            commands = new CommandManager(this);
        } catch (IOException | ReflectiveOperationException | RuntimeException e) {
            getLogger().log(Level.SEVERE, "Failed to enable", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        configs = new ConfigManager(this::runIo);
        bus = new BusManager(getLogger());

        for (Player player : getServer().getOnlinePlayers()) {
            try {
                data.acquire(player.getUniqueId());
            } catch (IOException e) {
                getLogger().log(Level.SEVERE, "Failed to load " + player.getName(), e);
            }
        }

        getServer().getPluginManager().registerEvents(new PlayerListener(this, data), this);
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getServicesManager().register(PlusPlusApi.class, this, this, ServicePriority.Normal);

        PluginCommand admin = getCommand("pp");
        if (admin != null) {
            AdminCommand executor = new AdminCommand(this);
            admin.setExecutor(executor);
            admin.setTabCompleter(executor);
        }

        switchCommands();
        scheduleSaves();
        getServer().getScheduler().runTask(this, commands::markStarted);
    }

    @Override
    public void onDisable() {
        if (data != null) {
            data.close();
        }
        io.shutdown();
        fileIo.shutdown();
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(SHUTDOWN_SECONDS);
            for (ExecutorService executor : Arrays.asList(io, fileIo)) {
                if (!executor.awaitTermination(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
                    getLogger().severe("Gave up waiting for saves to finish");
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public Config config(Plugin plugin) {
        return config(plugin, "config.yml");
    }

    @Override
    public Config config(Plugin plugin, String file) {
        track(plugin);
        return configs.get(plugin, file);
    }

    @Override
    public PluginData data(Plugin plugin) {
        track(plugin);
        return pluginData.computeIfAbsent(plugin, key -> data.forPlugin(key.getName()));
    }

    @Override
    public DataFile file(Plugin plugin, String name) {
        track(plugin);
        return files.get(plugin, name);
    }

    @Override
    public Command command(Plugin plugin, String name, CommandExecutor executor, String... aliases) {
        track(plugin);
        return commands.register(plugin, name, executor, aliases);
    }

    @Override
    public MessageBus bus() {
        return bus;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPluginDisable(PluginDisableEvent event) {
        Plugin plugin = event.getPlugin();
        if (plugin == this) {
            return;
        }
        bus.remove(plugin);
        commands.remove(plugin);
        getServer().getScheduler().runTask(this, () -> {
            configs.remove(plugin);
            pluginData.remove(plugin);
            users.remove(plugin);
        });
    }

    void scheduleSaves() {
        int seconds = config(this).getInt("save-interval-seconds", DEFAULT_SAVE_SECONDS);
        long interval = Math.max(MIN_SAVE_SECONDS, seconds) * TICKS_PER_SECOND;
        if (saveTask != null && interval == saveInterval) {
            return;
        }
        if (saveTask != null) {
            saveTask.cancel();
        }
        saveInterval = interval;
        saveTask = getServer().getScheduler().runTaskTimer(this, data::flush, interval, interval);
    }

    void switchCommands() {
        commands.disable(config(this).getStringList("disabled-commands"));
    }

    CommandManager commands() {
        return commands;
    }

    Set<String> users() {
        Set<String> names = new TreeSet<>();
        for (Plugin plugin : users) {
            names.add(plugin.getName());
        }
        return names;
    }

    ConfigManager configs() {
        return configs;
    }

    DataManager storage() {
        return data;
    }

    private void track(Plugin plugin) {
        if (plugin != this) {
            users.add(plugin);
        }
    }

    private static ExecutorService thread(String name) {
        return Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    private void runIo(Runnable task) {
        try {
            io.execute(task);
        } catch (RejectedExecutionException e) {
            task.run();
        }
    }

    private void runSync(Runnable task) {
        if (isEnabled()) {
            getServer().getScheduler().runTask(this, task);
        } else {
            task.run();
        }
    }
}
