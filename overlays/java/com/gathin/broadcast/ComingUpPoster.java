package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.time.ZoneId;
import java.util.Locale;

/**
 * The poster look of Coming up's panels (ComingUp.POSTER, chosen in each app's scoreboard settings; ComingUpArt draws the
 * compact look), the same on Homefield TV and the phone, drawn at any scale.
 *
 * <pre>
 *   panel (380 x 600 design px, rounded 16, as ComingUpArt's; its focus ring RING out of it)
 *     ground    a deep purple-navy tinted toward the competition's colour, darker lower down; a soft light high behind
 *               each face; faint thin chevrons pointing in
 *     players   a photo each side (ComingUpPhotos: this season's match photo of one of a club's players, only that;
 *               a race's two leading drivers), his eyes on the eye line (EYE_HOME / EYE_AWAY, EYE_Y,
 *               ComingUpShots.EYE_GAP apart), clipped at the thin centre line and fading into the ground lower down; a
 *               football game is only put on a poster with both (ComingUpPhotos.ready); elsewhere none, or one that would
 *               be enlarged more than ComingUpShots.MAX_UP: the side's crest in its half
 *     column    under the faces, COL_W wide: the competition's icon in white on its colour; each side's crest on a block
 *               of its kit's colour with diagonal stripes (on a disc of the other tone where the crest is mostly that
 *               colour itself, so it isn't lost); the day, the time (big, 24-hour) and the channel: its logo alone
 *               (the family's own playlist's, as the guide shows it), its name in words only where it has no logo
 *     bar       "[OK] SET A REMINDER" (the remote's key drawn), "✓ REMINDER SET" in green, "[OK] WATCH NOW" in red on one
 *               already on; the phone's "TAP TO ..." with no key
 *   a race: the F1 mark, its name on two lines and a RACE tag; the two leading drivers' teams' logos on their colours
 *   a sport of people (tennis, a fight) or an event with no sides: the competition's mark large over the column
 * </pre>
 *
 * Drawn onto a bitmap once a state (ComingUpView, the TV's Sports row keep them), never each frame. No broadcaster's name
 * or logo of its own: the channel's logo is the family's playlist's.
 */
public final class ComingUpPoster {
    /** The panel's size, corners and focus ring's room: ComingUpArt's. */
    public static final float W = ComingUpArt.W, H = ComingUpArt.H, RAD = ComingUpArt.RAD, RING = ComingUpArt.RING;
    /** The centre line, the column (its width, its foot), the bar. */
    public static final float CX = 190f, COL_W = 200f, COL_BOTTOM = 532f, BAR_TOP = 548f, BAR_BOTTOM = 588f, BAR_SIDE = 18f;
    /**
     * The faces' eye line: the home player's eyes' middle at EYE_HOME, the away player's at EYE_AWAY; low enough that his
     * whole head (ComingUpShots.HEAD_UP eye gaps above his eyes) stays inside the poster's top, his chin above the column.
     */
    public static final float EYE_HOME = 84f, EYE_AWAY = 296f, EYE_Y = 95f;
    /** The gap between the column's parts; a crest in its half (no photo): its middle's height and its box. */
    static final float SEP = 3f, CREST_Y = 96f, CREST_W = 150f, CREST_H = 140f, INNER = COL_W - 22f;

    public static final int NAVY = 0xFF16225C, GREEN = 0xFF168C50, RED = 0xFFD61C28;
    /** The ground's purple-navy (tinted toward the competition) and a race's red. */
    static final int BASE_TOP = 0xFF251245, BASE_FOOT = 0xFF120926, F1_RED = 0xFFE10600;

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final Paint g = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint plain = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF r = new RectF();
    private final ZoneId zone;
    private final Typeface semi, bold;
    /** Whether the last panel drawn waits for a photo's half being made (it is drawn again when it is: the Listener). */
    private boolean waiting;

    public ComingUpPoster(Context c, ZoneId zone) {
        this.zone = zone == null ? ZoneId.systemDefault() : zone;
        semi = Lexend.at(c, 600);
        bold = Lexend.at(c, 700);
        clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
    }

    /** Whether the last panel drawn has a photo still being made (its crest stands in until it is). */
    public boolean waiting() {
        return waiting;
    }

    // ---- what it says (pure) -----------------------------------------------------------------------------------------

    /** Pure: whether a panel has two sides to show: two clubs, two players, a race's two leading drivers. */
    static boolean sides(ComingUp.Panel d) {
        return !d.solo() || !empty(d.homeWho) && !empty(d.awayWho);
    }

    /**
     * Pure: the column's parts' heights, top to bottom: the competition's, home's block, away's, the time's (a race's top
     * taller, for its name); a panel with no sides: its top and the time's.
     */
    static float[] sections(ComingUp.Panel d) {
        if (!sides(d)) return new float[]{120f, 150f};
        return ComingUp.F1.equals(d.sport) ? new float[]{120f, 63f, 63f, 128f} : new float[]{58f, 78f, 78f, 150f};
    }

    /** Pure: the competition's mark drawn large over the column instead of faces: a sport of people, or no sides. */
    static boolean bigMark(ComingUp.Panel d) {
        if (!sides(d)) return true;
        return !ComingUp.teams(d.sport) && empty(d.homeWho) && empty(d.awayWho);
    }

