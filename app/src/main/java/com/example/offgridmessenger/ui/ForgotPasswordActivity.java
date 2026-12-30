package com.example.offgridmessenger.ui;

import android.content.Intent;
import android.os.Bundle;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.ActivityForgotPasswordBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserEntity;
import com.example.offgridmessenger.util.AuthLockoutHelper;
import com.example.offgridmessenger.util.Background;
import com.example.offgridmessenger.util.RecoveryCodes;
import java.util.Locale;

/** Lets the user reset a password only after proving they hold the recovery code. */
public class ForgotPasswordActivity extends AppCompatActivity {
    public static final String EXTRA_USERNAME = "EXTRA_USERNAME";
    public static final String EXTRA_RECOVERY_CODE = "EXTRA_RECOVERY_CODE";
    private ActivityForgotPasswordBinding b;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        b = ActivityForgotPasswordBinding.inflate(getLayoutInflater());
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

        b.continueButton.setOnClickListener(v -> {
            String username = b.username.getText().toString().trim().toLowerCase(Locale.ROOT);
            String code = b.codeInput.getText().toString().trim();

            b.usernameLayout.setError(null);
            b.codeLayout.setError(null);

            if (username.isEmpty()) {
                b.usernameLayout.setError(getString(R.string.username_required));
                return;
            }
            if (code.isEmpty()) {
                b.codeLayout.setError(getString(R.string.recovery_code_required));
                return;
            }

            if (AuthLockoutHelper.isLockedOut(this, username)) {
                long remainingSec = AuthLockoutHelper.getRemainingLockoutSeconds(this, username);
                b.codeLayout.setError(getString(R.string.err_account_locked, remainingSec));
                return;
            }

            UserEntity user = AppDatabase.getInstance(this).userDao().getUser(username);

            b.continueButton.setEnabled(false);
            Background.run(this,
                () -> user != null && RecoveryCodes.matches(code, user.recoveryCode),
                verified -> {
                    b.continueButton.setEnabled(true);
                    if (!verified) {
                        AuthLockoutHelper.recordFailedAttempt(this, username);
                        if (AuthLockoutHelper.isLockedOut(this, username)) {
                            long remainingSec = AuthLockoutHelper.getRemainingLockoutSeconds(this, username);
                            b.codeLayout.setError(getString(R.string.err_account_locked, remainingSec));
                        } else {
                            b.codeLayout.setError(getString(R.string.username_or_code_incorrect));
                        }
                        return;
                    }

                    AuthLockoutHelper.resetAttempts(this, username);
                    Intent intent = new Intent(this, ResetPasswordActivity.class);
                    intent.putExtra(EXTRA_USERNAME, user.username);
                    intent.putExtra(EXTRA_RECOVERY_CODE, code);
                    startActivity(intent);
                    finish();
                });
        });
    }
}
