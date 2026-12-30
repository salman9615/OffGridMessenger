package com.example.offgridmessenger.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import com.example.offgridmessenger.R;
import com.example.offgridmessenger.util.UiUtils;

/** Shows the app logo and name for a moment, then moves to the Login screen (explicit Intent). */
public class SplashActivity extends AppCompatActivity {
    private static final long SPLASH_DELAY_MS = 2000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable goToLogin = () -> {
        startActivity(new Intent(SplashActivity.this, LoginActivity.class));
        finish();
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        boolean isDarkMode = prefs.getBoolean("dark_theme", false);
        AppCompatDelegate.setDefaultNightMode(isDarkMode ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);

        UiUtils.enableFullScreen(this);
        setContentView(R.layout.activity_splash);
        handler.postDelayed(goToLogin, SPLASH_DELAY_MS);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(goToLogin);
        super.onDestroy();
    }
}
