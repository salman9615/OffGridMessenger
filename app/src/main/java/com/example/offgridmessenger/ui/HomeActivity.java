package com.example.offgridmessenger.ui;

import com.example.offgridmessenger.ui.dialogs.QrIdentityDialog;
import com.example.offgridmessenger.util.BatteryOptimizationHelper;
import com.example.offgridmessenger.util.Session;
import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;
import androidx.fragment.app.Fragment;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.databinding.ActivityHomeBinding;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.service.OffGridMeshService;
import com.example.offgridmessenger.ui.fragments.ChatsFragment;
import com.example.offgridmessenger.ui.fragments.DashboardFragment;
import com.example.offgridmessenger.ui.fragments.NearbyFragment;
import com.example.offgridmessenger.ui.fragments.ProfileFragment;
import com.example.offgridmessenger.util.UiUtils;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

public class HomeActivity extends AppCompatActivity implements MeshManager.MeshListener {
    ActivityHomeBinding b;
    private static final int PERMISSION_REQUEST_CODE = 1001;
    private boolean isBtPromptRequested = false;

    public static final int TAB_HOME = 0;
    public static final int TAB_CHATS = 1;
    public static final int TAB_NEARBY = 2;
    public static final int TAB_PROFILE = 3;

    @Override
    public void onCreate(Bundle s) {
        super.onCreate(s);
        UiUtils.enableFullScreen(this);
        b = ActivityHomeBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        setSupportActionBar(b.toolbar);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
            this, b.drawerLayout, b.toolbar, R.string.drawer_open, R.string.drawer_close
        );
        b.drawerLayout.addDrawerListener(toggle);
        toggle.syncState();

