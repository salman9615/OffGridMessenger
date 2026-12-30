package com.example.offgridmessenger.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;
import androidx.security.crypto.EncryptedSharedPreferences;
import androidx.security.crypto.MasterKey;

/**
 * Who is logged in, kept in EncryptedSharedPreferences. If encrypted storage is unavailable,
 * the session lives in memory only: it is never written in plain text.
 * (Jetpack Security is deprecated, so all use of it is kept inside this class.)
 */
@SuppressWarnings("deprecation")
public final class Session {
    private static final String TAG = "Session";
    private static final String FILE = "offgrid_session";
    private static final String KEY_USER = "user";

    private static boolean loaded;
    private static SharedPreferences prefs;
    private static String user;

    private Session() {}

    public static synchronized boolean isLoggedIn(Context context) {
        load(context);
        return user != null;
    }

    public static synchronized String username(Context context, String fallback) {
        load(context);
        return user != null ? user : fallback;
    }

    public static synchronized void login(Context context, String username) {
        load(context);
        user = username;
        if (prefs != null) prefs.edit().putString(KEY_USER, username).apply();
    }

    public static synchronized void logout(Context context) {
        load(context);
        user = null;
        if (prefs != null) prefs.edit().remove(KEY_USER).apply();
    }

    private static void load(Context context) {
        if (loaded) return;
        loaded = true;
        Context app = context.getApplicationContext();
        // The old plain-text flag is deliberately not migrated: it cannot be trusted.
        app.getSharedPreferences("offgrid_user", Context.MODE_PRIVATE)
                .edit().remove("is_logged_in").remove("username").apply();
        try {
            prefs = open(app);
            user = prefs.getString(KEY_USER, null);
        } catch (Exception first) {
            // A lost or damaged Keystore key makes the file unreadable. Start again, logged out.
            try {
                app.deleteSharedPreferences(FILE);
                prefs = open(app);
                user = null;
            } catch (Exception second) {
                Log.e(TAG, "Encrypted storage unavailable", second);
                prefs = null;
                user = null;
            }
        }
    }

    private static SharedPreferences open(Context app) throws Exception {
        MasterKey key = new MasterKey.Builder(app)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build();
        return EncryptedSharedPreferences.create(app, FILE, key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM);
    }
}
