package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.List;
import java.util.Locale;

/**
 * The story cards drawn (Stories), the same on the TV and the phone, in the board's own look (its pop-outs' ground,
 * words and colour block: Look), the clubs' colours for their parts: "How it happened" (the scorer's picture, a half
 * pitch with the shot, its expected goals, the assist and the ball in), the live table "as it stands" (about five rows
 * round both sides, a gap between, each side's move), and the full-time card (the score between the crests, the
 * scorers, possession and shots, the man of the match, the table now). Each drawn once into a bitmap off the main thread
 * (StoryView only shows it); the app's own fonts (Outfit, Inter); no logo or name of any broadcaster or competition.
 */
public final class StoryArt {
    /** The board's look the cards are drawn in. */
    public static final class Look {
        /** The card's ground, its words, quieter words, its head's colour (the board's block), whether the ground is light. */
        public int ground = 0xFFFFFFFF, ink = 0xFF0B0E16, dim = 0xFF5B6475, block = 0xFF1E3FAE;
        public boolean light = true;
        /** The clubs' colours. */
        public int home = 0xFFC8102E, away = 0xFF1B3F8F;

        /** The look from a board's pop-out colours (ground, ink, dim, block), the clubs' colours. */
        public static Look of(int ground, int ink, int dim, int block, boolean light, int home, int away) {
            Look l = new Look();
            l.ground = ground | 0xFF000000;
            l.ink = ink | 0xFF000000;
            l.dim = dim | 0xFF000000;
            l.block = block | 0xFF000000;
            l.light = light;
            l.home = home | 0xFF000000;
            l.away = away | 0xFF000000;
            if (BoardColours.contrast(l.ink, l.ground) < 3.0) l.ink = light ? 0xFF0B0E16 : 0xFFFFFFFF;
            if (BoardColours.contrast(l.dim, l.ground) < 2.2) l.dim = BoardColours.mix(l.ground, l.ink, 0.62f);
            return l;
        }
    }

    static final int GREEN = 0xFF22C55E, GREEN_INK = 0xFF06210F, UP = 0xFF16A34A, DOWN = 0xFFDC2626, GOLD = 0xFFFFD25E,
            AMBER = 0xFFFFB21E, AMBER_INK = 0xFF2A1A00, CHIP = 0xFF0B0E16, PITCH_A = 0xFF2F7A45, PITCH_B = 0xFF2A6E3E;

    private static Typeface outfit, inter5, inter6;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();

    public StoryArt(Context c) {
        synchronized (StoryArt.class) {
            if (outfit == null) outfit = font(c, "broadcast/fonts/outfit.ttf", Typeface.DEFAULT_BOLD);
            if (inter5 == null) inter5 = font(c, "broadcast/fonts/Inter-500.ttf", Typeface.DEFAULT);
            if (inter6 == null) inter6 = font(c, "broadcast/fonts/Inter-600.ttf", Typeface.DEFAULT_BOLD);
        }
        p.setFontFeatureSettings("tnum");
    }

    private static Typeface font(Context c, String path, Typeface or) {
        try {
            return Typeface.createFromAsset(c.getAssets(), path);
        } catch (RuntimeException e) {
            return or;
        }
    }

    // ---- How it happened -------------------------------------------------------------------------------------------------

