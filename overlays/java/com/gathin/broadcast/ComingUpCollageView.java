package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;

import java.time.ZoneId;

/**
 * Coming up's collage poster on screen (ComingUpCollage: what, when, its size; ComingUpCollageArt: the poster), the same
 * view on Homefield TV and the phone: at the family's pop-up place (Place.at), its label tab over the poster ("COMING UP
 * LATER TODAY · LIV v TOT") and its bar under it ("Press [OK] to set a reminder", on the phone "Tap to set a reminder";
 * "Reminder set · 17:30" once set). The whole card is drawn onto one bitmap when it comes (and again when its reminder
 * changes); while it rises and fades in or out only that bitmap is moved, nothing made a frame. OK (a tap on the card)
 * sets the reminder; Back closes it; it goes by itself after ComingUpCollage.SHOW_MS, sooner once a reminder is set.
 */
public final class ComingUpCollageView extends View {
    /** Where it goes on the picture. */
    public interface Place {
        /** The picture's height (px). */
        int frameHeight();

        /** The card's top left (px, in this view) for a card w x h at the family's place, clear of the board. */
        int[] at(int w, int h);
    }

    /** What it asks of the app. */
    public interface Host {
        boolean isSet(ComingUp.Panel p);

        /** OK on it, or a tap: its reminder set or taken off. */
        void press(ComingUp.Panel p);

        /** It has gone. */
        default void closed() {}
    }

    private final boolean tv;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Runnable check = this::check;
    private Host host;
    private Place place;
    private ComingUp.Panel panel;
    private Bitmap poster, card;
    private String[] label;
    private boolean out, going, sound = true, still, wasSet;
    private String popSound;
    private long shownAt, goneAt, until;
    private int x, y;
    private ZoneId zone = ZoneId.systemDefault();

    public ComingUpCollageView(Context c, boolean tv) {
        super(c);
        this.tv = tv;
        setFocusable(false);
        setWillNotDraw(false);
        setVisibility(GONE);
    }

    public void setHost(Host host) {
        this.host = host;
    }

    public void setPlace(Place place) {
        this.place = place;
    }

    public void setSound(boolean on) {
        sound = on;
    }

    /** The pop-up sound chosen: a detailed panel's (Sfx.popSound(.., true, ..)). */
    public void setPopSound(String setting) {
        popSound = Sfx.popSetting(setting);
    }

    public void setStill(boolean still) {
        this.still = still;
    }

    /** Pure: the poster's width for this picture (what the host makes it at, off the main thread). */
    public static int posterWidth(int frameHeight) {
        return ComingUpCollage.size(frameHeight)[0];
    }

    /** Up now with this poster for p ("label": ComingUpCollage.label). False when it cannot be shown. */
    public boolean show(Bitmap poster, ComingUp.Panel p, String[] label) {
        if (poster == null || p == null || place == null || place.frameHeight() <= 0) return false;
        gone();
        this.poster = poster;
        panel = p;
        this.label = label;
        wasSet = host != null && host.isSet(p);
        build();
        long now = SystemClock.uptimeMillis();
        out = true;
        going = false;
        shownAt = now;
        until = now + ComingUpCollage.SHOW_MS;
        setVisibility(VISIBLE);
        if (sound) Sfx.play(getContext(), Sfx.popSound(popSound, true, true), 0f, 0.7f);
        h.removeCallbacks(check);
        h.postDelayed(check, 500);
        invalidate();
        return true;
    }

    public boolean isOut() {
        return out || getVisibility() == VISIBLE;
    }

    /** Away, fading, with its sound (Back, its time). */
    public void close() {
        if (!out || going) return;
        going = true;
        goneAt = SystemClock.uptimeMillis();
        h.removeCallbacks(check);
        if (sound) Sfx.play(getContext(), Sfx.popSound(popSound, true, false), 0f, 0.6f);
        invalidate();
    }

    /** Away at once: nothing heard. */
    public void gone() {
        h.removeCallbacks(check);
        boolean was = out;
        out = false;
        going = false;
        setVisibility(GONE);
        if (card != null) card.recycle();
        card = null;
        if (poster != null) poster.recycle();
        poster = null;
        panel = null;
        if (was && host != null) host.closed();
    }

