package com.example.offgridmessenger.util;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.TextView;
import androidx.core.graphics.drawable.RoundedBitmapDrawable;
import androidx.core.graphics.drawable.RoundedBitmapDrawableFactory;
import java.io.File;
import java.io.FileOutputStream;
import java.util.regex.Pattern;

/**
 * Profile photos of other people, kept on this device under the peer's unique ID.
 * A photo is only ever saved for the ID of the device it actually arrived from.
 */
public final class AvatarStore {
    /** Largest photo (in bytes) we accept or send. Our own photos are about 300 px and far smaller. */
    public static final int MAX_BYTES = 100_000;
    private static final int MAX_DIMENSION = 1024;
    private static final Pattern UUID_PATTERN =
            Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final LruCache<String, Bitmap> CACHE = new LruCache<>(40);

    private AvatarStore() {}

    private static File fileFor(Context context, String peerId) {
        if (peerId == null) return null;
        String id = peerId.toLowerCase(java.util.Locale.ROOT);
        if (!UUID_PATTERN.matcher(id).matches()) return null; // also blocks "legacy:..." and path tricks
        return new File(new File(context.getApplicationContext().getFilesDir(), "peer_avatars"), id + ".jpg");
    }

    /** Saves a received photo after checking it really is a reasonably sized image. */
    public static synchronized boolean save(Context context, String peerId, byte[] bytes) {
        File f = fileFor(context, peerId);
        if (f == null || bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) return false;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > MAX_DIMENSION || o.outHeight > MAX_DIMENSION) return false;
        try {
            File dir = f.getParentFile();
            if (dir != null && !dir.exists() && !dir.mkdirs()) return false;
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            }
            CACHE.remove(f.getName());
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static synchronized Bitmap load(Context context, String peerId) {
        File f = fileFor(context, peerId);
        if (f == null || !f.exists()) return null;
        Bitmap cached = CACHE.get(f.getName());
        if (cached != null) return cached;
        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (bmp != null) CACHE.put(f.getName(), bmp);
        return bmp;
    }

    /** This user's own photo as Base64 (the one chosen on the Profile screen), or null. */
    public static String ownBase64(Context context) {
        String b64 = context.getApplicationContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE)
                .getString("profile_avatar_base64", null);
        if (b64 == null || b64.isEmpty() || b64.length() > MAX_BYTES * 4 / 3 + 16) return null;
        return b64;
    }

    /**
     * Shows the peer's photo as a round picture in a TextView avatar. Returns false (and leaves the view
     * untouched, so the letter avatar stays) when there is no photo for that ID.
     */
    public static boolean apply(TextView view, String peerId) {
        Bitmap bmp = load(view.getContext(), peerId);
        if (bmp == null) return false;
        RoundedBitmapDrawable d = RoundedBitmapDrawableFactory.create(view.getResources(), bmp);
        d.setCircular(true);
        view.setText("");
        view.setBackground(d);
        return true;
    }
}
