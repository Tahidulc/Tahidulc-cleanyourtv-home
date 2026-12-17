package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Motion at a Tapo camera, over whatever is on (TapoMotion): a card in the bottom right corner with the camera live in
 * it (its SD stream, silent), a red MOTION tag (PERSON for people), the camera's name and the time, and "OK Live". OK
 * opens the camera full screen (TapoLiveActivity); Back closes the card, and so does any other key or 20 seconds. The
 * player goes with the card. A camera whose stream won't start keeps the camera icon and the tag. In the look of the
 * Tuya camera's card (CameraAlert), drawn in the launcher's 1920-wide design (TapoLook).
 */
final class TapoAlert {
    private static final String TAG = "TvHome.Tapo";
    /** The card's size and its distance from the screen's right and bottom edges, in the 1920-wide design. */
    static final int W = 480, H = 270, EDGE = 44;
    private static final int RED = 0xFFFF3B30;
    /** The stream given this long to show a picture before the card settles for the camera icon. */
    private static final long NO_PICTURE_MS = 8_000L;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static FrameLayout host;
    private static String hostCamera;
    private static TapoStream stream;
    private static final Runnable close = () -> close(true);

    private TapoAlert() { }

    static boolean isShowing() {
        return host != null;
    }

    /** Whether the card is up for this camera. */
    static boolean showing(String name) {
        return host != null && hostCamera != null && hostCamera.equalsIgnoreCase(name);
    }

    /** The words under the camera's name for a kind of movement. */
    static String line(String kind) {
        return "person".equals(kind) ? "Person detected" : "Motion detected";
    }

