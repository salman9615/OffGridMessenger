package com.example.offgridmessenger.util;

import android.content.Context;
import android.os.Build;
import android.util.Log;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CrashLogger {
    private static final String TAG = "CrashLogger";
    private static final String FILE_NAME = "crash_logs.txt";
    private static boolean initialized = false;

    public static synchronized void init(Context context) {
        if (initialized || context == null) return;
        initialized = true;

        Context appContext = context.getApplicationContext();
        Thread.UncaughtExceptionHandler defaultHandler = Thread.getDefaultUncaughtExceptionHandler();

        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            try {
                logCrash(appContext, thread, throwable);
            } catch (Exception e) {
                Log.e(TAG, "Failed to log crash locally", e);
            }
            if (defaultHandler != null) {
                defaultHandler.uncaughtException(thread, throwable);
            }
        });
    }

    public static void logCrash(Context context, Thread thread, Throwable throwable) {
        if (context == null || throwable == null) return;
        try {
            String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
            StringWriter sw = new StringWriter();
            PrintWriter pw = new PrintWriter(sw);
            throwable.printStackTrace(pw);

            String threadName = thread != null ? thread.getName() : "Unknown";
            String entry = "----------------------------------------\n"
                    + "Timestamp: " + time + "\n"
                    + "Thread: " + threadName + "\n"
                    + "Device: " + Build.MANUFACTURER + " " + Build.MODEL + " (SDK " + Build.VERSION.SDK_INT + ")\n"
                    + "Exception: " + sw.toString() + "\n";

            Log.e(TAG, "UNCAUGHT CRASH CAPTURED:\n" + entry);

            File file = new File(context.getFilesDir(), FILE_NAME);
            FileOutputStream fos = new FileOutputStream(file, true);
            fos.write(entry.getBytes());
            fos.close();
        } catch (Exception e) {
            Log.e(TAG, "Error writing crash log to disk", e);
        }
    }

    public static String getLogs(Context context) {
        if (context == null) return "";
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            if (!file.exists()) return "No crash logs recorded.";

            FileInputStream fis = new FileInputStream(file);
            byte[] bytes = new byte[(int) file.length()];
            int read = fis.read(bytes);
            fis.close();
            if (read <= 0) return "No crash logs recorded.";
            return new String(bytes, 0, read);
        } catch (Exception e) {
            Log.e(TAG, "Error reading crash logs", e);
            return "Error reading crash logs: " + e.getMessage();
        }
    }

    public static void clearLogs(Context context) {
        if (context == null) return;
        try {
            File file = new File(context.getFilesDir(), FILE_NAME);
            if (file.exists()) {
                file.delete();
            }
        } catch (Exception e) {
            Log.e(TAG, "Error clearing crash logs", e);
        }
    }
}
