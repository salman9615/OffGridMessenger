package com.example.offgridmessenger.mesh;

import java.util.Locale;

/** Checks for the canonical 36-character UUID text form. */
final class Ids {
    private Ids() {}

    static boolean isUuid(String s) {
        if (s == null || s.length() != 36) return false;
        for (int i = 0; i < 36; i++) {
            char c = s.charAt(i);
            if (i == 8 || i == 13 || i == 18 || i == 23) {
                if (c != '-') return false;
            } else if (!isHex(c)) {
                return false;
            }
        }
        return true;
    }

    /** ASCII only: Character.digit would also accept digits from other scripts. */
    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /** IDs are compared as lower-case text everywhere. */
    static String normalize(String uuid) {
        return uuid.toLowerCase(Locale.ROOT);
    }
}
