package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.gathin.broadcast.GlassBackdrop;
import com.gathin.broadcast.MatchCentre;
import com.gathin.broadcast.MatchCentreView;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.home.Type;

/**
 * The match centre beside the game in the full-screen player: the picture keeps playing, made smaller, and the match
 * centre (MatchCentre, the TV's own) fills the rest. Upright: the picture across the top at 16:9 (the same player and
 * surface, only made smaller: nothing is prepared again and the sound goes on), the score's header and the tabs right
 * under it and the tab's panel below, in frosted glass over a blurred still of the match (GlassBackdrop). On its side: the picture large on the left and the match centre down the right, which hides to a tab at the edge
 * (tapped, it comes back). The player's own layout (the picture, the scoreboard, the controls) is moved as one, so all of
 * it stays over the picture.
 */
final class MatchDock {
    /** The side panel's width on its side: this share of the screen, between these (dp). */
    static final float SIDE_SHARE = 0.36f;
    static final int SIDE_MIN_DP = 300, SIDE_MOST_DP = 440;

    private final Activity a;
    private final FrameLayout root;
    final MatchCentre centre;
    /** Behind the match centre upright: a blurred still of the match, taken from the picture's own surface. */
    final GlassBackdrop backdrop;
    private final TextView tab;
    private boolean open, hidden;
    private int laidW = -1, laidH = -1;
    private final View.OnLayoutChangeListener turned = (v, l, t, r, b, ol, ot, or, ob) -> {
        if (open && (r - l != laidW || b - t != laidH)) v.post(this::layout);
    };

    MatchDock(Activity a, FrameLayout root, MatchCentre.Host host) {
        this.a = a;
        this.root = root;
        centre = new MatchCentre(a, new MatchCentre.Host() {
            @Override public long delayMs() {
                return host.delayMs();
            }

            @Override public long nudge(int steps) {
                return host.nudge(steps);
            }

            @Override public double[] pictureClock(long now) {
                return host.pictureClock(now);
            }

            @Override public android.graphics.Bitmap[] crests() {
                return host.crests();
            }

            @Override public android.graphics.Bitmap compLogo() {
                return host.compLogo();
            }

            @Override public void hide() {
                hidden = true;
                layout();
            }
        });
        // the TV launcher's Match Centre in its own lettering: Inter for the words (Outfit stays on the score and the cards)
        centre.view.fonts(Type.inter(a), Type.interSemi(a));
        backdrop = new GlassBackdrop(a);
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        backdrop.source((into, done) -> GlassBackdrop.grab(picture(root), into, main, done));
        tab = new TextView(a);
        tab.setText(R.string.match_centre_tab);
        tab.setTextColor(0xFFFFFFFF);
        tab.setTextSize(13);
        int p = dp(10);
        tab.setPadding(p, dp(8), p, dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xE611154A);
        bg.setCornerRadii(new float[]{dp(14), dp(14), 0, 0, 0, 0, dp(14), dp(14)});
        tab.setBackground(bg);
        tab.setContentDescription(a.getString(R.string.match_centre_tab_desc));
        tab.setOnClickListener(v -> {
            hidden = false;
            layout();
        });
    }

