package com.example.offgridmessenger.util;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;
import android.util.Log;
import java.io.ByteArrayOutputStream;

/**
 * Utility for background image scaling and compression to optimize transfer bandwidth
 * and reduce RAM/storage footprint across offline P2P transfers.
 */
public final class ImageCompressor {
    private static final String TAG = "ImageCompressor";
    private static final int DEFAULT_MAX_DIMENSION = 1080;
    private static final int DEFAULT_JPEG_QUALITY = 80;

    private ImageCompressor() {}

    /**
     * Compresses a Base64 encoded image string to maximum 1080p resolution and JPEG quality.
     */
    public static String compressBase64Image(String base64Data) {
        return compressBase64Image(base64Data, DEFAULT_MAX_DIMENSION, DEFAULT_JPEG_QUALITY);
    }

    public static String compressBase64Image(String base64Data, int maxDimension, int quality) {
        if (base64Data == null || base64Data.trim().isEmpty()) return base64Data;
        try {
            byte[] bytes = Base64.decode(stripLineBreaks(base64Data), Base64.DEFAULT);
            if (bytes == null || bytes.length == 0) return base64Data;

            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);

            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return base64Data;

            int sample = 1;
            while (bounds.outWidth / (sample * 2) >= maxDimension && bounds.outHeight / (sample * 2) >= maxDimension) {
                sample *= 2;
            }

            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
            if (bitmap == null) return base64Data;

            Bitmap scaled = scaleBitmapDown(bitmap, maxDimension);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out);

            byte[] compressedBytes = out.toByteArray();
            if (scaled != bitmap) scaled.recycle();
            bitmap.recycle();

            return Base64.encodeToString(compressedBytes, Base64.NO_WRAP);
        } catch (Exception e) {
            Log.w(TAG, "Image compression failed, keeping original: " + e.getMessage());
            return base64Data;
        }
    }

    private static Bitmap scaleBitmapDown(Bitmap bitmap, int maxDimension) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= maxDimension && height <= maxDimension) return bitmap;

        float ratio = Math.min((float) maxDimension / width, (float) maxDimension / height);
        int newWidth = Math.round(width * ratio);
        int newHeight = Math.round(height * ratio);
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true);
    }

    private static String stripLineBreaks(String base64) {
        return base64.indexOf('\n') < 0 && base64.indexOf('\r') < 0 ? base64 : base64.replace("\n", "").replace("\r", "");
    }
}
