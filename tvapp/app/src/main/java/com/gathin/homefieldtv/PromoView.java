package com.gathin.homefieldtv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.View;

import androidx.annotation.NonNull;

import com.gathin.homefieldtv.breaks.Promo;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The stats in a break's programme (BreakProgramme), drawn here page by page in the approved mock-up's style: dark grounds
 * in the competition's or a club's colours, the fixture and the chapters across the top, a title block, translucent
 * panels, numbers that count up, rings and two-sided bars, a slanted wipe with a band of light between pages. Every page
 * is drawn in a 1920 x 1080 design space scaled to the screen, from 2D primitives only (gradients, rounded and clipped
 * shapes, pictures, text, arcs), nothing made while it draws but the gradients of a page as it first shows.
 *
 * <p>What a page shows comes from Promo.Facts (gathered ahead: BreakPrep); which pages, from Promo.pages, which leaves out
 * any page whose player or manager has no photo in hand: here every person on a page is drawn with his photo (pics), and
 * a page is never asked for without one. Each page counts its numbers up over its first COUNT_MS and then holds; nothing
 * is redrawn while it holds.
 */
final class PromoView extends View {
    static final float W = 1920f, H = 1080f;
    private static final int WHITE = 0xFFFFFFFF;
    /** Results' colours: a win, a draw, a defeat; a draw in a split bar. */
    static final int WIN_C = 0xFF26BE6E, DRAW_C = 0xFFCED4E4, LOSS_C = 0xFFE84858, FORM_D = 0xFF96A0B8;
    private static final int L = 0, M = 1, R = 2;

    /** Told as the block's pages go by (the swish, the music's fade at the end card). */
    interface Listener {
        void page(int page, int index);
    }

    private Promo.Facts f = new Promo.Facts();
    private List<Integer> pages = Collections.emptyList();
    private final Map<String, Bitmap> pics = new HashMap<>();
    private String[] chapters = new String[0];
    private long startAt = -1;
    private boolean running;
    private int told = -1;
    private Listener listener;
    private final ZoneId zone;

    private int homeC, awayC, homeLit, awayLit, homeInk, awayInk;
    private int[] comp = {0xFF1F4BD8, 0xFF0B1E66};