    /** The picture's own view in the player's layout (its SurfaceView or TextureView), else the layout itself. */
    static View picture(View v) {
        if (v instanceof android.view.SurfaceView || v instanceof android.view.TextureView) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View p = picture(g.getChildAt(i));
                if (p instanceof android.view.SurfaceView || p instanceof android.view.TextureView) return p;
            }
        }
        return v;
    }

    private int dp(float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }

    private ViewGroup content() {
        return root.getParent() instanceof ViewGroup ? (ViewGroup) root.getParent() : null;
    }

    boolean shown() {
        return open;
    }

    String gameId() {
        return open ? centre.gameId() : "";
    }

    /** Beside the game: ESPN's competition and the game's id. */
    void open(String slug, String id) {
        ViewGroup content = content();
        if (content == null) return;
        if (!open) {
            open = true;
            hidden = false;
            if (backdrop.getParent() == null) content.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));
            if (centre.view.getParent() == null) content.addView(centre.view, new FrameLayout.LayoutParams(-1, -1));
            if (tab.getParent() == null) content.addView(tab, new FrameLayout.LayoutParams(-2, -2, Gravity.END | Gravity.CENTER_VERTICAL));
            content.addOnLayoutChangeListener(turned);
        }
        centre.open(slug, id);
        layout();
    }

    /** Away: the picture full screen again, the reads stopped. */
    void close() {
        if (!open) return;
        open = false;
        centre.close();
        backdrop.stop();
        ViewGroup content = content();
        if (content != null) {
            content.removeOnLayoutChangeListener(turned);
            content.removeView(backdrop);
            content.removeView(centre.view);
            content.removeView(tab);
        }
        root.setLayoutParams(new FrameLayout.LayoutParams(-1, -1));
        laidW = laidH = -1;
    }

    /** Pure: where the picture and the match centre go on a screen w by h: {picture w, picture h, centre w, centre h}. */
    static int[] split(int w, int h, boolean hidden, float density) {
        if (h >= w) {
            int ph = Math.min(h / 2, Math.round(w * 9f / 16f));
            return new int[]{w, ph, w, h - ph};
        }
        if (hidden) return new int[]{w, h, 0, h};
        int side = Math.round(Math.max(SIDE_MIN_DP * density, Math.min(SIDE_MOST_DP * density, w * SIDE_SHARE)));
        side = Math.min(side, w / 2);
        return new int[]{w - side, h, side, h};
    }

    void layout() {
        ViewGroup content = content();
        if (!open || content == null) return;
        int w = content.getWidth(), h = content.getHeight();
        if (w <= 0 || h <= 0) {
            content.post(this::layout);
            return;
        }
        laidW = w;
        laidH = h;
        boolean upright = h >= w;
        int[] s = split(w, h, hidden, a.getResources().getDisplayMetrics().density);
        root.setLayoutParams(new FrameLayout.LayoutParams(s[0], s[1], Gravity.TOP | Gravity.START));
        if (upright) {
            centre.view.shape(MatchCentreView.PHONE, false);
            centre.view.setLayoutParams(new FrameLayout.LayoutParams(-1, s[3], Gravity.BOTTOM));
            centre.view.setVisibility(View.VISIBLE);
            backdrop.setLayoutParams(new FrameLayout.LayoutParams(-1, s[3], Gravity.BOTTOM));
            backdrop.setVisibility(View.VISIBLE);
            backdrop.start();
            tab.setVisibility(View.GONE);
        } else {
            centre.view.shape(MatchCentreView.PHONE, true);
            centre.view.setLayoutParams(new FrameLayout.LayoutParams(Math.max(1, s[2]), -1, Gravity.END));
            centre.view.setVisibility(hidden ? View.GONE : View.VISIBLE);
            // on its side the panel keeps its own night (the picture is beside it, not over a still of it)
            backdrop.stop();
            backdrop.setVisibility(View.GONE);
            tab.setVisibility(hidden ? View.VISIBLE : View.GONE);
            if (hidden) tab.bringToFront();
        }
    }

    /** The channel's delay as the scoreboard keeps it (LiveAlerts: set, measured off its clock, or nudged), in ms. */
    static long delayMs(android.content.Context c, String key) {
        return LiveAlerts.delay(c, key) * 1000L;
    }

    /** The channel's delay put later (seconds above 0) or sooner, as the scoreboard's chips do (without a scoreboard). */
    static void later(android.content.Context c, String key, int seconds) {
        LiveAlerts.setDelay(c, key, LiveAlerts.delay(c, key) + seconds);
    }

    boolean hidden() {
        return hidden;
    }
}
