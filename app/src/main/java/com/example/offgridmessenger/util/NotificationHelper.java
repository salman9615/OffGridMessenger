package com.example.offgridmessenger.util;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.example.offgridmessenger.R;
import com.example.offgridmessenger.ui.ChatActivity;

public class NotificationHelper {
    private static final String CHANNEL_ID = "offgrid_incoming_messages";
    private static final String CHANNEL_NAME = "OffGrid Incoming Messages";

    public static void showNotification(Context context, String peerId, String senderName, String messageText) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || senderName == null || peerId == null) return;

        int notifId = Math.abs(peerId.hashCode());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Notifications for incoming off-grid mesh messages");
            channel.enableVibration(true);
            channel.setShowBadge(true);
            nm.createNotificationChannel(channel);
        }

        Intent intent = new Intent(context, ChatActivity.class);
        intent.putExtra("EXTRA_PEER_ID", peerId);
        intent.putExtra("EXTRA_PEER_NAME", senderName);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);

        PendingIntent pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app)
            .setContentTitle(senderName)
            .setContentText(messageText)
            .setStyle(new NotificationCompat.BigTextStyle().bigText(messageText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                return;
            }
        }

        nm.notify(notifId, builder.build());
    }

    public static void clearNotificationForPeer(Context context, String peerId) {
        if (context == null || peerId == null) return;
        try {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int notifId = Math.abs(peerId.hashCode());
                nm.cancel(notifId);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
