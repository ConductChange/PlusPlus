package com.plusplus.manager.data;

import com.plusplus.api.DataKey;

final class Key<T> implements DataKey<T> {

    final String name;
    final int id;
    final T def;

    Key(String name, int id, T def) {
        this.name = name;
        this.id = id;
        this.def = def;
    }

    @Override
    public String name() {
        return name;
    }

    @Override
    public T def() {
        return def;
    }

    @SuppressWarnings("unchecked")
    T cast(Object value) {
        return def.getClass().isInstance(value) ? (T) value : def;
    }

    void check(Object value) {
        if (value != null && !def.getClass().isInstance(value)) {
            throw new IllegalArgumentException(name + " expects " + def.getClass().getSimpleName());
        }
    }

    Object stored(Object value) {
        return value == null || value.equals(def) ? null : value;
    }
}
