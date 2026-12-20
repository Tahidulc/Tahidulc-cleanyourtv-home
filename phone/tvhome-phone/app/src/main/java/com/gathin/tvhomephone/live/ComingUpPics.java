package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.gathin.broadcast.ComingUpArt;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import android.os.SystemClock;
import com.gathin.tvhomephone.App;
import java.util.Set;

/**
 * Coming up's pictures on the phone (the clubs' crests, its channels' logos, its competitions'): Glide's (the app's own cache),
 * decoded at the size drawn, kept a little while; a picture not in yet is null, and changed runs once it is (its panel
 * drawn again). Main thread.
 */
public final class ComingUpPics implements ComingUpArt.Pics {
    private static final LruCache<String, Bitmap> KEPT = new LruCache<String, Bitmap>(6 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private static final Map<String, Set<Runnable>> WAITING = new HashMap<>();
    private static final LruCache<String, Long> RETRY = new LruCache<>(128);

    public static void trim() {
        KEPT.evictAll();
        RETRY.evictAll();
    }

    private static void finish(String key, Bitmap result) {
        Set<Runnable> callbacks = WAITING.remove(key);
        if (result == null) {
            RETRY.put(key, SystemClock.uptimeMillis() + 30_000L);
            return;
        }
        KEPT.put(key, result);
        RETRY.remove(key);
        if (callbacks != null) for (Runnable callback : callbacks) App.main.post(callback);
    }

    private final Context app;
    private final Runnable changed;

    public ComingUpPics(Context c, Runnable changed) {
        this.app = c.getApplicationContext();
        this.changed = changed;
    }

    @Override public Bitmap get(String url, int w, int h) {
        if (url == null || url.isEmpty() || w <= 0 || h <= 0) return null;
        String key = url + "@" + w + "x" + h;
        Bitmap b = KEPT.get(key);
        if (b != null && !b.isRecycled()) return b;
        Long retry = RETRY.get(key);
        if (retry != null && retry > SystemClock.uptimeMillis()) return null;
        Set<Runnable> callbacks = WAITING.get(key);
        if (callbacks != null) {
            if (changed != null) callbacks.add(changed);
            return null;
        }
        callbacks = new HashSet<>();
        if (changed != null) callbacks.add(changed);
        WAITING.put(key, callbacks);
        final Set<Runnable> request = callbacks;
        try {
            Glide.with(app).asBitmap().load(url).override(w, h).fitCenter().into(new CustomTarget<Bitmap>(w, h) {
                @Override public void onResourceReady(Bitmap got, Transition<? super Bitmap> t) {
                    // A copy of its own: Glide may reuse the one it lent.
                    Bitmap mine = null;
                    try {
                        mine = got.copy(Bitmap.Config.ARGB_8888, false);
                    } catch (RuntimeException | OutOfMemoryError e) {
                        trim();
                    }
                    finish(key, mine);
                    // Glide disallows clearing a target from inside its own callback.
                    App.main.post(() -> Glide.with(app).clear(this));
                }

                @Override public void onLoadFailed(Drawable error) {
                    finish(key, null);
                    App.main.post(() -> Glide.with(app).clear(this));
                }

                @Override public void onLoadCleared(Drawable placeholder) {
                    // Cancellation can arrive after another request has begun.
                    if (WAITING.get(key) == request) WAITING.remove(key);
                }
            });
        } catch (RuntimeException e) {
            finish(key, null);
            return null;
        }
        return null;
    }
}
