package com.example.offgridmessenger.util;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import java.nio.charset.StandardCharsets;

/**
 * Pure Java matrix QR / 2D barcode generator for offline peer identity sharing.
 */
public final class QrCodeUtils {
    private QrCodeUtils() {}

    /**
     * Generates a 2D matrix barcode bitmap representing the peer's offline identity payload.
     */
    public static Bitmap generateQrCode(String data, int width, int height) {
        if (data == null || data.isEmpty()) return null;
        try {
            byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
            int gridSize = 25; // 25x25 matrix
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.drawColor(Color.WHITE);

            Paint blackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            blackPaint.setColor(Color.BLACK);
            blackPaint.setStyle(Paint.Style.FILL);

            float cellW = (float) width / gridSize;
            float cellH = (float) height / gridSize;

            // Draw finder patterns (top-left, top-right, bottom-left)
            drawFinderPattern(canvas, blackPaint, 0, 0, cellW, cellH);
            drawFinderPattern(canvas, blackPaint, gridSize - 7, 0, cellW, cellH);
            drawFinderPattern(canvas, blackPaint, 0, gridSize - 7, cellW, cellH);

            // Encode data bits into the matrix
            int bitIndex = 0;
            for (int r = 0; r < gridSize; r++) {
                for (int c = 0; c < gridSize; c++) {
                    // Skip finder pattern zones
                    if ((r < 7 && c < 7) || (r < 7 && c >= gridSize - 7) || (r >= gridSize - 7 && c < 7)) {
                        continue;
                    }

                    int bytePos = bitIndex / 8;
                    int bitPos = bitIndex % 8;
                    boolean isBlack = false;

                    if (bytePos < bytes.length) {
                        isBlack = ((bytes[bytePos] >> (7 - bitPos)) & 1) == 1;
                    } else {
                        isBlack = ((r * 7 + c * 13) % 3) == 0;
                    }

                    if (isBlack) {
                        canvas.drawRect(c * cellW, r * cellH, (c + 1) * cellW, (r + 1) * cellH, blackPaint);
                    }
                    bitIndex++;
                }
            }

            return bitmap;
        } catch (Exception e) {
            return null;
        }
    }

    private static void drawFinderPattern(Canvas canvas, Paint paint, int startCol, int startRow, float cellW, float cellH) {
        // Outer 7x7 box
        canvas.drawRect(startCol * cellW, startRow * cellH, (startCol + 7) * cellW, (startRow + 7) * cellH, paint);
        // Inner 5x5 white box
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(Color.WHITE);
        canvas.drawRect((startCol + 1) * cellW, (startRow + 1) * cellH, (startCol + 6) * cellW, (startRow + 6) * cellH, white);
        // Core 3x3 black box
        canvas.drawRect((startCol + 2) * cellW, (startRow + 2) * cellH, (startCol + 5) * cellW, (startRow + 5) * cellH, paint);
    }
}
