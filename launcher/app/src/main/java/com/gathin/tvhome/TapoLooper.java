package com.gathin.tvhome;

import android.os.Looper;
import android.os.Process;
import android.util.Log;

import java.util.concurrent.CountDownLatch;

/**
 * The thread the camera's players run on, one for all of them. Media3 checks the camera's RTSP messages with a plain
 * exception, thrown on this thread: one garbled message as the stream connected closed the whole launcher (seen on a
 * Google TV Streamer), and with it Android forgot it as Home. Here such a message is logged and passed over; a stream
 * that does not recover has no picture in time and starts again as after any failure.
 */
final class TapoLooper {
    private static final String TAG = "TvHome.Tapo";
    private static Looper looper;

    private TapoLooper() {}

    static synchronized Looper get() {
        if (looper != null) return looper;
        CountDownLatch ready = new CountDownLatch(1);
        Looper[] made = new Looper[1];
        Thread t = new Thread(() -> {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
            Looper.prepare();
            made[0] = Looper.myLooper();
            ready.countDown();
            run(Looper::loop);
        }, "tapo-player");
        t.setDaemon(true);
        t.start();
        try {
            ready.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        // Not ready (this thread was interrupted): the main looper is never used for it, the player makes its own.
        return looper = made[0];
    }

    /** Runs loop until it ends by itself, starting it again after a message that threw. */
    static void run(Runnable loop) {
        while (true) {
            try {
                loop.run();
                return;
            } catch (RuntimeException e) {
                Log.w(TAG, "a camera message was passed over: " + e.getClass().getSimpleName());
            }
        }
    }
}