        b.navView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.drawer_home || id == R.id.drawer_chats) {
                openTab(TAB_CHATS);
            } else if (id == R.id.drawer_nearby) {
                openTab(TAB_NEARBY);
            } else if (id == R.id.drawer_profile) {
                openTab(TAB_PROFILE);
            } else if (id == R.id.drawer_logout) {
                logout();
            }
            b.drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });

        if (checkAndRequestPermissions()) {
            checkSystemServicesAndStartMesh();
        }

        setupBottomNavigation();
        show(new ChatsFragment());
    }

    private void setupBottomNavigation() {
        b.bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_nearby) {
                show(new NearbyFragment());
            } else if (id == R.id.nav_profile) {
                show(new ProfileFragment());
            } else {
                show(new ChatsFragment());
            }
            return true;
        });
    }

    /** Selects a tab index. */
    public void openTab(int index) {
        if (index == TAB_NEARBY) {
            b.bottomNav.setSelectedItemId(R.id.nav_nearby);
        } else if (index == TAB_PROFILE) {
            b.bottomNav.setSelectedItemId(R.id.nav_profile);
        } else {
            b.bottomNav.setSelectedItemId(R.id.nav_chats);
        }
    }

    public void showAboutDialog() {
        new AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(R.string.about_message)
            .setPositiveButton("OK", null)
            .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        MeshManager.getInstance(this).addListener(this);
        if (hasAllPermissions()) {
            checkSystemServicesAndStartMesh();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        MeshManager.getInstance(this).removeListener(this);
    }

    private void checkSystemServicesAndStartMesh() {
        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        boolean locationEnabled = lm != null && (lm.isProviderEnabled(LocationManager.GPS_PROVIDER) || lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER));

        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter btAdapter = bm != null ? bm.getAdapter() : null;
        boolean btEnabled = btAdapter != null && btAdapter.isEnabled();

        if (!btEnabled && !isBtPromptRequested) {
            isBtPromptRequested = true;
            Toast.makeText(this, "Bluetooth is required for OffGrid P2P mesh discovery", Toast.LENGTH_SHORT).show();
            try {
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || 
                    ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) {
                    Intent enableBtIntent = new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE);
                    startActivity(enableBtIntent);
                }
            } catch (Exception e) {
                Toast.makeText(this, "Please enable Bluetooth in settings", Toast.LENGTH_SHORT).show();
            }
        } else if (btEnabled) {
            isBtPromptRequested = false;
        }

        if (!locationEnabled) {
            new AlertDialog.Builder(this)
                .setTitle("Location Services Required")
                .setMessage("Android requires Location Services to be enabled for nearby Bluetooth & Wi-Fi P2P device discovery.")
                .setPositiveButton("Turn On", (dialog, which) -> startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)))
                .setNegativeButton("Cancel", null)
                .show();
            return;
        }

        SharedPreferences prefs = getSharedPreferences("offgrid_user", MODE_PRIVATE);
        String username = Session.username(this, "OffGridUser");
        MeshManager.getInstance(this).startMesh(username);

        try {
            Intent serviceIntent = new Intent(this, OffGridMeshService.class);
            ContextCompat.startForegroundService(this, serviceIntent);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onConnectionRequested(String endpointId, String peerId, String peerName) {
        runOnUiThread(() -> {
            if (isFinishing() || isDestroyed()) return;
            // The ID snippet lets you tell apart two people who use the same name.
            String who = peerName + " (ID " + peerId.substring(0, Math.min(8, peerId.length())) + ")";
            new AlertDialog.Builder(this)
                .setTitle("Incoming Connection Request")
                .setMessage(who + " wants to connect to your OffGrid Mesh network. Do you accept?")
                .setPositiveButton("Accept", (dialog, which) -> {
                    MeshManager.getInstance(this).acceptConnection(endpointId);
                    Toast.makeText(this, "Connecting with " + peerName + "...", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Reject", (dialog, which) -> {
                    MeshManager.getInstance(this).rejectConnection(endpointId);
                    Toast.makeText(this, "Connection rejected", Toast.LENGTH_SHORT).show();
                })
                .setCancelable(false)
                .show();
        });
    }

    @Override
    public void onPeerDiscovered(String endpointId, String peerId, String peerName) {}

    @Override
    public void onPeerConnected(String endpointId, String peerId, String peerName) {
        runOnUiThread(() -> Toast.makeText(this, "Connected to " + peerName + "!", Toast.LENGTH_SHORT).show());
    }

    @Override
    public void onPeerDisconnected(String endpointId) {}

    @Override
    public void onMessageReceived(String endpointId, String peerId, String peerName, String messageText) {}

    /** The mesh only needs these. Declining the microphone or notifications must not stop chat from working. */
    private boolean hasAllPermissions() {
        List<String> permissions = getCorePermissions();
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    /** Needed for discovery and connections. */
    private List<String> getCorePermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            permissions.add(Manifest.permission.BLUETOOTH_SCAN);
            permissions.add(Manifest.permission.BLUETOOTH_ADVERTISE);
            permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.NEARBY_WIFI_DEVICES);
        }
        return permissions;
    }

    /** Core permissions plus the optional ones (voice notes, notifications), all asked for at once. */
    private List<String> getRequiredPermissions() {
        List<String> permissions = getCorePermissions();
        permissions.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        return permissions;
    }

    private boolean checkAndRequestPermissions() {
        List<String> permissions = getRequiredPermissions();
        List<String> needed = new ArrayList<>();
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                needed.add(p);
            }
        }

        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), PERMISSION_REQUEST_CODE);
            return false;
        }
        return true;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (hasAllPermissions()) {
                checkSystemServicesAndStartMesh();
            } else {
                Toast.makeText(this, "Location, Bluetooth and Nearby devices permissions are required for OffGrid P2P mesh scanning", Toast.LENGTH_LONG).show();
            }
        }
    }

    void show(Fragment f) {
        getSupportFragmentManager().beginTransaction()
                .setCustomAnimations(android.R.anim.fade_in, android.R.anim.fade_out)
                .replace(R.id.fragmentContainer, f)
                .commit();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu m) {
        getMenuInflater().inflate(R.menu.home_menu, m);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem i) {
        int id = i.getItemId();
        if (id == R.id.action_qr_code) {
            QrIdentityDialog.newInstance()
                    .show(getSupportFragmentManager(), "qr_identity");
            return true;
        } else if (id == R.id.action_logout) {
            logout();
            return true;
        } else if (id == R.id.action_about) {
            showAboutDialog();
            return true;
        } else if (id == R.id.action_refresh) {
            MeshManager mesh = MeshManager.getInstance(this);
            mesh.stopMesh();
            mesh.startMesh(Session.username(this, "OffGridUser"));
            Toast.makeText(this, "Mesh refreshed & restarted", Toast.LENGTH_SHORT).show();
            return true;
        } else if (id == R.id.action_battery_guide) {
            BatteryOptimizationHelper.showBatteryOptimizationDialog(this);
            return true;
        } else if (id == R.id.action_privacy_policy) {
            PrivacyPolicyDialog.newInstance().show(getSupportFragmentManager(), "privacy");
            return true;
        } else if (id == R.id.action_crash_logs) {
            CrashLogViewerDialog.newInstance().show(getSupportFragmentManager(), "crash_logs");
            return true;
        }
        return super.onOptionsItemSelected(i);
    }

    public void logout() {
        Session.logout(this);

        MeshManager.getInstance(this).stopMesh();
        try {
            stopService(new Intent(this, OffGridMeshService.class));
        } catch (Exception ignored) {}

        startActivity(new Intent(this, LoginActivity.class));
        finish();
    }
}
