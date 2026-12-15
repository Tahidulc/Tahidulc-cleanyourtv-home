package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.util.LruCache;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;
import com.gathin.broadcast.ComingUpArt;

import java.util.HashSet;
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
    private static final Set<String> ASKED = new HashSet<>();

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
        if (!ASKED.add(key)) return null;
        try {
            Glide.with(app).asBitmap().load(url).override(w, h).fitCenter().into(new CustomTarget<Bitmap>(w, h) {
                @Override public void onResourceReady(Bitmap got, Transition<? super Bitmap> t) {
                    // A copy of its own: Glide may reuse the one it lent.
                    Bitmap mine = got.copy(Bitmap.Config.ARGB_8888, false);
                    if (mine != null) KEPT.put(key, mine);
                    ASKED.remove(key);
                    changed.run();
                }

                @Override public void onLoadFailed(Drawable error) {
                    // asked once a run
                }

                @Override public void onLoadCleared(Drawable placeholder) {
                    // the copy is kept
                }
            });
        } catch (RuntimeException e) {
            return null;
        }
        return null;
    }
}
