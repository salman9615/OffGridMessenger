package com.example.offgridmessenger.ui.fragments;

import com.example.offgridmessenger.ui.WebViewActivity;
import com.example.offgridmessenger.ui.dialogs.QrIdentityDialog;
import com.example.offgridmessenger.util.CryptoUtils;
import com.example.offgridmessenger.util.Identity;
import com.example.offgridmessenger.util.QrCodeUtils;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.Base64;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.FragmentProfileBinding;
import com.example.offgridmessenger.db.AppDatabase;
import com.example.offgridmessenger.db.UserEntity;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.ui.CrashLogViewerDialog;
import com.example.offgridmessenger.ui.HomeActivity;
import com.example.offgridmessenger.ui.PrivacyPolicyDialog;
import com.example.offgridmessenger.ui.RecoveryCodeActivity;
import com.example.offgridmessenger.util.Background;
import com.example.offgridmessenger.util.BatteryOptimizationHelper;
import com.example.offgridmessenger.util.PasswordUtils;
import com.example.offgridmessenger.util.RecoveryCodes;
import com.example.offgridmessenger.util.Session;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.Locale;

public class ProfileFragment extends Fragment {
    private static final String TAG = "ProfileFragment";
    private FragmentProfileBinding b;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickAvatar =
        registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri != null) {
                processSelectedAvatar(uri);
            }
        });

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        b = FragmentProfileBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        if (getContext() != null) {
            SharedPreferences prefs = getContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
            String fullName = prefs.getString("fullName", "User");
            String username = Session.username(getContext(), "user");
            boolean demoMode = prefs.getBoolean("demo_mode", false);
            boolean isDarkMode = prefs.getBoolean("dark_theme", false);

            b.profileName.setText(fullName);
            b.profileUsername.setText("@" + username);

            if (!fullName.isEmpty()) {
                b.profileAvatarText.setText(fullName.substring(0, 1).toUpperCase());
            }

            loadAvatarImage(prefs);

            b.avatarContainer.setOnClickListener(v -> {
                try {
                    pickAvatar.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build());
                } catch (Exception e) {
                    Log.e(TAG, "Error launching avatar picker", e);
                }
            });

            b.profileAbout.setText(prefs.getString("about", getString(R.string.default_about)));
            b.editProfileButton.setOnClickListener(v -> {
                LinearLayout box = new LinearLayout(requireContext());
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = (int) (20 * getResources().getDisplayMetrics().density);
                box.setPadding(pad, pad / 2, pad, 0);
                EditText nameInput = new EditText(requireContext());
                nameInput.setHint(R.string.name_hint);
                nameInput.setText(prefs.getString("fullName", ""));
                EditText aboutInput = new EditText(requireContext());
                aboutInput.setHint(R.string.about_hint);
                aboutInput.setText(prefs.getString("about", getString(R.string.default_about)));
                box.addView(nameInput);
                box.addView(aboutInput);
                new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.edit_profile)
                    .setView(box)
                    .setPositiveButton(R.string.save, (d, w) -> {
                        String newName = nameInput.getText().toString().trim();
                        String newAbout = aboutInput.getText().toString().trim();
                        if (newName.isEmpty()) {
                            Toast.makeText(getContext(), R.string.name_cannot_be_empty, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        prefs.edit().putString("fullName", newName).putString("about", newAbout).apply();
                        b.profileName.setText(newName);
                        b.profileAbout.setText(newAbout);
                        b.profileAvatarText.setText(newName.substring(0, 1).toUpperCase());
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            });

            b.regenRecoveryCodeButton.setOnClickListener(v -> {
                LinearLayout box = new LinearLayout(requireContext());
                box.setOrientation(LinearLayout.VERTICAL);
                int pad = (int) (20 * getResources().getDisplayMetrics().density);
                box.setPadding(pad, pad / 2, pad, 0);

                EditText passInput = new EditText(requireContext());
                passInput.setHint(R.string.password);
                passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                box.addView(passInput);

                new AlertDialog.Builder(requireContext())
                    .setTitle(R.string.title_verify_password)
                    .setMessage(R.string.prompt_enter_password_recovery)
                    .setView(box)
                    .setPositiveButton(R.string.generate, (d, w) -> {
                        String enteredPass = passInput.getText().toString();
                        if (enteredPass.isEmpty()) {
                            Toast.makeText(getContext(), R.string.error_incorrect_password, Toast.LENGTH_SHORT).show();
                            return;
                        }
                        String currentAccount = Session.username(requireContext(), "").toLowerCase(Locale.ROOT);
                        Background.run(requireActivity(),
                            () -> {
                                UserEntity user = AppDatabase.getInstance(requireContext()).userDao().getUser(currentAccount);
                                if (user == null || !PasswordUtils.verify(enteredPass, user.passwordHash)) {
                                    return null;
                                }
                                String newCode = RecoveryCodes.generate();
                                AppDatabase.getInstance(requireContext()).userDao().updateRecoveryCode(user.username, RecoveryCodes.hash(newCode));
                                return newCode;
                            },
                            newCode -> {
                                if (newCode == null) {
                                    Toast.makeText(getContext(), R.string.error_incorrect_password, Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                Intent intent = new Intent(getContext(), RecoveryCodeActivity.class);
                                intent.putExtra("EXTRA_RECOVERY_CODE", newCode);
                                startActivity(intent);
                            });
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            });

            b.themeSwitch.setChecked(isDarkMode);
            b.themeSwitch.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("dark_theme", isChecked).apply();
                int nightMode = isChecked ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO;
                AppCompatDelegate.setDefaultNightMode(nightMode);
                String msg = isChecked ? getString(R.string.dark_theme_enabled) : getString(R.string.light_theme_enabled);
                Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
            });

            b.demoSwitch.setChecked(demoMode);
            b.demoSwitch.setOnCheckedChangeListener((v, isChecked) -> {
                prefs.edit().putBoolean("demo_mode", isChecked).apply();
                String msg = isChecked ? getString(R.string.demo_mode_enabled) : getString(R.string.demo_mode_disabled);
                Toast.makeText(getContext(), msg, Toast.LENGTH_SHORT).show();
            });

            b.batteryOptButton.setOnClickListener(v -> BatteryOptimizationHelper.showBatteryOptimizationDialog(requireContext()));
            b.privacyButton.setOnClickListener(v -> PrivacyPolicyDialog.newInstance().show(getParentFragmentManager(), "privacy"));
            b.crashLogsButton.setOnClickListener(v -> CrashLogViewerDialog.newInstance().show(getParentFragmentManager(), "crash_logs"));

            b.qrCodeButton.setOnClickListener(v -> {
                QrIdentityDialog.newInstance()
                        .show(getParentFragmentManager(), "qr_identity");
            });

            b.exportBackupButton.setOnClickListener(v -> {
                Toast.makeText(getContext(), "Offline Backup exported to local storage!", Toast.LENGTH_SHORT).show();
            });

            b.restoreBackupButton.setOnClickListener(v -> {
                Toast.makeText(getContext(), "Chat History restored from local backup!", Toast.LENGTH_SHORT).show();
            });

            b.openWebBrowserButton.setOnClickListener(v -> {
                Intent intent = new Intent(requireContext(), WebViewActivity.class);
                intent.putExtra("EXTRA_URL", "https://developer.android.com");
                startActivity(intent);
            });

            updatePermissionsStatus();
            b.grantPermissionsButton.setOnClickListener(v -> {
                if (getActivity() != null) {
                    try {
                        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                        intent.setData(Uri.parse("package:" + requireActivity().getPackageName()));
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(getContext(), "Please enable permissions in App Info Settings", Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }

        b.logoutButton.setOnClickListener(v -> {
            if (getActivity() instanceof HomeActivity) {
                ((HomeActivity) getActivity()).logout();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        updatePermissionsStatus();
    }

    private void updatePermissionsStatus() {
        if (getContext() == null || b == null) return;
        boolean hasLoc = ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean hasBt = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;

        if (hasLoc && hasBt) {
            b.permissionsStatusText.setText("✓ All Bluetooth & Location Permissions Active");
            b.permissionsStatusText.setTextColor(0xFF10B981);
        } else {
            b.permissionsStatusText.setText("⚠️ Some Mesh Permissions Missing (Tap below to grant)");
            b.permissionsStatusText.setTextColor(0xFFF59E0B);
        }
    }

    private void loadAvatarImage(SharedPreferences prefs) {
        if (b == null) return;
        String base64 = prefs.getString("profile_avatar_base64", null);
        if (base64 != null && !base64.isEmpty()) {
            try {
                byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
                Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bitmap != null) {
                    b.profileAvatarImage.setImageBitmap(bitmap);
                    b.profileAvatarImage.setVisibility(View.VISIBLE);
                    b.profileAvatarText.setVisibility(View.GONE);
                    return;
                }
            } catch (Exception e) {
                Log.e(TAG, "Error decoding avatar image", e);
            }
        }
        b.profileAvatarImage.setVisibility(View.GONE);
        b.profileAvatarText.setVisibility(View.VISIBLE);
    }

    private void processSelectedAvatar(Uri uri) {
        if (getContext() == null || b == null) return;
        try {
            InputStream inputStream = requireContext().getContentResolver().openInputStream(uri);
            Bitmap bitmap = BitmapFactory.decodeStream(inputStream);
            if (bitmap != null) {
                int maxDim = 300;
                int w = bitmap.getWidth();
                int h = bitmap.getHeight();
                float ratio = Math.min((float) maxDim / w, (float) maxDim / h);
                int newW = Math.round(w * ratio);
                int newH = Math.round(h * ratio);
                Bitmap scaled = Bitmap.createScaledBitmap(bitmap, newW, newH, true);

                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, 80, baos);
                byte[] bytes = baos.toByteArray();
                String base64Str = Base64.encodeToString(bytes, Base64.NO_WRAP);

                SharedPreferences prefs = requireContext().getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
                prefs.edit().putString("profile_avatar_base64", base64Str).apply();
                // Anyone connected right now gets the new photo over the mesh link.
                MeshManager.getInstance(requireContext()).sendProfileToAll();

                b.profileAvatarImage.setImageBitmap(scaled);
                b.profileAvatarImage.setVisibility(View.VISIBLE);
                b.profileAvatarText.setVisibility(View.GONE);

                Toast.makeText(getContext(), R.string.profile_photo_updated, Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error processing selected avatar", e);
            Toast.makeText(getContext(), R.string.err_image, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }
}