    private final Typeface outfit5, outfit6, outfit7, outfit8, reg, med, semi, bold, xbold, dbold, dxb;
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG),
            bmp = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), fade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Map<String, Shader[]> grounds = new HashMap<>();
    private final Map<Bitmap, Boolean> cutouts = new WeakHashMap<>();
    /** The key man's cut-out's fade at its foot (made for its height). */
    private Shader fadeShader;
    private float fadeH = -1f;
    /** enter()'s answers, used in turn (nothing made while a page draws). */
    private static final float[][] ENTERS = new float[64][2];
    private static int enterAt;

    PromoView(Context c) {
        this(c, ZoneId.systemDefault());
    }

    PromoView(Context c, ZoneId zone) {
        super(c);
        this.zone = zone;
        setWillNotDraw(false);
        outfit5 = BoardPrefs.outfit(c, 500);
        outfit6 = BoardPrefs.outfit(c, 600);
        outfit7 = BoardPrefs.outfit(c, 700);
        outfit8 = BoardPrefs.outfit(c, 800);
        reg = Type.face(Type.REGULAR);
        med = Type.face(Type.MEDIUM);
        semi = Type.face(Type.SEMIBOLD);
        bold = Type.face(Type.BOLD);
        xbold = Type.face(Type.EXTRABOLD);
        dbold = Type.face(Type.BOLD, 40f);
        dxb = Type.face(Type.EXTRABOLD, 40f);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    // ---- what it shows ----------------------------------------------------------------------------------------------

    /** The facts and the pictures in hand (by their addresses: people's photos, crests, the competition's logo). */
    void facts(Promo.Facts facts, Map<String, Bitmap> pictures) {
        f = facts == null ? new Promo.Facts() : facts;
        pics.clear();
        if (pictures != null) pics.putAll(pictures);
        comp = f.shades != null && f.shades.length == 2 ? f.shades : comp;
        homeC = f.home.colour;
        awayC = f.away.colour;
        homeLit = lit(homeC);
        awayLit = lit(awayC);
        if (near(homeLit, awayLit)) awayLit = homeLit == DRAW_C ? 0xFF8FB4FF : DRAW_C;
        homeInk = ink(homeC);
        awayInk = ink(awayC);
        chapters = Promo.chapters(f);
        grounds.clear();
    }

    /** A block of pages from now (a listener told as each begins). */
    void play(List<Integer> block, Listener l) {
        pages = block == null ? Collections.emptyList() : new ArrayList<>(block);
        listener = l;
        startAt = SystemClock.uptimeMillis();
        told = -1;
        running = !pages.isEmpty();
        invalidate();
    }

    void stop() {
        running = false;
        listener = null;
    }

    /** The block's time (ms). */
    long length() {
        return Promo.length(pages);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (!running || pages.isEmpty()) return;
        long t = SystemClock.uptimeMillis() - startAt;
        int k = 0;
        long from = 0;
        while (k < pages.size() - 1 && t >= from + Promo.MS[pages.get(k)]) {
            from += Promo.MS[pages.get(k)];
            k++;
        }
        long tau = t - from;
        if (k != told) {
            told = k;
            if (listener != null) listener.page(pages.get(k), k);
        }
        draw(c, getWidth(), getHeight(), k, tau);
        long animating = Promo.COUNT_MS + 600L;
        if (tau < animating) {
            postInvalidateOnAnimation();
        } else {
            long next = from + Promo.MS[pages.get(k)] - t;
            if (k < pages.size() - 1 && next > 0) postInvalidateDelayed(Math.max(16L, next));
        }
    }

    /** Page index k of the block at tau ms into it (its wipe in over its first WIPE_MS) on a w x h canvas. */
    void draw(Canvas c, float w, float h, int k, long tau) {
        float s = Math.min(w / W, h / H);
        c.save();
        c.translate((w - W * s) / 2f, (h - H * s) / 2f);
        c.scale(s, s);
        c.clipRect(0, 0, W, H);
        int page = pages.get(k);
        float tsec = tau / 1000f;
        float wipe = Promo.WIPE_MS / 1000f;
        if (k > 0 && tsec < wipe) {
            int prev = pages.get(k - 1);
            float p = tsec / wipe, e = eio(p);
            c.save();
            c.translate(-60f * e, 0);
            page(c, prev, Promo.MS[prev] / 1000f);
            c.restore();
            float xb0 = -260f + e * (W + 520f) + (H / 2f) * 0.27f, xb1 = -260f + e * (W + 520f) - (H / 2f) * 0.27f;
            path.reset();
            path.moveTo(-10f, 0);
            path.lineTo(xb0, 0);
            path.lineTo(xb1, H);
            path.lineTo(-10f, H);
            path.close();
            c.save();
            c.clipPath(path);
            c.translate(80f * (1f - e), 0);
            page(c, page, tsec);
            c.restore();
            band(c, xb0, xb1, (float) Math.pow(Math.sin(Math.PI * p), 0.7));
            header(c, Promo.chapter(prev), Promo.chapter(page), e);
        } else {
            page(c, page, tsec);
            int ch = Promo.chapter(page);
            header(c, ch, ch, 1f);
        }
        c.restore();
    }

    /** The light along the wipe's slanted edge (top at xb0, foot at xb1), as strong as s. */
    private void band(Canvas c, float xb0, float xb1, float s) {
        if (s <= 0.01f) return;
        stroke.setShader(null);
        stroke.setColor(WHITE);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeWidth(70f);
        stroke.setAlpha(Math.round(255 * 0.16f * s));
        c.drawLine(xb0, 0, xb1, H, stroke);
        stroke.setStrokeWidth(24f);
        stroke.setAlpha(Math.round(255 * 0.24f * s));
        c.drawLine(xb0, 0, xb1, H, stroke);
        stroke.setStrokeWidth(4f);
        stroke.setAlpha(Math.round(255 * 0.62f * s));
        c.drawLine(xb0, 0, xb1, H, stroke);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    /** One page at t seconds into it. */
    private void page(Canvas c, int page, float t) {
        switch (page) {
            case Promo.COVER: cover(c, t); break;
            case Promo.KEY_HOME: keyMan(c, t, false); break;
            case Promo.MANAGERS: managers(c, t); break;
            case Promo.KEY_AWAY: keyMan(c, t, true); break;
            case Promo.H2H: headToHead(c, t); break;
            case Promo.LAST_FIVE: lastMeetings(c, t); break;
            case Promo.PLAYERS: players(c, t); break;
            case Promo.SEASON: season(c, t); break;
            case Promo.FORM: form(c, t); break;
            case Promo.WIN: win(c, t); break;
            case Promo.END: end(c, t); break;
            case Promo.SCORE: score(c, t); break;
            case Promo.MATCH_STATS: matchStats(c, t); break;
            case Promo.STANDOUTS: standouts(c, t); break;
            case Promo.TABLE: table(c, t); break;
            default: c.drawColor(0xFF000000); break;
        }
    }

    // ---- the header: the fixture and the chapters ---------------------------------------------------------------------

    /** The fixture at the top left and the chapters at the top right, the current one lit (from a to b over e). */
    private void header(Canvas c, int a, int b, float e) {
        if (a < 0 && b < 0) return;
        float op = a < 0 ? e : b < 0 ? 1f - e : 1f;
        if (op <= 0.004f) return;
        Bitmap logo = pic(f.compLogo);
        float x = 110f;
        if (logo != null) {
            float lh = 46f, lw = lh * logo.getWidth() / Math.max(1f, logo.getHeight());
            if (lw > 120f) {
                lw = 120f;
                lh = lw * logo.getHeight() / Math.max(1f, logo.getWidth());
            }
            bitmap(c, logo, x, 50f + (46f - lh) / 2f, lw, lh, op);
            x += lw + 16f;
        }
        text(c, up(f.home.shown()) + " v " + up(f.away.shown()), outfit6, 21f, WHITE, op, 0f, x, 71f, L);
        text(c, headerWhen(), med, 14f, WHITE, 0.62f * op, 1.2f, x, 95f, L);
        int n = chapters.length;
        if (n == 0) return;
        float[] xs = new float[n], ws = new float[n];
        float px = 1810f;
        for (int i = n - 1; i >= 0; i--) {
            float w = width(chapters[i], semi, 13f, 1.4f) + 32f;
            px -= w;
            xs[i] = px;
            ws[i] = w;
            px -= 8f;
        }
        for (int i = 0; i < n; i++) {
            fill.setShader(null);
            fill.setColor(WHITE);
            fill.setAlpha(Math.round(255 * 0.09f * op));
            rect.set(xs[i], 56f, xs[i] + ws[i], 92f);
            c.drawRoundRect(rect, 18f, 18f, fill);
            text(c, chapters[i], semi, 13f, WHITE, 0.78f * op, 1.4f, xs[i] + 16f, 79f, L);
        }
        if (a < 0 || b < 0) {
            int i = a < 0 ? b : a;
            if (i < n) lit(c, xs[i], ws[i], i, op, xs, ws);
            return;
        }
        if (a >= n || b >= n) return;
        float hx = xs[a] + (xs[b] - xs[a]) * eio(e), hw = ws[a] + (ws[b] - ws[a]) * eio(e);
        lit(c, hx, hw, -1, op, xs, ws);
    }

    /** The white pill at hx, hw wide, the chapters' words under it dark. */
    private void lit(Canvas c, float hx, float hw, int only, float op, float[] xs, float[] ws) {
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * op));
        rect.set(hx, 56f, hx + hw, 92f);
        c.drawRoundRect(rect, 18f, 18f, fill);
        c.save();
        path.reset();
        path.addRoundRect(rect, 18f, 18f, Path.Direction.CW);
        c.clipPath(path);
        for (int i = 0; i < chapters.length; i++) {
            if (only >= 0 && i != only) continue;
            if (Math.min(xs[i] + ws[i], hx + hw) <= Math.max(xs[i], hx)) continue;
            text(c, chapters[i], semi, 13f, 0xFF0E163C, op, 1.4f, xs[i] + 16f, 79f, L);
        }
        c.restore();
    }

    private String headerWhen() {
        List<String> w = new ArrayList<>();
        if (f.kickoff > 0) {
            Instant at = Instant.ofEpochMilli(f.kickoff);
            w.add(DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK).format(at.atZone(zone)).toUpperCase(Locale.UK));
            w.add(DateTimeFormatter.ofPattern("HH:mm", Locale.UK).format(at.atZone(zone)));
        }
        if (!f.venue.isEmpty()) w.add(up(f.venue));
        return String.join("  ·  ", w);
    }

    private String longWhen() {
        List<String> w = new ArrayList<>();
        if (f.kickoff > 0) {
            Instant at = Instant.ofEpochMilli(f.kickoff);
            w.add(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK).format(at.atZone(zone)).toUpperCase(Locale.UK));
            w.add(DateTimeFormatter.ofPattern("HH:mm", Locale.UK).format(at.atZone(zone)));
        }
        if (!f.venue.isEmpty()) w.add(up(f.venue));
        return String.join("  ·  ", w);
    }

    /** The title block at the top left: a bar and the eyebrow, the title, the line under it. */
    private void titleBlock(Canvas c, float t, String eyebrow, String title, String sub) {
        float[] e = enter(t, 0.18f, 0.5f, 26f);
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * 0.9f * e[0]));
        rect.set(110f, 171f + e[1], 136f, 175f + e[1]);
        c.drawRoundRect(rect, 2f, 2f, fill);
        text(c, eyebrow, semi, 16f, WHITE, 0.78f * e[0], 3f, 150f, 182f + e[1], L);
        e = enter(t, 0.25f, 0.5f, 34f);
        text(c, title, outfit7, fit(title, outfit7, 62f, 0f, 1200f), WHITE, e[0], 0f, 107f, 254f + e[1], L);
        if (sub != null && !sub.isEmpty()) {
            e = enter(t, 0.32f, 0.5f, 26f);
            text(c, sub, med, 20f, WHITE, 0.68f * e[0], 0f, 110f, 292f + e[1], L);
        }
    }

    // ---- the pages before kick-off ------------------------------------------------------------------------------------

    private void cover(Canvas c, float t) {
        split(c, t, Promo.MS[Promo.COVER] / 1000f);
        for (int i = 0; i < 2; i++) {
            Promo.Side s = i == 0 ? f.home : f.away;
            float k = eback(pr(t, 0.15f + 0.1f * i, 0.6f));
            if (k > 0.02f) crest(c, s, i == 0 ? 560f : 1360f, 430f, 300f * Math.max(0.05f, k), Math.min(1f, k * 1.4f));
        }
        float[] e = enter(t, 0.4f, 0.5f, 26f);
        text(c, "v", outfit6, 72f, WHITE, 0.8f * e[0], 0f, 960f, 455f + e[1], M);
        String fixture = up(f.home.name) + " v " + up(f.away.name);
        e = enter(t, 0.5f, 0.55f, 32f);
        text(c, fixture, outfit8, fit(fixture, outfit8, 64f, 0f, 1700f), WHITE, e[0], 0f, 960f, 716f + e[1], M);
        e = enter(t, 0.65f, 0.5f, 26f);
        text(c, longWhen(), semi, 22f, WHITE, 0.9f * e[0], 3.4f, 960f, 774f + e[1], M);
        e = enter(t, 0.85f, 0.5f, 26f);
        compMark(c, 960f, 890f + e[1], 110f, e[0]);
    }

    private void keyMan(Canvas c, float t, boolean away) {
        Promo.Side side = away ? f.away : f.home;
        Promo.Person p = side.keyMan;
        int base = away ? awayC : homeC, ink = away ? awayInk : homeInk;
        club(c, base, away, t, Promo.MS[away ? Promo.KEY_AWAY : Promo.KEY_HOME] / 1000f);
        if (p == null) return;
        boolean left = !away;
        float x0 = left ? 110f : 1030f, cw = 780f;
        float pcx = left ? 1272f : 640f;
        // the giant shirt number behind the player, then the player
        float k = eo(pr(t, 0f, 1f));
        if (k > 0 && p.number >= 0) giant(c, String.valueOf(p.number), pcx + (left ? 40f : -40f) * (1f - k), 560f + 30f * (1f - k), k);
        k = eo(pr(t, 0.1f, 0.7f));
        Bitmap photo = pic(p.photo);
        if (k > 0 && photo != null) bigPhoto(c, photo, pcx + (1f - k) * (left ? 110f : -110f), k, base);
        // the eyebrow: the crest and the words
        float[] ey = enter(t, 0.22f, 0.5f, 26f);
        crest(c, side, x0 + 17f, 176f + ey[1], 34f, ey[0]);
        text(c, up(side.shown()) + "  ·  KEY MAN", semi, 16f, WHITE, 0.82f * ey[0], 2.6f, x0 + 46f, 182f + ey[1], L);
        // the position, the nation
        ey = enter(t, 0.3f, 0.5f, 26f);
        float pw = 0;
        if (!p.position.isEmpty()) pw = pill(c, up(p.position), x0, 215f + ey[1], WHITE, ink, ey[0]);
        String nat = p.nation + (p.age > 0 ? (p.nation.isEmpty() ? "" : "  ·  ") + p.age + " years old" : "");
        text(c, nat, med, 20f, WHITE, 0.9f * ey[0], 0f, x0 + (pw > 0 ? pw + 18f : 0f), 239f + ey[1], L);
        // the name: the first small, the surname huge, the number beside it
        ey = enter(t, 0.36f, 0.5f, 30f);
        if (!p.first.isEmpty()) text(c, p.first, outfit5, 50f, WHITE, 0.86f * ey[0], 0f, x0 - 2f, 318f + ey[1], L);
        float size = fit(p.last, outfit8, 150f, 0f, cw - 170f);
        ey = enter(t, 0.42f, 0.5f, 38f);
        float sw = text(c, p.last, outfit8, size, WHITE, ey[0], 0f, x0 - 5f, 452f + ey[1], L);
        float kb = eback(pr(t, 0.62f, 0.5f));
        if (kb > 0.02f && p.number >= 0) {
            badge(c, String.valueOf(p.number), x0 + sw + 30f + 54f, 452f - size * 0.36f, 108f * Math.max(0.05f, kb), ink, Math.min(1f, kb * 1.5f));
        }
        // the season's figures
        float py = 532f;
        float[] e = enter(t, 0.55f, 0.55f, 40f);
        panel(c, x0, py + e[1], cw, 216f, 22f, e[0]);
        float ix = x0 + 36f, iw = cw - 72f;
        float[] e2 = enter(t, 0.7f, 0.5f, 26f);
        text(c, "THIS SEASON  ·  " + up(f.comp), semi, 13f, WHITE, 0.6f * e[0] * e2[0], 2.4f, ix, py + 46f + e[1] + e2[1], L);
        List<Object[]> cols = new ArrayList<>();
        if (p.apps >= 0) cols.add(new Object[]{p.apps, "APPEARANCES"});
        if (p.goals >= 0) cols.add(new Object[]{p.goals, p.goals == 1 ? "GOAL" : "GOALS"});
        if (p.assists >= 0) cols.add(new Object[]{p.assists, p.assists == 1 ? "ASSIST" : "ASSISTS"});
        if (p.shots >= 0) cols.add(new Object[]{p.shots, "SHOTS"});
        if (p.onTarget >= 0) cols.add(new Object[]{p.onTarget, "ON TARGET"});
        float colw = iw / Math.max(1, cols.size());
        for (int i = 0; i < cols.size(); i++) {
            float t0 = 0.78f + 0.07f * i;
            float[] e3 = enter(t, t0, 0.5f, 26f);
            float cx = ix + i * colw;
            int v = (Integer) cols.get(i)[0];
            text(c, count(v, eo(pr(t, t0, 0.9f)), 0), dbold, 56f, WHITE, e3[0] * e[0], 0f, cx - 2f, py + 150f + e3[1] + e[1], L);
            text(c, (String) cols.get(i)[1], med, 13f, WHITE, 0.62f * e3[0] * e[0], 1.1f, cx, py + 178f + e3[1] + e[1], L);
        }
        // goals and assists together, and a game
        int ga = p.goals < 0 ? -1 : p.goals + Math.max(0, p.assists);
        if (ga >= 0 && p.apps > 0) {
            float qy = py + 236f;
            float[] e4 = enter(t, 1.05f, 0.55f, 40f);
            panel(c, x0, qy + e4[1], cw, 190f, 22f, e4[0]);
            float[] e5 = enter(t, 1.15f, 0.5f, 26f);
            float a = e4[0] * e5[0], y = qy + e4[1] + e5[1];
            text(c, "GOALS AND ASSISTS", semi, 13f, WHITE, 0.6f * a, 2.4f, ix, y + 46f, L);
            float kf = eo(pr(t, 1.2f, 0.9f));
            text(c, count(ga, kf, 0), dbold, 56f, WHITE, a, 0f, ix - 2f, y + 122f, L);
            text(c, "IN " + p.apps + (p.apps == 1 ? " GAME" : " GAMES"), med, 13f, WHITE, 0.62f * a, 1.1f, ix, y + 150f, L);
            text(c, count(ga / (float) p.apps, kf, 2), dbold, 56f, WHITE, a, 0f, ix + iw / 3f, y + 122f, L);
            text(c, "A GAME", med, 13f, WHITE, 0.62f * a, 1.1f, ix + iw / 3f, y + 150f, L);
            if (p.goals > 0) {
                text(c, count(p.apps / (float) p.goals, kf, 1), dbold, 56f, WHITE, a, 0f, ix + 2f * iw / 3f, y + 122f, L);
                text(c, "GAMES A GOAL", med, 13f, WHITE, 0.62f * a, 1.1f, ix + 2f * iw / 3f, y + 150f, L);
            }
        }
        // the rings: shooting accuracy and conversion
        if (p.shots > 0) {
            float rx = left ? 1728f : 192f;
            int acc = p.onTarget >= 0 ? Promo.pct(p.onTarget, p.shots) : -1, conv = p.goals >= 0 ? Promo.pct(p.goals, p.shots) : -1;
            Object[][] rings = {{acc, "SHOOTING ACCURACY", p.onTarget + " of " + p.shots + " shots on target"},
                    {conv, "CONVERSION RATE", p.goals + (p.goals == 1 ? " goal" : " goals") + " from " + p.shots + " shots"}};
            int row = 0;
            for (Object[] r : rings) {
                int v = (Integer) r[0];
                if (v < 0) continue;
                float cy = 556f + 240f * row, t0 = 0.85f + 0.18f * row;
                float[] e6 = enter(t, t0, 0.5f, 26f);
                float kf = eo(pr(t, t0 + 0.15f, 1.2f));
                ring(c, rx, cy + e6[1], 70f, 8f, v / 100f * kf, WHITE, 0.17f, e6[0]);
                text(c, count(v, kf, 0) + "%", dbold, 34f, WHITE, e6[0], 0f, rx, cy + 12f + e6[1], M);
                float[] e7 = enter(t, t0 + 0.12f, 0.5f, 26f);
                text(c, (String) r[1], semi, 13f, WHITE, 0.95f * e7[0], 1.3f, rx, cy + 108f + e7[1], M);
                text(c, (String) r[2], med, 14f, WHITE, 0.6f * e7[0], 0f, rx, cy + 130f + e7[1], M);
                row++;
            }
        }
    }

    private void managers(Canvas c, float t) {
        split(c, t, Promo.MS[Promo.MANAGERS] / 1000f);
        float[] e = enter(t, 0.15f, 0.5f, 26f);
        text(c, "THE MANAGERS", semi, 16f, WHITE, 0.85f * e[0], 3.4f, 960f, 160f + e[1], M);
        for (int si = 0; si < 2; si++) {
            Promo.Side side = si == 0 ? f.home : f.away;
            Promo.Person m = side.manager;
            if (m == null) continue;
            float cx = si == 0 ? 480f : 1440f, d0 = 0.08f * si;
            float kp = eo(pr(t, 0.2f + d0, 0.6f));
            Bitmap photo = pic(m.photo);
            if (kp > 0 && photo != null) {
                ring(c, cx, 344f, 138f, 4f, 1f, WHITE, 0f, kp);
                ring(c, cx, 344f, 151f, 1.6f, 1f, WHITE, 0f, kp * 0.35f);
                portrait(c, photo, cx, 344f, 244f * (0.9f + 0.1f * kp), mix(si == 0 ? homeC : awayC, 0xFF000000, 0.35f), kp);
                crest(c, side, cx + 98f, 442f, 60f, eo(pr(t, 0.5f + d0, 0.4f)));
            }
            e = enter(t, 0.36f + d0, 0.5f, 26f);
            if (!m.first.isEmpty()) text(c, m.first, outfit5, 34f, WHITE, 0.86f * e[0], 0f, cx, 548f + e[1], M);
            e = enter(t, 0.42f + d0, 0.5f, 34f);
            text(c, m.last, outfit8, fit(m.last, outfit8, 72f, 0f, 640f), WHITE, e[0], 0f, cx, 616f + e[1], M);
            e = enter(t, 0.5f + d0, 0.5f, 26f);
            String nat = m.nation + (m.age > 0 ? (m.nation.isEmpty() ? "" : "  ·  ") + m.age + " years old" : "");
            text(c, nat, med, 20f, WHITE, 0.88f * e[0], 0f, cx, 656f + e[1], M);
            // the panel: his record at the club, and the club's league record this season
            float px = cx - 340f, pw = 680f, py = 692f;
            e = enter(t, 0.58f + d0, 0.55f, 36f);
            boolean rec = m.games > 0 && m.won >= 0;
            boolean league = side.won >= 0 && side.played > 0;
            float ph = (rec ? 194f : 0f) + (league ? 124f : 0f);
            if (ph <= 0) continue;
            panel(c, px, py + e[1], pw, ph, 22f, e[0]);
            float ix = px + 32f, y = py;
            if (rec) {
                float[] e2 = enter(t, 0.72f + d0, 0.5f, 26f);
                text(c, "AT " + up(side.shown()) + "  ·  ALL COMPETITIONS", semi, 12.5f, WHITE, 0.62f * e[0] * e2[0], 1.8f, ix,
                        y + 40f + e[1] + e2[1], L);
                float t0 = 0.85f + d0, kf = eo(pr(t, t0, 1.1f));
                float[] e3 = enter(t, t0, 0.5f, 26f);
                int pct = Promo.pct(m.won, m.games);
                ring(c, ix + 46f, y + 106f + e3[1], 42f, 7f, pct / 100f * kf, WHITE, 0.17f, e3[0] * e[0]);
                text(c, count(pct, kf, 0) + "%", dbold, 21f, WHITE, e3[0] * e[0], 0f, ix + 46f, y + 114f + e3[1], M);
                text(c, "WIN RATE", semi, 11.5f, WHITE, 0.6f * e3[0] * e[0], 1.4f, ix + 46f, y + 172f + e3[1], M);
                int[] v = {m.games, m.won, Math.max(0, m.drawn), Math.max(0, m.lost)};
                String[] lab = {"GAMES", "WON", "DRAWN", "LOST"};
                for (int j = 0; j < 4; j++) {
                    float[] e4 = enter(t, t0 + 0.06f * j, 0.5f, 26f);
                    float xx = ix + 130f + j * 128f;
                    text(c, count(v[j], eo(pr(t, t0 + 0.06f * j, 0.9f)), 0), dbold, 46f, WHITE, e4[0] * e[0], 0f, xx, y + 126f + e4[1], L);
                    text(c, lab[j], med, 13f, WHITE, 0.62f * e4[0] * e[0], 1.1f, xx, y + 150f + e4[1], L);
                }
                y += 194f;
                if (league) {
                    float kd = eo(pr(t, 1.05f + d0, 0.5f));
                    if (kd > 0) bar(c, ix, y + e[1], (pw - 64f) * kd, 1.2f, WHITE, 0.14f * e[0]);
                }
            }
            if (league) {
                float[] e5 = enter(t, 1.1f + d0, 0.5f, 26f);
                text(c, up(side.shown()) + "'S LEAGUE RECORD THIS SEASON", semi, 12.5f, WHITE, 0.62f * e5[0] * e[0], 1.8f, ix,
                        y + 36f + e5[1] + e[1], L);
                float[] v = {side.won, Math.max(0, side.drawn), Math.max(0, side.lost), side.points >= 0 ? side.points / (float) side.played : -1};
                String[] lab = {"WON", "DRAWN", "LOST", "POINTS A GAME"};
                for (int j = 0; j < 4; j++) {
                    if (v[j] < 0) continue;
                    float t1 = 1.18f + d0 + 0.06f * j;
                    float[] e6 = enter(t, t1, 0.5f, 26f);
                    float xx = ix + j * 128f + (j == 3 ? 24f : 0f);
                    text(c, count(v[j], eo(pr(t, t1, 0.9f)), j == 3 ? 2 : 0), dbold, 40f, WHITE, e6[0] * e[0], 0f, xx, y + 80f + e6[1] + e[1], L);
                    text(c, lab[j], med, 12.5f, WHITE, 0.62f * e6[0] * e[0], 1.1f, xx, y + 102f + e6[1] + e[1], L);
                }
            }
        }
    }

    private void headToHead(Canvas c, float t) {
        compGround(c, "a", t, Promo.MS[Promo.H2H] / 1000f);
        titleBlock(c, t, "HEAD TO HEAD", "The meetings on record", "Every game between the two listed, all competitions");
        for (int i = 0; i < 2; i++) {
            float kk = eback(pr(t, 0.3f + 0.1f * i, 0.55f));
            if (kk > 0.02f) crest(c, i == 0 ? f.home : f.away, i == 0 ? 520f : 1400f, 455f, 190f * Math.max(0.05f, kk), Math.min(1f, kk * 1.4f));
        }
        float[] e = enter(t, 0.42f, 0.5f, 30f);
        text(c, count(f.meetings, eo(pr(t, 0.45f, 1.1f)), 0), dxb, 150f, WHITE, e[0], 0f, 960f, 515f + e[1], M);
        text(c, f.meetings == 1 ? "MEETING" : "MEETINGS", semi, 18f, WHITE, 0.75f * e[0], 6f, 960f, 560f + e[1], M);
        float bx = 260f, bw = 1400f, by = 650f;
        float kb = eio(pr(t, 0.9f, 1f));
        float[] e0 = enter(t, 0.85f, 0.5f, 26f);
        bar(c, bx, by, bw, 30f, WHITE, 0.08f * e0[0]);
        int[] v = {f.homeWins, f.draws, f.awayWins};
        int[] col = {homeLit, DRAW_C, awayLit};
        String[] lab = {up(f.home.shown()) + " WINS", "DRAWN", up(f.away.shown()) + " WINS"};
        float x = bx;
        int total = Math.max(1, f.homeWins + f.draws + f.awayWins);
        for (int i = 0; i < 3; i++) {
            float sw = bw * v[i] / total;
            float vis = clamp((bx + bw * kb - x) / Math.max(0.01f, sw)) * sw;
            if (vis > 1f) bar(c, x + (i > 0 ? 1.5f : 0f), by, Math.max(vis - 3f, 1f), 30f, col[i], e0[0]);
            float[] e1 = enter(t, 1f + 0.15f * i, 0.5f, 26f);
            int al = i == 0 ? L : i == 2 ? R : M;
            float ax = i == 0 ? bx : i == 2 ? bx + bw : x + sw / 2f;
            text(c, count(v[i], eo(pr(t, 1f + 0.15f * i, 0.9f)), 0), dbold, 54f, WHITE, e1[0], 0f, ax, by - 18f + e1[1], al);
            text(c, lab[i], semi, 14f, col[i], e1[0], 2f, ax, by + 66f + e1[1], al);
            x += sw;
        }
        e = enter(t, 1.35f, 0.5f, 26f);
        float kf = eo(pr(t, 1.35f, 0.9f));
        text(c, count(f.homeGoals, kf, 0), dbold, 40f, homeLit, e[0], 0f, 890f, 800f + e[1], R);
        text(c, "GOALS", semi, 14f, WHITE, 0.7f * e[0], 3.2f, 960f, 794f + e[1], M);
        text(c, count(f.awayGoals, kf, 0), dbold, 40f, awayLit, e[0], 0f, 1030f, 800f + e[1], L);
        List<String[]> tiles = new ArrayList<>();
        if (f.first != null) tiles.add(new String[]{"FIRST LISTED", f.first.date, meetingLine(f.first)});
        Promo.Meeting big = biggest();
        if (big != null) tiles.add(new String[]{"BIGGEST WIN", big.date, meetingLine(big)});
        for (int i = 0; i < tiles.size(); i++) {
            float[] e2 = enter(t, 1.6f + 0.14f * i, 0.5f, 30f);
            float tx = 260f + i * 720f;
            panel(c, tx, 846f + e2[1], 680f, 116f, 18f, e2[0]);
            text(c, tiles.get(i)[0], semi, 12.5f, WHITE, 0.6f * e2[0], 2.2f, tx + 30f, 882f + e2[1], L);
            text(c, tiles.get(i)[1], outfit6, 28f, WHITE, e2[0], 0f, tx + 30f, 918f + e2[1], L);
            text(c, tiles.get(i)[2], med, 18f, WHITE, 0.78f * e2[0], 0f, tx + 30f, 946f + e2[1], L);
        }
    }

    /** The biggest win of either side in the meetings on record. */
    private Promo.Meeting biggest() {
        Promo.Meeting a = f.bigHome, b = f.bigAway;
        if (a == null) return b;
        if (b == null) return a;
        return Math.abs(a.hg - a.ag) >= Math.abs(b.hg - b.ag) ? a : b;
    }

    private static String meetingLine(Promo.Meeting m) {
        return m.home + " " + m.hg + "–" + m.ag + " " + m.away + (m.comp.isEmpty() ? "" : "  ·  " + m.comp);
    }

    private void lastMeetings(Canvas c, float t) {
        compGround(c, "b", t, Promo.MS[Promo.LAST_FIVE] / 1000f);
        int n = Math.min(5, f.last.size());
        titleBlock(c, t, "HEAD TO HEAD", n == 5 ? "The last five meetings" : "The last " + words(n) + " meetings",
                "Oldest to newest, with every goal");
        float tw = 324f, gap = 20f;
        float x0 = 110f + (5 - n) * (tw + gap) / 2f;
        int hw = 0, dr = 0, aw = 0, hg = 0, ag = 0;
        for (int i = 0; i < n; i++) {
            Promo.Meeting m = f.last.get(n - 1 - i);
            boolean homeIsOurs = sameSide(m.homeId, m.home, f.home);
            int ours = homeIsOurs ? m.hg : m.ag, theirs = homeIsOurs ? m.ag : m.hg;
            hg += ours;
            ag += theirs;
            if (ours > theirs) hw++;
            else if (ours == theirs) dr++;
            else aw++;
            float tx = x0 + i * (tw + gap), ty = 330f, t0 = 0.4f + 0.12f * i;
            float[] e = enter(t, t0, 0.55f, 46f);
            float y = ty + e[1];
            panel(c, tx, y, tw, 516f, 18f, e[0]);
            int acc = ours > theirs ? homeLit : ours < theirs ? awayLit : DRAW_C;
            fill.setShader(null);
            fill.setColor(acc);
            fill.setAlpha(Math.round(255 * e[0]));
            rect.set(tx + 18f, y, tx + tw - 18f, y + 4f);
            c.drawRoundRect(rect, 2f, 2f, fill);
            text(c, up(m.date), semi, 15f, WHITE, 0.92f * e[0], 1.6f, tx + tw / 2f, y + 46f, M);
            text(c, up(m.comp), med, 12.5f, WHITE, 0.56f * e[0], 1.3f, tx + tw / 2f, y + 70f, M);
            Promo.Side hs = homeIsOurs ? f.home : f.away, as = homeIsOurs ? f.away : f.home;
            crest(c, hs, tx + 64f, y + 136f, 76f, e[0]);
            crest(c, as, tx + tw - 64f, y + 136f, 76f, e[0]);
            text(c, up(code(hs)), semi, 13f, WHITE, 0.7f * e[0], 1.6f, tx + 64f, y + 202f, M);
            text(c, up(code(as)), semi, 13f, WHITE, 0.7f * e[0], 1.6f, tx + tw - 64f, y + 202f, M);
            text(c, m.hg + "–" + m.ag, dbold, 50f, WHITE, e[0], 0f, tx + tw / 2f, y + 154f, M);
            bar(c, tx + 24f, y + 236f, tw - 48f, 1.2f, WHITE, 0.13f * e[0]);
            int shown = Math.min(5, m.scorers.size());
            for (int j = 0; j < shown; j++) {
                String[] g = m.scorers.get(j);
                float[] eg = enter(t, t0 + 0.35f + 0.09f * j, 0.4f, 14f);
                float ky = y + 276f + j * 44f + eg[1];
                boolean ourGoal = "h".equals(g[2]) == homeIsOurs;
                fill.setColor(ourGoal ? homeLit : awayLit);
                fill.setAlpha(Math.round(255 * eg[0] * e[0]));
                c.drawCircle(tx + 34f, ky - 6f, 6f, fill);
                String name = trim(g[0], semi, 16.5f, tw - 120f);
                text(c, name, semi, 16.5f, WHITE, eg[0] * e[0], 0f, tx + 52f, ky, L);
                text(c, g[1], med, 15f, WHITE, 0.6f * eg[0] * e[0], 0f, tx + tw - 22f, ky, R);
            }
            if (m.scorers.size() > shown) {
                text(c, "and " + (m.scorers.size() - shown) + " more", med, 14f, WHITE, 0.55f * e[0], 0f, tx + 52f, y + 276f + shown * 44f, L);
            }
            if (m.scorers.isEmpty() && m.hg + m.ag == 0) {
                text(c, "No goals", med, 16f, WHITE, 0.55f * e[0], 0f, tx + tw / 2f, y + 290f, M);
            }
        }
        // the tally over these games
        float ky = 940f;
        float[] e = enter(t, 1.3f, 0.5f, 26f);
        text(c, "IN THESE " + up(words(n)) + " GAMES", semi, 13f, WHITE, 0.6f * e[0], 2.4f, 110f, 884f + e[1], L);
        int[] v = {hw, dr, aw};
        int[] col = {homeLit, DRAW_C, awayLit};
        String[] lab = {up(f.home.shown()) + " WINS", "DRAWS", up(f.away.shown()) + " WINS"};
        float rx = 150f;
        for (int i = 0; i < 3; i++) {
            float t0 = 1.4f + 0.12f * i;
            float[] e1 = enter(t, t0, 0.5f, 26f);
            float kf = eo(pr(t, t0 + 0.1f, 1f));
            ring(c, rx, ky + e1[1], 32f, 7f, n == 0 ? 0f : v[i] / (float) n * kf, col[i], 0.15f, e1[0]);
            text(c, count(v[i], kf, 0), dbold, 30f, WHITE, e1[0], 0f, rx, ky + 11f + e1[1], M);
            float lw = text(c, lab[i], semi, 14.5f, WHITE, 0.92f * e1[0], 1.6f, rx + 50f, ky + 6f + e1[1], L);
            rx += Math.max(330f, 50f + lw + 90f);
        }
        e = enter(t, 1.8f, 0.5f, 26f);
        float gx = Math.max(1150f, rx + 20f);
        float w0 = text(c, "GOALS", semi, 14.5f, WHITE, 0.92f * e[0], 1.6f, gx, ky + 6f + e[1], L);
        float w1 = text(c, String.valueOf(hg), dbold, 40f, homeLit, e[0], 0f, gx + w0 + 24f, ky + 15f + e[1], L);
        text(c, "–", dbold, 40f, WHITE, 0.6f * e[0], 0f, gx + w0 + 34f + w1, ky + 11f + e[1], L);
        text(c, String.valueOf(ag), dbold, 40f, awayLit, e[0], 0f, gx + w0 + 64f + w1, ky + 15f + e[1], L);
    }

    private void players(Canvas c, float t) {
        compGround(c, "c", t, Promo.MS[Promo.PLAYERS] / 1000f);
        titleBlock(c, t, "HEAD TO HEAD", "Player v player", "This season, " + f.comp);
        List<Promo.Person[]> duels = Promo.duels(f, pics.keySet());
        int n = duels.size();
        float pw = 547f, gap = (1700f - 3f * pw) / 2f;
        float start = 110f + (3 - n) * (pw + gap) / 2f;
        for (int di = 0; di < n; di++) {
            Promo.Person a = duels.get(di)[0], b = duels.get(di)[1];
            float x0 = start + di * (pw + gap), py = 330f, cx = x0 + pw / 2f, t0 = 0.35f + 0.15f * di;
            float[] e = enter(t, t0, 0.55f, 40f);
            panel(c, x0, py + e[1], pw, 650f, 22f, e[0]);
            text(c, up(a.role), semi, 13.5f, WHITE, 0.66f * e[0], 3f, cx, py + 44f + e[1], M);
            for (int side = 0; side < 2; side++) {
                Promo.Person pp = side == 0 ? a : b;
                float[] ec = enter(t, t0 + 0.12f + 0.08f * side, 0.5f, 30f);
                float ccx = cx + (side == 0 ? -1f : 1f) * 122f, ccy = py + 200f + e[1] + ec[1];
                int base = side == 0 ? homeC : awayC;
                ring(c, ccx, ccy, 92f, 3f, 1f, side == 0 ? homeLit : awayLit, 0f, ec[0] * e[0]);
                Bitmap photo = pic(pp.photo);
                if (photo != null) portrait(c, photo, ccx, ccy, 172f, mix(base, 0xFF000000, 0.3f), ec[0] * e[0]);
                if (pp.number >= 0) badge(c, String.valueOf(pp.number), ccx + 66f, ccy + 66f, 40f, side == 0 ? homeInk : awayInk, ec[0] * e[0]);
                text(c, pp.last, outfit7, fit(pp.last, outfit7, 30f, 0f, 230f), WHITE, ec[0] * e[0], 0f, ccx, py + 340f + e[1] + ec[1], M);
            }
            float[] ev = enter(t, t0 + 0.2f, 0.5f, 26f);
            text(c, "v", outfit6, 26f, WHITE, 0.6f * ev[0] * e[0], 0f, cx, py + 208f + e[1] + ev[1], M);
            List<Object[]> rows = duelRows(a, b);
            for (int j = 0; j < rows.size(); j++) {
                Object[] r = rows.get(j);
                float t1 = t0 + 0.45f + 0.1f * j;
                float[] er = enter(t, t1, 0.5f, 26f);
                int va = (Integer) r[1], vb = (Integer) r[2];
                float mx = Math.max(1, Math.max(va, vb));
                float kf = eo(pr(t, t1 + 0.05f, 0.9f));
                float ly = py + 412f + j * 74f + e[1] + er[1];
                float al = er[0] * e[0];
                text(c, (String) r[0], semi, 12.5f, WHITE, 0.7f * al, 1.8f, cx, ly, M);
                bar(c, cx - 8f - 175f, ly + 12f, 175f, 10f, WHITE, 0.07f * al);
                bar(c, cx + 8f, ly + 12f, 175f, 10f, WHITE, 0.07f * al);
                float la = 175f * va / mx * kf, lb = 175f * vb / mx * kf;
                if (la >= 1f) bar(c, cx - 8f - la, ly + 12f, la, 10f, homeLit, al);
                if (lb >= 1f) bar(c, cx + 8f, ly + 12f, lb, 10f, awayLit, al);
                text(c, count(va, kf, 0), dbold, 28f, WHITE, al, 0f, cx - 200f, ly + 26f, R);
                text(c, count(vb, kf, 0), dbold, 28f, WHITE, al, 0f, cx + 200f, ly + 26f, L);
            }
        }
    }

    /** Pure: what a pair is compared by, by their role ({label, home's, away's}), those both have. */
    static List<Object[]> duelRows(Promo.Person a, Promo.Person b) {
        String role = a.role == null ? "" : a.role.toLowerCase(Locale.ROOT);
        Object[][] want;
        if (role.startsWith("goal")) {
            want = new Object[][]{{"CLEAN SHEETS", a.cleanSheets, b.cleanSheets}, {"SAVES", a.saves, b.saves},
                    {"GOALS CONCEDED", a.conceded, b.conceded}, {"APPEARANCES", a.apps, b.apps}};
        } else if (role.startsWith("play")) {
            want = new Object[][]{{"ASSISTS", a.assists, b.assists}, {"GOALS", a.goals, b.goals},
                    {"SHOTS ON TARGET", a.onTarget, b.onTarget}, {"APPEARANCES", a.apps, b.apps}};
        } else {
            want = new Object[][]{{"GOALS", a.goals, b.goals}, {"SHOTS ON TARGET", a.onTarget, b.onTarget},
                    {"ASSISTS", a.assists, b.assists}, {"APPEARANCES", a.apps, b.apps}};
        }
        List<Object[]> out = new ArrayList<>();
        for (Object[] w : want) {
            if ((Integer) w[1] >= 0 && (Integer) w[2] >= 0) out.add(w);
            if (out.size() == 3) break;
        }
        return out;
    }

    private void season(Canvas c, float t) {
        compGround(c, "a", t, Promo.MS[Promo.SEASON] / 1000f);
        Promo.Side a = f.home, b = f.away;
        String games = a.played > 0 && a.played == b.played ? ", " + a.played + " games each" : "";
        titleBlock(c, t, "HEAD TO HEAD  ·  THIS SEASON", "The season so far", f.comp + games);
        for (int i = 0; i < 2; i++) {
            Promo.Side s = i == 0 ? a : b;
            float[] e = enter(t, 0.3f + 0.1f * i, 0.5f, 26f);
            boolean left = i == 0;
            crest(c, s, left ? 190f : 1730f, 410f + e[1], 112f, e[0]);
            float nx = left ? 268f : 1652f;
            text(c, s.shown(), outfit7, fit(s.shown(), outfit7, 38f, 0f, 420f), WHITE, e[0], 0f, nx, 400f + e[1], left ? L : R);
            if (s.won >= 0) {
                String rec = "W" + s.won + "  D" + Math.max(0, s.drawn) + "  L" + Math.max(0, s.lost);
                if (s.goalsFor >= 0 && s.goalsAgainst >= 0) {
                    int gd = s.goalsFor - s.goalsAgainst;
                    rec += "   ·   GD " + (gd > 0 ? "+" + gd : gd < 0 ? "−" + (-gd) : "0");
                }
                text(c, rec, med, 18f, WHITE, 0.72f * e[0], 0f, nx, 432f + e[1], left ? L : R);
            }
        }
        float[] e = enter(t, 0.45f, 0.5f, 26f);
        text(c, "LEAGUE POSITION", semi, 13f, WHITE, 0.62f * e[0], 3f, 960f, 364f + e[1], M);
        text(c, Promo.ordinal(a.rank), dxb, 76f, WHITE, e[0], 0f, 930f, 446f + e[1], R);
        text(c, Promo.ordinal(b.rank), dxb, 76f, WHITE, e[0], 0f, 990f, 446f + e[1], L);
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * 0.3f * e[0]));
        c.drawRect(959f, 386f + e[1], 961f, 452f + e[1], fill);
        List<Object[]> rows = seasonRows(a, b);
        float len = 470f;
        for (int j = 0; j < rows.size(); j++) {
            Object[] r = rows.get(j);
            float y = 540f + j * 64f, t0 = 0.6f + 0.07f * j;
            float[] er = enter(t, t0, 0.45f, 18f);
            float kf = eo(pr(t, t0 + 0.05f, 0.9f));
            float va = (Float) r[1], vb = (Float) r[2];
            int dec = (Integer) r[3];
            float mx = Math.max(va, vb);
            if (mx <= 0) mx = 1;
            text(c, (String) r[0], semi, 14f, WHITE, 0.8f * er[0], 2.2f, 960f, y + 5f + er[1], M);
            bar(c, 712f - len, y - 6f + er[1], len, 12f, WHITE, 0.06f * er[0]);
            bar(c, 1208f, y - 6f + er[1], len, 12f, WHITE, 0.06f * er[0]);
            float la = len * va / mx * kf, lb = len * vb / mx * kf;
            if (la >= 1f) bar(c, 712f - la, y - 6f + er[1], la, 12f, homeLit, er[0]);
            if (lb >= 1f) bar(c, 1208f, y - 6f + er[1], lb, 12f, awayLit, er[0]);
            text(c, count(va, kf, dec), dbold, 30f, WHITE, er[0], 0f, 832f, y + 11f + er[1], R);
            text(c, count(vb, kf, dec), dbold, 30f, WHITE, er[0], 0f, 1088f, y + 11f + er[1], L);
        }
    }

    /** Pure: the season's rows both sides have ({label, home's, away's, decimals}). */
    static List<Object[]> seasonRows(Promo.Side a, Promo.Side b) {
        List<Object[]> out = new ArrayList<>();
        if (a.points >= 0 && b.points >= 0) out.add(new Object[]{"POINTS", (float) a.points, (float) b.points, 0});
        if (a.points >= 0 && b.points >= 0 && a.played > 0 && b.played > 0) {
            out.add(new Object[]{"POINTS A GAME", a.points / (float) a.played, b.points / (float) b.played, 2});
        }
        if (a.goalsFor >= 0 && b.goalsFor >= 0 && a.played > 0 && b.played > 0) {
            out.add(new Object[]{"GOALS A GAME", a.goalsFor / (float) a.played, b.goalsFor / (float) b.played, 2});
            out.add(new Object[]{"CONCEDED A GAME", a.goalsAgainst / (float) a.played, b.goalsAgainst / (float) b.played, 2});
        }
        if (a.cleanSheets >= 0 && b.cleanSheets >= 0) out.add(new Object[]{"CLEAN SHEETS", (float) a.cleanSheets, (float) b.cleanSheets, 0});
        if (a.won >= 0 && b.won >= 0) out.add(new Object[]{"WINS", (float) a.won, (float) b.won, 0});
        if (a.goalsFor >= 0 && b.goalsFor >= 0) out.add(new Object[]{"GOALS", (float) a.goalsFor, (float) b.goalsFor, 0});
        return out.size() > 7 ? out.subList(0, 7) : out;
    }

    private void form(Canvas c, float t) {
        compGround(c, "b", t, Promo.MS[Promo.FORM] / 1000f);
        titleBlock(c, t, "FORM", "Last five games", "All competitions, oldest to newest, scores from each club's side");
        for (int ri = 0; ri < 2; ri++) {
            Promo.Side s = ri == 0 ? f.home : f.away;
            float ry = 336f + ri * 300f;
            float[] e = enter(t, 0.3f + 0.15f * ri, 0.5f, 26f);
            crest(c, s, 172f, ry + 125f + e[1], 104f, e[0]);
            text(c, s.shown(), outfit7, fit(s.shown(), outfit7, 36f, 0f, 300f), WHITE, e[0], 0f, 246f, ry + 118f + e[1], L);
            int w = 0, d = 0, l = 0;
            for (Promo.Result r : s.form) {
                if ("W".equals(r.res)) w++;
                else if ("D".equals(r.res)) d++;
                else if ("L".equals(r.res)) l++;
            }
            text(c, "W" + w + "  D" + d + "  L" + l, med, 18f, WHITE, 0.72f * e[0], 1f, 248f, ry + 150f + e[1], L);
            int n = Math.min(5, s.form.size());
            for (int i = 0; i < n; i++) {
                Promo.Result r = s.form.get(s.form.size() - n + i);
                float t0 = 0.45f + 0.15f * ri + 0.08f * i;
                float[] ek = enter(t, t0, 0.5f, 34f);
                formTile(c, r, 560f + i * 254f, ry + ek[1], 234f, 258f, ek[0]);
            }
        }
    }

    private void formTile(Canvas c, Promo.Result r, float x, float y, float w, float h, float a) {
        panel(c, x, y, w, h, 18f, a, false);
        int col = "W".equals(r.res) ? WIN_C : "L".equals(r.res) ? LOSS_C : FORM_D;
        fill.setShader(null);
        fill.setColor(col);
        fill.setAlpha(Math.round(255 * a));
        rect.set(x + w / 2f - 23f, y + 20f, x + w / 2f + 23f, y + 66f);
        c.drawRoundRect(rect, 12f, 12f, fill);
        text(c, r.res, xbold, 23f, WHITE, a, 0f, x + w / 2f, y + 51.5f, M);
        text(c, r.score.replace("-", "–"), dbold, 46f, WHITE, a, 0f, x + w / 2f, y + 136f, M);
        String opp = up(r.opp) + (r.where.isEmpty() ? "" : " (" + r.where + ")");
        text(c, trim(opp, semi, 14f, w - 24f), semi, 14f, WHITE, 0.85f * a, 1.2f, x + w / 2f, y + 186f, M);
        text(c, trim(up(r.comp), med, 12f, w - 24f), med, 12f, WHITE, 0.5f * a, 1.2f, x + w / 2f, y + 214f, M);
    }

    private void win(Canvas c, float t) {
        compGround(c, "c", t, Promo.MS[Promo.WIN] / 1000f);
        titleBlock(c, t, "PREDICTION", "Win chance", "From the betting odds, as chances that add up to 100%");
        if (f.win == null || f.win.length < 3) return;
        int[] col = {homeLit, DRAW_C, awayLit};
        String[] lab = {up(f.home.shown()) + " WIN", "DRAW", up(f.away.shown()) + " WIN"};
        for (int i = 0; i < 3; i++) {
            float cx = 520f + i * 440f, cy = 610f, t0 = 0.4f + 0.15f * i;
            float[] e = enter(t, t0, 0.55f, 30f);
            float kf = eo(pr(t, t0 + 0.15f, 1.4f));
            ring(c, cx, cy + e[1], 136f, 16f, f.win[i] / 100f * kf, col[i], 0.12f, e[0]);
            if (i == 0) crest(c, f.home, cx, cy - 52f + e[1], 68f, e[0]);
            else if (i == 2) crest(c, f.away, cx, cy - 52f + e[1], 68f, e[0]);
            else {
                crest(c, f.home, cx - 32f, cy - 52f + e[1], 50f, e[0]);
                crest(c, f.away, cx + 32f, cy - 52f + e[1], 50f, e[0]);
            }
            text(c, count(f.win[i], kf, 0) + "%", dbold, 72f, WHITE, e[0], 0f, cx, cy + 62f + e[1], M);
            float[] e2 = enter(t, t0 + 0.2f, 0.5f, 26f);
            text(c, lab[i], outfit7, fit(lab[i], outfit7, 28f, 0f, 400f), WHITE, e2[0], 0f, cx, cy + 210f + e2[1], M);
        }
    }

    private void end(Canvas c, float t) {
        compGround(c, "end", t, Promo.MS[Promo.END] / 1000f);
        for (int i = 0; i < 2; i++) {
            float k = eo(pr(t, 0.15f + 0.08f * i, 0.8f));
            crest(c, i == 0 ? f.home : f.away, (i == 0 ? 690f : 1230f) + (1f - k) * (i == 0 ? -160f : 160f), 400f, 236f, k);
        }
        float[] e = enter(t, 0.45f, 0.5f, 26f);
        text(c, "v", outfit6, 58f, WHITE, 0.8f * e[0], 0f, 960f, 420f + e[1], M);
        String fixture = up(f.home.name) + " v " + up(f.away.name);
        e = enter(t, 0.55f, 0.5f, 32f);
        text(c, fixture, outfit8, fit(fixture, outfit8, 60f, 0f, 1700f), WHITE, e[0], 0f, 960f, 650f + e[1], M);
        e = enter(t, 0.7f, 0.5f, 26f);
        String when = f.when == Promo.PRE ? longWhen() : f.when == Promo.HALF ? "THE SECOND HALF IS NEXT" : "FULL TIME";
        text(c, when, semi, 22f, WHITE, 0.9f * e[0], 3.4f, 960f, 708f + e[1], M);
        e = enter(t, 0.9f, 0.5f, 26f);
        compMark(c, 960f, 850f + e[1], 150f, e[0]);
    }

    // ---- the pages at half time and full time -------------------------------------------------------------------------

    private void score(Canvas c, float t) {
        split(c, t, Promo.MS[Promo.SCORE] / 1000f);
        float[] e = enter(t, 0.15f, 0.5f, 26f);
        String when = f.when == Promo.FULL ? "FULL TIME" : "HALF TIME";
        float pw = width(when, bold, 16f, 3f) + 48f;
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * e[0]));
        rect.set(960f - pw / 2f, 170f + e[1], 960f + pw / 2f, 214f + e[1]);
        c.drawRoundRect(rect, 22f, 22f, fill);
        text(c, when, bold, 16f, 0xFF0E163C, e[0], 3f, 960f, 198f + e[1], M);
        for (int i = 0; i < 2; i++) {
            Promo.Side s = i == 0 ? f.home : f.away;
            float cx = i == 0 ? 520f : 1400f;
            float k = eback(pr(t, 0.25f + 0.1f * i, 0.55f));
            if (k > 0.02f) crest(c, s, cx, 420f, 220f * Math.max(0.05f, k), Math.min(1f, k * 1.4f));
            float[] en = enter(t, 0.4f + 0.1f * i, 0.5f, 26f);
            text(c, s.shown(), outfit7, fit(s.shown(), outfit7, 44f, 0f, 560f), WHITE, en[0], 0f, cx, 600f + en[1], M);
        }
        e = enter(t, 0.45f, 0.5f, 30f);
        float kf = eo(pr(t, 0.5f, 0.8f));
        text(c, count(Math.max(0, f.homeScore), kf, 0), dxb, 170f, WHITE, e[0], 0f, 900f, 480f + e[1], R);
        text(c, "–", dxb, 120f, WHITE, 0.6f * e[0], 0f, 960f, 464f + e[1], M);
        text(c, count(Math.max(0, f.awayScore), kf, 0), dxb, 170f, WHITE, e[0], 0f, 1020f, 480f + e[1], L);
        // the goals, each under its side
        int hi = 0, ai = 0;
        for (int j = 0; j < f.goals.size(); j++) {
            String[] g = f.goals.get(j);
            boolean home = "h".equals(g[2]);
            int row = home ? hi++ : ai++;
            if (row >= 6) continue;
            float[] eg = enter(t, 0.8f + 0.1f * j, 0.45f, 16f);
            float cx = home ? 520f : 1400f, y = 680f + row * 46f + eg[1];
            String mark = "og".equals(g[3]) ? " (og)" : "pen".equals(g[3]) ? " (pen)" : "";
            String line = g[1] + mark + "  " + g[0];
            text(c, line, semi, 24f, WHITE, 0.92f * eg[0], 0f, cx, y, M);
        }
        if (f.goals.isEmpty()) {
            float[] eg = enter(t, 0.8f, 0.45f, 16f);
            text(c, "No goals yet", med, 22f, WHITE, 0.6f * eg[0], 0f, 960f, 700f + eg[1], M);
        }
    }

    private void matchStats(Canvas c, float t) {
        compGround(c, "a", t, Promo.MS[Promo.MATCH_STATS] / 1000f);
        titleBlock(c, t, f.when == Promo.FULL ? "FULL TIME" : "HALF TIME", f.when == Promo.FULL ? "The match in numbers"
                : "The first half in numbers", f.home.shown() + " " + Math.max(0, f.homeScore) + "–" + Math.max(0, f.awayScore) + " "
                + f.away.shown());
        for (int i = 0; i < 2; i++) {
            Promo.Side s = i == 0 ? f.home : f.away;
            float[] e = enter(t, 0.3f + 0.1f * i, 0.5f, 26f);
            crest(c, s, i == 0 ? 190f : 1730f, 410f + e[1], 112f, e[0]);
        }
        List<String[]> rows = statRows(f.stats);
        float len = 440f;
        for (int j = 0; j < rows.size(); j++) {
            String[] r = rows.get(j);
            float y = 400f + j * 72f, t0 = 0.5f + 0.08f * j;
            float[] er = enter(t, t0, 0.45f, 18f);
            float kf = eo(pr(t, t0 + 0.05f, 0.9f));
            double va = Promo.number(r[1]), vb = Promo.number(r[2]);
            double mx = Math.max(va, vb);
            if (!(mx > 0)) mx = 1;
            text(c, up(r[0]), semi, 14f, WHITE, 0.8f * er[0], 2.2f, 960f, y + 5f + er[1], M);
            bar(c, 712f - len, y - 6f + er[1], len, 12f, WHITE, 0.06f * er[0]);
            bar(c, 1208f, y - 6f + er[1], len, 12f, WHITE, 0.06f * er[0]);
            float la = (float) (len * Math.max(0, va) / mx) * kf, lb = (float) (len * Math.max(0, vb) / mx) * kf;
            if (la >= 1f) bar(c, 712f - la, y - 6f + er[1], la, 12f, homeLit, er[0]);
            if (lb >= 1f) bar(c, 1208f, y - 6f + er[1], lb, 12f, awayLit, er[0]);
            text(c, counted(r[1], kf), dbold, 30f, WHITE, er[0], 0f, 832f, y + 11f + er[1], R);
            text(c, counted(r[2], kf), dbold, 30f, WHITE, er[0], 0f, 1088f, y + 11f + er[1], L);
        }
    }

    /** Pure: the match's stats worth a row (both sides' values read as numbers), possession and xG first, eight at most. */
    static List<String[]> statRows(List<String[]> stats) {
        List<String[]> out = new ArrayList<>(), rest = new ArrayList<>();
        for (String[] s : stats) {
            if (s == null || s.length < 3 || Double.isNaN(Promo.number(s[1])) || Double.isNaN(Promo.number(s[2]))) continue;
            String l = s[0].toLowerCase(Locale.ROOT);
            if (l.contains("possession") || l.contains("xg") || l.contains("expected")) out.add(s);
            else rest.add(s);
        }
        out.addAll(rest);
        return out.size() > 8 ? new ArrayList<>(out.subList(0, 8)) : out;
    }

    private void standouts(Canvas c, float t) {
        split(c, t, Promo.MS[Promo.STANDOUTS] / 1000f);
        float[] e = enter(t, 0.15f, 0.5f, 26f);
        text(c, f.when == Promo.FULL ? "THE STANDOUTS" : "THE STANDOUTS SO FAR", semi, 16f, WHITE, 0.85f * e[0], 3.4f, 960f, 160f + e[1], M);
        List<Promo.Person> two = Promo.standouts(f, pics.keySet());
        for (int si = 0; si < two.size(); si++) {
            Promo.Person p = two.get(si);
            Promo.Side side = si == 0 ? f.home : f.away;
            float cx = si == 0 ? 480f : 1440f, d0 = 0.08f * si;
            float kp = eo(pr(t, 0.2f + d0, 0.6f));
            Bitmap photo = pic(p.photo);
            if (kp > 0 && photo != null) {
                ring(c, cx, 400f, 168f, 4f, 1f, WHITE, 0f, kp);
                portrait(c, photo, cx, 400f, 300f * (0.9f + 0.1f * kp), mix(si == 0 ? homeC : awayC, 0xFF000000, 0.35f), kp);
                crest(c, side, cx - 120f, 520f, 64f, eo(pr(t, 0.5f + d0, 0.4f)));
            }
            float kb = eback(pr(t, 0.6f + d0, 0.5f));
            if (kb > 0.02f && !p.rating.isEmpty()) {
                float d = 96f * Math.max(0.05f, kb);
                fill.setShader(null);
                fill.setColor(rating(p.rating));
                fill.setAlpha(Math.round(255 * Math.min(1f, kb * 1.5f)));
                c.drawCircle(cx + 126f, 520f, d / 2f, fill);
                text(c, p.rating, dbold, 34f * Math.max(0.05f, kb), WHITE, Math.min(1f, kb * 1.5f), 0f, cx + 126f, 532f, M);
            }
            float[] en = enter(t, 0.42f + d0, 0.5f, 34f);
            if (!p.first.isEmpty()) text(c, p.first, outfit5, 34f, WHITE, 0.86f * en[0], 0f, cx, 650f + en[1], M);
            text(c, p.last, outfit8, fit(p.last, outfit8, 72f, 0f, 640f), WHITE, en[0], 0f, cx, 724f + en[1], M);
            float[] er = enter(t, 0.55f + d0, 0.5f, 26f);
            text(c, up(side.shown()) + "'S BEST RATED", semi, 14f, WHITE, 0.72f * er[0], 2.4f, cx, 770f + er[1], M);
            if (!p.rating.isEmpty()) text(c, "RATED " + p.rating + " OUT OF 10", med, 18f, WHITE, 0.6f * er[0], 1f, cx, 806f + er[1], M);
        }
    }

    /** A rating's colour: green from 7, amber from 6, red under. */
    static int rating(String r) {
        double v = Promo.number(r);
        if (Double.isNaN(v)) return 0xFF5B6478;
        return v >= 8 ? 0xFF1E9E5A : v >= 7 ? WIN_C : v >= 6 ? 0xFFE0A21A : LOSS_C;
    }

    private void table(Canvas c, float t) {
        compGround(c, "b", t, Promo.MS[Promo.TABLE] / 1000f);
        titleBlock(c, t, "FULL TIME", "The table as it stands", f.comp + ", with today's result");
        float x = 360f, w = 1200f, y0 = 340f, rh = 72f;
        float[] e0 = enter(t, 0.3f, 0.5f, 26f);
        text(c, "POS", semi, 12.5f, WHITE, 0.55f * e0[0], 2f, x + 40f, y0 - 14f, M);
        text(c, "PLAYED", semi, 12.5f, WHITE, 0.55f * e0[0], 2f, x + w - 330f, y0 - 14f, M);
        text(c, "GD", semi, 12.5f, WHITE, 0.55f * e0[0], 2f, x + w - 210f, y0 - 14f, M);
        text(c, "POINTS", semi, 12.5f, WHITE, 0.55f * e0[0], 2f, x + w - 80f, y0 - 14f, M);
        for (int i = 0; i < f.table.size(); i++) {
            String[] r = f.table.get(i);
            float t0 = 0.4f + 0.07f * i;
            float[] e = enter(t, t0, 0.45f, 20f);
            float y = y0 + i * rh + e[1];
            boolean home = r[6].equals(f.home.id), away = r[6].equals(f.away.id);
            if (home || away) {
                fill.setShader(null);
                fill.setColor(home ? homeC : awayC);
                fill.setAlpha(Math.round(255 * 0.55f * e[0]));
                rect.set(x, y, x + w, y + rh - 8f);
                c.drawRoundRect(rect, 14f, 14f, fill);
            } else {
                panel(c, x, y, w, rh - 8f, 14f, e[0], false);
            }
            float cy = y + (rh - 8f) / 2f;
            text(c, r[0], dbold, 30f, WHITE, e[0], 0f, x + 40f, cy + 11f, M);
            String moved = r[5];
            if (!moved.isEmpty()) {
                boolean upMove = moved.startsWith("+");
                fill.setColor(upMove ? WIN_C : LOSS_C);
                fill.setAlpha(Math.round(255 * e[0]));
                path.reset();
                float ax = x + 84f;
                if (upMove) {
                    path.moveTo(ax - 8f, cy + 4f);
                    path.lineTo(ax + 8f, cy + 4f);
                    path.lineTo(ax, cy - 8f);
                } else {
                    path.moveTo(ax - 8f, cy - 4f);
                    path.lineTo(ax + 8f, cy - 4f);
                    path.lineTo(ax, cy + 8f);
                }
                path.close();
                c.drawPath(path, fill);
                text(c, moved.replace("+", "").replace("-", ""), semi, 14f, WHITE, 0.8f * e[0], 0f, ax + 14f, cy + 5f, L);
            }
            Bitmap cr = r.length > 7 ? pic(r[7]) : null;
            if (cr != null) bitmapFit(c, cr, x + 150f, cy, 44f, 44f, e[0]);
            text(c, trim(r[1], outfit6, 28f, w - 560f), outfit6, 28f, WHITE, e[0], 0f, x + 190f, cy + 10f, L);
            text(c, r[2], dbold, 26f, WHITE, 0.85f * e[0], 0f, x + w - 330f, cy + 9f, M);
            text(c, r[3], dbold, 26f, WHITE, 0.85f * e[0], 0f, x + w - 210f, cy + 9f, M);
            text(c, r[4], dbold, 32f, WHITE, e[0], 0f, x + w - 80f, cy + 11f, M);
        }
    }

    // ---- grounds ------------------------------------------------------------------------------------------------------

    /** The competition's ground, with its glow placed by variant ("a", "b", "c", "end"), drifting over the page. */
    private void compGround(Canvas c, String variant, float t, float dur) {
        Shader[] g = grounds.get("comp-" + variant);
        if (g == null) {
            int light = comp[0], dark = comp[1];
            int c0 = mix(dark, 0xFF000000, 0.7f), c1 = mix(light, 0xFF000000, 0.42f), glow = mix(light, WHITE, 0.12f);
            float gx, gy, gr, ga;
            switch (variant) {
                case "b": gx = 420f; gy = 360f; gr = 900f; ga = 0.4f; break;
                case "c": gx = 1000f; gy = 620f; gr = 1000f; ga = 0.36f; break;
                case "end": gx = 1000f; gy = 470f; gr = 980f; ga = 0.55f; break;
                default: gx = 1500f; gy = 300f; gr = 900f; ga = 0.42f; break;
            }
            g = new Shader[]{linear(c0, c1, 0.45f, 0.55f), glow(gx, gy, gr, glow, ga),
                    "end".equals(variant) || "c".equals(variant) ? null : glow(W - gx, 1000f, 700f, mix(dark, 0xFF000000, 0.85f), 0.4f),
                    vignette()};
            grounds.put("comp-" + variant, g);
        }
        drift(c, g, t, dur);
    }

    /** A club's ground: its colour deep, its glow behind the player (away: on the left). */
    private void club(Canvas c, int base, boolean away, float t, float dur) {
        String key = (away ? "away-" : "home-") + base;
        Shader[] g = grounds.get(key);
        if (g == null) {
            int[] d = deep(base, comp);
            g = new Shader[]{away ? linear(d[0], d[1], 0.30f, 0.45f) : linear(d[0], d[1], 0.62f, 0.38f),
                    glow(away ? 640f : 1272f, 470f, 760f, d[2], 0.55f), glow(away ? 1600f : 380f, 980f, 700f, d[0], 0.45f), vignette()};
            grounds.put(key, g);
        }
        drift(c, g, t, dur);
    }

    /** The two clubs' grounds split by a slanted line with a light along it (the cover, the managers, the standouts). */
    private void split(Canvas c, float t, float dur) {
        Shader[] a = grounds.get("split-home"), b = grounds.get("split-away");
        if (a == null || b == null) {
            int[] dh = deep(homeC, comp), da = deep(awayC, comp);
            a = new Shader[]{linear(dh[0], dh[1], 0.9f, 0.3f), glow(480f, 360f, 640f, dh[2], 0.45f), null, vignette()};
            b = new Shader[]{linear(da[1], da[0], 0.9f, 0.3f), glow(1440f, 360f, 640f, da[2], 0.42f), null, vignette()};
            grounds.put("split-home", a);
            grounds.put("split-away", b);
        }
        drift(c, a, t, dur);
        c.save();
        path.reset();
        path.moveTo(1010f, -40f);
        path.lineTo(W + 80f, -40f);
        path.lineTo(W + 80f, H + 40f);
        path.lineTo(910f, H + 40f);
        path.close();
        c.clipPath(path);
        drift(c, b, t, dur);
        c.restore();
        stroke.setShader(null);
        stroke.setColor(WHITE);
        stroke.setStrokeCap(Paint.Cap.BUTT);
        stroke.setStrokeWidth(30f);
        stroke.setAlpha(26);
        c.drawLine(1010f, 0, 910f, H, stroke);
        stroke.setStrokeWidth(2.4f);
        stroke.setAlpha(82);
        c.drawLine(1010f, 0, 910f, H, stroke);
        stroke.setStrokeCap(Paint.Cap.ROUND);
    }

    private void drift(Canvas c, Shader[] g, float t, float dur) {
        float k = clamp(t / Math.max(0.1f, dur));
        float dx = 40f * (0.6f - 1.2f * k), dy = 24f * (0.4f - 0.8f * k);
        c.save();
        c.translate(-dx, -dy);
        for (Shader s : g) {
            if (s == null) continue;
            fill.setShader(s);
            fill.setAlpha(255);
            c.drawRect(-80f, -60f, W + 80f, H + 60f, fill);
        }
        fill.setShader(null);
        c.restore();
    }

    private static Shader linear(int c0, int c1, float ax, float ay) {
        // t = (x / W) ax + (y / H) ay: its gradient in pixels, and the point where t is 1 along it
        float gx = ax / W, gy = ay / H, n = gx * gx + gy * gy;
        return new LinearGradient(0, 0, gx / n, gy / n, new int[]{c0, mix(c0, c1, 0.5f), c1}, new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP);
    }

    private static Shader glow(float x, float y, float r, int colour, float a) {
        int c0 = withAlpha(colour, a), c1 = withAlpha(colour, a * 0.25f), c2 = withAlpha(colour, 0f);
        return new RadialGradient(x, y, r, new int[]{c0, c1, c2}, new float[]{0f, 0.5f, 1f}, Shader.TileMode.CLAMP);
    }

    private static Shader vignette() {
        return new RadialGradient(W / 2f, H / 2f, 1150f, new int[]{0x00000000, 0x00000000, 0x70000000}, new float[]{0f, 0.6f, 1f},
                Shader.TileMode.CLAMP);
    }

    /**
     * Pure: a club's colour as a ground {deep, mid, glow}: dark enough for white words on it; a colour with no hue to
     * speak of (white, grey, black) takes a graphite ground lit by the competition's own colour.
     */
    static int[] deep(int colour, int[] comp) {
        float[] hsv = new float[3];
        Color.colorToHSV(colour, hsv);
        if (hsv[1] < 0.18f || hsv[2] < 0.12f) {
            int light = comp != null && comp.length == 2 ? comp[0] : 0xFF1F4BD8;
            return new int[]{0xFF0B0D12, 0xFF2C313C, mix(light, WHITE, 0.2f)};
        }
        int mid = colour | 0xFF000000;
        while (lum(mid) > 0.2f) mid = mix(mid, 0xFF000000, 0.15f);
        return new int[]{mix(mid, 0xFF000000, 0.82f), mid, mix(colour, WHITE, 0.3f)};
    }

    /** Pure: a side's colour for bars and words on a dark ground: light enough to read, white-ish for one with no hue. */
    static int lit(int colour) {
        float[] hsv = new float[3];
        Color.colorToHSV(colour, hsv);
        if (hsv[1] < 0.18f || hsv[2] < 0.12f) return DRAW_C;
        int c = colour | 0xFF000000;
        int guard = 0;
        while (lum(c) < 0.28f && guard++ < 12) c = mix(c, WHITE, 0.15f);
        return c;
    }

    /** Pure: a side's ink on white (a badge's number, a pill's words): its colour, darkened when too light. */
    static int ink(int colour) {
        int c = colour | 0xFF000000;
        int guard = 0;
        while (lum(c) > 0.35f && guard++ < 12) c = mix(c, 0xFF000000, 0.15f);
        return c;
    }

    // ---- pictures ------------------------------------------------------------------------------------------------------

    private Bitmap pic(String url) {
        return url == null || url.isEmpty() ? null : pics.get(url);
    }

    /** A side's crest centred at cx, cy in a box size wide; with none, its colour in a disc and its short name. */
    private void crest(Canvas c, Promo.Side s, float cx, float cy, float size, float a) {
        if (a <= 0.004f || size <= 1f) return;
        Bitmap b = pic(s.crest);
        if (b != null) {
            bitmapFit(c, b, cx, cy, size, size, a);
            return;
        }
        fill.setShader(null);
        fill.setColor(s.colour | 0xFF000000);
        fill.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, size * 0.42f, fill);
        stroke.setColor(WHITE);
        stroke.setStrokeWidth(Math.max(1f, size * 0.02f));
        stroke.setAlpha(Math.round(255 * 0.5f * a));
        c.drawCircle(cx, cy, size * 0.42f, stroke);
        String code = code(s);
        text(c, code, bold, fit(code, bold, size * 0.26f, 0f, size * 0.7f), WHITE, a, 0f, cx, cy + size * 0.09f, M);
    }

    private static String code(Promo.Side s) {
        if (!s.code.isEmpty()) return s.code.toUpperCase(Locale.UK);
        String n = s.shown();
        return n.length() <= 3 ? n.toUpperCase(Locale.UK) : n.substring(0, 3).toUpperCase(Locale.UK);
    }

    /** The competition's logo centred at cx, cy, h high (its name when there is none). */
    private void compMark(Canvas c, float cx, float cy, float h, float a) {
        Bitmap logo = pic(f.compLogo);
        if (logo != null) {
            bitmapFit(c, logo, cx, cy, h * 2.6f, h, a);
        } else if (!f.comp.isEmpty()) {
            text(c, up(f.comp), semi, 24f, WHITE, 0.85f * a, 4f, cx, cy + 8f, M);
        }
    }

    /** A picture inside a bw x bh box centred at cx, cy, its shape kept. */
    private void bitmapFit(Canvas c, Bitmap b, float cx, float cy, float bw, float bh, float a) {
        float k = Math.min(bw / b.getWidth(), bh / b.getHeight());
        float w = b.getWidth() * k, h = b.getHeight() * k;
        bitmap(c, b, cx - w / 2f, cy - h / 2f, w, h, a);
    }

    private void bitmap(Canvas c, Bitmap b, float x, float y, float w, float h, float a) {
        if (b == null || a <= 0.004f) return;
        bmp.setAlpha(Math.round(255 * clamp(a)));
        rect.set(x, y, x + w, y + h);
        c.drawBitmap(b, null, rect, bmp);
    }

    /** Whether a photo is a cut-out (its top corners see-through): drawn large, free of a frame. */
    boolean cutout(Bitmap b) {
        Boolean known = cutouts.get(b);
        if (known != null) return known;
        boolean cut = false;
        try {
            if (b.hasAlpha() && b.getWidth() > 4 && b.getHeight() > 4) {
                int w = b.getWidth();
                cut = Color.alpha(b.getPixel(1, 1)) < 24 && Color.alpha(b.getPixel(w - 2, 1)) < 24;
            }
        } catch (RuntimeException e) {
            cut = false;
        }
        cutouts.put(b, cut);
        return cut;
    }

    /** A person's photo in a circle d wide on a disc of their club's colour. */
    private void portrait(Canvas c, Bitmap b, float cx, float cy, float d, int disc, float a) {
        if (b == null || a <= 0.004f) return;
        fill.setShader(null);
        fill.setColor(disc);
        fill.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, d / 2f, fill);
        c.save();
        path.reset();
        path.addCircle(cx, cy, d / 2f, Path.Direction.CW);
        c.clipPath(path);
        float bw = b.getWidth(), bh = b.getHeight();
        if (cutout(b)) {
            // head and shoulders: as wide as the circle and a little more, its top near the circle's
            float k = d * 1.08f / bw;
            float w = bw * k, h = bh * k;
            bitmap(c, b, cx - w / 2f, cy - d / 2f + d * 0.04f, w, h, a);
        } else {
            float k = Math.max(d / bw, d / bh);
            float w = bw * k, h = bh * k;
            bitmap(c, b, cx - w / 2f, cy - h / 2f, w, h, a);
        }
        c.restore();
    }

    /** The key man's photo: a large cut-out standing on the page's foot, else his portrait large in a ring. */
    private void bigPhoto(Canvas c, Bitmap b, float cx, float a, int base) {
        if (cutout(b) && b.getHeight() >= 360) {
            float h = 720f, k = h / b.getHeight(), w = b.getWidth() * k;
            if (w > 820f) {
                k = 820f / b.getWidth();
                w = 820f;
                h = b.getHeight() * k;
            }
            float x = cx - w / 2f, y = H - h;
            int layer = c.saveLayer(x, y, x + w, H, null);
            bitmap(c, b, x, y, w, h, a);
            if (fadeShader == null || fadeH != h) {
                fadeH = h;
                fadeShader = new LinearGradient(0, H - h * 0.22f, 0, H, 0xFF000000, 0x00000000, Shader.TileMode.CLAMP);
            }
            fade.setShader(fadeShader);
            c.drawRect(x, H - h * 0.22f, x + w, H, fade);
            c.restoreToCount(layer);
            return;
        }
        ring(c, cx, 560f, 272f, 5f, 1f, WHITE, 0f, a);
        ring(c, cx, 560f, 290f, 1.6f, 1f, WHITE, 0f, a * 0.35f);
        portrait(c, b, cx, 560f, 520f, mix(base, 0xFF000000, 0.35f), a);
    }

    /** The shirt number huge behind the player: an outline and a faint fill, fading towards its foot. */
    private void giant(Canvas c, String num, float cx, float cy, float a) {
        tp.setTypeface(outfit8);
        tp.setTextSize(860f);
        tp.setLetterSpacing(0f);
        float w = tp.measureText(num);
        float base = cy + 860f * 0.36f;
        tp.setShader(null);
        tp.setColor(WHITE);
        tp.setAlpha(Math.round(255 * 0.035f * a));
        tp.setStyle(Paint.Style.FILL);
        c.drawText(num, cx - w / 2f, base, tp);
        tp.setAlpha(Math.round(255 * 0.12f * a));
        tp.setStyle(Paint.Style.STROKE);
        tp.setStrokeWidth(3f);
        c.drawText(num, cx - w / 2f, base, tp);
        tp.setStyle(Paint.Style.FILL);
    }

    // ---- shapes ---------------------------------------------------------------------------------------------------------

    private void panel(Canvas c, float x, float y, float w, float h, float r, float a) {
        panel(c, x, y, w, h, r, a, true);
    }

    /** A translucent panel with a thin border (and a soft shadow under it). */
    private void panel(Canvas c, float x, float y, float w, float h, float r, float a, boolean shadow) {
        if (a <= 0.004f) return;
        fill.setShader(null);
        if (shadow) {
            fill.setColor(0xFF000000);
            for (int i = 0; i < 3; i++) {
                float g = 6f + 8f * i;
                fill.setAlpha(Math.round(255 * 0.07f * a));
                rect.set(x - g * 0.5f, y + 16f - g * 0.3f, x + w + g * 0.5f, y + h + 16f + g);
                c.drawRoundRect(rect, r + g, r + g, fill);
            }
        }
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * 0.09f * a));
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, r, r, fill);
        stroke.setShader(null);
        stroke.setColor(WHITE);
        stroke.setStrokeWidth(1.1f);
        stroke.setAlpha(Math.round(255 * 0.15f * a));
        c.drawRoundRect(rect, r, r, stroke);
    }

    /** A rounded bar from x, its top at y, len long and h high. */
    private void bar(Canvas c, float x, float y, float len, float h, int colour, float a) {
        if (len < 0.5f || a <= 0.004f) return;
        fill.setShader(null);
        fill.setColor(colour | 0xFF000000);
        fill.setAlpha(Math.round(255 * clamp(a) * (Color.alpha(colour) / 255f)));
        rect.set(x, y, x + len, y + h);
        c.drawRoundRect(rect, h / 2f, h / 2f, fill);
    }

    /** A ring r round (its middle line), w thick: its track faint, frac of it lit from the top, clockwise. */
    private void ring(Canvas c, float cx, float cy, float r, float w, float frac, int colour, float track, float a) {
        if (a <= 0.004f) return;
        stroke.setShader(null);
        stroke.setStrokeWidth(w);
        rect.set(cx - r, cy - r, cx + r, cy + r);
        if (track > 0f) {
            stroke.setColor(WHITE);
            stroke.setAlpha(Math.round(255 * track * a));
            c.drawOval(rect, stroke);
        }
        if (frac > 0.003f) {
            stroke.setColor(colour | 0xFF000000);
            stroke.setAlpha(Math.round(255 * a));
            if (frac >= 0.9999f) c.drawOval(rect, stroke);
            else c.drawArc(rect, -90f, 360f * frac, false, stroke);
        }
    }

    /** A white disc d wide with a number in ink (a shirt number). */
    private void badge(Canvas c, String num, float cx, float cy, float d, int ink, float a) {
        if (a <= 0.004f) return;
        fill.setShader(null);
        fill.setColor(WHITE);
        fill.setAlpha(Math.round(255 * a));
        c.drawCircle(cx, cy, d / 2f, fill);
        text(c, num, dbold, d * 0.42f, ink, a, 0f, cx, cy + d * 0.155f, M);
    }

    /** A pill of words: a white ground, the words in ink; returns its width. */
    private float pill(Canvas c, String words, float x, float y, int bg, int fg, float a) {
        float w = width(words, bold, 14f, 1.6f) + 32f;
        fill.setShader(null);
        fill.setColor(bg);
        fill.setAlpha(Math.round(255 * a));
        rect.set(x, y, x + w, y + 34f);
        c.drawRoundRect(rect, 17f, 17f, fill);
        text(c, words, bold, 14f, fg, a, 1.6f, x + 16f, y + 22.5f, L);
        return w;
    }

    // ---- words ------------------------------------------------------------------------------------------------------

    /** Words at x, y (their baseline), aligned left, middle or right; returns their width. */
    private float text(Canvas c, String s, Typeface face, float size, int colour, float a, float track, float x, float y, int align) {
        if (s == null || s.isEmpty() || a <= 0.004f || size <= 0.5f) return 0f;
        tp.setShader(null);
        tp.setStyle(Paint.Style.FILL);
        tp.setTypeface(face);
        tp.setTextSize(size);
        tp.setLetterSpacing(track / size);
        tp.setColor(colour | 0xFF000000);
        tp.setAlpha(Math.round(255 * clamp(a) * (Color.alpha(colour) / 255f)));
        float w = tp.measureText(s);
        float x0 = align == M ? x - w / 2f : align == R ? x - w : x;
        c.drawText(s, x0, y, tp);
        return w;
    }

    private float width(String s, Typeface face, float size, float track) {
        tp.setTypeface(face);
        tp.setTextSize(size);
        tp.setLetterSpacing(track / size);
        return tp.measureText(s == null ? "" : s);
    }

    /** The size at most size at which the words fit in maxW. */
    private float fit(String s, Typeface face, float size, float track, float maxW) {
        float w = width(s, face, size, track);
        return w <= maxW || w <= 0 ? size : Math.max(size * 0.4f, size * maxW / w);
    }

    /** The words cut with an ellipsis to fit maxW. */
    private String trim(String s, Typeface face, float size, float maxW) {
        if (s == null) return "";
        if (width(s, face, size, 0f) <= maxW) return s;
        String t = s;
        while (t.length() > 1 && width(t + "…", face, size, 0f) > maxW) t = t.substring(0, t.length() - 1);
        return t.trim() + "…";
    }

    private static String up(String s) {
        return s == null ? "" : s.toUpperCase(Locale.UK);
    }

    static String words(int n) {
        String[] w = {"no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        return n >= 0 && n < w.length ? w[n] : String.valueOf(n);
    }

    /** Whether a meeting's home side (by id, else by name) is this game's home side. */
    private static boolean sameSide(String id, String name, Promo.Side s) {
        if (id != null && !id.isEmpty() && !s.id.isEmpty() && id.equals(s.id)) return true;
        if (name == null || name.isEmpty()) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.equals(s.name.toLowerCase(Locale.ROOT)) || n.equals(s.shortName.toLowerCase(Locale.ROOT))
                || !s.shortName.isEmpty() && n.contains(s.shortName.toLowerCase(Locale.ROOT));
    }

    /** Pure: a number counted k of the way up, with decimals. */
    static String count(float v, float k, int dec) {
        float x = v * clamp(k);
        if (dec <= 0) return String.valueOf(Math.round(x));
        return String.format(Locale.UK, "%." + dec + "f", x);
    }

    /** Pure: a stat as given ("54%", "1.32", "12") counted k of the way up, its form kept. */
    static String counted(String given, float k) {
        double v = Promo.number(given);
        if (Double.isNaN(v)) return given == null ? "" : given;
        String num = given.trim();
        int i = 0;
        while (i < num.length() && (Character.isDigit(num.charAt(i)) || num.charAt(i) == '.' || num.charAt(i) == '-')) i++;
        String digits = num.substring(0, i), rest = num.substring(i);
        int dot = digits.indexOf('.');
        int dec = dot < 0 ? 0 : digits.length() - dot - 1;
        return count((float) v, k, dec) + rest;
    }

    // ---- easing and colour ------------------------------------------------------------------------------------------------

    static float clamp(float x) {
        return x < 0f ? 0f : x > 1f ? 1f : x;
    }

    static float eo(float x) {
        x = clamp(x);
        float u = 1f - x;
        return 1f - u * u * u;
    }

    static float eio(float x) {
        x = clamp(x);
        return x < 0.5f ? 4f * x * x * x : 1f - (float) Math.pow(-2f * x + 2f, 3) / 2f;
    }

    static float eback(float x) {
        x = clamp(x);
        float c1 = 1.5f, u = x - 1f;
        return 1f + (c1 + 1f) * u * u * u + c1 * u * u;
    }

    /** How far through a step begun at t0 lasting d (seconds) t is. */
    static float pr(float t, float t0, float d) {
        return clamp((t - t0) / d);
    }

    /**
     * Something coming in at t0 over d, rising dy: {its opacity, its offset}. Main thread: the answer is one of ENTERS,
     * good for the next 63 asked.
     */
    static float[] enter(float t, float t0, float d, float dy) {
        float k = eo(pr(t, t0, d));
        float[] out = ENTERS[enterAt];
        enterAt = (enterAt + 1) & 63;
        out[0] = k;
        out[1] = dy * (1f - k);
        return out;
    }

    static int mix(int a, int b, float t) {
        return BreakSting.mix(a, b, t);
    }

    static int withAlpha(int colour, float a) {
        return (Math.round(255 * clamp(a)) << 24) | (colour & 0x00FFFFFF);
    }

    static float lum(int c) {
        return (0.2126f * (c >> 16 & 0xFF) + 0.7152f * (c >> 8 & 0xFF) + 0.0722f * (c & 0xFF)) / 255f;
    }

    private static boolean near(int a, int b) {
        int dr = (a >> 16 & 0xFF) - (b >> 16 & 0xFF), dg = (a >> 8 & 0xFF) - (b >> 8 & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return dr * dr + dg * dg + db * db < 60 * 60;
    }
}
