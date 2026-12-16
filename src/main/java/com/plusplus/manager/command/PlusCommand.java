package com.plusplus.manager.command;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginIdentifiableCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.List;

final class PlusCommand extends Command implements PluginIdentifiableCommand {

    private final Plugin plugin;
    private final CommandExecutor executor;
    volatile boolean on = true;

    PlusCommand(Plugin plugin, String name, CommandExecutor executor, String... aliases) {
        super(name, "", "/" + name, Arrays.asList(aliases));
        this.plugin = plugin;
        this.executor = executor;
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        if (!plugin.isEnabled()) {
            return true;
        }
        if (!on) {
            sender.sendMessage(ChatColor.RED + "That command is turned off");
            return true;
        }
        if (!testPermission(sender)) {
            return true;
        }
        boolean handled = executor.onCommand(sender, this, label, args);
        if (!handled && !getUsage().isEmpty()) {
            for (String line : getUsage().replace("<command>", label).split("\n")) {
                sender.sendMessage(line);
            }
        }
        return true;
    }

    @Override
    public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
        if (executor instanceof TabCompleter && testPermissionSilent(sender)) {
            List<String> result = ((TabCompleter) executor).onTabComplete(sender, this, alias, args);
            if (result != null) {
                return result;
            }
        }
        return super.tabComplete(sender, alias, args);
    }

    @Override
    public boolean testPermissionSilent(CommandSender target) {
        return on && super.testPermissionSilent(target);
    }

    @Override
    public Plugin getPlugin() {
        return plugin;
    }
}
