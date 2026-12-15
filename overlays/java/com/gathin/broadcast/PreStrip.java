package com.gathin.broadcast;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.List;

/**
 * The thin strip under the scoreboard before kick-off, the same on Homefield TV and the phone (the approved mock-ups' E
 * and F), in the board's own look (its pop-outs' ground and words; the Sky boards' blue): a small icon, one line of a
 * match fact (PreFacts) and dots for where it is in them, turning every TURN_MS with a short slide and fade; at its far
 * end, once the line-ups are in, a "LINE-UPS IN" tab with a breathing red dot and OK (the host opens the line-ups); at
 * its near end, on a board that does not say it itself, Homefield's mark and "KICK-OFF IN" (PreKick).
 *
 * <p>Read from the sofa: its words are never smaller than TEXT of its line's height (the host sets the line from the
 * board's own size, so they grow and shrink with it), white with a soft shadow on a ground kept dark enough for them
 * (readable). A fact that does not fit widens it, up to the room the host gives it (MOST_W of the screen, never narrower
 * than the board); one that still doesn't goes on two lines (the strip TWO lines high), then is shortened at its last
 * " · " part or with an ellipsis, never drawn smaller (sizeFor, lines).
 *
 * <p>Kind to playback: nothing is measured or made while drawing (the facts are fitted to its width, their lines broken,
 * when they or its size change, before any turn; the icons are a few kept paths), it draws again only while a fact turns
 * (a fraction of a second every eight), while KICK-OFF pulses, and a few times a second for the red dot's breath (still
 * in lite, with the turn a plain fade and no shadow).
 */
public final class PreStrip extends View {
    /** A fact stays this long; its turn takes TURN_ANIM_MS. */
    public static final long TURN_MS = 8_000L, TURN_ANIM_MS = 420L;
    /** The red dot's breath, and how often it is drawn again for it. */
    static final long BREATH_MS = 1_800L, BREATH_FRAME_MS = 80L;
    /** The line-ups' tab's red. */
    public static final int RED = 0xFFE5484D;

    /** Its colours, from the board's pop-outs (its StripLook), and its corners as a share of its height (0.5: round ends). */
    public static final class Look {
        public int ground = 0xF20B1033, ink = 0xFFF2F4F8, dim = 0xFFA9B1D6;
        public float round = 0.3f;

        public Look() {}

        public Look(int ground, int ink, int dim, float round) {
            this.ground = ground;
            this.ink = ink;
            this.dim = dim;
            this.round = round;
        }

        /**
         * Pure: the strip's look for a board k (null: one of the board's own looks) from its pop-outs' colours: the Sky
         * boards' header blue with white words (as the mock-ups), Team Capsule its clock pill's deep colour, the rest as
         * their pop-outs are.
         */
        public static Look of(CompBug.Kind k, int ground, int ink, int dim, int pill) {
            if (KitBoards.sky(k)) return new Look(KitBoards.SKY_ROYAL, 0xFFFFFFFF, 0xFFC9D6F5, 0.24f);
            if (k == CompBug.Kind.TEAM_CAPSULE && pill != 0) return new Look(0xF5000000 | (pill & 0xFFFFFF), 0xFFFFFFFF, 0xFFC4B8CC, 0.3f);
            return new Look(ground | 0xE0000000, ink, dim, k != null ? 0.24f : 0.3f);
        }

        @Override public boolean equals(Object o) {
            if (!(o instanceof Look)) return false;
            Look l = (Look) o;
            return ground == l.ground && ink == l.ink && dim == l.dim && round == l.round;
        }

        @Override public int hashCode() {
            return ground * 31 + ink;
        }
    }

