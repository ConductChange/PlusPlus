package com.plusplus.manager.data;

import java.util.concurrent.ConcurrentHashMap;

final class Profile {

    final ConcurrentHashMap<Integer, Object> values = new ConcurrentHashMap<>();
    volatile boolean dirty;
    volatile long touched = System.currentTimeMillis();
}
