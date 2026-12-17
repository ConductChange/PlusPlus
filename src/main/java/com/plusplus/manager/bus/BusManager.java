package com.plusplus.manager.bus;

import com.plusplus.api.MessageBus;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class BusManager implements MessageBus {

    private final Logger logger;
    private final ConcurrentHashMap<String, Handler<?>[]> channels = new ConcurrentHashMap<>();

    public BusManager(Logger logger) {
        this.logger = logger;
    }

    @Override
    public <T> void on(Plugin owner, String channel, Class<T> type, Consumer<? super T> handler) {
        Handler<?> added = new Handler<>(owner, type, handler);
        channels.merge(channel, new Handler<?>[]{added}, (current, single) -> {
            Handler<?>[] copy = Arrays.copyOf(current, current.length + 1);
            copy[current.length] = added;
            return copy;
        });
    }

    @Override
    public int send(String channel, Object message) {
        Handler<?>[] handlers = channels.get(channel);
        if (handlers == null) {
            return 0;
        }
        int delivered = 0;
        for (Handler<?> handler : handlers) {
            try {
                if (handler.accept(message)) {
                    delivered++;
                }
            } catch (RuntimeException | LinkageError e) {
                logger.log(Level.WARNING, "Error in " + channel + " handler from " + handler.owner.getName(), e);
            }
        }
        return delivered;
    }

    public void remove(Plugin owner) {
        for (String channel : channels.keySet()) {
            channels.computeIfPresent(channel, (key, current) -> {
                Handler<?>[] kept = Arrays.stream(current)
                        .filter(handler -> handler.owner != owner)
                        .toArray(Handler<?>[]::new);
                return kept.length == 0 ? null : kept;
            });
        }
    }

    private static final class Handler<T> {

        final Plugin owner;
        final Class<T> type;
        final Consumer<? super T> consumer;

        Handler(Plugin owner, Class<T> type, Consumer<? super T> consumer) {
            this.owner = owner;
            this.type = type;
            this.consumer = consumer;
        }

        boolean accept(Object message) {
            if (!type.isInstance(message)) {
                return false;
            }
            consumer.accept(type.cast(message));
            return true;
        }
    }
}
