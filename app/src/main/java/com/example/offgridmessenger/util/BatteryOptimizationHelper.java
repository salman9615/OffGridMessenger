package com.example.offgridmessenger.util;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import androidx.appcompat.app.AlertDialog;
import com.example.offgridmessenger.R;

public class BatteryOptimizationHelper {
    private static final String TAG = "BatteryOptHelper";

    public static boolean isIgnoringBatteryOptimizations(Context context) {
        if (context == null) return true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(context.getPackageName());
        }
        return true;
    }

    public static void requestIgnoreBatteryOptimization(Context context) {
        if (context == null) return;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                intent.setData(Uri.parse("package:" + context.getPackageName()));
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            }
        } catch (Exception e) {
            Log.e(TAG, "Error requesting battery optimization exemption", e);
            try {
                Intent intent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
            } catch (Exception ex) {
                Log.e(TAG, "Error opening battery optimization settings", ex);
            }
        }
    }

    public static String getDeviceOemGuide() {
        String manufacturer = Build.MANUFACTURER != null ? Build.MANUFACTURER.toLowerCase() : "";
        if (manufacturer.contains("samsung")) {
            return "Samsung Guide:\n1. Go to Settings -> Apps -> OffGrid Messenger.\n2. Tap Battery -> Select 'Unrestricted'.\n3. Go to Settings -> Device Care -> Battery -> Background usage limits -> Add OffGrid Messenger to 'Never sleeping apps'.";
        } else if (manufacturer.contains("xiaomi") || manufacturer.contains("redmi") || manufacturer.contains("poco")) {
            return "Xiaomi / MIUI Guide:\n1. Open Settings -> Apps -> Manage Apps -> OffGrid Messenger.\n2. Enable 'Autostart'.\n3. Tap Battery Saver -> Select 'No Restrictions'.";
        } else if (manufacturer.contains("oppo") || manufacturer.contains("realme")) {
            return "Oppo / Realme Guide:\n1. Go to Settings -> Battery -> App Battery Management -> OffGrid Messenger.\n2. Enable 'Allow background activity' and 'Allow autostart'.";
        } else if (manufacturer.contains("vivo")) {
            return "Vivo Guide:\n1. Go to Settings -> Battery -> High background power consumption.\n2. Turn ON toggle for OffGrid Messenger.";
        } else if (manufacturer.contains("oneplus")) {
            return "OnePlus Guide:\n1. Go to Settings -> Battery -> Battery Optimization -> OffGrid Messenger -> Select 'Don't Optimize'.";
        } else if (manufacturer.contains("huawei")) {
            return "Huawei Guide:\n1. Go to Settings -> Battery -> App Launch -> OffGrid Messenger.\n2. Turn OFF 'Manage automatically' and turn ON 'Auto-launch', 'Secondary launch', 'Run in background'.";
        } else {
            return "General Guide:\n1. Go to Settings -> Apps -> OffGrid Messenger -> Battery.\n2. Set Battery usage to 'Unrestricted' or 'Don't optimize'.";
        }
    }

    public static void showBatteryOptimizationDialog(Context context) {
        if (context == null) return;

        boolean isExcluded = isIgnoringBatteryOptimizations(context);
        String guide = getDeviceOemGuide();

        new AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.battery_opt_title))
            .setMessage(context.getString(R.string.battery_opt_message, isExcluded ? "Excluded ✓" : "Optimized (May be killed)", guide))
            .setPositiveButton(R.string.battery_opt_action, (dialog, which) -> requestIgnoreBatteryOptimization(context))
            .setNegativeButton(R.string.ok, null)
            .show();
    }
}
