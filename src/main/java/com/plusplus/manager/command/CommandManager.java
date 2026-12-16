package com.plusplus.manager.command;

import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandMap;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CommandManager {

    private final Plugin owner;
    private final Server server;
    private final CommandMap commandMap;
    private final Map<String, Command> knownCommands;
    private final Method syncCommands;
    private final Map<Plugin, List<Command>> owned = new HashMap<>();
    private boolean started;
    private boolean syncQueued;

    @SuppressWarnings("unchecked")
    public CommandManager(Plugin owner) throws ReflectiveOperationException {
        this.owner = owner;
        this.server = owner.getServer();
        this.commandMap = (CommandMap) server.getClass().getMethod("getCommandMap").invoke(server);
        Field known = SimpleCommandMap.class.getDeclaredField("knownCommands");
        known.setAccessible(true);
        this.knownCommands = (Map<String, Command>) known.get(commandMap);
        this.syncCommands = findSyncCommands();
    }

    public Command register(Plugin plugin, String name, CommandExecutor executor, String... aliases) {
        if (!server.isPrimaryThread()) {
            throw new IllegalStateException("Register commands on the main thread");
        }
        String prefix = plugin.getName().toLowerCase(Locale.ROOT);
        PlusCommand command = new PlusCommand(plugin, name.toLowerCase(Locale.ROOT), executor, aliases);
        if (!commandMap.register(prefix, command)) {
            String label = command.getName();
            owner.getLogger().warning("/" + label + " is taken, using /" + prefix + ":" + label);
        }
        owned.computeIfAbsent(plugin, key -> new ArrayList<>()).add(command);
        queueSync();
        return command;
    }

    public void remove(Plugin plugin) {
        List<Command> commands = owned.remove(plugin);
        if (commands == null) {
            return;
        }
        for (Command command : commands) {
            command.unregister(commandMap);
            knownCommands.values().removeIf(known -> known == command);
        }
        queueSync();
    }

    public void markStarted() {
        started = true;
    }

    private Method findSyncCommands() {
        try {
            Method method = server.getClass().getDeclaredMethod("syncCommands");
            method.setAccessible(true);
            return method;
        } catch (Exception e) {
            return null;
        }
    }

    private void queueSync() {
        if (!started || syncCommands == null || syncQueued || !owner.isEnabled()) {
            return;
        }
        syncQueued = true;
        server.getScheduler().runTask(owner, () -> {
            syncQueued = false;
            try {
                syncCommands.invoke(server);
            } catch (Exception e) {
                owner.getLogger().warning("Command sync failed: " + e);
            }
        });
    }
}
