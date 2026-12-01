package com.gathin.tvhomephone.live;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.gathin.tvhomephone.home.Type;

import java.util.ArrayList;
import java.util.List;

/**
 * The film player's Glass look on the phone and tablet, as the TV's (the family's "make the player on the Homefield TV
 * and phone app look like this"), for touch: a tap brings it up and another takes it away (it goes by itself after
 * HIDE_MS while playing); the title large and bold at the bottom left over a thin bar with the time gone under the
 * playhead and the time left at its end (drag along it to move), a round play and pause in the middle with ten seconds
 * back and on either side, round buttons at the right over the bar (Subtitles, Audio, the small window, more) and under
 * the bar the tabs (Info, Episodes for a series, More Like This) that open a frosted sheet from the foot with the same
 * sections as the TV's card (sheet()). The menus for subtitles and sound are frosted panels too (menu()): their name
 * small in capitals, the choice in use a white pill with a tick.
 *
 * <p>The frost is faked: a translucent dark tint with a fine rim, never a live blur. A soft shade only at the foot keeps
 * the words readable on any picture (SHADE: white on it reads at WCAG's 4.5:1 over the whitest picture). Plus Jakarta
 * Sans, the app's Live TV type. Nothing is drawn while it is hidden, and nothing is made while drawing.
 */
public final class VodGlass extends FrameLayout {
    /** What the overlay asks of the player. */
    public interface Host {
        String title();

        String kicker();

        long position();

        long duration();

        long buffered();

        boolean playing();

        void toggle();

        void seekTo(long ms);

        void subtitles();

        void audio();

        /** The small window: whether this phone has one, and going into it. */
        boolean pipAvailable();

        void pip();

        void more();

        /** IMAX and Enhance picture: whether each is on, and its button tapped (IMAX held: its menu). */
        boolean imaxOn();

        void imax();

        void imaxMenu();

        boolean enhanceOn();

        void enhance();

        /** A series: the Episodes tab. */
        boolean series();

        /** A tab tapped: its sheet (INFO, EPISODES, MORE). */
        void tab(int which);
    }

    public static final int INFO = 0, EPISODES = 1, MORE = 2;
    static final String[] TABS = {"Info", "Episodes", "More Like This"};
    static final long HIDE_MS = 4000, SKIP_MS = 10_000;
    /** The shade at the foot: from clear to SHADE_FOOT over the lowest SHADE_SHARE of the screen. */
    static final int SHADE_FOOT = 0xE6000000, SHADE_MID = 0x99000000;
    static final float SHADE_SHARE = 0.6f;
    /** The frosted panels' tint and rim. */
    static final int FROST = 0xE0161619, RIM = 0x33FFFFFF;

