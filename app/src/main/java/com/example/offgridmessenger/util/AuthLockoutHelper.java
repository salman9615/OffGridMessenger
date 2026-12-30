package com.example.offgridmessenger.util;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Manages attempt rate-limiting and temporary account lockout (e.g. 5 failed attempts = 30 second lockout).
 */
public class AuthLockoutHelper {
    private static final String PREF_NAME = "offgrid_auth_lockout";
    private static final int MAX_ATTEMPTS = 5;
    private static final long LOCKOUT_DURATION_MS = 30_000;

    public static boolean isLockedOut(Context context, String key) {
        if (context == null || key == null) return false;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        long lockoutUntil = prefs.getLong("lockout_" + key.toLowerCase(), 0L);
        if (System.currentTimeMillis() < lockoutUntil) {
            return true;
        }
        if (lockoutUntil > 0) {
            prefs.edit()
                .remove("lockout_" + key.toLowerCase())
                .remove("attempts_" + key.toLowerCase())
                .apply();
        }
        return false;
    }

    public static long getRemainingLockoutSeconds(Context context, String key) {
        if (context == null || key == null) return 0;
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        long lockoutUntil = prefs.getLong("lockout_" + key.toLowerCase(), 0L);
        long remainingMs = lockoutUntil - System.currentTimeMillis();
        return remainingMs > 0 ? (remainingMs / 1000) + 1 : 0;
    }

    public static void recordFailedAttempt(Context context, String key) {
        if (context == null || key == null) return;
        String normalizedKey = key.toLowerCase();
        SharedPreferences prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        int attempts = prefs.getInt("attempts_" + normalizedKey, 0) + 1;
        SharedPreferences.Editor editor = prefs.edit();
        if (attempts >= MAX_ATTEMPTS) {
            editor.putLong("lockout_" + normalizedKey, System.currentTimeMillis() + LOCKOUT_DURATION_MS);
            editor.putInt("attempts_" + normalizedKey, attempts);
        } else {
            editor.putInt("attempts_" + normalizedKey, attempts);
        }
        editor.apply();
    }

    public static void resetAttempts(Context context, String key) {
        if (context == null || key == null) return;
        String normalizedKey = key.toLowerCase();
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove("attempts_" + normalizedKey)
            .remove("lockout_" + normalizedKey)
            .apply();
    }
}
