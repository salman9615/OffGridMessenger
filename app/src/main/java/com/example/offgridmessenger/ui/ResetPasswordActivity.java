package com.example.offgridmessenger.ui;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import com.example.offgridmessenger.databinding.ActivityResetPasswordBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserEntity;
import com.example.offgridmessenger.util.Background;
import com.example.offgridmessenger.util.PasswordUtils;
import com.example.offgridmessenger.util.RecoveryCodes;

public class ResetPasswordActivity extends AppCompatActivity {
    ActivityResetPasswordBinding b;

    @Override
    public void onCreate(Bundle s) {
        super.onCreate(s);
        b = ActivityResetPasswordBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        b.resetButton.setOnClickListener(v -> {
            String pass = b.newPassword.getText().toString();
            String confirm = b.confirmPassword.getText().toString();

            if (pass.isEmpty() || confirm.isEmpty()) {
                Toast.makeText(this, "Please fill in both fields", Toast.LENGTH_SHORT).show();
                return;
            }
            if (pass.length() < 6) {
                Toast.makeText(this, "Password must be at least 6 characters", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!pass.equals(confirm)) {
                Toast.makeText(this, "Passwords do not match", Toast.LENGTH_SHORT).show();
                return;
            }

            String username = getIntent().getStringExtra(ForgotPasswordActivity.EXTRA_USERNAME);
            String code = getIntent().getStringExtra(ForgotPasswordActivity.EXTRA_RECOVERY_CODE);
            UserEntity user = username == null ? null
                    : AppDatabase.getInstance(this).userDao().getUser(username);

            b.resetButton.setEnabled(false);
            String newCode = RecoveryCodes.generate();
            Background.run(this,
                () -> {
                    // Checked again here, so this screen alone can never change a password.
                    if (user == null || !RecoveryCodes.matches(code, user.recoveryCode)) return null;
                    return new String[] { PasswordUtils.hash(pass), RecoveryCodes.hash(newCode) };
                },
                hashes -> {
                    if (hashes == null) {
                        Toast.makeText(this, "Verification failed. Please start again.", Toast.LENGTH_SHORT).show();
                        finish();
                        return;
                    }
                    // The used code stops working; the user gets a new one.
                    AppDatabase.getInstance(this).userDao().resetCredentials(user.username, hashes[0], hashes[1]);
                    Toast.makeText(this, "Password updated successfully!", Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent(this, RecoveryCodeActivity.class);
                    intent.putExtra("EXTRA_RECOVERY_CODE", newCode);
                    startActivity(intent);
                    finish();
                });
        });
    }
}