    /** Pure: the bar's words: on now, watch it; a reminder set; else set one (the phone's a tap; the TV's key drawn by them). */
    static String barWords(boolean live, boolean set, boolean tv) {
        if (live) return tv ? "WATCH NOW" : "TAP TO WATCH";
        if (set) return "REMINDER SET";
        return tv ? "SET A REMINDER" : "TAP TO SET A REMINDER";
    }

    /** Pure: a race's or an event's name in capitals on at most two lines: "AUSTRALIAN" / "GRAND PRIX". */
    static String[] eventLines(String name) {
        String s = name == null ? "" : name.trim().replaceAll("\\s+", " ").toUpperCase(Locale.UK);
        if (s.endsWith(" GRAND PRIX") && s.length() > 11) return new String[]{s.substring(0, s.length() - 11).trim(), "GRAND PRIX"};
        return new String[]{s};
    }

    /** Pure: the competition's colours on a poster, {its colour, its parts' top, their foot}: the scoreboards' (a race's F1 red). */
    static int[] colours(ComingUp.Panel d) {
        if (ComingUp.F1.equals(d.sport)) {
            return new int[]{F1_RED, BoardColours.mix(F1_RED, 0xFFFFFFFF, 0.1f), BoardColours.mix(F1_RED, 0xFF000000, 0.3f)};
        }
        int[] s = FixturePoster.compShades(CompBug.forGame(d.compSlug, d.comp), d.compSlug, d.comp);
        return new int[]{s[0], s[0], s[1]};
    }

    // ---- the panel ---------------------------------------------------------------------------------------------------

