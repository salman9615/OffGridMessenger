package com.example.offgridmessenger.mesh;

import java.nio.charset.StandardCharsets;

/**
 * Who a nearby device is: a permanent unique ID plus a display name.
 *
 * Only the ID identifies a peer. The name is just a label and may be shared by several people.
 * Nearby Connections only carries one short string per device, so both travel in the endpoint
 * name as "<36-char uuid>|<name>". The ID has a fixed length, so the name may contain any character.
 */
public final class PeerInfo {
    /** Keeps the endpoint name well inside the Nearby advertising size limit. */
    static final int MAX_NAME_BYTES = 32;
    static final int MAX_NAME_CHARS = 40;
    private static final int UUID_LENGTH = 36;

    public final String id;
    public final String name;

    public PeerInfo(String id, String name) {
        this.id = Ids.normalize(id);
        this.name = cleanName(name);
    }

    /** First 8 characters of the ID, enough to tell two people with the same name apart. */
    public String shortId() {
        return id.substring(0, 8);
    }

    public String toEndpointName() {
        return id + "|" + truncateUtf8(name, MAX_NAME_BYTES);
    }

    /** Returns null for anything that is not in this format (for example an app version without IDs). */
    public static PeerInfo fromEndpointName(String endpointName) {
        if (endpointName == null || endpointName.length() <= UUID_LENGTH + 1) return null;
        if (endpointName.charAt(UUID_LENGTH) != '|') return null;
        String id = endpointName.substring(0, UUID_LENGTH);
        if (!Ids.isUuid(id)) return null;
        return new PeerInfo(id, endpointName.substring(UUID_LENGTH + 1));
    }

    static String cleanName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty()) return "Peer";
        if (n.length() > MAX_NAME_CHARS) {
            int end = MAX_NAME_CHARS;
            if (Character.isHighSurrogate(n.charAt(end - 1))) end--;
            n = n.substring(0, end);
        }
        return n;
    }

    static String truncateUtf8(String s, int maxBytes) {
        if (s.getBytes(StandardCharsets.UTF_8).length <= maxBytes) return s;
        int bytes = 0;
        int i = 0;
        while (i < s.length()) {
            int cp = s.codePointAt(i);
            int len = cp < 0x80 ? 1 : cp < 0x800 ? 2 : cp < 0x10000 ? 3 : 4;
            if (bytes + len > maxBytes) break;
            bytes += len;
            i += Character.charCount(cp);
        }
        return s.substring(0, i);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PeerInfo && ((PeerInfo) o).id.equals(id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
