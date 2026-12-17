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
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

public final class CommandManager {

    private final Plugin owner;
    private final Server server;
    private final CommandMap commandMap;
    private final Map<String, Command> knownCommands;
    private final Method syncCommands;
    private final Map<Plugin, List<PlusCommand>> owned = new HashMap<>();
    private Set<String> disabled = Collections.emptySet();
    private boolean started;
    private boolean syncQueued;

    public CommandManager(Plugin owner) throws ReflectiveOperationException {
        this.owner = owner;
        this.server = owner.getServer();
        this.commandMap = (CommandMap) server.getClass().getMethod("getCommandMap").invoke(server);
        this.knownCommands = findKnownCommands();
        this.syncCommands = findSyncCommands();
    }

    public Command register(Plugin plugin, String name, CommandExecutor executor, String... aliases) {
        if (!server.isPrimaryThread()) {
            throw new IllegalStateException("Register commands on the main thread");
        }
        String prefix = plugin.getName().toLowerCase(Locale.ROOT);
        PlusCommand command = new PlusCommand(plugin, name.toLowerCase(Locale.ROOT), executor, aliases);
        command.on = !disabled.contains(key(command));
        if (!commandMap.register(prefix, command)) {
            String label = command.getName();
            owner.getLogger().warning("/" + label + " is taken, using /" + prefix + ":" + label);
        }
        owned.computeIfAbsent(plugin, key -> new ArrayList<>()).add(command);
        queueSync();
        return command;
    }

    public void remove(Plugin plugin) {
        List<PlusCommand> commands = owned.remove(plugin);
        if (commands == null) {
            return;
        }
        for (PlusCommand command : commands) {
            command.unregister(commandMap);
            knownCommands.values().removeIf(known -> known == command);
        }
        queueSync();
    }

    public void disable(Collection<String> names) {
        Set<String> keys = new HashSet<>();
        for (String name : names) {
            keys.add(name.toLowerCase(Locale.ROOT));
        }
        disabled = keys;
        for (List<PlusCommand> commands : owned.values()) {
            for (PlusCommand command : commands) {
                command.on = !keys.contains(key(command));
            }
        }
        queueSync();
    }

    public Map<String, Boolean> commands() {
        Map<String, Boolean> all = new TreeMap<>();
        for (List<PlusCommand> commands : owned.values()) {
            for (PlusCommand command : commands) {
                all.put(key(command), command.on);
            }
        }
        return all;
    }

    private static String key(PlusCommand command) {
        return command.getPlugin().getName().toLowerCase(Locale.ROOT) + ":" + command.getName();
    }

    public void markStarted() {
        started = true;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Command> findKnownCommands() {
        try {
            Field known = SimpleCommandMap.class.getDeclaredField("knownCommands");
            known.setAccessible(true);
            return (Map<String, Command>) known.get(commandMap);
        } catch (ReflectiveOperationException | RuntimeException e) {
            owner.getLogger().warning("Can't reach the command map, commands stay registered until a restart");
            return new HashMap<>();
        }
    }

    private Method findSyncCommands() {
        try {
            Method method = server.getClass().getDeclaredMethod("syncCommands");
            method.setAccessible(true);
            return method;
        } catch (ReflectiveOperationException | RuntimeException e) {
            owner.getLogger().info("Can't refresh command lists for players, new commands show after a relog");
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
            } catch (ReflectiveOperationException | RuntimeException e) {
                owner.getLogger().warning("Command sync failed: " + e);
            }
        });
    }
}
