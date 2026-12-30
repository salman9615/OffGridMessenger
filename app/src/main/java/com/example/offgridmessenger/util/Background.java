package com.example.offgridmessenger.util;

import android.app.Activity;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Runs slow work (password hashing) off the main thread. */
public final class Background {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();

    private Background() {}

    public static void execute(Runnable work) {
        EXECUTOR.execute(work);
    }

    /** Delivers the result on the main thread, unless the user has already left the screen. */
    public static <T> void run(Activity activity, Supplier<T> work, Consumer<T> done) {
        EXECUTOR.execute(() -> {
            T result = work.get();
            activity.runOnUiThread(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) done.accept(result);
            });
        });
    }
}
