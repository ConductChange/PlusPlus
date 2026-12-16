package com.plusplus.api;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.plugin.Plugin;

public interface PlusPlusApi {

    Config config(Plugin plugin);

    Config config(Plugin plugin, String file);

    PluginData data(Plugin plugin);

    DataFile file(Plugin plugin, String name);

    Command command(Plugin plugin, String name, CommandExecutor executor, String... aliases);

    MessageBus bus();
}
