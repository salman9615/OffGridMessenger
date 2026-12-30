package com.example.offgridmessenger.mesh;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/** Rebuilds "CHK|id|index|total|data" chunks, with limits on idle time, size and number of transfers. */
final class ChunkAssembler {
    static final int CHUNK_CHARS = 7000;
    // Media is stored as Base64 text in one SQLite row, and Android's CursorWindow holds about 2 MB per row.
    // A bigger message would make the whole chat impossible to load, so the cap stays below that.
    static final int MAX_MESSAGE_CHARS = 1_500_000;
    static final int MAX_BUFFERED_CHARS = 3_000_000;
    static final int MAX_TRANSFERS_PER_PEER = 4;
    static final int MAX_TRANSFERS = 16;
    static final long TIMEOUT_MS = 30_000;
    // A chunk can be one char short when the sender avoids splitting a surrogate pair.
    private static final int MAX_CHUNKS = MAX_MESSAGE_CHARS / (CHUNK_CHARS - 1) + 1;

    private static final class Transfer {
        final String endpointId;
        final String[] parts;
        long lastChunkAt;
        int received;
        int chars;

        Transfer(String endpointId, int total, long now) {
            this.endpointId = endpointId;
            this.parts = new String[total];
            this.lastChunkAt = now;
        }
    }

    private final Map<String, Transfer> transfers = new HashMap<>();
    private int bufferedChars;

    /** Returns the full message once every chunk has arrived, otherwise null. */
    synchronized String add(String endpointId, String raw, long now) {
        purgeExpired(now);
        String[] p = raw.split("\\|", 5);
        if (p.length < 5 || p[1].length() > 64 || p[4].length() > CHUNK_CHARS) return null;
        int index;
        int total;
        try {
            index = Integer.parseInt(p[2]);
            total = Integer.parseInt(p[3]);
        } catch (NumberFormatException e) {
            return null;
        }
        if (total <= 0 || total > MAX_CHUNKS || index < 0 || index >= total) return null;

        String key = endpointId + "|" + p[1];
        Transfer t = transfers.get(key);
        if (t == null) {
            if (transfers.size() >= MAX_TRANSFERS || countFor(endpointId) >= MAX_TRANSFERS_PER_PEER) return null;
            t = new Transfer(endpointId, total, now);
            transfers.put(key, t);
        } else if (t.parts.length != total) {
            drop(key);
            return null;
        }
        if (t.parts[index] != null) return null;

        int length = p[4].length();
        if (t.chars + length > MAX_MESSAGE_CHARS || bufferedChars + length > MAX_BUFFERED_CHARS) {
            drop(key);
            return null;
        }
        t.parts[index] = p[4];
        t.received++;
        t.chars += length;
        t.lastChunkAt = now;
        bufferedChars += length;
        if (t.received < total) return null;

        drop(key);
        StringBuilder sb = new StringBuilder(t.chars);
        for (String part : t.parts) sb.append(part);
        return sb.toString();
    }

    synchronized void purgeExpired(long now) {
        Iterator<Transfer> it = transfers.values().iterator();
        while (it.hasNext()) {
            Transfer t = it.next();
            if (now - t.lastChunkAt >= TIMEOUT_MS) {
                bufferedChars -= t.chars;
                it.remove();
            }
        }
    }

    /** Discards a peer's partial transfers; null discards everything. */
    synchronized void clear(String endpointId) {
        Iterator<Transfer> it = transfers.values().iterator();
        while (it.hasNext()) {
            Transfer t = it.next();
            if (endpointId == null || t.endpointId.equals(endpointId)) {
                bufferedChars -= t.chars;
                it.remove();
            }
        }
    }

    synchronized int bufferedChars() {
        return bufferedChars;
    }

    private void drop(String key) {
        Transfer t = transfers.remove(key);
        if (t != null) bufferedChars -= t.chars;
    }

    private int countFor(String endpointId) {
        int n = 0;
        for (Transfer t : transfers.values()) {
            if (t.endpointId.equals(endpointId)) n++;
        }
        return n;
    }
}