    /** A goal's card w by h (660 by 440 at 1080 high): photo (null: initials on the club's colour), the club's crest (null: none). */
    public Bitmap replay(Stories.Replay d, Look l, Bitmap photo, Bitmap crest, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float k = h / 440f;
        float rad = 16 * k, hh = 58 * k;
        int club = d.home ? l.home : l.away;
        card(cv, w, h, rad, l);
        head(cv, w, hh, rad, l, "HOW IT HAPPENED", k);
        // the chip: GOAL and its minute
        String chip = "GOAL  " + d.minute;
        p.setTypeface(outfit);
        weight(820);
        p.setTextSize(19 * k);
        p.setLetterSpacing(0.1f);
        float cw = p.measureText(chip) + 36 * k;
        r.set(w - 18 * k - cw, hh / 2 - 17 * k, w - 18 * k, hh / 2 + 17 * k);
        fill(GREEN);
        cv.drawRoundRect(r, 8 * k, 8 * k, p);
        text(cv, chip, r.centerX(), hh / 2, GREEN_INK, Paint.Align.CENTER);
        p.setLetterSpacing(0f);
        // the scorer
        float px = 22 * k, py = hh + 20 * k, pw = 196 * k, ph = 220 * k;
        photo(cv, photo, d.scorer, club, px, py, pw, ph, 12 * k, l);
        if (!d.number.isEmpty()) {
            p.setTypeface(outfit);
            weight(800);
            p.setTextSize(22 * k);
            float nw = Math.max(44 * k, p.measureText(d.number) + 20 * k);
            r.set(px + 10 * k, py + ph - 44 * k, px + 10 * k + nw, py + ph - 10 * k);
            fill(0xD90B0E16);
            cv.drawRoundRect(r, 8 * k, 8 * k, p);
            text(cv, d.number, r.centerX(), r.centerY(), 0xFFFFFFFF, Paint.Align.CENTER);
        }
        p.setTypeface(outfit);
        weight(800);
        fitSize(d.scorer, 30 * k, pw + 10 * k);
        text(cv, d.scorer, px, py + ph + 30 * k, l.ink, Paint.Align.LEFT);
        float cx = px;
        if (crest != null) {
            crest(cv, crest, px + 12 * k, py + ph + 66 * k, 11 * k);
            cx += 30 * k;
        }
        p.setTypeface(inter6);
        weight(-1);
        fitSize(d.club, 19 * k, pw - (cx - px));
        text(cv, d.club, cx, py + ph + 66 * k, l.dim, Paint.Align.LEFT);
        // the half pitch, the assist and the shot
        float left = 238 * k, top = hh + 20 * k, pitchW = w - left - 22 * k, pitchH = 256 * k;
        float[] in = halfPitch(cv, left, top, pitchW, pitchH, k);
        float ix = in[0], it = in[1], iw = in[2], ih = in[3];
        float[] at = Stories.onHalf(d.shot.x, d.shot.y);
        float sx = ix + iw * at[0], sy = it + ih * at[1];
        float gy = it + 1;
        float gx = d.shot.goalY >= 0 ? ix + iw * (1f - Math.max(30.3f, Math.min(37.7f, d.shot.goalY)) / 68f) : ix + iw / 2f;
        if (!d.assist.isEmpty() && d.assistAt != null) {
            // where the assist came from, as a feed gives it: a dashed line into the shot
            float ax = ix + iw * d.assistAt[0], ay = it + ih * d.assistAt[1];
            dashed(cv, ax, ay, sx, sy, 0xF2FFFFFF, 3.2f * k, 11 * k, 8 * k);
            ring(cv, ax, ay, 10 * k, 6 * k, club);
            label(cv, Stories.surname(d.assist), ax, ay + 30 * k, k, ix, ix + iw);
        } else if (!d.assist.isEmpty()) {
            // no place for it: the assister's name with a short arrow into the shot, never a made-up spot
            float dir = sx < ix + iw / 2f ? 1f : -1f;
            float ax = sx + dir * 74 * k, ay = Math.min(it + ih - 22 * k, sy + 46 * k);
            dashed(cv, ax, ay, sx + dir * 14 * k, sy + 10 * k, 0xF2FFFFFF, 3f * k, 9 * k, 6 * k);
            arrowHead(cv, ax, ay, sx + dir * 14 * k, sy + 10 * k, 9 * k, 0xF2FFFFFF);
            label(cv, Stories.surname(d.assist), ax, ay + 18 * k, k, ix, ix + iw);
        }
        // the ball in
        if (!d.shot.own) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f * k);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(GOLD);
            cv.drawLine(sx, sy, gx, gy + 12 * k, p);
            p.setStyle(Paint.Style.FILL);
            arrowHead(cv, sx, sy, gx, gy + 2 * k, 9 * k, GOLD);
        }
        // the shot, sized a little by its xG
        float sr = 9 * k + (float) Math.sqrt(Math.max(0, d.shot.xg)) * 6 * k;
        fill(0x38FFFFFF);
        cv.drawCircle(sx, sy, sr * 2.2f, p);
        ring(cv, sx, sy, sr + 4 * k, sr, club);
        if (!d.xg.isEmpty()) {
            p.setTypeface(outfit);
            weight(800);
            p.setTextSize(24 * k);
            float vw = p.measureText(d.xg);
            p.setTypeface(inter6);
            weight(-1);
            p.setTextSize(17 * k);
            float lw = p.measureText("xG");
            float xw = lw + vw + 40 * k, xh = 38 * k;
            float xl = sx - xw - 24 * k < ix + 4 * k ? sx + 24 * k : sx - xw - 24 * k, xt = sy + 16 * k;
            if (xt + xh > it + ih - 4 * k) xt = sy - 16 * k - xh;
            r.set(xl, xt, xl + xw, xt + xh);
            fill(0xE60B0E16);
            cv.drawRoundRect(r, 9 * k, 9 * k, p);
            text(cv, "xG", xl + 14 * k, r.centerY(), 0xFFB9C0CF, Paint.Align.LEFT);
            p.setTypeface(outfit);
            weight(800);
            p.setTextSize(24 * k);
            text(cv, d.xg, xl + xw - 14 * k, r.centerY(), 0xFFFFFFFF, Paint.Align.RIGHT);
        }
        // the key under the pitch
        float ly = top + pitchH + 24 * k, lx = left;
        ring(cv, lx + 9 * k, ly, 7 * k, 4 * k, club);
        p.setTypeface(inter6);
        weight(-1);
        p.setTextSize(17 * k);
        lx += 24 * k;
        text(cv, "Shot", lx, ly, l.dim, Paint.Align.LEFT);
        lx += p.measureText("Shot") + 22 * k;
        if (!d.assist.isEmpty()) {
            dashed(cv, lx, ly, lx + 32 * k, ly, l.dim, 3 * k, 7 * k, 5 * k);
            lx += 40 * k;
            text(cv, "Assist", lx, ly, l.dim, Paint.Align.LEFT);
            lx += p.measureText("Assist") + 22 * k;
        }
        if (!d.shot.own) {
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(3.5f * k);
            p.setColor(0xFFD49B12);
            cv.drawLine(lx, ly, lx + 32 * k, ly, p);
            p.setStyle(Paint.Style.FILL);
            lx += 40 * k;
            text(cv, "Ball in", lx, ly, l.dim, Paint.Align.LEFT);
        }
        // the line at its foot
        if (!d.line.isEmpty()) {
            fill(hair(l));
            cv.drawRect(0, h - 52 * k, w, h - 51 * k, p);
            p.setTypeface(inter6);
            weight(-1);
            fitSize(d.line, 19 * k, w - 44 * k);
            text(cv, d.line, 22 * k, h - 25 * k, l.ink, Paint.Align.LEFT);
        }
        return b;
    }

    /** The half pitch, the goal at the top: its stripes and lines; {inner left, top, width, height}. */
    private float[] halfPitch(Canvas cv, float l, float t, float w, float h, float k) {
        cv.save();
        r.set(l, t, l + w, t + h);
        path.reset();
        path.addRoundRect(r, 10 * k, 10 * k, Path.Direction.CW);
        cv.clipPath(path);
        fill(PITCH_A);
        cv.drawRect(r, p);
        fill(PITCH_B);
        for (int i = 1; i < 7; i += 2) cv.drawRect(l, t + h * i / 7f, l + w, t + h * (i + 1) / 7f, p);
        float ix = l + 14 * k, iw = w - 28 * k, it = t + 12 * k, ih = h - 12 * k;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * k);
        p.setColor(0xB3FFFFFF);
        cv.drawRect(ix, it, ix + iw, it + ih + 30 * k, p);
        float bw = iw * 0.6f, bh = ih * 0.3f, sw = iw * 0.27f, sh = ih * 0.1f;
        cv.drawRect(ix + (iw - bw) / 2, it, ix + (iw + bw) / 2, it + bh, p);
        cv.drawRect(ix + (iw - sw) / 2, it, ix + (iw + sw) / 2, it + sh, p);
        float ar = ih * 0.14f, cy = it + ih * 0.2f;
        r.set(ix + iw / 2 - ar, cy - ar, ix + iw / 2 + ar, cy + ar);
        cv.drawArc(r, 35, 110, false, p);
        float cr = ih * 0.22f;
        r.set(ix + iw / 2 - cr, it + ih - cr, ix + iw / 2 + cr, it + ih + cr);
        cv.drawArc(r, 180, 180, false, p);
        p.setStyle(Paint.Style.FILL);
        cv.drawCircle(ix + iw / 2, cy, 2.5f * k, p);
        cv.restore();
        float gw = iw * 0.12f;
        fill(0xE6FFFFFF);
        cv.drawRect(ix + (iw - gw) / 2, it - 8 * k, ix + (iw + gw) / 2, it, p);
        return new float[]{ix, it, iw, ih};
    }

    // ---- the live table --------------------------------------------------------------------------------------------------

    /** The live table w wide (700 at 1080 high), its height for its rows (Stories.tableHeight); crests by club id (or none). */
    public Bitmap table(Stories.Table d, Look l, Bitmap homeCrest, Bitmap awayCrest, int w, int h, float k) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float rad = 14 * k, hh = 56 * k, colh = 34 * k, rowh = 52 * k, gaph = 26 * k;
        card(cv, w, h, rad, l);
        head(cv, w, hh, rad, l, d.over ? "THE TABLE NOW" : "AS IT STANDS", k);
        if (!d.note.isEmpty()) {
            p.setTypeface(inter6);
            weight(-1);
            p.setTextSize(18 * k);
            text(cv, d.note, w - 18 * k, hh / 2, 0xE6FFFFFF, Paint.Align.RIGHT);
        }
        float cPos = 34 * k, cTeam = 110 * k, cP = 432 * k, cGd = 486 * k, cPts = 548 * k, cMv = 636 * k;
        p.setTypeface(inter6);
        weight(-1);
        p.setTextSize(14 * k);
        p.setLetterSpacing(0.1f);
        float y = hh + colh / 2 + 2 * k;
        text(cv, "#", cPos, y, l.dim, Paint.Align.CENTER);
        text(cv, "TEAM", cTeam - 46 * k, y, l.dim, Paint.Align.LEFT);
        text(cv, "P", cP, y, l.dim, Paint.Align.CENTER);
        text(cv, "GD", cGd, y, l.dim, Paint.Align.CENTER);
        text(cv, "PTS", cPts, y, l.dim, Paint.Align.CENTER);
        text(cv, "MOVE", cMv, y, l.dim, Paint.Align.CENTER);
        p.setLetterSpacing(0f);
        y = hh + colh;
        for (FullTime.Club c : d.rows) {
            if (c == null) {
                fill(l.dim);
                for (int i = 0; i < 3; i++) cv.drawCircle(w / 2f - 12 * k + i * 12 * k, y + gaph / 2, 2.4f * k, p);
                y += gaph;
                continue;
            }
            boolean home = c.id.equals(d.homeId), away = c.id.equals(d.awayId), ours = home || away;
            float cy = y + rowh / 2;
            if (ours) {
                int col = home ? l.home : l.away;
                r.set(8 * k, y + 3 * k, w - 8 * k, y + rowh - 3 * k);
                fill(BoardColours.mix(l.ground, col, l.light ? 0.14f : 0.3f));
                cv.drawRoundRect(r, 10 * k, 10 * k, p);
                r.set(8 * k, y + 3 * k, 14 * k, y + rowh - 3 * k);
                fill(lift(col, l));
                cv.drawRoundRect(r, 3 * k, 3 * k, p);
            } else {
                fill(hair(l));
                cv.drawRect(14 * k, y + rowh - 1 * k, w - 14 * k, y + rowh, p);
            }
            p.setTypeface(outfit);
            weight(800);
            p.setTextSize(24 * k);
            text(cv, String.valueOf(c.rank), cPos, cy, l.ink, Paint.Align.CENTER);
            Bitmap crest = home ? homeCrest : away ? awayCrest : null;
            float nameX = cTeam - 4 * k;
            if (crest != null) crest(cv, crest, cTeam - 30 * k, cy, 16 * k);
            else if (ours) dot(cv, cTeam - 30 * k, cy, 12 * k, home ? l.home : l.away);
            else nameX = cTeam - 46 * k;
            if (ours) {
                p.setTypeface(outfit);
                weight(800);
                fitSize(c.name, 23 * k, cP - 24 * k - nameX);
            } else {
                p.setTypeface(inter6);
                weight(-1);
                fitSize(c.name, 21 * k, cP - 24 * k - nameX);
            }
            text(cv, c.name, nameX, cy, l.ink, Paint.Align.LEFT);
            p.setTypeface(inter6);
            weight(-1);
            p.setTextSize(20 * k);
            text(cv, String.valueOf(c.p), cP, cy, l.dim, Paint.Align.CENTER);
            text(cv, Stories.gd(c.gd()), cGd, cy, l.dim, Paint.Align.CENTER);
            p.setTypeface(outfit);
            weight(800);
            p.setTextSize(25 * k);
            text(cv, String.valueOf(c.pts), cPts, cy, l.ink, Paint.Align.CENTER);
            int mv = c.moved();
            if (ours && mv != 0) {
                moveChip(cv, cMv, cy, mv > 0, Stories.ordinal(c.rank), k, 82 * k);
            } else {
                fill(BoardColours.withAlpha(l.dim, 0x99));
                r.set(cMv - 8 * k, cy - 1.5f * k, cMv + 8 * k, cy + 1.5f * k);
                cv.drawRoundRect(r, 1 * k, 1 * k, p);
            }
            y += rowh;
        }
        return b;
    }

    // ---- the full-time card --------------------------------------------------------------------------------------------

    /** The full-time card w by h (1080 by 500 at 1080 high): crests (or the clubs' colours), the man of the match's picture. */
    public Bitmap fullTime(Stories.Summary d, Look l, Bitmap homeCrest, Bitmap awayCrest, Bitmap photo, int w, int h) {
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        float k = h / 500f, rad = 20 * k, tabH = 38 * k, top = tabH / 2;
        // the card below its tab, in the board's ground, each side washed in its club's colour
        r.set(0, top, w, h);
        fill(l.ground);
        cv.drawRoundRect(r, rad, rad, p);
        cv.save();
        path.reset();
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        cv.clipPath(path);
        shade(new LinearGradient(0, 0, w * 0.32f, 0, BoardColours.withAlpha(l.home, l.light ? 0x30 : 0x55), 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(0, top, w * 0.32f, h, p);
        shade(new LinearGradient(w, 0, w * 0.68f, 0, BoardColours.withAlpha(l.away, l.light ? 0x30 : 0x55), 0x00000000, Shader.TileMode.CLAMP));
        cv.drawRect(w * 0.68f, top, w, h, p);
        shade(new LinearGradient(0, top, 0, top + 150 * k, l.light ? 0x10000000 : 0x16FFFFFF, 0, Shader.TileMode.CLAMP));
        cv.drawRect(0, top, w, top + 150 * k, p);
        p.setShader(null);
        cv.restore();
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, k));
        p.setColor(l.light ? 0x1F000000 : 0x2EFFFFFF);
        r.set(0.5f, top + 0.5f, w - 0.5f, h - 0.5f);
        cv.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
        // the tab
        p.setTypeface(outfit);
        weight(800);
        p.setTextSize(18 * k);
        p.setLetterSpacing(0.14f);
        float tw = p.measureText("FULL TIME") + 34 * k;
        r.set(w / 2f - tw / 2, 0, w / 2f + tw / 2, tabH);
        fill(AMBER);
        cv.drawRoundRect(r, 8 * k, 8 * k, p);
        text(cv, "FULL TIME", w / 2f, tabH / 2, AMBER_INK, Paint.Align.CENTER);
        p.setLetterSpacing(0f);
        // the score row
        float cy = top + 100 * k;
        crestOr(cv, homeCrest, 96 * k, cy, 50 * k, l.home, d.home);
        crestOr(cv, awayCrest, w - 96 * k, cy, 50 * k, l.away, d.away);
        p.setTypeface(outfit);
        weight(900);
        p.setTextSize(88 * k);
        text(cv, d.homeGoals + "–" + d.awayGoals, w / 2f, cy, l.ink, Paint.Align.CENTER);
        float nameRoom = w / 2f - 166 * k - 110 * k;
        p.setTypeface(outfit);
        weight(800);
        fitSize(d.home, 36 * k, nameRoom);
        text(cv, d.home, 166 * k, cy - 2 * k, l.ink, Paint.Align.LEFT);
        fitSize(d.away, 36 * k, nameRoom);
        text(cv, d.away, w - 166 * k, cy - 2 * k, l.ink, Paint.Align.RIGHT);
        if (!d.figures.isEmpty()) {
            p.setTypeface(inter6);
            weight(-1);
            fitSize(d.figures, 17 * k, 320 * k);
            text(cv, d.figures, w / 2f, top + 168 * k, l.dim, Paint.Align.CENTER);
        }
        // the scorers, under each side
        p.setTypeface(inter6);
        weight(-1);
        int most = 4;
        for (int side = 0; side < 2; side++) {
            List<String> list = side == 0 ? d.homeScorers : d.awayScorers;
            int n = Math.min(most, list.size());
            float lh = n > 2 ? 26 * k : 34 * k;
            for (int i = 0; i < n; i++) {
                float yy = top + 172 * k + i * lh;
                String s = i == most - 1 && list.size() > most ? "+" + (list.size() - most + 1) + " more" : list.get(i);
                fitSize(s, (n > 2 ? 18 : 21) * k, nameRoom - 20 * k);
                if (side == 0) {
                    ball(cv, 176 * k, yy, 9 * k, l);
                    text(cv, s, 194 * k, yy, l.ink, Paint.Align.LEFT);
                } else {
                    ball(cv, w - 176 * k, yy, 9 * k, l);
                    text(cv, s, w - 194 * k, yy, l.ink, Paint.Align.RIGHT);
                }
            }
        }
        boolean motm = !d.motm.isEmpty(), table = d.table != null;
        if (!motm && !table) return b;
        float by = top + 278 * k;
        fill(l.light ? 0x1F000000 : 0x24FFFFFF);
        cv.drawRect(32 * k, by - 18 * k, w - 32 * k, by - 17 * k, p);
        float tx = motm ? 640 * k : 32 * k;
        if (motm) {
            int col = d.motmHome ? l.home : l.away;
            photo(cv, photo, d.motm, col, 32 * k, by, 150 * k, 180 * k, 14 * k, l);
            float mx = 204 * k, room = (table ? tx - 40 * k : w - 32 * k) - mx;
            p.setTypeface(inter6);
            weight(-1);
            p.setTextSize(16 * k);
            p.setLetterSpacing(0.14f);
            text(cv, "MAN OF THE MATCH", mx, by + 20 * k, l.light ? 0xFFB7791F : AMBER, Paint.Align.LEFT);
            p.setLetterSpacing(0f);
            p.setTypeface(outfit);
            weight(800);
            fitSize(d.motm, 36 * k, room);
            text(cv, d.motm, mx, by + 62 * k, l.ink, Paint.Align.LEFT);
            if (!d.motmLine.isEmpty()) {
                Bitmap c = d.motmHome ? homeCrest : awayCrest;
                float lx = mx;
                if (c != null) {
                    crest(cv, c, mx + 11 * k, by + 104 * k, 11 * k);
                    lx += 30 * k;
                }
                p.setTypeface(inter6);
                weight(-1);
                fitSize(d.motmLine, 18 * k, room - (lx - mx));
                text(cv, d.motmLine, lx, by + 104 * k, l.dim, Paint.Align.LEFT);
            }
            if (!d.rating.isEmpty()) {
                r.set(mx, by + 128 * k, mx + 120 * k, by + 170 * k);
                fill(GREEN);
                cv.drawRoundRect(r, 12 * k, 12 * k, p);
                p.setTypeface(outfit);
                weight(800);
                p.setTextSize(30 * k);
                text(cv, d.rating, r.centerX(), r.centerY(), GREEN_INK, Paint.Align.CENTER);
                p.setTypeface(inter6);
                weight(-1);
                p.setTextSize(17 * k);
                text(cv, "rating", mx + 134 * k, r.centerY(), l.dim, Paint.Align.LEFT);
            }
        }
        if (table) {
            if (motm) {
                fill(l.light ? 0x1F000000 : 0x24FFFFFF);
                cv.drawRect(tx - 30 * k, by + 6 * k, tx - 29 * k, by + 176 * k, p);
            }
            p.setTypeface(inter6);
            weight(-1);
            p.setTextSize(16 * k);
            p.setLetterSpacing(0.14f);
            text(cv, "THE TABLE NOW", tx, by + 20 * k, l.dim, Paint.Align.LEFT);
            p.setLetterSpacing(0f);
            for (int side = 0; side < 2; side++) {
                float yy = by + 70 * k + side * 64 * k;
                Bitmap c = side == 0 ? homeCrest : awayCrest;
                crestOr(cv, c, tx + 16 * k, yy, 16 * k, side == 0 ? l.home : l.away, side == 0 ? d.home : d.away);
                p.setTypeface(outfit);
                weight(800);
                fitSize(side == 0 ? d.home : d.away, 25 * k, 180 * k);
                text(cv, side == 0 ? d.home : d.away, tx + 42 * k, yy, l.ink, Paint.Align.LEFT);
                int now = d.table[side * 2], was = d.table[side * 2 + 1];
                float chipX = tx + 230 * k;
                if (now != was) {
                    moveChip(cv, chipX + 44 * k, yy, now < was, Stories.ordinal(now), k, 88 * k);
                    p.setTypeface(inter6);
                    weight(-1);
                    p.setTextSize(16 * k);
                    text(cv, "from " + Stories.ordinal(was), chipX + 100 * k, yy, l.dim, Paint.Align.LEFT);
                } else {
                    r.set(chipX, yy - 18 * k, chipX + 88 * k, yy + 18 * k);
                    fill(l.light ? 0x14000000 : 0x24FFFFFF);
                    cv.drawRoundRect(r, 9 * k, 9 * k, p);
                    p.setTypeface(outfit);
                    weight(800);
                    p.setTextSize(22 * k);
                    text(cv, Stories.ordinal(now), r.centerX(), yy, l.ink, Paint.Align.CENTER);
                    p.setTypeface(inter6);
                    weight(-1);
                    p.setTextSize(16 * k);
                    text(cv, "no change", chipX + 100 * k, yy, l.dim, Paint.Align.LEFT);
                }
            }
        }
        return b;
    }

    // ---- the parts -------------------------------------------------------------------------------------------------------

    /** The card's ground with its soft edge. */
    private void card(Canvas cv, int w, int h, float rad, Look l) {
        r.set(0, 0, w, h);
        fill(l.ground);
        cv.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, h / 440f));
        p.setColor(l.light ? 0x1F000000 : 0x2EFFFFFF);
        r.set(0.5f, 0.5f, w - 0.5f, h - 0.5f);
        cv.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** The head: the board's block, a few soft stripes, a little ball, its words. */
    private void head(Canvas cv, int w, float hh, float rad, Look l, String words, float k) {
        cv.save();
        r.set(0, 0, w, hh + rad);
        path.reset();
        path.addRoundRect(r, rad, rad, Path.Direction.CW);
        cv.clipPath(path);
        int top = BoardColours.mix(l.block, 0xFFFFFFFF, 0.08f), foot = BoardColours.mix(l.block, 0xFF000000, 0.18f);
        shade(new LinearGradient(0, 0, 0, hh, top, foot, Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, w, hh, p);
        p.setShader(null);
        fill(0x14FFFFFF);
        for (int i = 0; i < 9; i++) {
            float bx = w * 0.32f + i * 46 * k;
            path.reset();
            path.moveTo(bx, 0);
            path.lineTo(bx + 14 * k, 0);
            path.lineTo(bx + 44 * k, hh);
            path.lineTo(bx + 30 * k, hh);
            path.close();
            cv.drawPath(path, p);
        }
        cv.restore();
        int ink = BoardColours.contrast(0xFFFFFFFF, l.block) >= 3 ? 0xFFFFFFFF : 0xFF0B0E16;
        float cx = 32 * k, cy = hh / 2;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.4f * k);
        p.setColor(ink);
        cv.drawCircle(cx, cy, 14 * k, p);
        p.setStyle(Paint.Style.FILL);
        star(cv, cx, cy, 8 * k, ink);
        p.setTypeface(inter6);
        weight(-1);
        p.setTextSize(20 * k);
        p.setLetterSpacing(0.12f);
        text(cv, words, 58 * k, cy, ink, Paint.Align.LEFT);
        p.setLetterSpacing(0f);
    }

    /** A player's picture in its frame (his club's colour behind), else his initials on it. */
    private void photo(Canvas cv, Bitmap photo, String name, int club, float x, float y, float w, float h, float rad, Look l) {
        r.set(x, y, x + w, y + h);
        shade(new LinearGradient(0, y, 0, y + h, BoardColours.mix(club, 0xFFFFFFFF, 0.55f), club, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, rad, rad, p);
        p.setShader(null);
        if (photo != null && !photo.isRecycled() && photo.getWidth() > 0) {
            // filling the frame, his head near its top
            float s = Math.max(w / photo.getWidth(), h / photo.getHeight());
            Matrix m = new Matrix();
            m.setScale(s, s);
            m.postTranslate(x + (w - photo.getWidth() * s) / 2f, y + Math.min(0, (h - photo.getHeight() * s) * 0.2f));
            BitmapShader sh = new BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            shade(sh);
            cv.drawRoundRect(r, rad, rad, p);
            p.setShader(null);
            return;
        }
        String ini = initials(name);
        p.setTypeface(outfit);
        weight(800);
        p.setTextSize(h * 0.3f);
        text(cv, ini, x + w / 2, y + h / 2, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    /** Pure: a name's initials ("Kofi Mensah": "KM"). */
    static String initials(String name) {
        StringBuilder b = new StringBuilder();
        if (name != null) for (String part : name.trim().split("\\s+")) if (!part.isEmpty() && b.length() < 2) b.append(Character.toUpperCase(part.charAt(0)));
        return b.toString();
    }

    private void crest(Canvas cv, Bitmap crest, float cx, float cy, float rad) {
        if (crest == null || crest.isRecycled()) return;
        float s = Math.min(rad * 2 / crest.getWidth(), rad * 2 / crest.getHeight());
        r.set(cx - crest.getWidth() * s / 2, cy - crest.getHeight() * s / 2, cx + crest.getWidth() * s / 2, cy + crest.getHeight() * s / 2);
        p.setColor(0xFFFFFFFF);
        cv.drawBitmap(crest, null, r, p);
    }

    /** A crest on a white disc, else the club's colour with its initial. */
    private void crestOr(Canvas cv, Bitmap crest, float cx, float cy, float rad, int colour, String name) {
        fill(0x33000000);
        cv.drawCircle(cx, cy + rad * 0.06f, rad * 1.02f, p);
        if (crest != null && !crest.isRecycled()) {
            fill(0xFFFFFFFF);
            cv.drawCircle(cx, cy, rad, p);
            crest(cv, crest, cx, cy, rad * 0.78f);
            return;
        }
        dot(cv, cx, cy, rad, colour);
        p.setTypeface(outfit);
        weight(800);
        p.setTextSize(rad * 0.95f);
        text(cv, initials(name).substring(0, Math.min(1, initials(name).length())), cx, cy, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    private void dot(Canvas cv, float cx, float cy, float rad, int colour) {
        fill(colour);
        cv.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1f, rad * 0.14f));
        p.setColor(0xFFFFFFFF);
        cv.drawCircle(cx, cy, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** A white ring round a dot in a colour. */
    private void ring(Canvas cv, float cx, float cy, float outer, float inner, int colour) {
        fill(0xFFFFFFFF);
        cv.drawCircle(cx, cy, outer, p);
        fill(colour);
        cv.drawCircle(cx, cy, inner, p);
    }

    /** A dark label with a name, its middle at x, kept within lo..hi. */
    private void label(Canvas cv, String name, float x, float cy, float k, float lo, float hi) {
        if (name.isEmpty()) return;
        p.setTypeface(inter6);
        weight(-1);
        p.setTextSize(17 * k);
        float lw = p.measureText(name) + 24 * k;
        float left = Math.max(lo + 4 * k, Math.min(hi - 4 * k - lw, x - lw / 2));
        r.set(left, cy - 14 * k, left + lw, cy + 14 * k);
        fill(0xD90B0E16);
        cv.drawRoundRect(r, 7 * k, 7 * k, p);
        text(cv, name, r.centerX(), cy, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    private void dashed(Canvas cv, float x0, float y0, float x1, float y1, int colour, float width, float on, float off) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(colour);
        p.setPathEffect(new DashPathEffect(new float[]{on, off}, 0));
        path.reset();
        path.moveTo(x0, y0);
        path.lineTo(x1, y1);
        cv.drawPath(path, p);
        p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);
    }

    /** An arrow's head at (x1, y1), pointing from (x0, y0). */
    private void arrowHead(Canvas cv, float x0, float y0, float x1, float y1, float size, int colour) {
        double a = Math.atan2(y1 - y0, x1 - x0);
        path.reset();
        path.moveTo(x1, y1);
        path.lineTo((float) (x1 - size * Math.cos(a - 0.5)), (float) (y1 - size * Math.sin(a - 0.5)));
        path.lineTo((float) (x1 - size * Math.cos(a + 0.5)), (float) (y1 - size * Math.sin(a + 0.5)));
        path.close();
        fill(colour);
        cv.drawPath(path, p);
    }

    /** A move's chip: green and up, red and down, the new place. */
    private void moveChip(Canvas cv, float cx, float cy, boolean up, String place, float k, float cw) {
        r.set(cx - cw / 2, cy - 17 * k, cx + cw / 2, cy + 17 * k);
        fill(up ? UP : DOWN);
        cv.drawRoundRect(r, 8 * k, 8 * k, p);
        float ax = r.left + 18 * k, s = 7 * k;
        path.reset();
        if (up) {
            path.moveTo(ax, cy - s);
            path.lineTo(ax + s, cy + s * 0.7f);
            path.lineTo(ax - s, cy + s * 0.7f);
        } else {
            path.moveTo(ax, cy + s);
            path.lineTo(ax + s, cy - s * 0.7f);
            path.lineTo(ax - s, cy - s * 0.7f);
        }
        path.close();
        fill(0xFFFFFFFF);
        cv.drawPath(path, p);
        p.setTypeface(outfit);
        weight(800);
        p.setTextSize(21 * k);
        text(cv, place, cx + 10 * k, cy, 0xFFFFFFFF, Paint.Align.CENTER);
    }

    /** A five-pointed star. */
    private void star(Canvas cv, float cx, float cy, float rad, int colour) {
        path.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5;
            float rr = i % 2 == 0 ? rad : rad * 0.45f;
            float x = cx + (float) (rr * Math.cos(a)), y = cy + (float) (rr * Math.sin(a));
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        fill(colour);
        cv.drawPath(path, p);
    }

    /** A scorer's ball: a ring with a dot, in the card's words' colour. */
    private void ball(Canvas cv, float cx, float cy, float rad, Look l) {
        fill(l.ink);
        cv.drawCircle(cx, cy, rad, p);
        fill(l.ground);
        cv.drawCircle(cx, cy, rad * 0.5f, p);
    }

    private int hair(Look l) {
        return l.light ? 0x1F0B0E16 : 0x29FFFFFF;
    }

    /** A club's colour as it shows on the card's ground (a dark one on a dark ground lightened). */
    private static int lift(int c, Look l) {
        if (l.light || BoardColours.contrast(c, l.ground) >= 1.8) return c;
        return BoardColours.mix(c, 0xFFFFFFFF, 0.45f);
    }

    /** Filled with a shader at full strength (the colour's own alpha would thin it). */
    private void shade(Shader sh) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setShader(sh);
    }

    private void fill(int colour) {
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(colour);
    }

    /** Outfit's weight (its variable font), or -1 for none (Inter's own). */
    private void weight(int w) {
        // set afresh each time: a new typeface drops its variation, while the paint keeps the string and skips the same one
        p.setFontVariationSettings(null);
        if (w >= 0) p.setFontVariationSettings("'wght' " + w);
    }

    /** The text's size: want, smaller until it fits room. */
    private void fitSize(String s, float want, float room) {
        p.setTextSize(want);
        float m = p.measureText(s == null ? "" : s);
        if (m > room && m > 0) p.setTextSize(Math.max(want * 0.6f, want * room / m));
    }

    /** Words with their middle at cy. */
    private void text(Canvas cv, String s, float x, float cy, int colour, Paint.Align align) {
        if (s == null || s.isEmpty()) return;
        p.setShader(null);
        p.setStyle(Paint.Style.FILL);
        p.setColor(colour);
        p.setTextAlign(align);
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(s, x, cy - (fm.ascent + fm.descent) / 2f, p);
        p.setTextAlign(Paint.Align.LEFT);
    }

    /** Pure: the words a card says, for tests and the screen reader. */
    public static String words(String kind, Object card) {
        if (card instanceof Stories.Replay) {
            Stories.Replay d = (Stories.Replay) card;
            return String.format(Locale.UK, "How it happened. %s, %s. %s%s", d.scorer, d.minute, d.xg.isEmpty() ? "" : "xG " + d.xg + ". ", d.line);
        }
        if (card instanceof Stories.Table) {
            StringBuilder b = new StringBuilder("As it stands.");
            for (FullTime.Club c : ((Stories.Table) card).rows) if (c != null) b.append(' ').append(Stories.ordinal(c.rank)).append(' ').append(c.name).append('.');
            return b.toString();
        }
        if (card instanceof Stories.Summary) {
            Stories.Summary d = (Stories.Summary) card;
            return "Full time. " + d.home + " " + d.homeGoals + ", " + d.away + " " + d.awayGoals + "." + (d.motm.isEmpty() ? "" : " Man of the match " + d.motm + ".");
        }
        return kind;
    }
}
