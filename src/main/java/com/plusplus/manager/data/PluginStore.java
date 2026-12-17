package com.plusplus.manager.data;

import com.plusplus.api.DataKey;
import com.plusplus.api.PluginData;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.UnaryOperator;

final class PluginStore implements PluginData {

    private final DataManager manager;
    private final String prefix;
    private final Map<String, Key<?>> keys = new ConcurrentHashMap<>();

    PluginStore(DataManager manager, String pluginName) {
        this.manager = manager;
        this.prefix = pluginName.toLowerCase(Locale.ROOT) + ':';
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> DataKey<T> key(String name, T def) {
        Class<?> type = def.getClass();
        if (type != Integer.class && type != Long.class && type != Double.class
                && type != Boolean.class && type != String.class) {
            throw new IllegalArgumentException("Can't store " + type.getSimpleName());
        }
        Key<?> key = keys.computeIfAbsent(name, n -> new Key<>(n, manager.keyId(prefix + n), def));
        if (!key.def.equals(def)) {
            throw new IllegalArgumentException(name + " already has default " + key.def);
        }
        return (Key<T>) key;
    }

    @Override
    public <T> T get(UUID player, DataKey<T> key) {
        Key<T> k = unwrap(key);
        return k.cast(manager.get(player, k.id));
    }

    @Override
    public <T> void set(UUID player, DataKey<T> key, T value) {
        Key<T> k = unwrap(key);
        k.check(value);
        if (!manager.set(player, k.id, k.stored(value))) {
            throw notLoaded(player);
        }
    }

    @Override
    public <T> void update(UUID player, DataKey<T> key, UnaryOperator<T> function) {
        Key<T> k = unwrap(key);
        boolean loaded = manager.update(player, k.id, current -> {
            T value = function.apply(k.cast(current));
            k.check(value);
            return k.stored(value);
        });
        if (!loaded) {
            throw notLoaded(player);
        }
    }

    @Override
    public <T> T get(DataKey<T> key) {
        return get(DataManager.GLOBAL, key);
    }

    @Override
    public <T> void set(DataKey<T> key, T value) {
        set(DataManager.GLOBAL, key, value);
    }

    @Override
    public <T> void update(DataKey<T> key, UnaryOperator<T> function) {
        update(DataManager.GLOBAL, key, function);
    }

    @Override
    public boolean isLoaded(UUID player) {
        return manager.isLoaded(player);
    }

    @Override
    public CompletableFuture<Void> load(UUID player) {
        return manager.load(player);
    }

    @SuppressWarnings("unchecked")
    private <T> Key<T> unwrap(DataKey<T> key) {
        if (!(key instanceof Key) || keys.get(key.name()) != key) {
            throw new IllegalArgumentException(key.name() + " isn't a key from this plugin");
        }
        return (Key<T>) key;
    }

    private static IllegalStateException notLoaded(UUID player) {
        return new IllegalStateException(player + " is not loaded");
    }
}