    private final Host host;
    private final Foot foot;
    private final LinearLayout icons, tabs;
    private final TextView play;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::hideNow;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (getVisibility() != VISIBLE) return;
            foot.invalidate();
            play.setText(host.playing() ? "❚❚" : "▶");
            lights();
            h.postDelayed(this, 500);
        }
    };
    private boolean shown;

    public VodGlass(Context c, Host host) {
        super(c);
        this.host = host;
        foot = new Foot(c);
        addView(foot, new LayoutParams(-1, -1));
        // The middle: ten seconds back, play and pause, ten seconds on.
        LinearLayout middle = new LinearLayout(c);
        middle.setGravity(Gravity.CENTER);
        middle.addView(round(c, "↺10", 52, 15, v -> host.seekTo(Math.max(0, host.position() - SKIP_MS)), "Back ten seconds"));
        play = round(c, "▶", 72, 24, v -> {
            host.toggle();
            poke();
        }, "Play or pause");
        LinearLayout.LayoutParams pp = new LinearLayout.LayoutParams(dp(72), dp(72));
        pp.leftMargin = pp.rightMargin = dp(28);
        middle.addView(play, pp);
        middle.addView(round(c, "10↻", 52, 15, v -> host.seekTo(host.position() + SKIP_MS), "On ten seconds"));
        addView(middle, new LayoutParams(-2, -2, Gravity.CENTER));
        // The round buttons at the right over the bar.
        icons = new LinearLayout(c);
        icons.setGravity(Gravity.CENTER_VERTICAL);
        icons.addView(icon(c, Glyph.CC, "Subtitles", v -> host.subtitles()));
        icons.addView(icon(c, Glyph.SOUND, "Audio", v -> host.audio()));
        View imax = icon(c, Glyph.IMAX, "IMAX", v -> host.imax());
        imax.setOnLongClickListener(v -> {
            host.imaxMenu();
            return true;
        });
        icons.addView(imax);
        icons.addView(icon(c, Glyph.ENHANCE, "Enhance", v -> host.enhance()));
        if (host.pipAvailable()) icons.addView(icon(c, Glyph.PIP, "Small window", v -> host.pip()));
        icons.addView(icon(c, Glyph.MORE, "Picture, sleep timer and sources", v -> host.more()));
        LayoutParams ip = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
        ip.rightMargin = dp(Foot.SIDE_DP) - dp(6);
        ip.bottomMargin = dp(Foot.ICONS_DP) - dp(24);
        addView(icons, ip);
        // The tabs under the bar.
        tabs = new LinearLayout(c);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        for (int i = 0; i < TABS.length; i++) {
            if (i == EPISODES && !host.series()) continue;
            int which = i;
            TextView t = new TextView(c);
            t.setText(TABS[i]);
            t.setTextColor(0xE6FFFFFF);
            t.setTextSize(15);
            t.setTypeface(Type.jakarta(c, 700));
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(dp(40));
            t.setPadding(dp(14), 0, dp(14), 0);
            t.setBackground(pill(0x00000000, 0));
            t.setOnClickListener(v -> host.tab(which));
            t.setTag(which);
            tabs.addView(t);
        }
        LayoutParams tp = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
        tp.leftMargin = dp(Foot.SIDE_DP) - dp(14);
        tp.bottomMargin = dp(Foot.TABS_DP) - dp(20);
        addView(tabs, tp);
        setOnClickListener(v -> show(false));
        setVisibility(GONE);
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    // ---- showing ------------------------------------------------------------------------------------------------------

    /** Up (a tap) or away; it goes by itself after HIDE_MS untouched while playing. */
    public void show(boolean on) {
        shown = on;
        setVisibility(on ? VISIBLE : GONE);
        h.removeCallbacks(tick);
        if (on) {
            h.post(tick);
            poke();
        } else {
            h.removeCallbacks(hide);
        }
    }

    private void hideNow() {
        if (host.playing() && !dragging()) show(false);
    }

    public boolean shown() {
        return shown;
    }

    /** Touched: the time to go starts again. */
    public void poke() {
        h.removeCallbacks(hide);
        if (shown) h.postDelayed(hide, HIDE_MS);
    }

    private boolean dragging() {
        return foot.drag >= 0;
    }

    /** IMAX's and Enhance's dots as they are now. */
    public void lights() {
        for (int i = 0; i < icons.getChildCount(); i++) {
            View v = icons.getChildAt(i);
            if (!(v instanceof Glyph)) continue;
            Glyph g = (Glyph) v;
            if (g.kind == Glyph.IMAX) g.on(host.imaxOn());
            else if (g.kind == Glyph.ENHANCE) g.on(host.enhanceOn());
        }
    }

    /** Pure: what Enhance says once chosen: "Enhance: Auto", or why it can't be on for this picture. */
    static String enhanceWords(int mode, boolean applied, String why) {
        if (mode <= Enhance.OFF) return "Enhance: Off";
        if (!applied && why != null && !why.isEmpty()) return why;
        return "Enhance: " + Enhance.NAMES[mode];
    }

    /** Pure: Enhance's next mode, Off, Auto, Strong and round again. */
    static int nextEnhance(int mode) {
        return (mode + 1) % (Enhance.STRONG + 1);
    }

    /** A brief frosted word over the player, at its top (IMAX on, Enhance: Auto, why not). */
    static TextView toast(ViewGroup root, String words) {
        Context c = root.getContext();
        TextView t = root.findViewWithTag("glass.toast");
        if (t == null) {
            t = new TextView(c);
            t.setTag("glass.toast");
            t.setTextColor(Color.WHITE);
            t.setTextSize(14);
            t.setTypeface(Type.jakarta(c, 700));
            t.setPadding(Ui.dp(c, 18), Ui.dp(c, 9), Ui.dp(c, 18), Ui.dp(c, 9));
            t.setBackground(frost(c, 20));
            LayoutParams lp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            lp.topMargin = Ui.dp(c, 24);
            root.addView(t, lp);
        }
        TextView v = t;
        v.setText(words);
        v.animate().cancel();
        v.setAlpha(1f);
        v.setVisibility(VISIBLE);
        v.animate().alpha(0f).setStartDelay(1800).setDuration(300).withEndAction(() -> v.setVisibility(GONE)).start();
        return v;
    }

    /** IMAX's or Enhance's round button by itself, for Live TV's controls (its dot kept with on()). */
    static Glyph button(Context c, int kind, String said, OnClickListener click) {
        Glyph g = new Glyph(c, kind);
        g.setContentDescription(said);
        g.setOnClickListener(click);
        return g;
    }

    /** The tabs shown (INFO, EPISODES, MORE), in order. */
    public List<Integer> tabs() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < tabs.getChildCount(); i++) out.add((Integer) tabs.getChildAt(i).getTag());
        return out;
    }

    /** Tests: the round buttons' names, in order. */
    List<String> buttons() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < icons.getChildCount(); i++) out.add(String.valueOf(icons.getChildAt(i).getContentDescription()));
        return out;
    }

    View footView() {
        return foot;
    }

    View iconsView() {
        return icons;
    }

    View tabsView() {
        return tabs;
    }

    /** Pure: the time left at the bar's end: "-1:05:55". */
    static String left(long ms) {
        return "-" + time(ms);
    }

    /** Pure: a time into the film: "0:05", "12:34", "1:12:05". */
    static String time(long ms) {
        long t = Math.max(0, ms) / 1000, h = t / 3600, m = t / 60 % 60, sec = t % 60;
        return h > 0 ? String.format(java.util.Locale.UK, "%d:%02d:%02d", h, m, sec) : String.format(java.util.Locale.UK, "%d:%02d", m, sec);
    }

    /** Pure: white's contrast on the whitest picture under a shade of this opacity (WCAG's ratio). */
    static double onWhite(int shadeAlpha) {
        double v = 1 - shadeAlpha / 255.0;
        double lin = v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
        return 1.05 / (lin + 0.05);
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        h.removeCallbacksAndMessages(null);
    }

    // ---- pieces -------------------------------------------------------------------------------------------------------

    static GradientDrawable frost(Context c, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(FROST);
        g.setCornerRadius(Ui.dp(c, radiusDp));
        g.setStroke(Math.max(1, Ui.dp(c, 1)), RIM);
        return g;
    }

    private GradientDrawable pill(int fill, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(20));
        if (stroke != 0) g.setStroke(Math.max(1, dp(1)), stroke);
        return g;
    }

    private TextView round(Context c, String words, int sizeDp, int sp, OnClickListener click, String said) {
        TextView t = new TextView(c);
        t.setText(words);
        t.setTextColor(Color.WHITE);
        t.setTextSize(sp);
        t.setTypeface(Type.jakarta(c, 700));
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0x59000000);
        g.setStroke(Math.max(1, dp(1)), RIM);
        t.setBackground(g);
        t.setContentDescription(said);
        t.setOnClickListener(v -> {
            click.onClick(v);
            poke();
        });
        t.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return t;
    }

    private View icon(Context c, int kind, String said, OnClickListener click) {
        Glyph g = new Glyph(c, kind);
        g.setContentDescription(said);
        g.setOnClickListener(v -> {
            click.onClick(v);
            poke();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(48), dp(48));
        lp.leftMargin = dp(4);
        g.setLayoutParams(lp);
        return g;
    }

    /**
     * A round button's glyph: CC, a speaker, the small window, three dots, IMAX's word (res/drawable/mark_imax), a
     * sparkle with "AI" (Enhance); white, in a faint ring; on (IMAX, Enhance), a filled white dot at its shoulder.
     */
    static final class Glyph extends View {
        static final int CC = 0, SOUND = 1, PIP = 2, MORE = 3, IMAX = 4, ENHANCE = 5;
        final int kind;
        private boolean on;
        private final android.graphics.drawable.Drawable mark;
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), solid = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Path p = new Path();

        Glyph(Context c, int kind) {
            super(c);
            this.kind = kind;
            line.setStyle(Paint.Style.STROKE);
            line.setColor(Color.WHITE);
            line.setStrokeCap(Paint.Cap.ROUND);
            line.setStrokeJoin(Paint.Join.ROUND);
            solid.setColor(Color.WHITE);
            ring.setColor(0x40000000);
            text.setColor(Color.WHITE);
            text.setTypeface(Type.jakarta(c, 800));
            setClickable(true);
            mark = kind == IMAX ? c.getDrawable(com.gathin.tvhomephone.R.drawable.mark_imax) : null;
        }

        void on(boolean on) {
            if (on == this.on) return;
            this.on = on;
            invalidate();
        }

        boolean isOn() {
            return on;
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2f, cy = getHeight() / 2f, s = w * 0.22f;
            c.drawCircle(cx, cy, w / 2f - 1, ring);
            line.setStrokeWidth(Math.max(2f, w * 0.045f));
            if (on) c.drawCircle(cx + w * 0.32f, cy - w * 0.32f, Math.max(3f, w * 0.07f), solid);
            switch (kind) {
                case IMAX:
                    if (mark != null) {
                        float mw = w * 0.6f, mh = mw / 4f;
                        mark.setBounds(Math.round(cx - mw / 2), Math.round(cy - mh / 2), Math.round(cx + mw / 2), Math.round(cy + mh / 2));
                        mark.draw(c);
                    }
                    break;
                case ENHANCE: {
                    float sx = cx - s * 0.75f, k = s * 0.95f;
                    p.reset();
                    p.moveTo(sx, cy - k);
                    p.quadTo(sx, cy, sx + k * 0.8f, cy);
                    p.quadTo(sx, cy, sx, cy + k);
                    p.quadTo(sx, cy, sx - k * 0.8f, cy);
                    p.quadTo(sx, cy, sx, cy - k);
                    p.close();
                    c.drawPath(p, solid);
                    text.setTextSize(s * 1.05f);
                    c.drawText("AI", cx + s * 0.1f, cy + s * 0.38f, text);
                    break;
                }
                case CC:
                    r.set(cx - s * 1.25f, cy - s * 0.9f, cx + s * 1.25f, cy + s * 0.9f);
                    c.drawRoundRect(r, s * 0.35f, s * 0.35f, line);
                    text.setTextSize(s * 0.95f);
                    c.drawText("CC", cx - text.measureText("CC") / 2f, cy + s * 0.34f, text);
                    break;
                case SOUND:
                    p.reset();
                    p.moveTo(cx - s * 1.1f, cy - s * 0.4f);
                    p.lineTo(cx - s * 0.5f, cy - s * 0.4f);
                    p.lineTo(cx + s * 0.2f, cy - s * 1.0f);
                    p.lineTo(cx + s * 0.2f, cy + s * 1.0f);
                    p.lineTo(cx - s * 0.5f, cy + s * 0.4f);
                    p.lineTo(cx - s * 1.1f, cy + s * 0.4f);
                    p.close();
                    c.drawPath(p, solid);
                    r.set(cx - s * 0.2f, cy - s * 0.7f, cx + s * 1.0f, cy + s * 0.7f);
                    c.drawArc(r, -50, 100, false, line);
                    break;
                case PIP:
                    r.set(cx - s * 1.3f, cy - s * 0.95f, cx + s * 1.3f, cy + s * 0.95f);
                    c.drawRoundRect(r, s * 0.25f, s * 0.25f, line);
                    r.set(cx + s * 0.05f, cy + s * 0.05f, cx + s * 1.0f, cy + s * 0.65f);
                    c.drawRoundRect(r, s * 0.12f, s * 0.12f, solid);
                    break;
                default:
                    for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * s * 0.8f, cy, s * 0.2f, solid);
                    break;
            }
        }
    }

    /** The shade at the foot, the title over the bar, the bar and its times; a drag along the bar moves the spot. */
    final class Foot extends View {
        /** Places (dp from the foot): the tabs' middle, the times' baseline, the bar, the round buttons' middle; the sides. */
        static final int TABS_DP = 30, TIMES_DP = 62, BAR_DP = 84, ICONS_DP = 126, SIDE_DP = 22;
        private final Paint shade = new Paint(Paint.DITHER_FLAG), bar = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint titleP = new TextPaint(Paint.ANTI_ALIAS_FLAG), kickerP = new TextPaint(Paint.ANTI_ALIAS_FLAG),
                timeP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private int shadeFor = -1;
        private long timeFor = Long.MIN_VALUE, leftFor = Long.MIN_VALUE;
        private String timeW = "", leftW = "", titleFit = "", kickerFit = "";
        private float fitFor = -1;
        /** Where the title's baseline was drawn last (px), for the tests. */
        float titleBase;
        /** The spot being dragged to (ms), -1 when not. */
        long drag = -1;

        Foot(Context c) {
            super(c);
            titleP.setColor(Color.WHITE);
            titleP.setTypeface(Type.jakarta(c, 800));
            titleP.setTextSize(Ui.sp(c, 26));
            kickerP.setColor(0xE0FFFFFF);
            kickerP.setTypeface(Type.jakarta(c, 600));
            kickerP.setTextSize(Ui.sp(c, 13));
            timeP.setColor(0xE0FFFFFF);
            timeP.setTypeface(Type.jakarta(c, 600));
            timeP.setTextSize(Ui.sp(c, 12));
            for (TextPaint p : new TextPaint[]{titleP, kickerP, timeP}) p.setShadowLayer(Ui.dp(c, 3), 0, 1, 0x66000000);
        }

        private float barY() {
            return getHeight() - dp(BAR_DP);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), hh = getHeight();
            if (shadeFor != hh) {
                float top = hh * (1 - SHADE_SHARE);
                shade.setShader(new LinearGradient(0, top, 0, hh, new int[]{0, SHADE_MID, SHADE_FOOT}, new float[]{0f, 0.35f, 1f},
                        Shader.TileMode.CLAMP));
                shadeFor = hh;
            }
            c.drawRect(0, hh * (1 - SHADE_SHARE), w, hh, shade);
            float x0 = dp(SIDE_DP), x1 = w - dp(SIDE_DP), y = barY();
            // The title at the bottom left, clear of the round buttons; the line over it.
            float room = x1 - x0 - icons.getChildCount() * dp(52) - dp(12);
            // Narrow (a phone upright): the title over the round buttons, the whole width its own.
            boolean narrow = room < dp(150);
            if (narrow) room = x1 - x0;
            float base = narrow ? getHeight() - dp(ICONS_DP) - dp(34) : y - dp(22);
            if (room != fitFor) {
                fitFor = room;
                titleFit = TextUtils.ellipsize(host.title(), titleP, room, TextUtils.TruncateAt.END).toString();
                kickerFit = TextUtils.ellipsize(host.kicker(), kickerP, room, TextUtils.TruncateAt.END).toString();
            }
            titleBase = base;
            c.drawText(titleFit, x0, base, titleP);
            if (!kickerFit.isEmpty()) c.drawText(kickerFit, x0, base - titleP.getTextSize() - dp(2), kickerP);
            long dur = host.duration(), at = drag >= 0 ? drag : host.position();
            float share = dur > 0 ? Math.max(0f, Math.min(1f, at / (float) dur)) : 0f;
            float loaded = dur > 0 ? Math.max(share, Math.min(1f, host.buffered() / (float) dur)) : 0f;
            float bh = dp(drag >= 0 ? 6 : 4), kx = x0 + (x1 - x0) * share;
            r.set(x0, y - bh / 2, x1, y + bh / 2);
            bar.setColor(0x47FFFFFF);
            c.drawRoundRect(r, bh / 2, bh / 2, bar);
            r.set(kx, y - bh / 2, x0 + (x1 - x0) * loaded, y + bh / 2);
            bar.setColor(0x38FFFFFF);
            c.drawRoundRect(r, bh / 2, bh / 2, bar);
            r.set(x0, y - bh / 2, Math.max(x0 + bh, kx), y + bh / 2);
            bar.setColor(Color.WHITE);
            c.drawRoundRect(r, bh / 2, bh / 2, bar);
            float tw = Math.max(2f, dp(2)), th = dp(drag >= 0 ? 22 : 14);
            r.set(kx - tw / 2, y - th / 2, kx + tw / 2, y + th / 2);
            c.drawRoundRect(r, tw / 2, tw / 2, bar);
            if (at / 1000 != timeFor) {
                timeFor = at / 1000;
                timeW = time(at);
            }
            long left = dur > 0 ? (dur - at) / 1000 : -1;
            if (left != leftFor) {
                leftFor = left;
                leftW = dur > 0 ? left(dur - at) : "";
            }
            float tb = hh - dp(TIMES_DP), lw = timeP.measureText(leftW), ew = timeP.measureText(timeW);
            c.drawText(leftW, x1 - lw, tb, timeP);
            c.drawText(timeW, Math.max(x0, Math.min(x1 - lw - dp(16) - ew, kx - ew / 2)), tb, timeP);
        }

        /** A drag along the bar (a finger's height either side of it) moves the spot; let go, it goes there. */
        @Override public boolean onTouchEvent(MotionEvent e) {
            float x0 = dp(SIDE_DP), x1 = getWidth() - dp(SIDE_DP);
            long dur = host.duration();
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                if (dur <= 0 || Math.abs(e.getY() - barY()) > dp(24)) return false;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            float share = Math.max(0f, Math.min(1f, (e.getX() - x0) / Math.max(1f, x1 - x0)));
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    drag = (long) (share * dur);
                    h.removeCallbacks(hide);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_UP:
                    host.seekTo((long) (share * dur));
                    drag = -1;
                    poke();
                    invalidate();
                    return true;
                default:
                    drag = -1;
                    invalidate();
                    return true;
            }
        }
    }

    // ---- the frosted menus ----------------------------------------------------------------------------------------------

    /** A menu's choice: its words, a smaller line under it, whether it is the one in use, and what tapping it does. */
    static final class Row {
        final String words, under;
        final boolean checked;
        final Runnable does;

        Row(String words, String under, boolean checked, Runnable does) {
            this.words = words;
            this.under = under == null ? "" : under;
            this.checked = checked;
            this.does = does;
        }
    }

    /** The frosted panel itself: its name small in capitals, then its rows, the one in use a white pill with a tick. */
    static LinearLayout menuView(Context c, String name, List<Row> rows, Runnable picked) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 8);
        box.setPadding(pad, pad, pad, pad);
        box.setBackground(frost(c, 22));
        TextView head = new TextView(c);
        head.setText(name.toUpperCase(java.util.Locale.UK));
        head.setTextColor(0x99FFFFFF);
        head.setTextSize(11);
        head.setLetterSpacing(0.12f);
        head.setTypeface(Type.jakarta(c, 700));
        head.setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 8));
        box.addView(head);
        for (Row row : rows) {
            LinearLayout line = new LinearLayout(c);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setMinimumHeight(Ui.dp(c, 46));
            line.setPadding(Ui.dp(c, 14), Ui.dp(c, 6), Ui.dp(c, 14), Ui.dp(c, 6));
            if (row.checked) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(0xF2FFFFFF);
                g.setCornerRadius(Ui.dp(c, 14));
                line.setBackground(g);
            }
            LinearLayout words = new LinearLayout(c);
            words.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(c);
            t.setText(row.words);
            t.setTextSize(15);
            t.setTypeface(Type.jakarta(c, row.checked ? 700 : 500));
            t.setTextColor(row.checked ? 0xFF111111 : 0xD9FFFFFF);
            words.addView(t);
            if (!row.under.isEmpty()) {
                TextView u = new TextView(c);
                u.setText(row.under);
                u.setTextSize(12);
                u.setMaxLines(2);
                u.setEllipsize(TextUtils.TruncateAt.END);
                u.setTextColor(row.checked ? 0x99111111 : 0x99FFFFFF);
                words.addView(u);
            }
            line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            if (row.checked) {
                TextView tick = new TextView(c);
                tick.setText("✓");
                tick.setTextSize(16);
                tick.setTextColor(0xFF111111);
                line.addView(tick);
            }
            line.setOnClickListener(v -> {
                if (picked != null) picked.run();
                if (row.does != null) row.does.run();
            });
            box.addView(line, new LinearLayout.LayoutParams(-1, -2));
        }
        return box;
    }

    /** A frosted menu over the player, at the bottom right (over the round buttons); a tap on a row chooses it. */
    static Dialog menu(Context c, String name, List<Row> rows) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = menuView(c, name, rows, d::dismiss);
        ScrollView scroll = new ScrollView(c);
        scroll.addView(box);
        d.setContentView(scroll);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM | Gravity.END);
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = Math.min(Ui.dp(c, 320), c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 24));
            lp.x = Ui.dp(c, 16);
            lp.y = Ui.dp(c, Foot.ICONS_DP + 30);
            w.setAttributes(lp);
        }
        d.show();
        return d;
    }

    // ---- the sheet: Info, Episodes, More Like This --------------------------------------------------------------------

    /** What the sheet shows of the film or episode playing. */
    static final class Sheet {
        String name = "", line = "", story = "", meta = "", picture = "";
        /** What really plays and where from (the marks' row), made by the player. */
        View marks;
        Runnable beginning, details;
        /** A series' episodes, by season: {season, number}, its title, the one playing. */
        final List<int[]> episodes = new ArrayList<>();
        final List<String> episodeTitles = new ArrayList<>();
        int playingSeason = -1, playingNumber = -1;
        java.util.function.BiConsumer<Integer, Integer> playEpisode;
        /** More Like This: posters, names, what a tap does (filled in as they come: like.add). */
        final List<String[]> like = new ArrayList<>();
        java.util.function.IntConsumer openLike;
    }

    /** The sheet's pills and its content for a tab, in a frosted panel rising from the foot (tested without a dialog). */
    static LinearLayout sheetView(Context c, Sheet s, int which, List<Integer> tabs, java.util.function.IntConsumer switchTo) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = Ui.dp(c, 18);
        box.setPadding(pad, Ui.dp(c, 12), pad, Ui.dp(c, 22));
        GradientDrawable g = frost(c, 26);
        float r = Ui.dp(c, 26);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        box.setBackground(g);
        LinearLayout pills = new LinearLayout(c);
        for (int t : tabs) {
            TextView p = new TextView(c);
            p.setText(TABS[t]);
            p.setTextSize(14);
            p.setTypeface(Type.jakarta(c, 700));
            p.setGravity(Gravity.CENTER);
            p.setMinHeight(Ui.dp(c, 36));
            p.setPadding(Ui.dp(c, 14), 0, Ui.dp(c, 14), 0);
            GradientDrawable pg = new GradientDrawable();
            pg.setCornerRadius(Ui.dp(c, 18));
            pg.setColor(t == which ? 0xF2FFFFFF : 0x1FFFFFFF);
            p.setBackground(pg);
            p.setTextColor(t == which ? 0xFF111111 : Color.WHITE);
            p.setOnClickListener(v -> switchTo.accept(t));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(c, 8);
            pills.addView(p, lp);
        }
        box.addView(pills);
        View content = which == EPISODES ? episodes(c, s) : which == MORE ? like(c, s) : info(c, s);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = Ui.dp(c, 14);
        box.addView(content, cp);
        return box;
    }

    private static TextView words(Context c, String s, float sp, int colour, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(Type.jakarta(c, weight));
        return t;
    }

    /** Info: the picture, the name (an episode's line), the story with MORE, the line of facts, the marks, the buttons. */
    private static View info(Context c, Sheet s) {
        LinearLayout row = new LinearLayout(c);
        row.setTag("info");
        ImageView pic = new ImageView(c);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.setBackground(Ui.round(c, 0x33FFFFFF, 12));
        pic.setClipToOutline(true);
        if (s.picture != null && !s.picture.isEmpty()) Glide.with(pic).load(s.picture).centerCrop().into(pic);
        row.addView(pic, new LinearLayout.LayoutParams(Ui.dp(c, 96), Ui.dp(c, 144)));
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(Ui.dp(c, 14), 0, 0, 0);
        col.addView(words(c, s.name, 19, Color.WHITE, 800));
        if (!s.line.isEmpty()) col.addView(words(c, s.line, 13, 0xE6FFFFFF, 600));
        TextView story = words(c, s.story, 13, 0xDEFFFFFF, 400);
        story.setTag("story");
        story.setMaxLines(3);
        story.setEllipsize(TextUtils.TruncateAt.END);
        story.setPadding(0, Ui.dp(c, 6), 0, 0);
        col.addView(story);
        TextView more = words(c, "MORE", 12, Color.WHITE, 800);
        more.setTag("more");
        more.setLetterSpacing(0.06f);
        more.setPadding(0, Ui.dp(c, 4), 0, Ui.dp(c, 4));
        more.setOnClickListener(v -> {
            boolean open = story.getMaxLines() > 3;
            story.setMaxLines(open ? 3 : 40);
            more.setText(open ? "MORE" : "LESS");
        });
        if (!s.story.isEmpty()) col.addView(more);
        if (!s.meta.isEmpty()) col.addView(words(c, s.meta, 12, 0xD9FFFFFF, 600));
        if (s.marks != null) {
            if (s.marks.getParent() instanceof ViewGroup) ((ViewGroup) s.marks.getParent()).removeView(s.marks);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-2, -2);
            mp.topMargin = Ui.dp(c, 8);
            col.addView(s.marks, mp);
        }
        LinearLayout buttons = new LinearLayout(c);
        buttons.setPadding(0, Ui.dp(c, 12), 0, 0);
        buttons.addView(button(c, "▶  From Beginning", true, s.beginning), new LinearLayout.LayoutParams(0, -2, 1));
        View gap = new View(c);
        buttons.addView(gap, new LinearLayout.LayoutParams(Ui.dp(c, 10), 1));
        buttons.addView(button(c, "View Details", false, s.details), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        row.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private static TextView button(Context c, String words, boolean first, Runnable does) {
        TextView b = words(c, words, 14, first ? 0xFF111111 : Color.WHITE, 700);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(Ui.dp(c, 44));
        b.setBackground(Ui.round(c, first ? 0xF2FFFFFF : 0x29FFFFFF, 12));
        b.setOnClickListener(v -> {
            if (does != null) does.run();
        });
        return b;
    }

    /** Episodes: the seasons as pills, the season's episodes as cards in a row; a tap plays one. */
    private static View episodes(Context c, Sheet s) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setTag("episodes");
        List<Integer> seasons = new ArrayList<>();
        for (int[] e : s.episodes) if (!seasons.contains(e[0])) seasons.add(e[0]);
        LinearLayout pills = new LinearLayout(c);
        LinearLayout cards = new LinearLayout(c);
        int[] at = {seasons.isEmpty() ? 0 : seasons.contains(s.playingSeason) ? s.playingSeason : seasons.get(0)};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            pills.removeAllViews();
            for (int season : seasons) {
                TextView p = words(c, "Season " + season, 13, season == at[0] ? 0xFF111111 : Color.WHITE, 700);
                p.setGravity(Gravity.CENTER);
                p.setMinHeight(Ui.dp(c, 32));
                p.setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 12), 0);
                p.setBackground(Ui.round(c, season == at[0] ? 0xF2FFFFFF : 0x1FFFFFFF, 16));
                p.setOnClickListener(v -> {
                    at[0] = season;
                    fill[0].run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.rightMargin = Ui.dp(c, 6);
                pills.addView(p, lp);
            }
            cards.removeAllViews();
            for (int i = 0; i < s.episodes.size(); i++) {
                int[] e = s.episodes.get(i);
                if (e[0] != at[0]) continue;
                boolean now = e[0] == s.playingSeason && e[1] == s.playingNumber;
                LinearLayout card = new LinearLayout(c);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
                card.setBackground(Ui.ring(c, now ? 0x40FFFFFF : 0x1FFFFFFF, now ? 0xFFFFFFFF : RIM, now ? 2 : 1, 14));
                card.addView(words(c, "E" + e[1] + (now ? "  ·  Playing" : ""), 12, 0xC7FFFFFF, 700));
                TextView t = words(c, s.episodeTitles.get(i), 14, Color.WHITE, 700);
                t.setMaxLines(2);
                t.setEllipsize(TextUtils.TruncateAt.END);
                card.addView(t);
                card.setOnClickListener(v -> {
                    if (s.playEpisode != null) s.playEpisode.accept(e[0], e[1]);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 168), Ui.dp(c, 96));
                lp.rightMargin = Ui.dp(c, 10);
                cards.addView(card, lp);
            }
        };
        fill[0].run();
        HorizontalScrollView ps = new HorizontalScrollView(c);
        ps.setHorizontalScrollBarEnabled(false);
        ps.addView(pills);
        col.addView(ps);
        HorizontalScrollView cs = new HorizontalScrollView(c);
        cs.setHorizontalScrollBarEnabled(false);
        cs.addView(cards);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(c, 12);
        col.addView(cs, lp);
        return col;
    }

    /** More Like This: posters in a row, their names under them; a tap opens one's page. */
    private static View like(Context c, Sheet s) {
        LinearLayout row = new LinearLayout(c);
        row.setTag("like");
        if (s.like.isEmpty()) row.addView(words(c, "Finding titles like this one…", 13, 0xC7FFFFFF, 500));
        for (int i = 0; i < s.like.size(); i++) {
            String[] t = s.like.get(i);
            int which = i;
            LinearLayout one = new LinearLayout(c);
            one.setOrientation(LinearLayout.VERTICAL);
            ImageView p = new ImageView(c);
            p.setScaleType(ImageView.ScaleType.CENTER_CROP);
            p.setBackground(Ui.round(c, 0x33FFFFFF, 10));
            p.setClipToOutline(true);
            if (t[0] != null && !t[0].isEmpty()) Glide.with(p).load(t[0]).centerCrop().into(p);
            one.addView(p, new LinearLayout.LayoutParams(Ui.dp(c, 96), Ui.dp(c, 144)));
            TextView n = words(c, t[1], 12, 0xE6FFFFFF, 600);
            n.setMaxLines(1);
            n.setEllipsize(TextUtils.TruncateAt.END);
            one.addView(n, new LinearLayout.LayoutParams(Ui.dp(c, 96), -2));
            one.setOnClickListener(v -> {
                if (s.openLike != null) s.openLike.accept(which);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Ui.dp(c, 10);
            row.addView(one, lp);
        }
        HorizontalScrollView sv = new HorizontalScrollView(c);
        sv.setHorizontalScrollBarEnabled(false);
        sv.addView(row);
        return sv;
    }

    /** The sheet from the foot over the film (it plays on above it); its pills change the section in place. */
    static Dialog sheet(Context c, Sheet s, int which, List<Integer> tabs) {
        Dialog d = new Dialog(c);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        FrameLayout holder = new FrameLayout(c);
        int[] now = {which};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            holder.removeAllViews();
            holder.addView(sheetView(c, s, now[0], tabs, t -> {
                now[0] = t;
                fill[0].run();
            }));
        };
        fill[0].run();
        ScrollView scroll = new ScrollView(c);
        scroll.addView(holder);
        d.setContentView(scroll);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0.15f);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = Math.min(Ui.dp(c, 720), c.getResources().getDisplayMetrics().widthPixels);
            w.setAttributes(lp);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
        }
        d.show();
        return d;
    }
}