    private void check() {
        if (!out || going) return;
        if (SystemClock.uptimeMillis() >= until) close();
        else h.postDelayed(check, 500);
    }

    /** The remote: OK sets the reminder, Back closes; true when it took the key. */
    public boolean key(int code) {
        if (!out || going) return false;
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_NUMPAD_ENTER:
            case KeyEvent.KEYCODE_BUTTON_A:
                press();
                return true;
            case KeyEvent.KEYCODE_BACK:
            case KeyEvent.KEYCODE_ESCAPE:
            case KeyEvent.KEYCODE_BUTTON_B:
                close();
                return true;
            default:
                return false;
        }
    }

    public boolean ok() {
        return key(KeyEvent.KEYCODE_DPAD_CENTER);
    }

    public boolean back() {
        if (!isOut()) return false;
        close();
        return true;
    }

    private void press() {
        if (panel == null || host == null) return;
        host.press(panel);
        boolean set = host.isSet(panel);
        if (set != wasSet) {
            wasSet = set;
            build();
        }
        long now = SystemClock.uptimeMillis();
        until = set ? now + ComingUpCollage.REMINDED_MS : Math.max(until, now + 4_000L);
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!out || going || card == null) return false;
        boolean inside = e.getX() >= x && e.getX() <= x + card.getWidth() && e.getY() >= y && e.getY() <= y + card.getHeight();
        if (!inside) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            press();
            performClick();
        }
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }

    @Override protected void onSizeChanged(int w, int hh, int ow, int oh) {
        super.onSizeChanged(w, hh, ow, oh);
        if (card != null) at();
    }

    private void at() {
        int[] a = place == null ? null : place.at(card.getWidth(), card.getHeight());
        if (a != null) {
            x = a[0];
            y = a[1];
        }
    }

    // ---- the card ---------------------------------------------------------------------------------------------------

    /** The card drawn: the tab, the poster (its corners round), the bar. Main thread, once a state. */
    private void build() {
        if (poster == null) return;
        int fh = place.frameHeight();
        Bitmap next = card(getContext(), poster, label, ComingUpCollage.bar(tv, wasSet, panel.start, zone), wasSet, tv, fh);
        if (card != null) card.recycle();
        card = next;
        if (card != null) at();
    }

    /** The card as drawn for a picture fh high (also the previews'). */
    public static Bitmap card(Context ctx, Bitmap poster, String[] label, String bar, boolean set, boolean tv, int fh) {
        int[] s = ComingUpCollage.size(fh);
        float u = fh / 1080f;
        int pw = poster.getWidth(), ph = poster.getHeight(), tabH = s[2], gap = s[3], barH = s[4];
        Typeface heavy = Outfit.at(ctx, 800), light = Outfit.at(ctx, 500), semi = Outfit.at(ctx, 600);
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        float ts = 14f * u, pad = 11f * u;
        t.setLetterSpacing(0.08f);
        String lead = label == null || label.length == 0 ? "COMING UP" : label[0];
        String rest = label == null || label.length < 2 ? "" : "  \u00b7  " + label[1];
        float lw, rw;
        // its words a little smaller where they would be wider than the poster (never under 10 px at 1080)
        while (true) {
            t.setTextSize(ts);
            t.setTypeface(heavy);
            lw = t.measureText(lead);
            t.setTypeface(light);
            rw = t.measureText(rest);
            if (pad + lw + rw + pad <= pw || ts <= 10f * u) break;
            ts -= 0.5f * u;
        }
        int tabW = Math.min(pw, Math.round(pad + lw + rw + pad));
        int w = pw, hh = tabH + ph + gap + barH;
        Bitmap out = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        float rad = 5f * u;
        // the tab: white, its top corners round, the words in navy
        Path tab = new Path();
        tab.addRoundRect(new RectF(0, 0, tabW, tabH + rad), new float[]{rad, rad, rad, rad, 0, 0, 0, 0}, Path.Direction.CW);
        p.setColor(0xFFFFFFFF);
        c.drawPath(tab, p);
        Paint.FontMetrics fm = t.getFontMetrics();
        float base = tabH / 2f - (fm.ascent + fm.descent) / 2f;
        t.setColor(ComingUpCollageArt.NAVY);
        t.setTypeface(heavy);
        c.drawText(lead, pad, base, t);
        t.setTypeface(light);
        t.setColor(0xFF4A5680);
        c.drawText(rest, pad + lw, base, t);
        // the poster, its top-left corner square under the tab, its others round
        BitmapShader sh = new BitmapShader(poster, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.setTranslate(0, tabH);
        sh.setLocalMatrix(m);
        p.setShader(sh);
        Path body = new Path();
        body.addRoundRect(new RectF(0, tabH, pw, tabH + ph), new float[]{0, 0, rad, rad, rad, rad, rad, rad}, Path.Direction.CW);
        c.drawPath(body, p);
        p.setShader(null);
        // the bar: the Broadcast blue (a green tick once set), the words white, the remote's OK key drawn in them
        float by = tabH + ph + gap;
        RectF bar1 = new RectF(0, by, pw, by + barH);
        p.setShader(new LinearGradient(0, by, 0, by + barH, set ? new int[]{0xFF1F9D57, 0xFF15803F} : new int[]{0xFF3D5EE0, 0xFF2440C0},
                null, Shader.TileMode.CLAMP));
        c.drawRoundRect(bar1, rad, rad, p);
        p.setShader(null);
        Paint b = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        b.setTypeface(semi);
        b.setColor(0xFFFFFFFF);
        float bs = 17f * u;
        b.setTextSize(bs);
        String[] parts = OkKey.parts(bar);
        float key = OkKey.size(b), gapK = 7f * u;
        float tick = set ? bs * 1.25f : 0f;
        float total = tick > 0 ? tick + gapK : 0f;
        for (int i = 0; i < parts.length; i++) {
            total += b.measureText(parts[i].trim());
            if (i < parts.length - 1) total += gapK + key + gapK;
        }
        // made smaller to fit, never wider than the bar
        float most = pw - 2f * pad;
        if (total > most) {
            float f = most / total;
            b.setTextSize(bs * f);
            key *= f;
            gapK *= f;
            tick *= f;
            total = most;
        }
        fm = b.getFontMetrics();
        float cy = by + barH / 2f, bx = (pw - total) / 2f, tb = cy - (fm.ascent + fm.descent) / 2f;
        if (tick > 0) {
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setColor(0xFFFFFFFF);
            c.drawCircle(bx + tick / 2f, cy, tick / 2f, q);
            q.setColor(0xFF15803F);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(tick * 0.13f);
            q.setStrokeCap(Paint.Cap.ROUND);
            q.setStrokeJoin(Paint.Join.ROUND);
            Path v = new Path();
            v.moveTo(bx + tick * 0.28f, cy + tick * 0.02f);
            v.lineTo(bx + tick * 0.44f, cy + tick * 0.18f);
            v.lineTo(bx + tick * 0.74f, cy - tick * 0.16f);
            c.drawPath(v, q);
            bx += tick + gapK;
        }
        for (int i = 0; i < parts.length; i++) {
            String s1 = parts[i].trim();
            c.drawText(s1, bx, tb, b);
            bx += b.measureText(s1);
            if (i < parts.length - 1) {
                bx += gapK;
                OkKey.draw(c, bx + key / 2f, cy, key, 0xFFFFFFFF, 0x66FFFFFF, 0xFF2440C0);
                bx += key + gapK;
            }
        }
        return out;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        if (!out || card == null) return;
        long t = SystemClock.uptimeMillis();
        float a, rise;
        boolean moving;
        if (going) {
            a = ComingUpCollage.out(t - goneAt);
            if (a <= 0f) {
                gone();
                return;
            }
            rise = 0f;
            moving = true;
        } else {
            float in = still ? 1f : ComingUpCollage.in(t - shownAt);
            a = still ? Math.min(1f, (t - shownAt) / (float) ComingUpCollage.IN_MS) : in;
            rise = still ? 0f : (1f - in) * ComingUpCollage.RISE * (place == null ? 1f : place.frameHeight() / 1080f);
            moving = a < 1f;
        }
        bmp.setAlpha(Math.round(255 * a));
        c.drawBitmap(card, x, y + rise, bmp);
        if (moving) postInvalidateOnAnimation();
    }
}