    /** The look as the host gave it, and as drawn (readable: white words on a ground dark enough for them). */
    private Look given = new Look(), look = readable(given);
    private final List<PreFacts.Fact> facts = new ArrayList<>();
    private final PreFacts.Turn turn = new PreFacts.Turn();
    /** The facts' words fitted to the strip's width (as the facts or its size change), by index: one line or two. */
    private String[][] fitted = new String[0][];
    /** Its line's height as the host set it (sizeFor; 0: its own height). */
    private int unit;
    private int shown = -1, from = -1;
    private long turnedAt;
    private float t = 1f;
    private ValueAnimator turning;
    private String lead = "", openWord = "OK";
    private long pulseFrom;
    private boolean tab, lite;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG),
            caps = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint.FontMetrics fm = new Paint.FontMetrics();
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final Runnable breath = this::invalidate;
    // Worked out by fit() for the size: the parts' edges.
    private float leadEnd, midStart, midEnd, tabStart, dotsW;

    public PreStrip(Context c) {
        super(c);
        Typeface semi = null, heavy = null;
        try {
            semi = Outfit.at(c, 600);
            heavy = Outfit.at(c, 800);
        } catch (RuntimeException ignored) {
            // the system's then
        }
        text.setTypeface(semi != null ? semi : Typeface.DEFAULT_BOLD);
        caps.setTypeface(heavy != null ? heavy : Typeface.DEFAULT_BOLD);
        caps.setLetterSpacing(0.08f);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        setWillNotDraw(false);
        setVisibility(GONE);
    }

    // ---- what it shows ----------------------------------------------------------------------------------------------------

    /** Its colours (drawn again only when they change), made readable. */
    public void look(Look l) {
        if (l == null || l.equals(given)) return;
        given = l;
        look = readable(l);
        invalidate();
    }

    /** Its words' white, and the least contrast its ground keeps with it (WCAG's AAA for text). */
    static final int WHITE = 0xFFFFFFFF;
    static final double CONTRAST = 7.0;

    /**
     * Pure: a look as the strip draws it: white words, its ground (the board's colour) darkened just enough for CONTRAST
     * with them and nearly opaque, its quieter colour (dots, dividers) lightened where it would be lost on that ground.
     * The board's own looks keep their colours elsewhere (its pop-outs, the extras).
     */
    public static Look readable(Look l) {
        int alpha = Math.max(0xF2, l.ground >>> 24), g = 0xFF000000 | l.ground;
        for (int i = 0; i < 20 && BoardColours.contrast(WHITE, g) < CONTRAST; i++) g = BoardColours.mix(g, 0xFF000000, 0.12f);
        int dim = BoardColours.contrast(0xFF000000 | l.dim, g) < 3.0 ? BoardColours.mix(WHITE, g, 0.38f) : l.dim;
        return new Look(alpha << 24 | g & 0xFFFFFF, WHITE, dim, l.round);
    }

    /** The facts to turn through (the one shown kept where it is still among them). */
    public void facts(List<PreFacts.Fact> list) {
        List<PreFacts.Fact> in = list == null ? new ArrayList<>() : list;
        if (same(in)) return;
        facts.clear();
        facts.addAll(in);
        shown = turn.now(facts);
        from = -1;
        t = 1f;
        fit();
        invalidate();
    }

    private boolean same(List<PreFacts.Fact> in) {
        if (in.size() != facts.size()) return false;
        for (int i = 0; i < in.size(); i++) {
            PreFacts.Fact a = in.get(i), b = facts.get(i);
            if (!a.key.equals(b.key) || !a.text.equals(b.text)) return false;
        }
        return true;
    }

    /**
     * Homefield's mark at its near end with these words ("KICK-OFF IN"; "" the mark alone; null: none, the board says
     * it), pulsing from pulseFrom (0: steady).
     */
    public void lead(String words, long pulseFrom) {
        boolean on = words != null;
        String w = words == null ? "" : words;
        this.pulseFrom = pulseFrom;
        if (!w.equals(lead) || on != leadOn) {
            lead = w;
            leadOn = on;
            fit();
        }
        invalidate();
    }

    private boolean leadOn;

    private boolean hasLead() {
        return leadOn;
    }

    /** The line-ups' tab at its far end (in: they are announced), the word on its key ("OK"; "TAP" on a phone). */
    public void lineups(boolean in, String key) {
        String k = key == null || key.isEmpty() ? "OK" : key;
        if (in == tab && k.equals(openWord)) return;
        tab = in;
        openWord = k;
        fit();
        invalidate();
    }

    /** Lite (the weak TVs): the turn a plain fade, the red dot still. */
    public void lite(boolean on) {
        lite = on;
    }

    /** Whether there is anything to show (facts, the mark's words, the tab). */
    public boolean hasContent() {
        return !facts.isEmpty() || hasLead() || tab;
    }

    /** Whether its line-ups' tab is there (OK, or a tap on it, opens them). */
    public boolean tabShown() {
        return tab && getVisibility() == VISIBLE;
    }

    /** The fact shown now (tests, previews), or null. */
    public PreFacts.Fact factNow() {
        return shown >= 0 && shown < facts.size() ? facts.get(shown) : null;
    }

    /** The facts it turns through now. */
    public List<PreFacts.Fact> factsNow() {
        return new ArrayList<>(facts);
    }

    // ---- turning ----------------------------------------------------------------------------------------------------------

    /** Each second (or more often): on to the next fact once this one has had its TURN_MS. */
    public void tick(long now) {
        if (turnedAt == 0) turnedAt = now;
        if (facts.size() < 2 || turning != null || getVisibility() != VISIBLE || now - turnedAt < TURN_MS) return;
        turnedAt = now;
        turnTo(turn.next(facts));
    }

    /** Straight to the next fact (tests, previews: with no animation when frozen). */
    public void turnNow(boolean animate) {
        if (facts.size() < 2) return;
        int to = turn.next(facts);
        if (!animate) {
            shown = to;
            from = -1;
            t = 1f;
            invalidate();
            return;
        }
        turnTo(to);
    }

    /** Previews: the turn drawn this far (0 to 1) from the fact before it. */
    public void turnFrozen(float at) {
        if (turning != null) turning.cancel();
        turning = null;
        if (shown < 0 || facts.size() < 2) return;
        from = Math.floorMod(shown - 1, facts.size());
        t = Math.max(0f, Math.min(1f, at));
        invalidate();
    }

    private void turnTo(int to) {
        if (to < 0) return;
        from = shown;
        shown = to;
        t = 0f;
        ValueAnimator a = ValueAnimator.ofFloat(0f, 1f);
        a.setDuration(TURN_ANIM_MS);
        a.setInterpolator(new DecelerateInterpolator(1.6f));
        a.addUpdateListener(v -> {
            t = (float) v.getAnimatedValue();
            invalidate();
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator an) {
                if (turning == an) turning = null;
                t = 1f;
                from = -1;
                invalidate();
            }
        });
        turning = a;
        a.start();
    }

    /** In and out with a short fade (the host decides when: with the board, before kick-off). */
    public void show(boolean on) {
        if (on) {
            if (getVisibility() != VISIBLE) {
                setAlpha(0f);
                setVisibility(VISIBLE);
                animate().alpha(1f).setDuration(260L).start();
            }
        } else if (getVisibility() == VISIBLE) {
            animate().cancel();
            setVisibility(GONE);
            setAlpha(1f);
        }
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (turning != null) turning.cancel();
        turning = null;
        removeCallbacks(breath);
    }

    // ---- sizes --------------------------------------------------------------------------------------------------------------

    /** The most it widens to for a fact, as a share of the screen's width (at 1080p about 860 px). */
    public static final float MOST_W = 0.45f;
    /** Its words' size, and its small capitals', in heights of its line; never drawn smaller. */
    public static final float TEXT = 0.45f, CAPS = 0.33f;
    /** Its height in heights of its line when a fact goes on two lines, and their spacing in heights of the words. */
    public static final float TWO = 1.56f, LEADING = 1.16f;

    /** Pure: the most it may be wide on a screen sw wide under a board bw wide (MOST_W of the screen, never less than the board). */
    public static int most(int sw, int bw) {
        return Math.max(1, Math.min(Math.max(sw, 1), Math.max(bw, Math.round(sw * MOST_W))));
    }

    /**
     * Pure but for its paints: its size {w, h} for a line u high (the host's, from the board's size) and at most most
     * wide: the widest fact whole on one line where it can be, else as wide as it may be and TWO lines high. Kept for
     * its drawing (its words are fitted to it, their lines broken, now and when it is laid out, never while drawing).
     */
    public int[] sizeFor(int u, int most) {
        int uu = Math.max(8, u);
        if (uu != unit) {
            unit = uu;
            fit();
        }
        float widest = 0f;
        text.setTextSize(textSize(uu));
        for (PreFacts.Fact f : facts) widest = Math.max(widest, text.measureText(f.text));
        float overhead = -roomAt(0f, uu);
        int whole = (int) Math.ceil(facts.isEmpty() ? pad(uu) * 2f + leadW(uu) + tabW(uu) : overhead + widest + 1f);
        int w = Math.min(Math.max(1, most), whole);
        return new int[]{w, whole > w && !facts.isEmpty() ? Math.round(uu * TWO) : uu};
    }

    /** Its words' size now (tests: never below TEXT of its line). */
    public float textSizeNow() {
        return text.getTextSize();
    }

    /** A fact's words as drawn, on one line or two (tests, previews); empty for none. */
    public String[] linesOf(int i) {
        return i >= 0 && i < fitted.length ? fitted[i].clone() : new String[0];
    }

    /** The room a fact's words have on a strip w wide with a line u high. */
    private float roomAt(float w, float u) {
        float le = hasLead() ? leadW(u) : 0f, ts = tab ? w - tabW(u) : w, dw = dots(u, facts.size());
        float ms = le + (hasLead() ? u * 0.3f : pad(u)), me = ts - (tab ? u * 0.3f : pad(u));
        return me - ms - iconW(u) - (dw > 0 ? dw + u * 0.4f : 0f);
    }

    private static float pad(float u) {
        return u * 0.5f;
    }

    /** Pure: its words' size for a line u high. */
    public static float textSize(float u) {
        return u * TEXT;
    }

    private static float capsSize(float u) {
        return u * CAPS;
    }

    private static float iconW(float u) {
        return u * 0.52f + u * 0.34f;
    }

    private float leadW(float u) {
        if (!hasLead()) return 0f;
        caps.setTextSize(capsSize(u));
        // room for the longest words always, so the strip keeps its width as they change
        float words = u * 0.24f + Math.max(caps.measureText(PreKick.IN), caps.measureText(lead));
        return pad(u) * 0.8f + u * 0.58f + words + u * 0.3f;
    }

    private float tabW(float u) {
        if (!tab) return 0f;
        caps.setTextSize(capsSize(u));
        float key = "OK".equals(openWord) ? u * 0.62f : caps.measureText(openWord) + u * 0.36f;
        return u * 0.4f + u * 0.24f + u * 0.24f + caps.measureText("LINE-UPS IN") + u * 0.26f + key + (facts.isEmpty() && !hasLead() ? 0 : u * 0.1f);
    }

    /** The most dots it shows: with more facts, the dot for the one shown moves along them in step. */
    static final int MOST_DOTS = 7;

    private static float dots(float u, int n) {
        return n < 2 ? 0f : (Math.min(n, MOST_DOTS) - 1) * u * 0.2f + u * 0.34f;
    }

    /** Pure: the dot lit for fact i of n, among the dots shown (at most MOST_DOTS: first and last for the ends). */
    public static int dotOf(int i, int n) {
        int k = Math.min(n, MOST_DOTS);
        if (n <= k || n < 2) return i;
        return Math.round(i * (k - 1) / (float) (n - 1));
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        fit();
    }

    /** Its line's height on a strip h high: the host's (sizeFor), else its own height. */
    private float unitOf(int h) {
        return unit > 0 && unit <= h ? unit : h;
    }

    /** Whether it is two lines high (a fact on two lines). */
    private boolean twoLines(int h) {
        return h >= unitOf(h) * (TWO - 0.06f);
    }

    /** The parts' places and the facts' words fitted to the size, their lines broken (never while drawing). */
    private void fit() {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float u = unitOf(h), p = pad(u);
        leadEnd = hasLead() ? leadW(u) : 0f;
        tabStart = tab ? w - tabW(u) : w;
        dotsW = dots(u, facts.size());
        midStart = leadEnd + (hasLead() ? u * 0.3f : p);
        midEnd = tabStart - (tab ? u * 0.3f : p);
        float room = roomAt(w, u);
        text.setTextSize(textSize(u));
        int most = twoLines(h) ? 2 : 1;
        fitted = new String[facts.size()][];
        for (int i = 0; i < facts.size(); i++) {
            fitted[i] = room <= u ? new String[]{""} : lines(facts.get(i).text, text, room, most);
        }
    }

    /**
     * Pure but for the paint's measures: a fact's words in at most most lines of room, at the paint's size (never
     * smaller): whole on one line where they fit; else broken after a part (" · ", "x:") where the rest then fits, else
     * at the last word that fits, the " · " at the break left out; the last line shortened where it still runs over.
     */
    public static String[] lines(String s, TextPaint p, float room, int most) {
        String all = s == null ? "" : s.trim();
        if (p.measureText(all) <= room) return new String[]{all};
        if (most >= 2) {
            String[] w = all.split(" ");
            int greedy = 0;
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < w.length; i++) {
                String next = b.length() == 0 ? w[i] : b + " " + w[i];
                if (p.measureText(next) > room) break;
                b.setLength(0);
                b.append(next);
                greedy = i + 1;
            }
            if (greedy > 0 && greedy < w.length) {
                // the latest part's end within the first line whose rest fits whole, else the most words that fit
                int at = greedy;
                for (int k = greedy; k >= 1; k--) {
                    boolean part = "·".equals(w[k - 1]) || k < w.length && "·".equals(w[k]) || w[k - 1].endsWith(":");
                    if (part && p.measureText(join(w, k, w.length)) <= room) {
                        at = k;
                        break;
                    }
                }
                return new String[]{join(w, 0, at), shorten(join(w, at, w.length), p, room)};
            }
        }
        return new String[]{shorten(all, p, room)};
    }

    /** Words from..to joined, without a " · " at either end. */
    private static String join(String[] w, int from, int to) {
        while (from < to && "·".equals(w[from])) from++;
        while (to > from && "·".equals(w[to - 1])) to--;
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) {
            if (b.length() > 0) b.append(' ');
            b.append(w[i]);
        }
        return b.toString();
    }

    /** Pure but for the paint's measures: words shortened to room: their last " · " parts left off, else an ellipsis. */
    static String shorten(String s, TextPaint p, float room) {
        String t = s;
        while (p.measureText(t) > room) {
            int cut = t.lastIndexOf(" · ");
            if (cut <= 0) break;
            t = t.substring(0, cut);
        }
        if (p.measureText(t) <= room) return t;
        // an ellipsis after the most of it that fits, at a word's end where one is near
        int n = t.length();
        while (n > 0 && p.measureText(t.substring(0, n).trim() + "…") > room) n--;
        String cut = t.substring(0, n);
        int sp = cut.lastIndexOf(' ');
        if (sp > n * 0.7f) cut = cut.substring(0, sp);
        cut = cut.trim();
        while (cut.endsWith("·") || cut.endsWith(":") || cut.endsWith(",")) cut = cut.substring(0, cut.length() - 1).trim();
        return cut.isEmpty() ? "" : cut + "…";
    }

    // ---- drawing -------------------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        float u = unitOf(h), rad = Math.min(h / 2f, u * look.round);
        long now = System.currentTimeMillis();
        r.set(0, 0, w, h);
        fill.setColor(look.ground);
        c.drawRoundRect(r, rad, rad, fill);
        float cy = h / 2f;
        // the near end: Homefield's mark, and KICK-OFF IN (pulsing at nought)
        if (hasLead()) {
            float alpha = pulseFrom > 0 ? PreKick.pulse(now - pulseFrom) : 1f;
            float s = u * 0.58f, x = pad(u) * 0.8f;
            mark(c, x, cy - s / 2f, s, alpha);
            if (!lead.isEmpty()) {
                caps.setTextSize(capsSize(u));
                caps.setColor(withAlpha(look.ink, alpha));
                shadow(caps, u, alpha);
                caps.getFontMetrics(fm);
                c.drawText(lead, x + s + u * 0.24f, cy - (fm.ascent + fm.descent) / 2f, caps);
            }
            if (!facts.isEmpty() || tab) divider(c, leadEnd, u);
            if (pulseFrom > 0) postInvalidateDelayed(66L);
        }
        // the fact: its icon and words, the one before sliding up and out as it comes up from below
        if (!facts.isEmpty() && shown >= 0 && shown < facts.size()) {
            int saved = c.save();
            c.clipRect(midStart, 0, midEnd - dotsW - (dotsW > 0 ? u * 0.2f : 0f), h);
            float shift = lite ? 0f : twoLines(h) ? h * 0.5f : u * 0.62f;
            if (from >= 0 && from < facts.size() && t < 1f) factAt(c, from, midStart, cy - shift * t, 1f - t, u);
            factAt(c, shown, midStart, cy + (from >= 0 && t < 1f ? shift * (1f - t) : 0f), from >= 0 ? t : 1f, u);
            c.restoreToCount(saved);
            dotsAt(c, midEnd - dotsW, cy, u);
        }
        // the far end: the line-ups in, a red dot breathing, its key
        if (tab) {
            if (!facts.isEmpty() || hasLead()) divider(c, tabStart, u);
            float x = tabStart + u * 0.34f;
            float breathe = lite ? 1f : 0.45f + 0.55f * (0.5f + 0.5f * (float) Math.cos(2 * Math.PI * (now % BREATH_MS) / BREATH_MS));
            fill.setColor(withAlpha(RED, 0.35f * breathe));
            c.drawCircle(x + u * 0.12f, cy, u * 0.12f + u * 0.1f * breathe, fill);
            fill.setColor(RED);
            c.drawCircle(x + u * 0.12f, cy, u * 0.12f, fill);
            x += u * 0.24f + u * 0.2f;
            caps.setTextSize(capsSize(u));
            caps.setColor(look.ink);
            shadow(caps, u, 1f);
            caps.getFontMetrics(fm);
            float base = cy - (fm.ascent + fm.descent) / 2f;
            c.drawText("LINE-UPS IN", x, base, caps);
            x += caps.measureText("LINE-UPS IN") + u * 0.26f;
            caps.clearShadowLayer();
            if ("OK".equals(openWord)) {
                // the remote's OK key, drawn (OkKey)
                OkKey.draw(c, caps, x + u * 0.31f, cy, u * 0.62f, look.ink, 0xFF000000 | look.ground);
            } else {
                float kw = caps.measureText(openWord) + u * 0.36f;
                r.set(x, cy - u * 0.27f, x + kw, cy + u * 0.27f);
                fill.setColor(look.ink);
                c.drawRoundRect(r, u * 0.1f, u * 0.1f, fill);
                caps.setColor(0xFF000000 | look.ground);
                c.drawText(openWord, x + u * 0.18f, base, caps);
            }
            if (!lite) postInvalidateDelayed(BREATH_FRAME_MS, (int) tabStart, 0, w, h);
        }
    }

    private void factAt(Canvas c, int i, float x, float cy, float alpha, float u) {
        if (alpha <= 0.01f || i >= fitted.length) return;
        PreFacts.Fact f = facts.get(i);
        float s = u * 0.52f;
        icon(c, f.icon, x + s / 2f, cy, s, withAlpha(look.ink, alpha * 0.95f));
        text.setTextSize(textSize(u));
        text.setColor(withAlpha(look.ink, alpha));
        shadow(text, u, alpha);
        text.getFontMetrics(fm);
        float mid = -(fm.ascent + fm.descent) / 2f, tx = x + iconW(u);
        String[] ls = fitted[i];
        if (ls.length < 2) {
            c.drawText(ls.length == 0 ? "" : ls[0], tx, cy + mid, text);
        } else {
            float gap = text.getTextSize() * LEADING / 2f;
            c.drawText(ls[0], tx, cy - gap + mid, text);
            c.drawText(ls[1], tx, cy + gap + mid, text);
        }
    }

    /** A soft shadow under its words (none in lite), as faint as they are while they fade. */
    private void shadow(TextPaint p, float u, float alpha) {
        if (lite) p.clearShadowLayer();
        else p.setShadowLayer(Math.max(1f, u * 0.07f), 0f, Math.max(0.5f, u * 0.025f), withAlpha(0x8C000000, alpha));
    }

    private void dotsAt(Canvas c, float x, float cy, float u) {
        int n = facts.size();
        if (n < 2) return;
        float d = u * 0.1f, step = u * 0.2f;
        int k = Math.min(n, MOST_DOTS), lit = dotOf(shown, n);
        for (int i = 0; i < k; i++) {
            boolean on = i == lit;
            fill.setColor(on ? look.ink : withAlpha(look.dim, 0.75f));
            if (on) {
                r.set(x, cy - d / 2f, x + u * 0.34f, cy + d / 2f);
                c.drawRoundRect(r, d / 2f, d / 2f, fill);
                x += u * 0.34f + step - d;
            } else {
                c.drawCircle(x + d / 2f, cy, d / 2f, fill);
                x += step;
            }
        }
    }

    private void divider(Canvas c, float x, float u) {
        fill.setColor(withAlpha(look.dim, 0.45f));
        float h = getHeight();
        c.drawRect(x - Math.max(1f, u * 0.025f) / 2f, h * 0.24f, x + Math.max(1f, u * 0.025f) / 2f, h * 0.76f, fill);
    }

    /** Homefield's mark (Dark.mark's shape, HomefieldBadge's): an amber rounded square with a house and a play shape. */
    static void mark(Canvas c, Paint fill, Path path, float x, float y, float s, float alpha) {
        fill.setColor(withAlpha(HomefieldBadge.AMBER, alpha));
        c.drawRoundRect(x, y, x + s, y + s, s * 0.26f, s * 0.26f, fill);
        float cx = x + s / 2f;
        path.reset();
        path.moveTo(cx, y + s * 0.2f);
        path.lineTo(x + s * 0.8f, y + s * 0.46f);
        path.lineTo(x + s * 0.8f, y + s * 0.8f);
        path.lineTo(x + s * 0.2f, y + s * 0.8f);
        path.lineTo(x + s * 0.2f, y + s * 0.46f);
        path.close();
        fill.setColor(withAlpha(HomefieldBadge.INK, alpha));
        c.drawPath(path, fill);
        path.reset();
        path.moveTo(cx - s * 0.08f, y + s * 0.47f);
        path.lineTo(cx + s * 0.13f, y + s * 0.6f);
        path.lineTo(cx - s * 0.08f, y + s * 0.73f);
        path.close();
        fill.setColor(withAlpha(HomefieldBadge.AMBER, alpha));
        c.drawPath(path, fill);
    }

    private void mark(Canvas c, float x, float y, float s, float alpha) {
        mark(c, fill, path, x, y, s, alpha);
    }

    /** A fact's small icon, drawn in lines s across about (cx, cy). */
    private void icon(Canvas c, String kind, float cx, float cy, float s, int colour) {
        line.setColor(colour);
        line.setStrokeWidth(Math.max(1.2f, s * 0.12f));
        fill.setColor(colour);
        float h = s / 2f;
        path.reset();
        switch (kind == null ? "" : kind) {
            case PreFacts.PIN:
                // a map pin: a drop with a hole
                c.drawCircle(cx, cy - h * 0.25f, h * 0.55f, fill);
                path.moveTo(cx - h * 0.48f, cy - h * 0.05f);
                path.lineTo(cx, cy + h * 0.95f);
                path.lineTo(cx + h * 0.48f, cy - h * 0.05f);
                path.close();
                c.drawPath(path, fill);
                fill.setColor(0xFF000000 | look.ground);
                c.drawCircle(cx, cy - h * 0.25f, h * 0.2f, fill);
                break;
            case PreFacts.H2H:
                // two arrows, one each way
                c.drawLine(cx - h * 0.8f, cy - h * 0.35f, cx + h * 0.8f, cy - h * 0.35f, line);
                c.drawLine(cx + h * 0.8f, cy - h * 0.35f, cx + h * 0.4f, cy - h * 0.75f, line);
                c.drawLine(cx + h * 0.8f, cy + h * 0.35f, cx - h * 0.8f, cy + h * 0.35f, line);
                c.drawLine(cx - h * 0.8f, cy + h * 0.35f, cx - h * 0.4f, cy + h * 0.75f, line);
                break;
            case PreFacts.FORM:
                // a zigzag of results
                path.moveTo(cx - h * 0.9f, cy + h * 0.4f);
                path.lineTo(cx - h * 0.35f, cy - h * 0.35f);
                path.lineTo(cx + h * 0.1f, cy + h * 0.2f);
                path.lineTo(cx + h * 0.9f, cy - h * 0.6f);
                line.setStyle(Paint.Style.STROKE);
                c.drawPath(path, line);
                break;
            case PreFacts.TABLE:
                // a table's rows
                for (int i = -1; i <= 1; i++) c.drawLine(cx - h * 0.8f, cy + i * h * 0.55f, cx + h * 0.8f, cy + i * h * 0.55f, line);
                break;
            case PreFacts.CHANCE:
                // three bars, rising
                for (int i = 0; i < 3; i++) {
                    float bx = cx - h * 0.75f + i * h * 0.6f, top = cy + h * 0.8f - h * (0.6f + i * 0.45f);
                    r.set(bx, top, bx + h * 0.36f, cy + h * 0.8f);
                    c.drawRect(r, fill);
                }
                break;
            case PreFacts.BOOT:
                // a ball
                line.setStyle(Paint.Style.STROKE);
                c.drawCircle(cx, cy, h * 0.82f, line);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
                    float px = cx + (float) Math.cos(a) * h * 0.32f, py = cy + (float) Math.sin(a) * h * 0.32f;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                c.drawPath(path, fill);
                break;
            case PreFacts.STREAK:
                // a flame
                path.moveTo(cx, cy - h * 0.95f);
                path.cubicTo(cx + h * 0.95f, cy - h * 0.1f, cx + h * 0.7f, cy + h * 0.9f, cx, cy + h * 0.9f);
                path.cubicTo(cx - h * 0.7f, cy + h * 0.9f, cx - h * 0.8f, cy + h * 0.1f, cx - h * 0.25f, cy - h * 0.3f);
                path.cubicTo(cx - h * 0.15f, cy + h * 0.1f, cx + h * 0.05f, cy - h * 0.2f, cx, cy - h * 0.95f);
                path.close();
                c.drawPath(path, fill);
                break;
            case PreFacts.SHIRT:
                // a shirt
                path.moveTo(cx - h * 0.35f, cy - h * 0.85f);
                path.lineTo(cx - h * 0.95f, cy - h * 0.45f);
                path.lineTo(cx - h * 0.7f, cy - h * 0.05f);
                path.lineTo(cx - h * 0.5f, cy - h * 0.2f);
                path.lineTo(cx - h * 0.5f, cy + h * 0.9f);
                path.lineTo(cx + h * 0.5f, cy + h * 0.9f);
                path.lineTo(cx + h * 0.5f, cy - h * 0.2f);
                path.lineTo(cx + h * 0.7f, cy - h * 0.05f);
                path.lineTo(cx + h * 0.95f, cy - h * 0.45f);
                path.lineTo(cx + h * 0.35f, cy - h * 0.85f);
                path.quadTo(cx, cy - h * 0.45f, cx - h * 0.35f, cy - h * 0.85f);
                path.close();
                c.drawPath(path, fill);
                break;
            case PreFacts.WHISTLE:
                // a whistle: its body and mouthpiece
                c.drawCircle(cx - h * 0.2f, cy + h * 0.15f, h * 0.6f, fill);
                r.set(cx - h * 0.2f, cy - h * 0.45f, cx + h * 0.95f, cy + h * 0.05f);
                c.drawRect(r, fill);
                fill.setColor(0xFF000000 | look.ground);
                c.drawCircle(cx - h * 0.2f, cy + h * 0.15f, h * 0.2f, fill);
                break;
            case PreFacts.SKY:
                // a cloud
                c.drawCircle(cx - h * 0.4f, cy + h * 0.15f, h * 0.42f, fill);
                c.drawCircle(cx + h * 0.05f, cy - h * 0.15f, h * 0.55f, fill);
                c.drawCircle(cx + h * 0.5f, cy + h * 0.2f, h * 0.38f, fill);
                r.set(cx - h * 0.4f, cy + h * 0.15f, cx + h * 0.5f, cy + h * 0.58f);
                c.drawRect(r, fill);
                break;
            case PreFacts.STAR:
            default:
                // a star: the family's club
                for (int i = 0; i < 10; i++) {
                    double a = -Math.PI / 2 + i * Math.PI / 5;
                    float rr = i % 2 == 0 ? h * 0.95f : h * 0.4f;
                    float px = cx + (float) Math.cos(a) * rr, py = cy + (float) Math.sin(a) * rr;
                    if (i == 0) path.moveTo(px, py);
                    else path.lineTo(px, py);
                }
                path.close();
                fill.setColor(kind == null || PreFacts.STAR.equals(kind) ? withAlpha(HomefieldBadge.AMBER, (colour >>> 24) / 255f) : colour);
                c.drawPath(path, fill);
                break;
        }
        line.setStyle(Paint.Style.STROKE);
    }

    private static int withAlpha(int colour, float a) {
        int al = Math.round(((colour >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a)));
        return al << 24 | colour & 0xFFFFFF;
    }

}
