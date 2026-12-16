package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpArt;
import com.gathin.broadcast.Sfx;
import com.gathin.homefieldtv.engine.Reminders;

import java.time.ZoneId;

/**
 * The reminder's card for a game set from Coming up, inside Homefield TV: the Homefield sports card at the top right over
 * whatever is up ("Starting in 5 min: Home v Away", its channel's logo, the competition and the time), the picture playing
 * on under it. OK watches it on the channel found for it now (KickOffs.watch); Back dismisses it; it goes by itself after
 * ReminderCard.SHOW_MS. Over other apps, or as a notification, the reminders' own card comes as for any other.
 */
final class ComingUpCard extends Screen {
    private final Reminders.Reminder r;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable gone = this::close;
    private boolean closed;

    ComingUpCard(TvActivity tv, Reminders.Reminder r) {
        super(tv);
        this.r = r;
    }

    @Override View build() {
        return new Face(tv, ComingUpTv.of(r));
    }

    @Override boolean overlay() {
        return true;
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override void opening() {
        if (BoardPrefs.swishOn(tv)) Sfx.play(tv, BoardPrefs.popSfx(tv, true, true), 0.4f, 0.7f);
        h.postDelayed(gone, ReminderCard.SHOW_MS);
    }

    @Override boolean key(int code, KeyEvent e) {
        // The card has nothing to choose: the arrows do nothing while it is up (the volume keys are the TV's).
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT || code == KeyEvent.KEYCODE_DPAD_UP
                || code == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    @Override void ok() {
        close();
        KickOffs.watch(tv, r);
    }

    @Override boolean back() {
        close();
        return true;
    }

    private void close() {
        if (closed) return;
        closed = true;
        h.removeCallbacks(gone);
        if (tv.isTop(this)) tv.pop();
    }

    /** The card, drawn once at the screen's size (ComingUpArt.reminder), sliding in from the right. */
    static final class Face extends View {
        private final ComingUp.Panel panel;
        private final ComingUpArt art;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private Bitmap card;
        private long shownAt;

        Face(Context c, ComingUp.Panel panel) {
            super(c);
            this.panel = panel;
            art = new ComingUpArt(c, ZoneId.systemDefault());
        }

        @Override protected void onDraw(Canvas c) {
            if (getHeight() <= 0) return;
            float k = getHeight() / 1080f;
            if (card == null) {
                card = art.reminder(panel, k, System.currentTimeMillis(),
                        (url, w, hh) -> Pics.get(url, w, hh, Pics.FIT, () -> {
                            if (card != null) card.recycle();
                            card = null;
                            invalidate();
                        }));
                if (shownAt == 0) shownAt = SystemClock.uptimeMillis();
            }
            float t = Motion.light() ? 1f : Math.min(1f, (SystemClock.uptimeMillis() - shownAt) / 420f);
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            float x = getWidth() - getWidth() * ReminderCard.SAFE - card.getWidth() + (1f - e) * 80f * k;
            float y = getHeight() * ReminderCard.SAFE;
            paint.setAlpha(Math.round(255 * e));
            c.drawBitmap(card, x, y, paint);
            if (t < 1f) postInvalidateOnAnimation();
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            if (card != null) card.recycle();
            card = null;
        }
    }
}
