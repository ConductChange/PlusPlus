package com.plusplus.api;

import java.util.List;
import java.util.Set;

public interface Config {

    String name();

    boolean reload();

    void set(String path, Object value);

    void save();

    boolean has(String path);

    String getString(String path, String def);

    int getInt(String path, int def);

    long getLong(String path, long def);

    double getDouble(String path, double def);

    boolean getBoolean(String path, boolean def);

    List<String> getStringList(String path);

    List<?> getList(String path);

    Set<String> keys(String path);
}
