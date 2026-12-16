package com.plusplus.api;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

public interface PluginData {

    <T> DataKey<T> key(String name, T def);

    <T> T get(UUID player, DataKey<T> key);

    <T> void set(UUID player, DataKey<T> key, T value);

    <T> void update(UUID player, DataKey<T> key, UnaryOperator<T> function);

    <T> T get(DataKey<T> key);

    <T> void set(DataKey<T> key, T value);

    <T> void update(DataKey<T> key, UnaryOperator<T> function);

    boolean isLoaded(UUID player);

    CompletableFuture<Void> load(UUID player);
}
