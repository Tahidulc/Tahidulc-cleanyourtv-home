package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;

import com.gathin.homefieldtv.prefs.Imax;

/**
 * Looks for bars baked into the video while IMAX is on: every few seconds a small copy of the picture (PixelCopy of the
 * video's surface, 192 pixels wide), measured by Imax for dark rows over and under; three looks that agree give the
 * picture's real shape, and IMAX zooms past the bars to it. Skipped for a picture whose shape can't hold bars to look
 * for (a stream already as wide as a film, or 4:3), and where the surface can't be copied (protected pictures): then
 * the picture's own shape stands. Main thread; the copy is made by the system on its own thread.
 */
final class ImaxScan {
    interface Host {
        /** The video's width over height; 0 when not known. */
        float videoAspect();

        /** The picture's shape inside its bars has changed (the video's own shape when there are none). */
        void shape(float contentAspect);
    }

    private final SurfaceView surface;
    private final Host host;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler copyThread;
    private Imax.Tracker tracker = new Imax.Tracker(0f);
    private float trackedFor, last;
    private Bitmap bmp;
    private boolean running, busy;
    /** Copies in a row that held the screen's drawing too long (see PictureWatch.SLOW_MS). */
    private int slowCopies;

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            look();
            main.postDelayed(this, Imax.SCAN_MS);
        }
    };

    ImaxScan(SurfaceView surface, Host host) {
        this.surface = surface;
        this.host = host;
        android.os.HandlerThread t = new android.os.HandlerThread("imax-scan", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        copyThread = new Handler(t.getLooper());
    }

    void start() {
        if (running) return;
        running = true;
        main.postDelayed(tick, 1_500L);
    }

    void stop() {
        running = false;
        main.removeCallbacks(tick);
    }

    /** A new picture (channel, film, size): forgets what it saw. */
    void reset() {
        slowCopies = 0;
        tracker.reset();
        trackedFor = 0f;
        last = 0f;
    }

    void release() {
        stop();
        copyThread.getLooper().quit();
    }

    private void look() {
        float va = host.videoAspect();
        if (busy || slowCopies >= PictureWatch.SLOW_COPIES || !Imax.worthScanning(va) || surface.getWidth() < 16 || surface.getHeight() < 16
                || !surface.getHolder().getSurface().isValid()) return;
        if (Math.abs(va - trackedFor) > 0.01f) {
            tracker = new Imax.Tracker(va);
            trackedFor = va;
        }
        int w = Imax.SCAN_W, h = Math.max(8, Math.round(w * surface.getHeight() / (float) surface.getWidth()));
        if (bmp == null || bmp.getWidth() != w || bmp.getHeight() != h) bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        busy = true;
        long asked = android.os.SystemClock.uptimeMillis();
        try {
            PixelCopy.request(surface, bmp, result -> {
                // The copy is drawn on the app's drawing thread: SLOW_COPIES slow ones in a row (a 4K picture on a TV that
                // untiles it first) and this picture isn't scanned again, rather than stall the screen every few seconds.
                boolean slow = android.os.SystemClock.uptimeMillis() - asked >= PictureWatch.SLOW_MS;
                int[] px = null;
                if (result == PixelCopy.SUCCESS) {
                    px = new int[w * h];
                    bmp.getPixels(px, 0, w, 0, 0, w, h);
                }
                int[] pixels = px;
                main.post(() -> {
                    busy = false;
                    slowCopies = slow ? slowCopies + 1 : 0;
                    if (!running || pixels == null) return;
                    float c = tracker.add(Imax.bars(pixels, w, h), h);
                    if (Math.abs(c - last) > 0.02f) {
                        last = c;
                        host.shape(c);
                    }
                });
            }, copyThread);
        } catch (RuntimeException e) {
            busy = false;
        }
    }
}
