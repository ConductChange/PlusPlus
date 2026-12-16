package com.plusplus.listeners;

import com.plusplus.manager.data.DataManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.util.UUID;
import java.util.logging.Level;

public final class PlayerListener implements Listener {

    private final Plugin plugin;
    private final DataManager data;

    public PlayerListener(Plugin plugin, DataManager data) {
        this.plugin = plugin;
        this.data = data;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            data.acquire(event.getUniqueId());
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to load " + event.getName(), e);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, "Your data failed to load, try again");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        plugin.getServer().getScheduler().runTask(plugin, () -> data.release(id));
    }
}
