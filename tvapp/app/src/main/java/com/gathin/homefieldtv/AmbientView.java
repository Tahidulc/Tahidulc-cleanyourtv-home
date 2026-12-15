package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.text.TextPaint;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;

import com.gathin.homefieldtv.engine.Weather;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * The ambient screen (the approved still 17): a drawn landscape filling the screen, panning slowly, the next one
 * cross-fading in over it every SLIDE_MS; Homefield's mark at the top left and at the top right what is showing ("Drawn
 * landscapes · 3 of 12 · Press any button to return"); the clock large at the foot on the left with the date under it,
 * the weather at the foot on the right (its picture, the temperature, its words and the city, today's high and low and
 * when the rain stops), and the slideshow's dots at the foot. Two scene views at most (the one showing and the one fading
 * in), each drawn once and then moved by the view's own properties, so a pan or a fade never draws a scene again; the
 * words are drawn again once a minute. No picture is decoded (the scenes are drawn in code); the one showing is kept
 * as one screen-size layer on the GPU for its pan, and only one at a time: the one fading out gives its layer up as the
 * fade starts, the one fading in takes one once it is in. Ambient puts it up and takes it away.
 */
@SuppressLint("ViewConstructor")
final class AmbientView extends FrameLayout {
    /** How long each picture shows, the cross-fade between two, and how far a picture is drawn larger for its pan. */
    static final long SLIDE_MS = 40_000L, FADE_MS = 3_000L;
    static final float PAN_SCALE = 1.08f, PAN_SHIFT = 0.025f;
    /** The scenes go round in this step (coprime with their count), so the order looks shuffled. */
    static final int STEP = 5;

    private final Words words;
    private SceneView showing;
    private int scene, shown;
    private boolean running;
    private final Runnable next = this::next;

    AmbientView(Context c, int first) {
        super(c);
        setBackgroundColor(0xFF05040A);
        scene = Math.floorMod(first, Landscapes.COUNT);
        showing = new SceneView(c, scene);
        showing.setLayerType(LAYER_TYPE_HARDWARE, null);
        addView(showing, new LayoutParams(-1, -1));
        words = new Words(c);
        addView(words, new LayoutParams(-1, -1));
    }

    /** The slideshow going (the picture panning, the next one due). */
    void start() {
        if (running) return;
        running = true;
        // After the first layout, so the pan knows the screen's width.
        post(() -> {
            if (running) pan(showing, SLIDE_MS + FADE_MS);
        });
        removeCallbacks(next);
        postDelayed(next, SLIDE_MS);
    }

