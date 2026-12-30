package com.example.offgridmessenger.util;

import java.security.SecureRandom;
import java.util.Locale;

/** One-time account recovery codes. Only the hash is ever stored. */
public final class RecoveryCodes {
    private static final String CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";

    private RecoveryCodes() {}

    public static String generate() {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 12; i++) {
            if (i > 0 && i % 4 == 0) sb.append("-");
            sb.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    public static String hash(String code) {
        return PasswordUtils.hash(normalize(code));
    }

    public static boolean matches(String input, String stored) {
        String code = normalize(input);
        if (code.isEmpty() || stored == null) return false;
        if (PasswordUtils.isLegacyPlain(stored)) {
            // Saved by an older version and not yet migrated.
            return code.equals(normalize(stored));
        }
        return PasswordUtils.verify(code, stored);
    }

    /** Ignores case, spaces and dashes so a hand-typed code still matches. */
    public static String normalize(String code) {
        if (code == null) return "";
        return code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }
}