    /**
     * The panel's bitmap at k px a design px, its focus ring's room round it (RING), focused or not, set or not; its ring
     * drawn on it or not (false where the host draws it by itself, gliding from panel to panel: ComingUpArt.ring).
     */
    public Bitmap panel(ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, long now, ComingUpArt.Pics pics, boolean ring) {
        int w = Math.round((W + RING * 2) * k), h = Math.round((H + RING * 2) * k);
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        c.translate(RING, RING);
        draw(c, d, k, RING * k, focused, set, tv, now, pics);
        if (focused && ring) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            p.setColor(0xFFFFFFFF);
            r.set(-RING + 2.5f, -RING + 2.5f, W + RING - 2.5f, H + RING - 2.5f);
            c.drawRoundRect(r, 26f, 26f, p);
            p.setStyle(Paint.Style.FILL);
        }
        return b;
    }

    /**
     * The panel in the collage look ("Coming up look": ComingUp.COLLAGE): its collage (ComingUpCollages, made off the main
     * thread for W x H at k) as its body, then its bar, its ring, its corners as panel()'s.
     */
    public Bitmap collagePanel(Bitmap art, ComingUp.Panel d, float k, boolean focused, boolean set, boolean tv, boolean ring) {
        int w = Math.round((W + RING * 2) * k), h = Math.round((H + RING * 2) * k);
        Bitmap b = Bitmap.createBitmap(Math.max(1, w), Math.max(1, h), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        c.translate(RING, RING);
        collage(c, art, d, focused, set, tv);
        if (focused && ring) {
            p.setShader(null);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(5f);
            p.setColor(0xFFFFFFFF);
            r.set(-RING + 2.5f, -RING + 2.5f, W + RING - 2.5f, H + RING - 2.5f);
            c.drawRoundRect(r, 26f, 26f, p);
            p.setStyle(Paint.Style.FILL);
        }
        return b;
    }

    /** The phone's card in the collage look (W x H at k, no ring), a tap's words on its bar. */
    public Bitmap collageCard(Bitmap art, ComingUp.Panel d, float k, boolean set) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(W * k)), Math.max(1, Math.round(H * k)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        collage(c, art, d, false, set, false);
        return b;
    }

    private void collage(Canvas c, Bitmap art, ComingUp.Panel d, boolean focused, boolean set, boolean tv) {
        c.save();
        c.clipRect(0f, 0f, W, H);
        r.set(0f, 0f, W, H);
        c.drawBitmap(art, null, r, plain);
        int[] col = colours(d);
        bar(c, d.live, set && !d.live, focused, tv, mix(BASE_FOOT, col[0], 0.1f));
        path.reset();
        path.setFillType(Path.FillType.INVERSE_WINDING);
        r.set(0f, 0f, W, H);
        path.addRoundRect(r, RAD, RAD, Path.Direction.CW);
        c.drawPath(path, clear);
        path.setFillType(Path.FillType.WINDING);
        c.restore();
    }

    /** The phone's poster card at k px a design px (W x H, no ring), a tap's words on its bar. */
    public Bitmap card(ComingUp.Panel d, float k, boolean set, long now, ComingUpArt.Pics pics) {
        Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(W * k)), Math.max(1, Math.round(H * k)), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.scale(k, k);
        draw(c, d, k, 0f, false, set, false, now, pics);
        return b;
    }

    /**
     * The body at 0, 0 in design px (the canvas scaled by k already, its bitmap's px pad px in from the body's top left:
     * where the photos' halves are made for).
     */
    private void draw(Canvas c, ComingUp.Panel d, float k, float pad, boolean focused, boolean set, boolean tv, long now,
                      ComingUpArt.Pics pics) {
        waiting = false;
        int[] col = colours(d);
        int comp = col[0], top = col[1], foot = col[2];
        int gTop = mix(BASE_TOP, comp, 0.15f), gFoot = mix(BASE_FOOT, comp, 0.1f);
        boolean big = bigMark(d);
        float[] parts = sections(d);
        float sum = 0f;
        for (float h : parts) sum += h;
        float colTop = COL_BOTTOM - sum, l = CX - COL_W / 2f, rr = CX + COL_W / 2f;

        c.save();
        c.clipRect(0f, 0f, W, H);
        // The ground: deep purple-navy, tinted toward the competition, darker lower down.
        p.setShader(null);
        p.setMaskFilter(null);
        g.setShader(new LinearGradient(0f, 0f, 0f, H, gTop, gFoot, Shader.TileMode.CLAMP));
        c.drawRect(0f, 0f, W, H, g);
        // A soft light high behind each face (or behind the mark), in a light tint of the competition.
        int glow = mix(comp, 0xFFFFFFFF, 0.55f);
        if (big) {
            light(c, CX, colTop * 0.5f, glow);
        } else {
            light(c, EYE_HOME, EYE_Y - 20f, glow);
            light(c, EYE_AWAY, EYE_Y - 20f, glow);
        }
        chevrons(c);

        // The players: each half as made (ComingUpPhotos), else the side's crest in it.
        if (!big) {
            for (int s = 0; s < 2; s++) side(c, d, s == 1, k, pad, pics);
        }

        // Lower down it all fades into the ground.
        int fg = gFoot & 0xFFFFFF;
        g.setShader(new LinearGradient(0f, 300f, 0f, 560f, fg, 0x99000000 | fg, Shader.TileMode.CLAMP));
        c.drawRect(0f, 300f, W, H, g);

        if (big) {
            mark(c, d, CX, colTop * 0.5f, 250f, Math.min(150f, colTop - 50f), k, pics);
        } else {
            // The centre line, thin and light with a soft glow, from the top edge down to the column.
            int line = mix(comp, 0xFFFFFFFF, 0.62f) & 0xFFFFFF;
            g.setShader(new LinearGradient(CX - 15f, 0f, CX + 15f, 0f,
                    new int[]{line, a(line, 9), a(line, 35), a(line, 54), a(line, 35), a(line, 9), line},
                    new float[]{0f, 1f / 6f, 2f / 6f, 0.5f, 4f / 6f, 5f / 6f, 1f}, Shader.TileMode.CLAMP));
            c.drawRect(CX - 15f, 0f, CX + 15f, colTop, g);
            p.setColor(a(line, 235));
            c.drawRect(CX - 0.8f, 0f, CX + 0.8f, colTop, p);
        }

        // The column: its soft shadow, its dark backing (the thin gaps between its parts), its parts.
        p.setColor(0x8C000000);
        p.setMaskFilter(new BlurMaskFilter(9f / 0.57735f, BlurMaskFilter.Blur.NORMAL));
        c.drawRect(l - 2f, colTop + 4f, rr + 2f, COL_BOTTOM + 8f, p);
        p.setMaskFilter(null);
        p.setColor(mix(gFoot, 0xFF000000, 0.55f));
        c.drawRect(l, colTop, rr, COL_BOTTOM, p);
        float[] ys = new float[parts.length + 1];
        ys[0] = colTop;
        for (int i = 0; i < parts.length; i++) ys[i + 1] = ys[i] + parts[i];
        int last = parts.length - 1;
        for (int i = 0; i < parts.length; i++) {
            float a = ys[i] + (i > 0 ? SEP / 2f : 0f), b = ys[i + 1] - (i < last ? SEP / 2f : 0f);
            if (i == 0) {
                compPart(c, l, a, COL_W, b - a, top, foot);
                if (parts.length == 4 && !ComingUp.F1.equals(d.sport)) {
                    if (big) compName(c, d, (a + b) / 2f);
                    else mark(c, d, CX, (a + b) / 2f, COL_W - 40f, 44f, k, pics);
                } else {
                    raceTop(c, d, a, b, k, pics, foot, !big);
                }
            } else if (i == last) {
                compPart(c, l, a, COL_W, b - a, top, foot);
                timePart(c, d, a, b, k, now, pics);
            } else {
                boolean away = i == 2;
                block(c, d, away, l, a, COL_W, b - a, k, pics);
            }
        }
        // The column's thin light edge.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.2f);
        p.setColor(0x2EFFFFFF);
        c.drawRect(l + 0.6f, colTop + 0.6f, rr - 0.6f, COL_BOTTOM - 0.6f, p);
        p.setStyle(Paint.Style.FILL);

        bar(c, d.live, set && !d.live, focused, tv, gFoot);

        // The rounded corners cut.
        path.reset();
        path.setFillType(Path.FillType.INVERSE_WINDING);
        r.set(0f, 0f, W, H);
        path.addRoundRect(r, RAD, RAD, Path.Direction.CW);
        c.drawPath(path, clear);
        path.setFillType(Path.FillType.WINDING);
        c.restore();
    }

    /** A soft round light at cx, cy (a little wider than high), as a blurred disc of radius 150 at alpha 70 would be. */
    private void light(Canvas c, float cx, float cy, int colour) {
        int rgb = colour & 0xFFFFFF;
        c.save();
        c.scale(1f, 0.9f, cx, cy);
        g.setShader(new RadialGradient(cx, cy, 250f,
                new int[]{a(rgb, 70), a(rgb, 60), a(rgb, 49), a(rgb, 35), a(rgb, 21), a(rgb, 10), a(rgb, 4), rgb},
                new float[]{0f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, 250f, g);
        c.restore();
    }

    /** Faint thin chevrons pointing in: a pair of ">" on the left and "<" on the right, short of the centre line. */
    private void chevrons(Canvas c) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1.5f);
        p.setStrokeJoin(Paint.Join.ROUND);
        float[][] rows = {{210f, 150f, 20f}, {430f, 120f, 16f}};
        for (float[] row : rows) {
            for (int side = -1; side <= 1; side += 2) {
                for (int j = 0; j < 2; j++) {
                    float tip = CX + side * (CX - row[1] + j * 18f), arm = 230f;
                    path.reset();
                    path.moveTo(tip + side * arm, row[0] - arm * 0.9f);
                    path.lineTo(tip, row[0]);
                    path.lineTo(tip + side * arm, row[0] + arm * 0.9f);
                    p.setColor(a(0xFFFFFF, Math.round(row[2]) - (j == 0 ? 0 : 6)));
                    c.drawPath(path, p);
                }
            }
        }
        p.setStyle(Paint.Style.FILL);
        p.setStrokeJoin(Paint.Join.MITER);
    }

    /** A side's half: his photo as made (drawn at the bitmap's own px, so it stays as sharp as it was made), else its crest. */
    private void side(Canvas c, ComingUp.Panel d, boolean away, float k, float pad, ComingUpArt.Pics pics) {
        ComingUpPhotos.Found f = ComingUpPhotos.found(d, away);
        Bitmap half = f == null ? null : ComingUpPhotos.half(f, away, k, pad);
        if (half != null) {
            int[] at = ComingUpPhotos.halfAt(away, k, pad);
            c.save();
            c.setMatrix(null);
            c.drawBitmap(half, at[0], at[1], plain);
            c.restore();
            return;
        }
        if (f != null && ComingUpShots.up(f.ed, k) <= ComingUpShots.MAX_UP + 1e-4f) waiting = true;
        Bitmap crest = pic(pics, away ? d.awayCrest : d.homeCrest, CREST_W * k, CREST_H * k);
        if (crest != null) {
            float ex = away ? EYE_AWAY : EYE_HOME;
            fitInto(c, crest, ex - CREST_W / 2f, CREST_Y - CREST_H / 2f, CREST_W, CREST_H);
        }
    }

    /** One of the column's competition parts: the competition's colour falling down it, a soft light at its top. */
    private void compPart(Canvas c, float l, float a, float w, float h, int top, int foot) {
        g.setShader(new LinearGradient(0f, a, 0f, a + h, top, foot, Shader.TileMode.CLAMP));
        c.drawRect(l, a, l + w, a + h, g);
        // an ellipse of light over its top edge, softened about 14 design px at its foot
        float cx = l + w / 2f, cy = a - 0.175f * h, rx = 0.7f * w, ry = 0.725f * h;
        float soft = 14f * rx / ry, rad = rx + 2f * soft, in = Math.max(0f, rx - 2f * soft);
        c.save();
        c.clipRect(l, a, l + w, a + h);
        c.scale(1f, ry / rx, cx, cy);
        g.setShader(new RadialGradient(cx, cy, rad, new int[]{0x28FFFFFF, 0x28FFFFFF, 0x22FFFFFF, 0x14FFFFFF, 0x06FFFFFF, 0x00FFFFFF},
                new float[]{0f, in / rad, (rx - soft) / rad, rx / rad, (rx + soft) / rad, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(cx, cy, rad, g);
        c.restore();
    }

    /** A side's block: its kit's colour with diagonal stripes, its crest (a team's logo) whole with a soft shadow; else its name. */
    private void block(Canvas c, ComingUp.Panel d, boolean away, float l, float a, float w, float h, float k, ComingUpArt.Pics pics) {
        int kit = away ? d.awayKit : d.homeKit;
        if (kit == 0) kit = away ? 0xFFC81E28 : 0xFFF0F0F0;
        kit |= 0xFF000000;
        boolean lightKit = lum(kit) > 0.62f;
        g.setShader(new LinearGradient(0f, a, 0f, a + h, mix(kit, 0xFFFFFFFF, 0.06f), mix(kit, 0xFF000000, 0.1f), Shader.TileMode.CLAMP));
        c.drawRect(l, a, l + w, a + h, g);
        c.save();
        c.clipRect(l, a, l + w, a + h);
        // bands leaning like "/": wide soft ones and thin sharp ones
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        float period = 76f, lean = 60f, x0 = -lean - period;
        for (int n = 0; x0 < w + lean; n++) {
            boolean wide = n % 2 == 0;
            float bw = period * (wide ? 0.38f : 0.16f);
            p.setColor(wide ? (lightKit ? 0x14000000 : 0x1AFFFFFF) : (lightKit ? 0x1E000000 : 0x28000000));
            path.reset();
            path.moveTo(l + x0 + lean, a);
            path.lineTo(l + x0 + lean + bw, a);
            path.lineTo(l + x0 + bw, a + h);
            path.lineTo(l + x0, a + h);
            path.close();
            c.drawPath(path, p);
            x0 += period * (wide ? 0.62f : 0.48f);
        }
        // a thin light along its top edge
        p.setColor(lightKit ? 0x8CFFFFFF : 0x3CFFFFFF);
        c.drawRect(l, a, l + w, a + 1f, p);
        c.restore();
        boolean race = ComingUp.F1.equals(d.sport);
        float crestW = race ? 168f : 110f, crestPad = race ? 10f : 16f;
        String url = away ? d.awayCrest : d.homeCrest;
        Bitmap crest = pic(pics, url, crestW * k, (h - crestPad) * k);
        if (crest != null) {
            float s = Math.min((h - crestPad) / crest.getHeight(), crestW / crest.getWidth());
            if (lost(crest, kit)) {
                // Mostly its kit's own colour (a red crest on red): on a disc of the other tone, a little smaller, so it
                // isn't lost.
                float rad = (h - 8f) / 2f, cy = a + h / 2f;
                p.setShader(null);
                p.setColor(0x59000000);
                p.setMaskFilter(new BlurMaskFilter(4f / 0.57735f, BlurMaskFilter.Blur.NORMAL));
                c.drawCircle(CX, cy + 2f, rad, p);
                p.setMaskFilter(null);
                p.setColor(lightKit ? NAVY : 0xF7FFFFFF);
                c.drawCircle(CX, cy, rad, p);
                s = Math.min(s, 2f * rad * 0.72f / Math.max(crest.getWidth(), crest.getHeight()));
            }
            float cw = crest.getWidth() * s, ch = crest.getHeight() * s, x = CX - cw / 2f, y = a + h / 2f - ch / 2f;
            shadow(c, crest, x, y + 2f, cw, ch, 3.5f * crest.getWidth() / cw, lightKit ? 0x4D000000 : 0x73000000);
            r.set(x, y, x + cw, y + ch);
            p.setColor(0xFFFFFFFF);
            c.drawBitmap(crest, null, r, p);
            return;
        }
        if (!empty(url)) return;
        // no crest (a player, a fighter): the side's name
        String who = away ? (!empty(d.awayWho) ? d.awayWho : d.away) : (!empty(d.homeWho) ? d.homeWho : d.home);
        String name = who == null ? "" : who.trim().toUpperCase(Locale.UK);
        if (name.isEmpty()) return;
        int ink = lightKit ? NAVY : 0xFFFFFFFF;
        float px = fitLine(name, bold, 24f, 0.04f, INNER, 17f);
        if (p.measureText(name) <= INNER) {
            text(c, name, CX, a + h / 2f + px * 0.35f, ink);
            return;
        }
        String[] two = splitTwo(name, INNER);
        float size = 20f;
        for (String t : two) size = Math.min(size, fitLine(t, bold, 20f, 0.04f, INNER, 14f));
        p.setTextSize(size);
        float gap = size * 1.1f, base = a + h / 2f - gap / 2f + size * 0.35f;
        text(c, two[0], CX, base, ink);
        if (two.length > 1) text(c, two[1], CX, base + gap, ink);
    }

    /** A soft shadow of a picture's shape (sigma its blur in the picture's own px), drawn where it is drawn x, y, w x h. */
    private void shadow(Canvas c, Bitmap b, float x, float y, float w, float h, float sigma, int colour) {
        Bitmap mask = null;
        try {
            Paint blur = new Paint();
            blur.setMaskFilter(new BlurMaskFilter(Math.max(0.6f, sigma / 0.57735f), BlurMaskFilter.Blur.NORMAL));
            int[] off = new int[2];
            mask = b.extractAlpha(blur, off);
            if (mask == null) return;
            float s = w / b.getWidth();
            r.set(x + off[0] * s, y + off[1] * s, x + (off[0] + mask.getWidth()) * s, y + (off[1] + mask.getHeight()) * s);
            p.setShader(null);
            p.setColor(colour);
            c.drawBitmap(mask, null, r, p);
        } catch (RuntimeException | OutOfMemoryError ignored) {
            // no shadow
        } finally {
            if (mask != null) mask.recycle();
        }
    }

    /**
     * The competition's mark in white, whole within maxW x maxH about cx, cy: its icon (CompIcons: never its name in
     * words), its whole logo where it has no icon; else its monogram in a white ring, a race's "FORMULA 1".
     */
    private void mark(Canvas c, ComingUp.Panel d, float cx, float cy, float maxW, float maxH, float k, ComingUpArt.Pics pics) {
        float want = Math.max(96f, Math.max(maxW, maxH) * 1.4f * k);
        Bitmap logo = pic(pics, d.compLogo, want, want);
        // the Premier League's lion solid from its logo for light grounds (the dark one has it only outlined), as the
        // scoreboards draw it
        Bitmap light = CompIcons.wantsLight(d.compSlug, d.comp) ? pic(pics, CompIcons.lightUrl(d.compLogo), want, want) : null;
        CompIcons.Icon ic = logo == null && light == null ? null : CompIcons.icon(logo, light, d.compSlug, d.comp);
        if (ic != null && ic.bitmap != null && !ic.bitmap.isRecycled()) {
            fitInto(c, ic.white ? ic.solidWhite() : ic.bitmap, cx - maxW / 2f, cy - maxH / 2f, maxW, maxH);
            return;
        }
        if (ComingUp.F1.equals(d.sport) || empty(CompIcons.monogram(d.compSlug, d.comp))) {
            String words = (empty(d.comp) ? "" : d.comp.trim()).toUpperCase(Locale.UK);
            if (words.isEmpty()) return;
            float px = fitLine(words, bold, Math.min(40f, maxH * 0.5f), 0.08f, maxW, 14f);
            text(c, words, cx, cy + px * 0.35f, 0xFFFFFFFF);
            return;
        }
        CompIcons.drawMonogram(c, CompIcons.monogram(d.compSlug, d.comp), cx, cy, Math.min(maxH, maxW), 0xFFFFFFFF, 1f, 0);
    }

    /** A people's sport's top part (its mark large over the column): the competition's name in words. */
    private void compName(Canvas c, ComingUp.Panel d, float cy) {
        String words = empty(d.comp) ? "" : d.comp.trim().toUpperCase(Locale.UK);
        if (words.isEmpty()) return;
        float px = fitLine(words, semi, 19f, 0.09f, INNER, 13f);
        text(c, words, CX, cy + px * 0.35f, 0xF5FFFFFF);
    }

    /**
     * A race's (or an event's) top part: the F1 mark (or the competition's; not when it is large over the column), its
     * name on two lines, a RACE tag.
     */
    private void raceTop(Canvas c, ComingUp.Panel d, float a, float b, float k, ComingUpArt.Pics pics, int foot, boolean withMark) {
        boolean race = ComingUp.F1.equals(d.sport);
        if (withMark) mark(c, d, CX, a + 20f, 110f, 22f, k, pics);
        fitLine("", semi, 19f, 0.09f, INNER, 15f);
        String[] lines = eventLines(d.event == null || d.event.isEmpty() ? d.title() : d.event);
        if (lines.length == 1) lines = splitTwo(lines[0], INNER);
        // the first line's baseline: under the mark, else the lines (and the tag) in the middle of the part
        float y = race ? (withMark ? a + 55.3f : a + 38.65f) : (withMark ? a + 64f : a + 54.65f);
        for (int i = 0; i < lines.length && i < 2; i++) {
            fitLine(lines[i], semi, 19f, 0.09f, INNER, 15f);
            text(c, lines[i], CX, y + i * 22.5f, 0xF5FFFFFF);
        }
        if (!race) return;
        String word = "RACE";
        float px = fitLine(word, bold, 17f, 0.16f, INNER - 20f, 14f);
        float tw = p.measureText(word), ph = 23f, pw = tw + 24f, pt = y + 31.5f;
        r.set(CX - pw / 2f, pt, CX + pw / 2f, pt + ph);
        p.setColor(0xF2FFFFFF);
        c.drawRoundRect(r, ph / 2f, ph / 2f, p);
        text(c, word, CX, pt + ph / 2f + px * 0.35f, foot | 0xFF000000);
    }

    /** The time's part: the day (or LIVE on one on now), the time big (the minute on now), the channel. */
    private void timePart(Canvas c, ComingUp.Panel d, float a, float b, float k, long now, ComingUpArt.Pics pics) {
        boolean live = d.live;
        float capDay = 23f * 0.70f, capTime = 64f * 0.71f, gap1 = 11f, gap2 = 14f;
        float headH = live ? 26f : capDay;
        // The channel: its logo alone (the playlist's); its name in words only where it has no logo.
        String name = d.channel == null ? "" : d.channel.trim();
        String upper = name.toUpperCase(Locale.UK);
        float logoH = 34f, logoMax = 132f;
        Bitmap logo = pic(pics, d.channelLogo, logoMax * k, logoH * k);
        float lw = 0f;
        float rowH;
        String[] words = null;
        if (logo != null) {
            lw = logo.getWidth() * Math.min(logoMax / logo.getWidth(), logoH / logo.getHeight());
            rowH = logoH;
        } else {
            fitLine(upper, semi, 19.5f, 0.07f, Float.MAX_VALUE, 19.5f);
            words = splitTwo(upper, INNER);
            rowH = 19.5f * 0.70f + (words.length - 1) * 23.5f;
        }
        float room = (b - a) - 10f, block = headH + gap1 + capTime + gap2 + rowH;
        if (block > room && logo != null) {
            float less = Math.min(block - room, 8f);
            logoH -= less;
            rowH -= less;
            lw = logo.getWidth() * Math.min(logoMax / logo.getWidth(), logoH / logo.getHeight());
            block -= less;
        }
        if (block > room) {
            float over = block - room;
            float cut1 = Math.min(over * 0.4f, 3f), cut2 = Math.min(over - cut1, 6f);
            gap1 -= cut1;
            gap2 -= cut2;
            block -= cut1 + cut2;
        }
        float y0 = (a + b) / 2f - block / 2f;
        float dayBase = y0 + headH / 2f + capDay / 2f, timeBase = y0 + headH + gap1 + capTime, rowTop = timeBase + gap2;
        String big;
        if (live) {
            // where the day is, a white tag with a red dot and LIVE; the minute big
            float lpx = 19f;
            p.setTypeface(bold);
            p.setTextSize(lpx);
            p.setLetterSpacing(0.12f);
            float tw = p.measureText("LIVE"), dot = 12f, gap = 7f, padX = 12f, tagH = 26f, tagW = padX + dot + gap + tw + padX;
            float cy = dayBase - capDay / 2f;
            r.set(CX - tagW / 2f, cy - tagH / 2f, CX + tagW / 2f, cy + tagH / 2f);
            p.setColor(0xF5FFFFFF);
            c.drawRoundRect(r, tagH / 2f, tagH / 2f, p);
            float x0 = CX - tagW / 2f + padX;
            p.setColor(RED);
            c.drawCircle(x0 + dot / 2f, cy, dot / 2f, p);
            p.setColor(RED);
            c.drawText("LIVE", x0 + dot + gap, cy + lpx * 0.35f, p);
            p.setLetterSpacing(0f);
            big = d.status == null || d.status.trim().isEmpty() ? ComingUp.clock(d.start, zone) : d.status.trim();
        } else {
            String day = ComingUp.day(d.start, now, zone, false).toUpperCase(Locale.UK);
            fitLine(day, semi, 23f, 0.12f, INNER, 18f);
            text(c, day, CX, dayBase, 0xE4FFFFFF);
            big = ComingUp.clock(d.start, zone);
        }
        fitLine(big, bold, 64f, -0.01f, INNER, 30f);
        text(c, big, CX, timeBase, 0xFFFFFFFF);
        if (logo != null) {
            float x = CX - lw / 2f;
            r.set(x, rowTop + (logoH - logo.getHeight() * (lw / logo.getWidth())) / 2f, x + lw,
                    rowTop + (logoH + logo.getHeight() * (lw / logo.getWidth())) / 2f);
            p.setShader(null);
            p.setColor(0xFFFFFFFF);
            c.drawBitmap(logo, null, r, p);
        } else if (words != null) {
            float base = rowTop + 19.5f * 0.70f;
            for (int i = 0; i < words.length; i++) {
                fitLine(words[i], semi, 19.5f, 0.07f, INNER, 14f);
                text(c, words[i], CX, base + i * 23.5f, 0xD6FFFFFF);
            }
        }
    }

    /** The bar: "[OK] SET A REMINDER", "✓ REMINDER SET", "[OK] WATCH NOW" (the phone's "TAP TO ..."). */
    private void bar(Canvas c, boolean live, boolean set, boolean focused, boolean tv, int gFoot) {
        int dark = mix(gFoot, 0xFF000000, 0.25f) & 0xFFFFFF;
        int fill, ink, keyFill = 0, keyInk = 0, border = 0;
        if (set) {
            fill = GREEN;
            ink = 0xFFFFFFFF;
        } else if (live) {
            if (focused) {
                fill = RED;
                ink = 0xFFFFFFFF;
                keyFill = 0xFFFFFFFF;
                keyInk = RED;
            } else {
                fill = a(dark, 240);
                ink = 0xFFFFFFFF;
                keyFill = RED;
                keyInk = 0xFFFFFFFF;
                border = a(RED & 0xFFFFFF, 200);
            }
        } else if (focused) {
            fill = 0xFFFFFFFF;
            ink = NAVY;
            keyFill = NAVY;
            keyInk = 0xFFFFFFFF;
        } else {
            fill = a(dark, 235);
            ink = 0xFFFFFFFF;
            keyFill = 0xFFFFFFFF;
            keyInk = 0xFF000000 | dark;
            border = 0x50FFFFFF;
        }
        r.set(BAR_SIDE, BAR_TOP, W - BAR_SIDE, BAR_BOTTOM);
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(fill);
        c.drawRoundRect(r, 12f, 12f, p);
        if (border != 0) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(1.4f);
            p.setColor(border);
            r.inset(0.7f, 0.7f);
            c.drawRoundRect(r, 11.3f, 11.3f, p);
            p.setStyle(Paint.Style.FILL);
        }
        String words = barWords(live, set, tv);
        boolean key = tv && !set;
        float cy = (BAR_TOP + BAR_BOTTOM) / 2f, keyD = 27f, gap = key ? 8f : set ? 10f : 0f, lead = key ? keyD : set ? 17f : 0f;
        float maxText = W - 2f * BAR_SIDE - 24f - lead - gap;
        float px = fitLine(words, semi, 20f, 0.1f, maxText, 14f);
        float tw = p.measureText(words), total = lead + gap + tw, x0 = CX - total / 2f, base = cy + px * 0.35f;
        p.setColor(ink);
        c.drawText(words, x0 + lead + gap, base, p);
        p.setLetterSpacing(0f);
        if (set) {
            tick(c, x0 + lead / 2f, cy, lead, ink, 3.2f);
        } else if (key) {
            OkKey.draw(c, x0 + keyD / 2f, cy, keyD, keyFill, 0, keyInk);
        }
    }

    /** A check mark size across, its middle at cx, cy. */
    private void tick(Canvas c, float cx, float cy, float size, int colour, float width) {
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(colour);
        path.reset();
        path.moveTo(cx - size * 0.45f, cy + size * 0.02f);
        path.lineTo(cx - size * 0.12f, cy + size * 0.33f);
        path.lineTo(cx + size * 0.48f, cy - size * 0.32f);
        c.drawPath(path, p);
        p.setStyle(Paint.Style.FILL);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeJoin(Paint.Join.MITER);
    }

    // ---- words ---------------------------------------------------------------------------------------------------------

    /**
     * The paint set for a one-line label in face t that fits maxW: letter-spacing track (em) at px, tighter spacing first,
     * then a smaller size, never below min px; its size.
     */
    private float fitLine(String s, Typeface t, float px, float track, float maxW, float min) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setTypeface(t);
        p.setTextAlign(Paint.Align.LEFT);
        float tr = track;
        while (true) {
            p.setTextSize(px);
            p.setLetterSpacing(tr);
            if (p.measureText(s == null ? "" : s) <= maxW || px <= min) return px;
            if (tr > 0.03f) tr = Math.max(0.03f, tr - 0.02f);
            else px -= 0.5f;
        }
    }

    /** A line in the paint as set, centred on cx, its baseline at base. */
    private void text(Canvas c, String s, float cx, float base, int colour) {
        p.setColor(colour);
        p.setTextAlign(Paint.Align.LEFT);
        c.drawText(s, cx - p.measureText(s) / 2f, base, p);
    }

    /** A name on one line when it fits (the paint as set), else two lines split where they are most even. */
    private String[] splitTwo(String s, float maxW) {
        if (s == null || s.isEmpty() || p.measureText(s) <= maxW) return new String[]{s == null ? "" : s};
        String[] w = s.split(" ");
        String[] best = null;
        float most = Float.MAX_VALUE;
        for (int i = 1; i < w.length; i++) {
            String one = String.join(" ", java.util.Arrays.copyOfRange(w, 0, i)), two = String.join(" ", java.util.Arrays.copyOfRange(w, i, w.length));
            float m = Math.max(p.measureText(one), p.measureText(two));
            if (m < most) {
                most = m;
                best = new String[]{one, two};
            }
        }
        return best == null ? new String[]{s} : best;
    }

    // ---- pictures ------------------------------------------------------------------------------------------------------

    private static Bitmap pic(ComingUpArt.Pics pics, String url, float w, float h) {
        if (pics == null || url == null || url.isEmpty()) return null;
        Bitmap b = pics.get(url, Math.max(1, Math.round(w)), Math.max(1, Math.round(h)));
        return b == null || b.isRecycled() ? null : b;
    }

    /** A picture whole inside the box, its middle on the box's, never stretched. */
    private void fitInto(Canvas c, Bitmap b, float x, float y, float w, float h) {
        float s = Math.min(w / b.getWidth(), h / b.getHeight());
        float bw = b.getWidth() * s, bh = b.getHeight() * s, l = x + (w - bw) / 2f, t = y + (h - bh) / 2f;
        r.set(l, t, l + bw, t + bh);
        p.setShader(null);
        p.setColor(0xFFFFFFFF);
        c.drawBitmap(b, null, r, p);
    }

    // ---- colours -------------------------------------------------------------------------------------------------------

    private static int a(int rgb, int alpha) {
        return Math.max(0, Math.min(255, alpha)) << 24 | rgb & 0xFFFFFF;
    }

    private static int mix(int x, int y, float t) {
        return BoardColours.mix(0xFF000000 | x, 0xFF000000 | y, t) | 0xFF000000;
    }

    /** A crest's colour this near its kit's (the distance in RGB) counts as its kit's. */
    static final float SAME_AS_KIT = 72f;

    /**
     * Pure: whether a crest would be lost on its kit's block: most of it (where it is solid) its kit's own colour, as a
     * red liver bird on red is; a crest with an outline or colours of its own (most have) is not.
     */
    static boolean lost(int[] argb, int kit) {
        int solid = 0, same = 0;
        for (int px : argb) {
            if ((px >>> 24) < 160) continue;
            solid++;
            int dr = ((px >> 16) & 0xFF) - ((kit >> 16) & 0xFF), dg = ((px >> 8) & 0xFF) - ((kit >> 8) & 0xFF), db = (px & 0xFF) - (kit & 0xFF);
            if (dr * dr + dg * dg + db * db < SAME_AS_KIT * SAME_AS_KIT) same++;
        }
        return solid > 0 && same >= solid * 0.6f;
    }

    /** Whether a crest (a picture) would be lost on its kit's block: lost() on a grid of its pixels (not read: false). */
    private static boolean lost(Bitmap crest, int kit) {
        if (crest.getConfig() == Bitmap.Config.HARDWARE) return false;
        int n = 28, w = crest.getWidth(), h = crest.getHeight();
        int[] px = new int[n * n];
        try {
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) px[j * n + i] = crest.getPixel(Math.min(w - 1, (i * 2 + 1) * w / (2 * n)), Math.min(h - 1, (j * 2 + 1) * h / (2 * n)));
            }
        } catch (RuntimeException e) {
            return false;
        }
        return lost(px, kit);
    }

    /** Pure: a colour's lightness, 0 to 1 (ITU-R 601). */
    static float lum(int c) {
        return (0.299f * ((c >> 16) & 0xFF) + 0.587f * ((c >> 8) & 0xFF) + 0.114f * (c & 0xFF)) / 255f;
    }

    private static boolean empty(String s) {
        return s == null || s.trim().isEmpty();
    }
}