    /**
     * The card itself, without its window (the previews draw it too): picture is where the stream goes, behind the
     * words, and starts see-through until it plays.
     */
    static FrameLayout card(Context c, TapoLook l, TapoCameras.Cam cam, String kind, String time, TextureView picture) {
        FrameLayout card = new FrameLayout(c);
        card.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF1E2A2E, 0xFF0B0F12}));
        card.setClipToOutline(true);
        card.setOutlineProvider(l.round(18));
        ImageView icon = new ImageView(c);
        icon.setImageResource(R.drawable.ic_camera);
        icon.setColorFilter(0xB3FFFFFF);
        icon.setTag("icon");
        FrameLayout.LayoutParams il = new FrameLayout.LayoutParams(l.px(64), l.px(64), Gravity.CENTER);
        il.bottomMargin = l.px(16);
        card.addView(icon, il);
        if (picture != null) {
            picture.setAlpha(0f);
            card.addView(picture, new FrameLayout.LayoutParams(-1, -1));
        }
        View top = new View(c);
        top.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x8C000000, 0x00000000}));
        card.addView(top, new FrameLayout.LayoutParams(-1, l.px(70), Gravity.TOP));
        View foot = new View(c);
        foot.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xF0000000, 0x99000000, 0x00000000}));
        card.addView(foot, new FrameLayout.LayoutParams(-1, l.px(140), Gravity.BOTTOM));

        // Top left the tag, top right the time.
        LinearLayout tag = new LinearLayout(c);
        tag.setGravity(Gravity.CENTER_VERTICAL);
        tag.setBackground(l.fill(6, RED));
        tag.setPadding(l.px(10), l.px(5), l.px(11), l.px(5));
        View dot = new View(c);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(Color.WHITE);
        dot.setBackground(dg);
        dot.setTag("dot");
        tag.addView(dot, new LinearLayout.LayoutParams(l.px(8), l.px(8)));
        TextView word = l.text(15, true, Color.WHITE);
        word.setText("person".equals(kind) ? "PERSON" : "MOTION");
        word.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
        wl.leftMargin = l.px(7);
        tag.addView(word, wl);
        FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        tl.leftMargin = tl.topMargin = l.px(14);
        card.addView(tag, tl);
        TextView when = l.text(17, true, 0xF2FFFFFF);
        when.setText(time);
        when.setShadowLayer(l.px(4), 0, l.px(1), 0xCC000000);
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
        ml.rightMargin = ml.topMargin = l.px(16);
        card.addView(when, ml);

        // The foot: the name and what was seen, "OK Live" on the right.
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.BOTTOM);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(l.brand(14), new LinearLayout.LayoutParams(-2, -2));
        TextView name = l.text(24, true, Color.WHITE);
        name.setText(cam.name);
        String plain = cam.name == null ? "" : cam.name.trim();
        if (plain.isEmpty() || plain.equalsIgnoreCase("Tapo Camera") || plain.equalsIgnoreCase("Tapo")) name.setVisibility(View.GONE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setShadowLayer(l.px(6), 0, l.px(1), 0xCC000000);
        LinearLayout.LayoutParams nameAt = new LinearLayout.LayoutParams(-1, -2);
        nameAt.topMargin = l.px(5);
        col.addView(name, nameAt);
        TextView said = l.text(17, false, 0xD9FFFFFF);
        said.setText(line(kind));
        said.setShadowLayer(l.px(4), 0, l.px(1), 0xCC000000);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = l.px(4);
        col.addView(said, sl);
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout pill = new LinearLayout(c);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(l.fill(22, 0xF2FFFFFF));
        pill.setPadding(l.px(5), l.px(5), l.px(13), l.px(5));
        ImageView ok = new ImageView(c);
        String remote = Config.themeString(c, "ok_button", "");
        try {
            ok.setImageBitmap(GoalWatchService.okButton(remote.isEmpty() ? "tcl" : remote, l.px(100) / 100f * 1.4f, false));
        } catch (RuntimeException e) {
            ok.setImageResource(R.drawable.ic_camera);
        }
        pill.addView(ok, new LinearLayout.LayoutParams(l.px(26), l.px(26)));
        TextView live = l.text(18, true, 0xFF111214);
        live.setText("Live");
        LinearLayout.LayoutParams vl = new LinearLayout.LayoutParams(-2, -2);
        vl.leftMargin = l.px(7);
        pill.addView(live, vl);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-2, -2);
        pl.leftMargin = l.px(10);
        row.addView(pill, pl);
        FrameLayout.LayoutParams rl = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        rl.leftMargin = rl.rightMargin = l.px(16);
        rl.bottomMargin = l.px(16);
        card.addView(row, rl);
        card.setForeground(l.border(18, 0));
        return card;
    }

    /** Movement at cam: the card up in the bottom right corner, the camera playing in it. Main thread. */
    static void show(Context c, TapoCameras.Cam cam, String kind) {
        close(false);
        TapoLook l = new TapoLook(c);
        TextureView picture = new TextureView(c);
        String time = android.text.format.DateFormat.getTimeFormat(c).format(new java.util.Date());
        FrameLayout card = card(c, l, cam, kind, time, picture);
        FrameLayout win = new FrameLayout(c);
        int m = l.px(12);
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(l.px(W), l.px(H));
        cl.leftMargin = cl.topMargin = cl.rightMargin = cl.bottomMargin = m;
        win.addView(card, cl);
        // The remote's Back key on the card's top right corner, as on the other cards: Back closes it.
        ImageView backKey = new ImageView(c);
        try {
            backKey.setImageBitmap(GoalWatchService.backButton(Config.themeString(c, "ok_button", "tcl"), 2 * m));
        } catch (RuntimeException ignored) { }
        backKey.setTag(PopupMotion.BACK_KEY);
        win.addView(backKey, new FrameLayout.LayoutParams(2 * m, 2 * m, Gravity.TOP | Gravity.END));
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(l.px(W) + 2 * m, l.px(H) + 2 * m,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                // Focusable, so OK and Back come here while it shows; the app keeps playing underneath.
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.BOTTOM | Gravity.END;
        lp.x = Math.max(0, l.px(EDGE) - m);
        lp.y = Math.max(0, l.px(EDGE) - m);
        lp.setTitle("TapoAlert");
        try {
            c.getSystemService(WindowManager.class).addView(win, lp);
        } catch (Exception e) {
            Log.w(TAG, "motion card: no overlay (" + e.getClass().getSimpleName() + ")");
            return;
        }
        host = win;
        hostCamera = cam.name;
        QuietHold.shown(c, win, () -> close(true));
        win.setFocusable(true);
        win.setFocusableInTouchMode(true);
        win.requestFocus();
        final boolean[] down = {false};
        win.setOnKeyListener((v, code, e) -> {
            // Acted on as the key comes up, and only for a press that began here: a key held as the card came belongs
            // to the app.
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (!down[0] && code == KeyEvent.KEYCODE_BACK) PopupMotion.press(win);
                down[0] = true;
                return true;
            }
            if (e.getAction() != KeyEvent.ACTION_UP || !down[0]) return true;
            boolean open = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER
                    || code == KeyEvent.KEYCODE_NUMPAD_ENTER || code == KeyEvent.KEYCODE_BUTTON_A;
            if (code == KeyEvent.KEYCODE_BACK) { closeByBack(); return true; }
            close(true);
            // The card's player is gone first: the camera serves the full-screen view alone.
            if (open) TapoCameras.open(c, cam.name);
            return true;
        });

        card.setAlpha(0f);
        card.setTranslationY(l.px(H) * 0.18f);
        card.setScaleX(0.94f);
        card.setScaleY(0.94f);
        card.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(new DecelerateInterpolator(2.2f)).withLayer().start();
        View dot = card.findViewWithTag("dot");
        if (dot != null) {
            android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofFloat(dot, View.ALPHA, 1f, 0.25f);
            a.setDuration(700);
            a.setRepeatCount(7);
            a.setRepeatMode(android.animation.ValueAnimator.REVERSE);
            a.start();
            win.setTag(a);
        }
        View icon = card.findViewWithTag("icon");
        stream = new TapoStream(c, cam, picture, NO_PICTURE_MS, "motion card", new TapoStream.Listener() {
            @Override public void playing() {
                // shown once a look at it is clean (a decoder's green padding zoomed past first), then looked at again
                // now and then: a picture that turns green fades back to the camera icon until it is clean
                Runnable[] lookAgain = new Runnable[1];
                lookAgain[0] = () -> {
                    TapoStream s = stream;
                    if (s == null || !s.running()) return;
                    boolean clean = s.look();
                    picture.animate().alpha(clean ? 1f : 0f).setDuration(250).start();
                    if (icon != null) icon.animate().alpha(clean ? 0f : 1f).setDuration(250).start();
                    main.postDelayed(lookAgain[0], clean ? 2_000 : 150);
                };
                main.postDelayed(lookAgain[0], 300);
            }

            @Override public void failed(int kind) {
                // The camera icon and the tag stay: the movement is still news.
                stream = null;
            }
        });
        stream.start();
        main.removeCallbacks(close);
        main.postDelayed(close, TapoRules.ALERT_SHOW_MS);
    }

    /**
     * Back while the card shows (the key helper, before any app, so it closes even when the card has not got the
     * remote's focus): the card closes. True when it took the key.
     */
    static boolean key(KeyEvent e) {
        if (host == null || e.getKeyCode() != KeyEvent.KEYCODE_BACK) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) main.post(() -> PopupMotion.press(host));
        else if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) main.post(TapoAlert::closeByBack);
        return true;
    }

    private static void releaseStream() {
        TapoStream s = stream;
        stream = null;
        if (s != null) s.release();
    }

    private static void closeByBack() {
        main.removeCallbacks(close);
        releaseStream();
        FrameLayout v = host;
        host = null;
        hostCamera = null;
        if (v == null) return;
        v.setOnKeyListener(null);
        stopPulse(v);
        notFocusable(v);
        PopupMotion.backOut(v, v.getWidth(), 0f, () -> {
            try { v.getContext().getSystemService(WindowManager.class).removeView(v); } catch (Exception ignored) { }
        });
    }

    /** The card away and its player released, the keys back with the app: faded out, or at once. */
    static void close(boolean fade) {
        main.removeCallbacks(close);
        releaseStream();
        FrameLayout v = host;
        host = null;
        hostCamera = null;
        if (v == null) return;
        v.setOnKeyListener(null);
        stopPulse(v);
        Runnable gone = () -> {
            try { v.getContext().getSystemService(WindowManager.class).removeView(v); } catch (Exception ignored) { }
        };
        if (!fade) { gone.run(); return; }
        notFocusable(v);
        v.animate().alpha(0f).translationX(v.getWidth() * 0.08f).setDuration(220).withLayer().withEndAction(gone).start();
    }

    private static void notFocusable(View v) {
        try {
            WindowManager.LayoutParams lp = (WindowManager.LayoutParams) v.getLayoutParams();
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            v.getContext().getSystemService(WindowManager.class).updateViewLayout(v, lp);
        } catch (Exception ignored) { }
    }

    private static void stopPulse(View v) {
        if (v.getTag() instanceof android.animation.Animator) ((android.animation.Animator) v.getTag()).cancel();
    }
}
