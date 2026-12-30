package com.example.offgridmessenger.ui;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.example.offgridmessenger.databinding.ActivityRecoveryCodeBinding;

public class RecoveryCodeActivity extends AppCompatActivity {
    ActivityRecoveryCodeBinding b;

    @Override
    public void onCreate(Bundle s) {
        super.onCreate(s);
        b = ActivityRecoveryCodeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        String code = getIntent().getStringExtra("EXTRA_RECOVERY_CODE");
        if (code == null || code.isEmpty()) {
            // The code is not stored anywhere, so there is nothing to show.
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        b.recoveryCode.setText(code);

        b.continueButton.setEnabled(false);
        b.savedCheck.setOnCheckedChangeListener((v, c) -> b.continueButton.setEnabled(c));

        b.copyButton.setOnClickListener(v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(ClipData.newPlainText("Recovery code", b.recoveryCode.getText()));
                Toast.makeText(this, "Code copied to clipboard", Toast.LENGTH_SHORT).show();
            }
        });

        b.continueButton.setOnClickListener(v -> {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
        });
    }
}
