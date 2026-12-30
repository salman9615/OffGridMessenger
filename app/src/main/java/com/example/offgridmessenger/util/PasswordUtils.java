package com.example.offgridmessenger.util;

import java.security.SecureRandom;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Salted PBKDF2-HMAC-SHA256 hashing, stored as "pbkdf2$iterations$salt$hash".
 * The older "pbkdf2$salt$hash" format (10,000 iterations) can still be verified.
 * Hashing is deliberately slow: do not call hash() or verify() on the main thread.
 */
public final class PasswordUtils {
    private static final String PREFIX = "pbkdf2$";
    private static final int ITERATIONS = 600_000;
    private static final int MAX_ALLOWED_ITERATIONS = 2_000_000;
    private static final int OLD_FORMAT_ITERATIONS = 10_000;
    private static final int KEY_BITS = 256;

    private PasswordUtils() {}

    public static String hash(String password) {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return PREFIX + ITERATIONS + "$" + toHex(salt) + "$" + toHex(derive(password, salt, ITERATIONS));
    }

    public static boolean verify(String password, String stored) {
        if (password == null || stored == null) return false;
        try {
            if (!stored.startsWith(PREFIX)) {
                // Legacy plain-text value from the earlier prototype.
                return stored.equals(password);
            }
            String[] parts = stored.split("\\$");
            int iterations = iterationsOf(parts);
            if (iterations <= 0 || iterations > MAX_ALLOWED_ITERATIONS) return false;

            byte[] expected = fromHex(parts[parts.length - 1]);
            byte[] salt = fromHex(parts[parts.length - 2]);
            if (expected == null || salt == null || expected.length == 0 || salt.length == 0) return false;

            byte[] actual = derive(password, salt, iterations);
            if (expected.length != actual.length) return false;

            int diff = 0;
            for (int i = 0; i < expected.length; i++) diff |= expected[i] ^ actual[i];
            return diff == 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isLegacyPlain(String stored) {
        return stored != null && !stored.startsWith(PREFIX);
    }

    /** True if a stored value is plain text or uses fewer iterations than we use now. */
    public static boolean needsRehash(String stored) {
        if (stored == null) return false;
        return isLegacyPlain(stored) || iterationsOf(stored.split("\\$")) < ITERATIONS;
    }

    /** Returns -1 if the value is not in a recognised format or exceeds iteration limits. */
    private static int iterationsOf(String[] parts) {
        if (parts.length == 3) return OLD_FORMAT_ITERATIONS;
        if (parts.length != 4) return -1;
        try {
            int iters = Integer.parseInt(parts[1]);
            if (iters <= 0 || iters > MAX_ALLOWED_ITERATIONS) return -1;
            return iters;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS);
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } catch (Exception e) {
            throw new IllegalStateException("Password hashing failed", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    private static byte[] fromHex(String hex) {
        if (hex == null || hex.length() % 2 != 0) return null;
        try {
            byte[] out = new byte[hex.length() / 2];
            for (int i = 0; i < out.length; i++) {
                out[i] = (byte) Integer.parseInt(hex.substring(2 * i, 2 * i + 2), 16);
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }
}
