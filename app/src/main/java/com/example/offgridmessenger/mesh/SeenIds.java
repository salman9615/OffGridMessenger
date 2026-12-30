package com.example.offgridmessenger.mesh;

import java.util.LinkedHashMap;
import java.util.Map;

/** Remembers the most recent message IDs so each message is handled only once. */
final class SeenIds {
    private final Map<String, Boolean> ids;

    SeenIds(int capacity) {
        ids = new LinkedHashMap<String, Boolean>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > capacity;
            }
        };
    }

    /** True the first time an ID is offered, false for a repeat. */
    synchronized boolean add(String id) {
        return ids.put(id, Boolean.TRUE) == null;
    }
}
