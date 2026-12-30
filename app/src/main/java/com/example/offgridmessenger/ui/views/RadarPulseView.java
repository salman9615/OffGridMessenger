package com.example.offgridmessenger.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Animated concentric radar pulse view that visualizes real-time P2P mesh discovery.
 */
public class RadarPulseView extends View {
    private Paint circlePaint;
    private Paint centerPaint;
    private boolean isScanning = true;
    private long startTime;

    public RadarPulseView(Context context) {
        super(context);
        init();
    }

    public RadarPulseView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public RadarPulseView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        circlePaint.setStyle(Paint.Style.STROKE);
        circlePaint.setStrokeWidth(3f);
        circlePaint.setColor(0xFF10B981); // Emerald green

        centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        centerPaint.setStyle(Paint.Style.FILL);
        centerPaint.setColor(0xFF10B981);

        startTime = SystemClock.elapsedRealtime();
    }

    public void setScanning(boolean scanning) {
        this.isScanning = scanning;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;

        float centerX = width / 2f;
        float centerY = height / 2f;
        float maxRadius = Math.min(centerX, centerY) - 10f;

        // Draw center pulse dot
        canvas.drawCircle(centerX, centerY, 12f, centerPaint);

        if (!isScanning) return;

        long elapsed = SystemClock.elapsedRealtime() - startTime;
        long duration = 2400L;
        int numWaves = 3;

        for (int i = 0; i < numWaves; i++) {
            float progress = ((elapsed + i * (duration / numWaves)) % duration) / (float) duration;
            float radius = progress * maxRadius;
            int alpha = (int) ((1f - progress) * 200);
            circlePaint.setAlpha(Math.max(0, Math.min(255, alpha)));
            canvas.drawCircle(centerX, centerY, radius, circlePaint);
        }

        postInvalidateOnAnimation();
    }
}
