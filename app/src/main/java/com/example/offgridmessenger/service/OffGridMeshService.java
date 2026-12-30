package com.example.offgridmessenger.service;

import com.example.offgridmessenger.util.Session;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.IBinder;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.mesh.MeshManager;
import com.example.offgridmessenger.receiver.BluetoothStateReceiver;
import com.example.offgridmessenger.ui.HomeActivity;

public class OffGridMeshService extends Service {
    private static final String CHANNEL_ID = "offgrid_bg_mesh_channel";
    private static final int NOTIFICATION_ID = 2001;
    private BluetoothStateReceiver btReceiver;

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
        try {
            btReceiver = new BluetoothStateReceiver();
            IntentFilter filter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
            registerReceiver(btReceiver, filter);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            startForeground(NOTIFICATION_ID, buildForegroundNotification());
        } catch (Exception e) {
            // Android refuses this when the needed runtime permissions are missing; stop cleanly instead of crashing.
            android.util.Log.e("OffGridMeshService", "Could not start foreground service: " + e.getMessage(), e);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!Session.isLoggedIn(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        String username = Session.username(this, "OffGridUser");
        MeshManager.getInstance(getApplicationContext()).startMesh(username);

        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (btReceiver != null) {
            try {
                unregisterReceiver(btReceiver);
            } catch (Exception ignored) {}
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "OffGrid Background Service",
                NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Keeps OffGrid P2P Mesh active in the background for incoming messages");
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildForegroundNotification() {
        Intent intent = new Intent(this, HomeActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
            this, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("OffGrid Mesh Active")
            .setContentText("Listening for nearby mesh messages...")
            .setSmallIcon(R.drawable.ic_app)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
