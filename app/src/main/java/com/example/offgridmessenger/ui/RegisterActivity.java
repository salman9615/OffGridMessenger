package com.example.offgridmessenger.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.util.Patterns;
import android.widget.ArrayAdapter;
import android.widget.Toast;
import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.ActivityRegisterBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserEntity;
import com.example.offgridmessenger.util.Background;
import com.example.offgridmessenger.util.PasswordUtils;
import com.example.offgridmessenger.util.RecoveryCodes;
import com.example.offgridmessenger.util.Session;
import java.util.Locale;
import java.util.UUID;

public class RegisterActivity extends AppCompatActivity {
    private ActivityRegisterBinding b;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        EdgeToEdge.enable(this);
        super.onCreate(savedInstanceState);
        b = ActivityRegisterBinding.inflate(getLayoutInflater());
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

        String[] qs = {
            getString(R.string.question_1),
            getString(R.string.question_2),
            getString(R.string.question_3),
            getString(R.string.question_4),
            getString(R.string.question_5)
        };
        b.securityQuestion.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, qs));
        b.securityQuestion.setText(qs[0], false);

        b.createButton.setOnClickListener(v -> {
            String name = b.fullName.getText().toString().trim();
            String email = b.emailAddress.getText().toString().trim();
            String user = b.username.getText().toString().trim().toLowerCase(Locale.ROOT);
            String pass = b.password.getText().toString();
            String confirm = b.confirmPassword.getText().toString();

            if (name.isEmpty() || email.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                Toast.makeText(this, R.string.err_fill_all_fields, Toast.LENGTH_SHORT).show();
                return;
            }

            if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                Toast.makeText(this, R.string.err_invalid_email, Toast.LENGTH_SHORT).show();
                return;
            }

            if (!pass.equals(confirm)) {
                Toast.makeText(this, R.string.err_passwords_dont_match, Toast.LENGTH_SHORT).show();
                return;
            }

            if (pass.length() < 6) {
                Toast.makeText(this, R.string.err_password_too_short, Toast.LENGTH_SHORT).show();
                return;
            }

            if (AppDatabase.getInstance(this).userDao().getUser(user) != null) {
                Toast.makeText(this, R.string.err_username_taken, Toast.LENGTH_SHORT).show();
                return;
            }

            String recoveryCode = RecoveryCodes.generate();

            b.createButton.setEnabled(false);
            Background.run(this,
                () -> {
                    UserEntity entity = new UserEntity(user, name, PasswordUtils.hash(pass), RecoveryCodes.hash(recoveryCode));
                    entity.userId = UUID.randomUUID().toString();
                    return entity;
                },
                userEntity -> {
                    AppDatabase.getInstance(this).userDao().insertUser(userEntity);

                    Session.login(this, user);
                    SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
                    prefs.edit()
                        .putString("fullName", name)
                        .putString("email", email)
                        .apply();

                    Intent intent = new Intent(this, RecoveryCodeActivity.class);
                    intent.putExtra("EXTRA_RECOVERY_CODE", recoveryCode);
                    startActivity(intent);
                    finish();
                });
        });
    }
}
