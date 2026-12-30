package com.example.offgridmessenger.util;

import android.content.Context;
import android.content.SharedPreferences;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserDao;
import java.util.UUID;

/**
 * The logged-in user's permanent unique ID. This, not the username, is how other devices
 * recognise this user. It is created once per account and never changes.
 */
public final class Identity {
    private Identity() {}

    public static synchronized String userId(Context context) {
        Context app = context.getApplicationContext();
        String username = Session.username(app, "default");
        UserDao dao = AppDatabase.getInstance(app).userDao();

        String id = dao.getUserId(username);
        if (isUuid(id)) return id.toLowerCase();

        // An account made before IDs existed: give it one, once.
        String fresh = UUID.randomUUID().toString();
        if (dao.setUserIdIfMissing(username, fresh) > 0) return fresh;

        id = dao.getUserId(username);
        if (isUuid(id)) return id.toLowerCase();

        // No account row at all (should not happen when logged in): keep a stable per-device ID instead.
        SharedPreferences prefs = app.getSharedPreferences("offgrid_identity", Context.MODE_PRIVATE);
        String key = "fallback_" + username.toLowerCase();
        String saved = prefs.getString(key, null);
        if (!isUuid(saved)) {
            saved = fresh;
            prefs.edit().putString(key, saved).apply();
        }
        return saved;
    }

    private static boolean isUuid(String s) {
        if (s == null) return false;
        try {
            return s.length() == 36 && UUID.fromString(s).toString().equalsIgnoreCase(s);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