    /** Everything stopped: no pan, nothing due (hidden, or taken away). */
    void stop() {
        running = false;
        removeCallbacks(next);
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).animate().cancel();
    }

    /** The next scene fades in over the one showing; that one is let go once it has. */
    void next() {
        if (!running) return;
        scene = Math.floorMod(scene + STEP, Landscapes.COUNT);
        shown++;
        SceneView in = new SceneView(getContext(), scene);
        SceneView out = showing;
        showing = in;
        addView(in, 1, new LayoutParams(-1, -1));
        words.invalidate();
        // One layer at a time: the outgoing picture gives its up now; the incoming takes one once it is in.
        out.setLayerType(LAYER_TYPE_NONE, null);
        if (Motion.lite()) {
            removeView(out);
            in.setLayerType(LAYER_TYPE_HARDWARE, null);
        } else {
            in.setAlpha(0f);
            in.animate().alpha(1f).setDuration(FADE_MS).withEndAction(() -> {
                out.animate().cancel();
                removeView(out);
                in.setLayerType(LAYER_TYPE_HARDWARE, null);
            }).start();
        }
        pan(in, SLIDE_MS + FADE_MS);
        postDelayed(next, SLIDE_MS);
    }

    /** A slow pan across the picture, one way or the other in turn (none on the Lite tier). */
    private void pan(View v, long ms) {
        if (Motion.lite()) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            return;
        }
        float w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        float dir = shown % 2 == 0 ? 1f : -1f;
        v.setScaleX(PAN_SCALE);
        v.setScaleY(PAN_SCALE);
        v.setTranslationX(dir * w * PAN_SHIFT);
        v.animate().translationX(-dir * w * PAN_SHIFT).setDuration(ms).setInterpolator(new LinearInterpolator()).start();
    }

    /** The minute changed, or the weather came or went: the words drawn again. */
    void refresh() {
        words.invalidate();
    }

    /** Previews and tests: what the words show. */
    void preview(long time, Weather.Now weather, String city) {
        words.time = time;
        words.weather = weather;
        words.city = city;
        words.invalidate();
    }

    /** The scene showing now (tests). */
    int scene() {
        return scene;
    }

    /** What the weather says now and its city ("" for none), set by Ambient. */
    void weather(Weather.Now w, String city) {
        words.weather = w;
        words.city = city == null ? "" : city;
        words.invalidate();
    }

    /** One landscape, made for the view's size the first time it is drawn and then drawn from what was made. */
    private static final class SceneView extends View {
        private final int index;
        private Landscapes.Scene scene;

        SceneView(Context c, int index) {
            super(c);
            this.index = index;
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || h == 0) return;
            if (scene == null || scene.w != w || scene.h != h) scene = new Landscapes.Scene(index, w, h);
            scene.draw(c);
        }
    }

    /** The words over the pictures: the mark, the caption, the clock and the date, the weather, the dots. */
    private final class Words extends View {
        /** The time shown (0: now). */
        long time;
        Weather.Now weather;
        String city = "";
        private final TextPaint brand = Type.paint(Type.BRAND, Type.BOLD, Look07.L1), caption = Type.paint(22f, Type.MEDIUM, Look07.L2),
                clock = Type.clock(230f, Type.SEMIBOLD, Look07.L1), date = Type.paint(46f, Type.MEDIUM, Look07.L1),
                temp = Type.clock(124f, Type.SEMIBOLD, Look07.L1), said = Type.paint(36f, Type.MEDIUM, Look07.L1),
                line = Type.paint(27f, Type.MEDIUM, Look07.L2);
        private final Paint amber = Ui.fill(Look07.AMBER), amberInk = Ui.fill(Look07.AMBER_INK), dot = Ui.fill(0x66FFFFFF),
                on = Ui.fill(Look07.L1), icon = new Paint(Paint.ANTI_ALIAS_FLAG), shade = new Paint();
        private final Path drop = new Path();

        Words(Context c) {
            super(c);
            for (TextPaint p : new TextPaint[]{brand, caption, clock, date, temp, said, line}) {
                p.setShadowLayer(Ui.f(18f), 0, Ui.f(2f), 0x66000000);
            }
            icon.setStyle(Paint.Style.STROKE);
            icon.setStrokeCap(Paint.Cap.ROUND);
            icon.setStrokeJoin(Paint.Join.ROUND);
            icon.setColor(Look07.L1);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            // A soft dark band at the foot and the top, so the words read over any picture.
            shade.setShader(new LinearGradient(0, 0, 0, h, new int[]{0x59000000, 0, 0, 0x8C000000},
                    new float[]{0f, 0.18f, 0.6f, 1f}, Shader.TileMode.CLAMP));
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            c.drawRect(0, 0, w, h, shade);
            float left = Ui.f(110f), right = w - Ui.f(110f);
            // Homefield's mark and name.
            float ms = Ui.f(40f), my = Ui.f(70f);
            Dark.mark(c, left, my, ms, amber, amberInk);
            OkKey.text(c, "Homefield", left + ms + Ui.f(14f), Type.centred(brand, my + ms / 2f), brand);
            // What is showing, at the top right.
            String cap = "Drawn landscapes · " + (scene + 1) + " of " + Landscapes.COUNT + " · Press any button to return";
            float cy = my + ms / 2f;
            float cw = caption.measureText(cap);
            OkKey.text(c, cap, right - cw, Type.centred(caption, cy), caption);
            shuffle(c, right - cw - Ui.f(26f), cy, Ui.f(22f));
            // The clock and the date.
            long t = time > 0 ? time : System.currentTimeMillis();
            ZonedDateTime z = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault());
            String hm = com.gathin.homefieldtv.prefs.Look.times24
                    ? String.format(Locale.ROOT, "%02d:%02d", z.getHour(), z.getMinute())
                    : String.format(Locale.ROOT, "%d:%02d", z.getHour() % 12 == 0 ? 12 : z.getHour() % 12, z.getMinute());
            float clockBase = h - Ui.f(208f);
            OkKey.text(c, hm, left - Ui.f(8f), clockBase, clock);
            String day = z.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK) + " " + z.getDayOfMonth() + " "
                    + z.getMonth().getDisplayName(TextStyle.FULL, Locale.UK);
            OkKey.text(c, day, left, h - Ui.f(128f), date);
            // The weather, when there is some.
            Weather.Now wx = weather;
            if (wx != null) {
                String deg = wx.temp + "°";
                float tw = temp.measureText(deg);
                float tBase = h - Ui.f(240f);
                OkKey.text(c, deg, right - tw, tBase, temp);
                weatherIcon(c, Weather.kind(wx.code), right - tw - Ui.f(70f), tBase - Ui.f(46f), Ui.f(62f));
                String words = wx.words() + (city.isEmpty() ? "" : " · " + city);
                OkKey.text(c, words, right - said.measureText(words), h - Ui.f(176f), said);
                String l = wx.line();
                OkKey.text(c, l, right - line.measureText(l), h - Ui.f(134f), line);
            }
            // The slideshow's dots: the one showing long.
            int n = Math.min(7, Landscapes.COUNT), at = shown % n;
            float r = Ui.f(4f), gap = Ui.f(18f), longW = Ui.f(28f);
            float total = (n - 1) * gap + longW, x = (w - total) / 2f, y = h - Ui.f(54f);
            for (int i = 0; i < n; i++) {
                if (i == at) {
                    c.drawRoundRect(x, y - r, x + longW, y + r, r, r, on);
                    x += longW + gap - 2 * r;
                } else {
                    c.drawCircle(x + r, y, r, dot);
                    x += gap;
                }
            }
        }

        /** Shuffle's two crossing arrows. */
        private void shuffle(Canvas c, float cx, float cy, float s) {
            icon.setStrokeWidth(s * 0.1f);
            icon.setColor(Look07.L2);
            float l = cx - s / 2f, r = cx + s / 2f, t = cy - s * 0.32f, b = cy + s * 0.32f;
            c.drawLine(l, t, r - s * 0.1f, b, icon);
            c.drawLine(l, b, l + s * 0.35f, cy + s * 0.08f, icon);
            c.drawLine(cx + s * 0.08f, cy - s * 0.1f, r - s * 0.1f, t, icon);
            float a = s * 0.18f;
            c.drawLine(r - s * 0.1f, t, r - s * 0.1f - a, t, icon);
            c.drawLine(r - s * 0.1f, t, r - s * 0.1f, t + a, icon);
            c.drawLine(r - s * 0.1f, b, r - s * 0.1f - a, b, icon);
            c.drawLine(r - s * 0.1f, b, r - s * 0.1f, b - a, icon);
            icon.setColor(Look07.L1);
        }

        /** The weather's picture: a sun, a cloud, and what falls from it. */
        private void weatherIcon(Canvas c, int kind, float cx, float cy, float s) {
            icon.setStrokeWidth(s * 0.07f);
            if (kind == Weather.CLEAR) {
                c.drawCircle(cx, cy, s * 0.22f, icon);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    float x0 = cx + (float) Math.cos(a) * s * 0.33f, y0 = cy + (float) Math.sin(a) * s * 0.33f;
                    float x1 = cx + (float) Math.cos(a) * s * 0.45f, y1 = cy + (float) Math.sin(a) * s * 0.45f;
                    c.drawLine(x0, y0, x1, y1, icon);
                }
                return;
            }
            if (kind == Weather.PART) {
                float sx = cx + s * 0.18f, sy = cy - s * 0.2f;
                c.drawArc(sx - s * 0.18f, sy - s * 0.18f, sx + s * 0.18f, sy + s * 0.18f, 160f, 230f, false, icon);
            }
            // The cloud: three humps over a flat foot.
            float base = kind == Weather.CLOUD || kind == Weather.PART || kind == Weather.FOG ? cy + s * 0.18f : cy + s * 0.02f;
            drop.reset();
            drop.moveTo(cx - s * 0.36f, base);
            drop.cubicTo(cx - s * 0.52f, base, cx - s * 0.52f, base - s * 0.26f, cx - s * 0.3f, base - s * 0.26f);
            drop.cubicTo(cx - s * 0.26f, base - s * 0.5f, cx + s * 0.08f, base - s * 0.56f, cx + s * 0.14f, base - s * 0.3f);
            drop.cubicTo(cx + s * 0.44f, base - s * 0.36f, cx + s * 0.52f, base, cx + s * 0.32f, base);
            drop.close();
            c.drawPath(drop, icon);
            float y0 = base + s * 0.12f, y1 = base + s * 0.28f;
            switch (kind) {
                case Weather.RAIN:
                    for (int i = -1; i <= 2; i++) {
                        float x = cx + i * s * 0.16f - s * 0.05f;
                        c.drawLine(x, y0, x - s * 0.05f, y1, icon);
                    }
                    break;
                case Weather.SNOW:
                    for (int i = -1; i <= 1; i++) c.drawCircle(cx + i * s * 0.2f, (y0 + y1) / 2f, s * 0.035f, icon);
                    break;
                case Weather.STORM:
                    c.drawLine(cx + s * 0.04f, y0 - s * 0.04f, cx - s * 0.08f, (y0 + y1) / 2f, icon);
                    c.drawLine(cx - s * 0.08f, (y0 + y1) / 2f, cx + s * 0.06f, (y0 + y1) / 2f, icon);
                    c.drawLine(cx + s * 0.06f, (y0 + y1) / 2f, cx - s * 0.06f, y1 + s * 0.06f, icon);
                    break;
                case Weather.FOG:
                    c.drawLine(cx - s * 0.4f, base + s * 0.14f, cx + s * 0.3f, base + s * 0.14f, icon);
                    c.drawLine(cx - s * 0.3f, base + s * 0.26f, cx + s * 0.4f, base + s * 0.26f, icon);
                    break;
                default:
                    break;
            }
        }
    }
}
