package com.example.offgridmessenger.receiver;

import com.example.offgridmessenger.util.Session;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.core.content.ContextCompat;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.service.OffGridMeshService;

public class BluetoothStateReceiver extends BroadcastReceiver {
    private static final String TAG = "BluetoothStateReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) {
            int state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (state == BluetoothAdapter.STATE_ON && Session.isLoggedIn(context)) {
                Log.d(TAG, "Bluetooth turned ON! Automatically starting background mesh service...");
                SharedPreferences prefs = context.getSharedPreferences("offgrid_user", Context.MODE_PRIVATE);
                String username = Session.username(context, "OffGridUser");

                try {
                    Intent serviceIntent = new Intent(context, OffGridMeshService.class);
                    ContextCompat.startForegroundService(context, serviceIntent);
                } catch (Exception e) {
                    Log.e(TAG, "Error starting background service on Bluetooth ON: " + e.getMessage(), e);
                }

                new Handler(Looper.getMainLooper()).postDelayed(() -> {
                    MeshManager.getInstance(context.getApplicationContext()).startMesh(username);
                }, 1500);
            } else if (state == BluetoothAdapter.STATE_OFF) {
                Log.d(TAG, "Bluetooth turned OFF! Pausing mesh...");
                MeshManager.getInstance(context.getApplicationContext()).stopMesh();
            }
        }
    }
}
