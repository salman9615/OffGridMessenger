package com.example.offgridmessenger.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.ActivityLoginBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserEntity;
import com.example.offgridmessenger.util.AuthLockoutHelper;
import com.example.offgridmessenger.util.Background;
import com.example.offgridmessenger.util.PasswordUtils;
import com.example.offgridmessenger.util.RecoveryCodes;
import com.example.offgridmessenger.util.Session;
import java.util.Locale;

public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding b;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);

        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        hashStoredRecoveryCodes(prefs);
        if (Session.isLoggedIn(this)) {
            startActivity(new Intent(this, HomeActivity.class));
            finish();
            return;
        }

        b = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(b.getRoot(), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return WindowInsetsCompat.CONSUMED;
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                finish();
            }
        });

        b.loginButton.setOnClickListener(v -> {
            String u = b.username.getText().toString().trim().toLowerCase(Locale.ROOT);
            String p = b.password.getText().toString();
            if (u.isEmpty() || p.isEmpty()) {
                b.errorText.setText(R.string.please_enter_your_username_and_pass);
                b.errorText.setVisibility(View.VISIBLE);
                return;
            }

            if (AuthLockoutHelper.isLockedOut(this, u)) {
                long remainingSec = AuthLockoutHelper.getRemainingLockoutSeconds(this, u);
                b.errorText.setText(getString(R.string.err_account_locked, remainingSec));
                b.errorText.setVisibility(View.VISIBLE);
                return;
            }

            AppDatabase db = AppDatabase.getInstance(this);
            UserEntity user = db.userDao().getUser(u);
            if (user == null) {
                AuthLockoutHelper.recordFailedAttempt(this, u);
                if (AuthLockoutHelper.isLockedOut(this, u)) {
                    long remainingSec = AuthLockoutHelper.getRemainingLockoutSeconds(this, u);
                    b.errorText.setText(getString(R.string.err_account_locked, remainingSec));
                } else {
                    b.errorText.setText(R.string.error_no_account_found);
                }
                b.errorText.setVisibility(View.VISIBLE);
                return;
            }

            b.errorText.setVisibility(View.GONE);
            setBusy(true);
            Background.run(this,
                () -> {
                    if (!PasswordUtils.verify(p, user.passwordHash)) return false;
                    if (PasswordUtils.needsRehash(user.passwordHash)) {
                        db.userDao().updatePassword(user.username, PasswordUtils.hash(p));
                    }
                    return true;
                },
                correct -> {
                    if (!correct) {
                        setBusy(false);
                        AuthLockoutHelper.recordFailedAttempt(this, u);
                        if (AuthLockoutHelper.isLockedOut(this, u)) {
                            long remainingSec = AuthLockoutHelper.getRemainingLockoutSeconds(this, u);
                            b.errorText.setText(getString(R.string.err_account_locked, remainingSec));
                        } else {
                            b.errorText.setText(R.string.error_incorrect_password);
                        }
                        b.errorText.setVisibility(View.VISIBLE);
                        return;
                    }

                    AuthLockoutHelper.resetAttempts(this, u);
                    Session.login(this, user.username);
                    prefs.edit()
                        .putString("fullName", user.fullName)
                        .apply();

                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        startActivity(new Intent(this, HomeActivity.class));
                        finish();
                    }, 400);
                });
        });

        b.registerLink.setOnClickListener(v -> startActivity(new Intent(this, RegisterActivity.class)));
        b.forgotLink.setOnClickListener(v -> startActivity(new Intent(this, ForgotPasswordActivity.class)));
    }

    private void setBusy(boolean busy) {
        b.loginButton.setEnabled(!busy);
        b.registerLink.setEnabled(!busy);
        b.forgotLink.setEnabled(!busy);
        if (busy) b.loginButton.setText(R.string.signing_in);
        else b.loginButton.setText(R.string.login);
    }

    /** One-time cleanup of plain-text codes saved by older versions. */
    private void hashStoredRecoveryCodes(SharedPreferences prefs) {
        prefs.edit().remove("recoveryCode").apply();
        AppDatabase db = AppDatabase.getInstance(this);
        Background.execute(() -> {
            for (UserEntity user : db.userDao().getAllUsers()) {
                if (user.recoveryCode != null && PasswordUtils.isLegacyPlain(user.recoveryCode)) {
                    db.userDao().updateRecoveryCode(user.username, RecoveryCodes.hash(user.recoveryCode));
                }
            }
        });
    }
}
