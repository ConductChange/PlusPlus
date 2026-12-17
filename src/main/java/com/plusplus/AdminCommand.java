package com.plusplus;

import com.plusplus.api.Config;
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
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class AdminCommand implements TabExecutor {

    private static final List<String> SUBCOMMANDS = Arrays.asList("command", "plugins", "reload", "save");
    private static final String USAGE = " <plugins|reload [plugin]|save|command [plugin:command on|off]>";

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
            case "command":
                command(sender, label, args);
                return true;
            case "save":
                plugin.storage().flush();
                sender.sendMessage(ChatColor.GREEN + "Saving");
                return true;
            default:
                sender.sendMessage(ChatColor.RED + "/" + label + USAGE);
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
        plugin.switchCommands();
        plugin.bus().send("plusplus:reload", target == null ? "" : target);
        if (failed == 0) {
            sender.sendMessage(ChatColor.GREEN + "Reloaded");
        } else {
            sender.sendMessage(ChatColor.RED.toString() + failed + " failed to load, see console");
        }
    }

    private void command(CommandSender sender, String label, String[] args) {
        Map<String, Boolean> commands = plugin.commands().commands();
        if (args.length == 1) {
            for (Map.Entry<String, Boolean> entry : commands.entrySet()) {
                sender.sendMessage((entry.getValue() ? ChatColor.GREEN : ChatColor.RED) + entry.getKey());
            }
            return;
        }
        String name = args[1].toLowerCase(Locale.ROOT);
        String state = args.length == 3 ? args[2].toLowerCase(Locale.ROOT) : "";
        if (!state.equals("on") && !state.equals("off")) {
            sender.sendMessage(ChatColor.RED + "/" + label + " command <plugin:command> <on|off>");
            return;
        }
        if (!commands.containsKey(name)) {
            sender.sendMessage(ChatColor.RED + "No PlusPlus command called " + name + ", see /" + label + " command");
            return;
        }
        Config config = plugin.config(plugin);
        Set<String> off = new TreeSet<>();
        for (String entry : config.getStringList("disabled-commands")) {
            off.add(entry.toLowerCase(Locale.ROOT));
        }
        if (state.equals("on")) {
            off.remove(name);
        } else {
            off.add(name);
        }
        config.set("disabled-commands", new ArrayList<>(off));
        config.save();
        plugin.switchCommands();
        sender.sendMessage((state.equals("on") ? ChatColor.GREEN : ChatColor.RED) + name + " is " + state);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return StringUtil.copyPartialMatches(args[0], SUBCOMMANDS, new ArrayList<>());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("command")) {
            return StringUtil.copyPartialMatches(args[1], plugin.commands().commands().keySet(), new ArrayList<>());
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("command")) {
            return StringUtil.copyPartialMatches(args[2], Arrays.asList("on", "off"), new ArrayList<>());
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("reload")) {
            Set<String> names = plugin.users();
            names.add(plugin.getName());
            return StringUtil.copyPartialMatches(args[1], names, new ArrayList<>());
        }
        return Collections.emptyList();
    }
}
