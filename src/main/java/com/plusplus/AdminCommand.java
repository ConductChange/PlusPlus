package com.plusplus;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

final class AdminCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = Arrays.asList("plugins", "reload", "save");

    private final PlusPlus plugin;

    AdminCommand(PlusPlus plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "plugins" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "plugins":
                sender.sendMessage(ChatColor.AQUA + "PlusPlus " + plugin.getDescription().getVersion()
                        + ChatColor.GRAY + ": " + String.join(", ", plugin.users()));
                return true;
            case "reload":
                reload(sender, args.length > 1 ? args[1] : null);
                return true;
            case "save":
                plugin.storage().flush();
                sender.sendMessage(ChatColor.GREEN + "Saving");
                return true;
            default:
                sender.sendMessage(ChatColor.RED + "/" + label + " <plugins|reload [plugin]|save>");
                return true;
        }
    }

    private void reload(CommandSender sender, String name) {
        String target = name == null ? null : plugin.configs().find(name);
        if (name != null && target == null) {
            sender.sendMessage(ChatColor.RED + name + " has no configs loaded");
            return;
        }
        int failed = plugin.configs().reload(target);
        plugin.scheduleSaves();
        plugin.bus().send("plusplus:reload", target == null ? "" : target);
        if (failed == 0) {
            sender.sendMessage(ChatColor.GREEN + "Reloaded");
        } else {
            sender.sendMessage(ChatColor.RED.toString() + failed + " failed to load, see console");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], SUBCOMMANDS, new ArrayList<>());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reload")) {
            return StringUtil.copyPartialMatches(args[1], plugin.users(), new ArrayList<>());
        }
        return Collections.emptyList();
    }
}
