package com.plusplus.api;

import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

public interface MessageBus {

    <T> void on(Plugin owner, String channel, Class<T> type, Consumer<? super T> handler);

    int send(String channel, Object message);
}
