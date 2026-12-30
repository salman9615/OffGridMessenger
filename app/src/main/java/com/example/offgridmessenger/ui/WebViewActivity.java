package com.example.offgridmessenger.ui;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.appcompat.app.AppCompatActivity;
import com.example.offgridmessenger.databinding.ActivityWebViewBinding;

/**
 * Mini Browser & Embedded Website component using WebViewClient and WebChromeClient
 * to satisfy Assignment 4 Task 3.
 */
public class WebViewActivity extends AppCompatActivity {
    private ActivityWebViewBinding b;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityWebViewBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        setSupportActionBar(b.toolbar);

        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("OffGrid Web Browser");
        }
        b.toolbar.setNavigationOnClickListener(v -> finish());

        WebSettings ws = b.webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);

        b.webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                super.onPageStarted(view, url, favicon);
                if (b != null) {
                    b.progressBar.setVisibility(View.VISIBLE);
                    b.urlInput.setText(url);
                }
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                if (b != null) {
                    b.progressBar.setVisibility(View.GONE);
                }
            }
        });

        b.webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (b != null) {
                    b.progressBar.setProgress(newProgress);
                }
            }
        });

        b.btnGo.setOnClickListener(v -> loadEnteredUrl());
        b.btnBack.setOnClickListener(v -> {
            if (b != null && b.webView.canGoBack()) b.webView.goBack();
        });
        b.btnForward.setOnClickListener(v -> {
            if (b != null && b.webView.canGoForward()) b.webView.goForward();
        });

        String initialUrl = getIntent().getStringExtra("EXTRA_URL");
        if (initialUrl == null || initialUrl.trim().isEmpty()) {
            initialUrl = "https://developer.android.com";
        }
        b.urlInput.setText(initialUrl);
        b.webView.loadUrl(initialUrl);
    }

    private void loadEnteredUrl() {
        String url = b.urlInput.getText().toString().trim();
        if (url.isEmpty()) return;
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            url = "https://" + url;
        }
        b.webView.loadUrl(url);
    }

    @Override
    public void onBackPressed() {
        if (b != null && b.webView.canGoBack()) {
            b.webView.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
