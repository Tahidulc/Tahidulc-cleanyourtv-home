package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;

import java.util.List;
import java.util.Locale;

import static com.gathin.broadcast.BroadcastPop.NAVY;
import static com.gathin.broadcast.BroadcastPop.OFF_RED;
import static com.gathin.broadcast.BroadcastPop.ON_GREEN;
import static com.gathin.broadcast.BroadcastPop.SECOND;
import static com.gathin.broadcast.BroadcastPop.SHADE;
import static com.gathin.broadcast.BroadcastPop.WHITE;
import static com.gathin.broadcast.BroadcastPop.YELLOW;

/**
 * The football graphics' bodies (MatchGfx), drawn once into BroadcastPop's body bitmap (its coloured ground, streaks and
 * highlight are already there) as their mock-ups have them, in design px at 1080 lines times k: the white label over the
 * top edge, darker shades, the words in Lexend with BroadcastPop's soft shadow, players' photos on discs (else the club's
 * crest on a white disc, else a plain figure: never a broken picture). Nothing here runs per frame.
 */
final class MatchGfxArt {
    private MatchGfxArt() { }

    /** The lines on the xG graph and the rings on the average positions: home's soft red, away's yellow. */
    static final int HOME_LINE = 0xFFFF6B74, AWAY_LINE = 0xFFFFD34D, GREY = 0xFF5A6A90, CHIP_GREY = 0xFF8A94AD;
    private static final int TEXT_SHADOW = 0x6E00001E;

    // ---- sizes ----------------------------------------------------------------------------------------------------------

    /** The body's size {w, h} for a card at k (its words measured where they set it). */
    static float[] size(Paint tp, BroadcastPop.Type t, MatchGfx.Card c, float k) {
        if (c == null) return new float[]{520 * k, 92 * k};
        float w, h;
        switch (c.kind) {
            case MatchGfx.FORMATIONS: w = 900; h = 640; break;
            case MatchGfx.OFFICIALS: w = Math.max(560, 60 + Math.max(tw(tp, t.semi, 38, c.title), 360) / 1f + (c.note.isEmpty() ? 0 : 220)); h = c.rows.isEmpty() ? 108 : 184; break;
            case MatchGfx.TUNNEL: w = 720; h = 128; break;
            case MatchGfx.WATCH: w = 720; h = 60 + 116 * Math.max(1, Math.min(3, c.rows.size())); break;
            case MatchGfx.PENALTY: w = 840; h = 176; break;
            case MatchGfx.MILESTONE: w = Math.max(660, 30 + tw(tp, t.bold, 30, c.title) * 1.03f + 120); h = 100; break;
            case MatchGfx.BOOT: w = 700; h = 214; break;
            case MatchGfx.STREAK: w = 680; h = c.band.isEmpty() ? 124 : 160; break;
            case MatchGfx.NEED: {
                int rows = 0, gaps = 0;
                for (String[] r : c.rows) if (r == null) gaps++; else rows++;
                w = 760;
                h = 96 + 34 + rows * 48 + gaps * 22 + 16;
                break;
            }
            case MatchGfx.SHAPE: w = 710; h = 96 + 300 + 60; break;
            case MatchGfx.INJURY: w = 620; h = 96; break;
            case MatchGfx.XG: w = 880; h = 470; break;
            case MatchGfx.POSITIONS: w = 900; h = 560; break;
            case MatchGfx.SHOOTOUT: w = Math.max(640, 190 + Math.max(5, Math.max(c.kicksA.size(), c.kicksB.size() + 1)) * 66 + 110); h = 176; break;
            default: w = 520; h = 92; break;
        }
        return new float[]{w * k, h * k};
    }

    /** Pure but for its sizes: the end tabs' widths {left, right} for a body h high. */
    static float[] tabs(MatchGfx.Card c, float h, float k) {
        float l = 0, r = 0;
        switch (c.leftTab) {
            case MatchGfx.TAB_PHOTO:
                l = c.kind == MatchGfx.OFFICIALS ? h * 0.83f : c.kind == MatchGfx.BOOT ? h * 0.82f : h * 1.2f;
                break;
            case MatchGfx.TAB_CREST:
            case MatchGfx.TAB_COMP:
                l = c.kind == MatchGfx.STREAK ? h * 0.75f : h;
                break;
            default:
                break;
        }
        if (c.rightTab == MatchGfx.TAB_PHOTO) r = h * 0.95f;
        return new float[]{l, r};
    }

    /** The left tab: a photo filling it on its ground (a plain figure without one), a crest or the competition's mark on white. */
    static Bitmap leftTab(MatchGfx.Card c, int w, int h, float rad, float k) {
        if (c.leftTab == MatchGfx.TAB_PHOTO) {
            if (BroadcastPop.usable(c.leftPic)) return BroadcastPop.tab(c.leftPic, w, h, rad, c.leftGround, true);
            Bitmap b = BroadcastPop.tab(null, w, h, rad, c.leftGround, true);
            figure(new Canvas(b), w / 2f, h, w, h * 0.92f, 0x5AFFFFFF);
            return b;
        }
        Bitmap pic = BroadcastPop.usable(c.leftPic) ? c.leftPic : c.crestA;
        return BroadcastPop.tab(pic, w, h, rad, WHITE, false);
    }

    /** The right tab (a shoot-out's last kicker): his photo on his kit's colour, a dark strip with its caption at its foot. */
    static Bitmap rightTab(Context ctx, BroadcastPop.Type t, MatchGfx.Card c, int w, int h, float rad, float k) {
        Bitmap b = BroadcastPop.tab(BroadcastPop.usable(c.rightPic) ? c.rightPic : null, w, h, rad, c.kitB, true);
        Canvas cv = new Canvas(b);
        if (!BroadcastPop.usable(c.rightPic)) figure(cv, w / 2f, h, w, h * 0.9f, 0x5AFFFFFF);
        if (!c.rightCaption.isEmpty()) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xD70A0E1E);
            Path path = new Path();
            float sh = 40 * k;
            path.addRoundRect(new RectF(0, h - sh, w, h), new float[]{0, 0, 0, 0, rad, rad, rad, rad}, Path.Direction.CW);
            cv.drawPath(path, p);
            Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            txt.setLetterSpacing(0.1f);
            BroadcastPop.say(cv, txt, t.bold, 17 * k, c.rightCaption, w / 2f, h - 13 * k, YELLOW, Paint.Align.CENTER, w - 12 * k);
            txt.setLetterSpacing(0f);
        }
        return b;
    }

    // ---- the bodies -----------------------------------------------------------------------------------------------------

    /** The body's words and pictures over its ground (w x h at k; the label above 0). */
    static void draw(Canvas cv, BroadcastPop.Type t, Paint txt, BroadcastPop.Spec s, MatchGfx.Card c, int w, int h, float k) {
        if (c == null) return;
        switch (c.kind) {
            case MatchGfx.FORMATIONS: formations(cv, t, txt, c, w, h, k); break;
            case MatchGfx.OFFICIALS: officials(cv, t, txt, c, w, h, k); break;
            case MatchGfx.TUNNEL: tunnel(cv, t, txt, c, w, h, k); break;
            case MatchGfx.WATCH: watch(cv, t, txt, c, w, h, k); break;
            case MatchGfx.PENALTY: penalty(cv, t, txt, c, w, h, k); break;
            case MatchGfx.MILESTONE: milestone(cv, t, txt, c, w, h, k); break;
            case MatchGfx.BOOT: boot(cv, t, txt, c, w, h, k); break;
            case MatchGfx.STREAK: streak(cv, t, txt, c, w, h, k); break;
            case MatchGfx.NEED: need(cv, t, txt, c, w, h, k); break;
            case MatchGfx.SHAPE: shape(cv, t, txt, c, w, h, k); break;
            case MatchGfx.INJURY: injury(cv, t, txt, c, w, h, k); break;
            case MatchGfx.XG: xg(cv, t, txt, c, w, h, k); break;
            case MatchGfx.POSITIONS: positions(cv, t, txt, c, w, h, k); break;
            case MatchGfx.SHOOTOUT: shootout(cv, t, txt, c, w, h, k); break;
            default: break;
        }
        if (!c.label.isEmpty()) label(cv, t, txt, c.kind == MatchGfx.SHOOTOUT ? 0 : w, c.kind != MatchGfx.SHOOTOUT, c.label, c.extra, w, k);
        txt.clearShadowLayer();
    }

    // 1: both elevens on a pitch, home attacking right
    private static void formations(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        shadeBox(cv, 0, 0, w, 74 * k, 14 * k, true, false, SHADE);
        crestDisc(cv, c.crestA, 44 * k, 37 * k, 25 * k);
        crestDisc(cv, c.crestB, w - 44 * k, 37 * k, 25 * k);
        float room = w / 2f - 82 * k - 20 * k;
        float nw = Math.min(room * 0.62f, tw(txt, t.semi, 28 * k, c.nameA));
        say(cv, txt, t.semi, 28 * k, c.nameA, 82 * k, 47 * k, WHITE, Paint.Align.LEFT, room * 0.62f, true);
        chip(cv, t, txt, c.shapeA, 82 * k + nw + 14 * k, 21 * k, 21 * k, 32 * k, k, false);
        nw = Math.min(room * 0.62f, tw(txt, t.semi, 28 * k, c.nameB));
        say(cv, txt, t.semi, 28 * k, c.nameB, w - 82 * k, 47 * k, WHITE, Paint.Align.RIGHT, room * 0.62f, true);
        chip(cv, t, txt, c.shapeB, w - 82 * k - nw - 14 * k, 21 * k, 21 * k, 32 * k, k, true);
        float px = 20 * k, py = 92 * k, pw = w - 40 * k, ph = h - 112 * k;
        pitchLines(cv, px, py, pw, ph, 46, false, k);
        for (int side = 0; side < 2; side++) {
            List<List<MatchGfx.Who>> lines = side == 0 ? c.linesA : c.linesB;
            int n = lines.size();
            for (int li = 0; li < n; li++) {
                float along = n <= 1 ? 48 : 48 + li * (372 - 48) / (float) (n - 1);
                float cx = side == 0 ? px + along * k : px + pw - along * k;
                List<MatchGfx.Who> line = lines.get(li);
                int m = line.size();
                for (int i = 0; i < m; i++) {
                    // each line right to left as the side plays: home's right is the bottom of the picture, away's the top
                    int slot = side == 0 ? m - 1 - i : i;
                    float cy = py + 26 * k + (ph - 74 * k) * (slot + 0.5f) / m;
                    MatchGfx.Who p = line.get(i);
                    head(cv, p.pic, side == 0 ? c.crestA : c.crestB, cx, cy, 27 * k, side == 0 ? c.kitA : WHITE, 3 * k, side == 0 ? c.kitA : c.kitB, k);
                    numChip(cv, t, txt, p.number, cx + 21 * k, cy + 19 * k, 11 * k);
                    say(cv, txt, t.semi, 18 * k, p.name, cx, cy + 53 * k, WHITE, Paint.Align.CENTER, 96 * k, true);
                }
            }
        }
    }

    // 2: the referee (and VAR, his season's figures where known)
    private static void officials(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        tracked(cv, t, txt, 15 * k, "REFEREE", 30 * k, 36 * k, SECOND, Paint.Align.LEFT, w / 2f);
        say(cv, txt, t.semi, 38 * k, c.title, 30 * k, 78 * k, WHITE, Paint.Align.LEFT, w - 60 * k - (c.note.isEmpty() ? 0 : 220 * k), true);
        if (!c.sub.isEmpty() && c.rows.isEmpty()) say(cv, txt, t.regular, 20 * k, c.sub, 30 * k, h - 12 * k, SECOND, Paint.Align.LEFT, w - 60 * k, true);
        if (!c.note.isEmpty()) {
            tracked(cv, t, txt, 15 * k, "VAR", w - 30 * k, 36 * k, SECOND, Paint.Align.RIGHT, 200 * k);
            say(cv, txt, t.regular, 26 * k, c.note, w - 30 * k, 74 * k, WHITE, Paint.Align.RIGHT, 200 * k, true);
        }
        if (c.rows.isEmpty()) return;
        float band = 82 * k, top = h - band;
        shadeBox(cv, 0, top, w, band, 10 * k, false, true, SHADE);
        int n = Math.min(4, c.rows.size());
        float cw = w / (float) n;
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x32FFFFFF);
        for (int i = 0; i < n; i++) {
            String[] r = c.rows.get(i);
            float x = cw * i + 30 * k;
            if (i > 0) cv.drawRect(cw * i, top + 16 * k, cw * i + 1.5f * k, h - 16 * k, line);
            say(cv, txt, t.bold, 32 * k, r[0], x, top + 42 * k, WHITE, Paint.Align.LEFT, cw - 40 * k, true);
            say(cv, txt, t.regular, 17 * k, r[1], x, h - 16 * k, SECOND, Paint.Align.LEFT, cw - 36 * k, true);
        }
    }

    // 3: the tunnel: both kits, the minutes to kick-off
    private static void tunnel(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        float box = 200 * k;
        tracked(cv, t, txt, 28 * k, c.title, 30 * k, 50 * k, WHITE, Paint.Align.LEFT, w - box - 50 * k, 0.02f, true);
        shirt(cv, 52 * k, 92 * k, 36 * k, c.kitA, c.kitA2);
        float aw = Math.min((w - box - 200 * k) / 2f, tw(txt, t.semi, 22 * k, c.nameA));
        say(cv, txt, t.semi, 22 * k, c.nameA, 82 * k, 102 * k, SECOND, Paint.Align.LEFT, aw, true);
        float bx = 82 * k + aw + 44 * k;
        shirt(cv, bx, 92 * k, 36 * k, c.kitB, c.kitB2);
        say(cv, txt, t.semi, 22 * k, c.nameB, bx + 30 * k, 102 * k, SECOND, Paint.Align.LEFT, w - box - bx - 50 * k, true);
        float x0 = w - box;
        shadeBox(cv, x0, 0, box, h, 10 * k, false, false, SHADE);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x3CFFFFFF);
        cv.drawRect(x0, 16 * k, x0 + 1.5f * k, h - 16 * k, line);
        tracked(cv, t, txt, 15 * k, "KICK-OFF IN", x0 + box / 2f, 44 * k, SECOND, Paint.Align.CENTER, box - 20 * k);
        say(cv, txt, t.bold, 40 * k, c.big, x0 + box / 2f, 100 * k, WHITE, Paint.Align.CENTER, box - 24 * k, true);
    }

    // 4: those a goal from a milestone today
    private static void watch(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        float head = 60 * k, row = 116 * k;
        shadeBox(cv, 0, 0, w, head, 10 * k, true, false, SHADE);
        tracked(cv, t, txt, 21 * k, c.title, 30 * k, 39 * k, WHITE, Paint.Align.LEFT, w * 0.55f, 0.1f, true);
        say(cv, txt, t.regular, 20 * k, c.sub, w - 26 * k, 38 * k, SECOND, Paint.Align.RIGHT, w * 0.38f, true);
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x30FFFFFF);
        for (int i = 0; i < c.rows.size() && i < 3; i++) {
            String[] r = c.rows.get(i);
            MatchGfx.Who p = i < c.people.size() ? c.people.get(i) : new MatchGfx.Who();
            float top = head + i * row;
            if (i > 0) cv.drawRect(14 * k, top, w - 14 * k, top + 1.5f * k, line);
            int save = cv.save();
            cv.clipRect(8 * k, top + 2 * k, 152 * k, top + row);
            BroadcastPop.player(cv, p.pic, p.home ? c.crestA : c.crestB, 14 * k, 146 * k, top + 6 * k, top + row, 0f, k);
            cv.restoreToCount(save);
            float tx = 166 * k;
            boolean green = r.length > 4 && "1".equals(r[4]);
            float cwid = wide(txt, t.bold, 15 * k, r[0], 0.1f) + 18 * k;
            fill(cv, tx, top + 16 * k, tx + cwid, top + 41 * k, 4 * k, green ? ON_GREEN : YELLOW);
            tracked(cv, t, txt, 15 * k, r[0], tx + 9 * k, top + 34 * k, green ? WHITE : NAVY, Paint.Align.LEFT, cwid, 0.1f, false);
            float room = w - 166 * k - 140 * k;
            say(cv, txt, t.semi, 30 * k, p.name, tx, top + 76 * k, WHITE, Paint.Align.LEFT, room, true);
            say(cv, txt, t.regular, 19 * k, r[1], tx, top + 103 * k, SECOND, Paint.Align.LEFT, room, true);
            say(cv, txt, t.bold, 50 * k, r[2], w - 30 * k, top + 74 * k, WHITE, Paint.Align.RIGHT, 120 * k, true);
            tracked(cv, t, txt, 16 * k, r[3], w - 30 * k, top + 103 * k, SECOND, Paint.Align.RIGHT, 130 * k);
        }
    }

    // 5: a penalty: the likely taker's record against the keeper's
    private static void penalty(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        float half = w / 2f;
        shadeBox(cv, 0, 0, half, h, 10 * k, false, false, SHADE);
        for (int i = 0; i < 2; i++) {
            MatchGfx.Who p = i < c.people.size() ? c.people.get(i) : new MatchGfx.Who();
            float x0 = i * half;
            if (!p.number.isEmpty()) {
                int save = cv.save();
                cv.clipRect(x0, 0, x0 + half, h);
                say(cv, txt, t.bold, 0.9f * h, p.number, x0 + half - 16 * k, h * 0.93f, BroadcastPop.FAINT, Paint.Align.RIGHT, half * 0.6f, false);
                cv.restoreToCount(save);
            }
            int save = cv.save();
            cv.clipRect(x0 + 6 * k, -12 * k, x0 + 18 * k + 0.9f * h + 6 * k, h);
            BroadcastPop.player(cv, p.pic, p.home ? c.crestA : c.crestB, x0 + 18 * k, x0 + 18 * k + 0.9f * h, 0, h, 12 * k, k);
            cv.restoreToCount(save);
            float tx = x0 + 18 * k + 0.9f * h + 16 * k;
            String role = i == 0 ? "LIKELY TAKER" : "KEEPER";
            float cw = wide(txt, t.bold, 14 * k, role, 0.1f) + 18 * k;
            fill(cv, tx, 18 * k, tx + cw, 42 * k, 4 * k, WHITE);
            tracked(cv, t, txt, 14 * k, role, tx + 9 * k, 35 * k, NAVY, Paint.Align.LEFT, cw, 0.1f, false);
            float room = half - (tx - x0) - (i == 0 ? 0.24f * h + 18 * k : 30 * k);
            List<String> said = BroadcastPop.wrap(txt, t.regular, 19 * k, i == 0 ? c.sub : c.note, room);
            for (int j = 0; j < said.size() && j < 2; j++) {
                String l = said.get(j);
                if (j == 1 && said.size() > 2) l = l + " " + said.get(2);
                say(cv, txt, t.regular, 19 * k, l, tx, (said.size() > 1 ? 70 : 84) * k + j * 22 * k, SECOND, Paint.Align.LEFT, room, true);
            }
            say(cv, txt, t.bold, 42 * k, p.name, tx, 146 * k, WHITE, Paint.Align.LEFT, room, true);
        }
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x3CFFFFFF);
        cv.drawRect(half - 1 * k, h * 0.1f, half + 1 * k, h * 0.9f, line);
        float r = 0.24f * h;
        whiteDisc(cv, half, h / 2f, r, k);
        ball(cv, half, h / 2f - 0.3f * r, 0.32f * r, NAVY);
        say(cv, txt, t.bold, 0.44f * r, c.minute, half, h / 2f + 0.66f * r, NAVY, Paint.Align.CENTER, 1.5f * r, false);
    }

    // 6: a milestone reached
    private static void milestone(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        float r = 36 * k, cx = w - 30 * k - r, cy = h / 2f;
        tracked(cv, t, txt, 30 * k, c.title, 30 * k, 48 * k, WHITE, Paint.Align.LEFT, cx - r - 50 * k, 0.03f, true);
        say(cv, txt, t.regular, 22 * k, c.sub, 30 * k, 82 * k, SECOND, Paint.Align.LEFT, cx - r - 50 * k, true);
        whiteDisc(cv, cx, cy, r, k);
        Paint ring = stroke(0x46132257, 2 * k);
        cv.drawCircle(cx, cy, r - 4 * k, ring);
        say(cv, txt, t.bold, 32 * k, c.big, cx, cy + 12 * k, NAVY, Paint.Align.CENTER, 2 * r - 12 * k, false);
    }

    // 7: the Golden Boot race
    private static void boot(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        say(cv, txt, t.bold, 36 * k, c.title, 28 * k, 56 * k, WHITE, Paint.Align.LEFT, 250 * k, true);
        say(cv, txt, t.regular, 20 * k, c.sub, 28 * k, 88 * k, SECOND, Paint.Align.LEFT, 250 * k, true);
        say(cv, txt, t.bold, 84 * k, c.big, 28 * k, 182 * k, WHITE, Paint.Align.LEFT, 150 * k, true);
        float gw = Math.min(150 * k, tw(txt, t.bold, 84 * k, c.big));
        tracked(cv, t, txt, 16 * k, "LEAGUE", 28 * k + gw + 10 * k, 150 * k, SECOND, Paint.Align.LEFT, 110 * k);
        tracked(cv, t, txt, 16 * k, "GOALS", 28 * k + gw + 10 * k, 176 * k, SECOND, Paint.Align.LEFT, 110 * k);
        float bx = 290 * k, by = 18 * k, bw = w - 290 * k - 18 * k, rh = 52 * k;
        fill(cv, bx, by, bx + bw, by + rh * 3, 8 * k, 0x40000828);
        for (int i = 0; i < c.rows.size() && i < 3; i++) {
            String[] r = c.rows.get(i);
            MatchGfx.Who p = i < c.people.size() ? c.people.get(i) : new MatchGfx.Who();
            float ry = by + i * rh, mid = ry + rh / 2f;
            boolean hl = p.hi;
            if (hl) fill(cv, bx, ry, bx + bw, ry + rh, 8 * k, WHITE);
            int ink = hl ? NAVY : WHITE, sub = hl ? GREY : SECOND;
            say(cv, txt, t.bold, 22 * k, r[0], bx + 16 * k, mid + 8 * k, ink, Paint.Align.LEFT, 30 * k, !hl);
            head(cv, p.pic, null, bx + 60 * k, mid, 19 * k, hl ? c.kitA : WHITE, 2 * k, 0xFF3A4A7A, k);
            say(cv, txt, t.semi, 21 * k, r[1], bx + 90 * k, mid + 1 * k, ink, Paint.Align.LEFT, bw - 150 * k, !hl);
            say(cv, txt, t.regular, 15 * k, r[2], bx + 90 * k, mid + 19 * k, sub, Paint.Align.LEFT, bw - 150 * k, !hl);
            say(cv, txt, t.bold, 28 * k, r[3], bx + bw - 18 * k, mid + 10 * k, ink, Paint.Align.RIGHT, 50 * k, !hl);
        }
        say(cv, txt, t.semi, 19 * k, c.note, bx + 2 * k, h - 16 * k, SECOND, Paint.Align.LEFT, bw, true);
    }

    // 8: a run at risk, a clean-sheet run over
    private static void streak(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        int n = c.form.size();
        float s = 28 * k, gap = 6 * k, fx = w - 26 * k - n * (s + gap) + gap;
        tracked(cv, t, txt, 30 * k, c.title, 28 * k, 52 * k, WHITE, Paint.Align.LEFT, Math.max(100 * k, fx - 46 * k), 0.02f, true);
        for (int i = 0; i < n; i++) {
            String f = c.form.get(i);
            float x = fx + i * (s + gap);
            fill(cv, x, 22 * k, x + s, 22 * k + s, 5 * k, "W".equals(f) ? ON_GREEN : "L".equals(f) ? OFF_RED : CHIP_GREY);
            say(cv, txt, t.bold, 15 * k, f, x + s / 2f, 22 * k + s / 2f + 6 * k, WHITE, Paint.Align.CENTER, s, false);
        }
        say(cv, txt, t.regular, 16 * k, c.sub, Math.min(fx, w - 260 * k), 74 * k, SECOND, Paint.Align.LEFT, 240 * k, true);
        if (c.band.isEmpty()) {
            if (!c.pill.isEmpty()) pill(cv, t, txt, c.pill, c.pillRed, 28 * k, 78 * k, k);
            return;
        }
        float band = 76 * k, top = h - band, mid = top + band / 2f;
        shadeBox(cv, 0, top, w, band, 10 * k, false, true, SHADE);
        MatchGfx.Who keeper = c.people.isEmpty() ? new MatchGfx.Who() : c.people.get(0);
        head(cv, keeper.pic, c.crestA, 52 * k, mid, 26 * k, WHITE, 2.5f * k, c.kitA, k);
        float pw = wide(txt, t.bold, 15 * k, c.pill, 0.1f) + 22 * k;
        tracked(cv, t, txt, 20 * k, c.band, 92 * k, mid - 4 * k, WHITE, Paint.Align.LEFT, w - 92 * k - pw - 40 * k, 0.04f, true);
        say(cv, txt, t.regular, 18 * k, c.bandLine, 92 * k, mid + 22 * k, SECOND, Paint.Align.LEFT, w - 92 * k - pw - 40 * k, true);
        pill(cv, t, txt, c.pill, c.pillRed, w - 24 * k - pw, mid - 15 * k, k);
    }

    // 9: what a side needs late on, with the table as it stands
    private static void need(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        crestDisc(cv, c.crestA, 50 * k, 48 * k, 28 * k);
        say(cv, txt, t.semi, 28 * k, c.title, 94 * k, 46 * k, WHITE, Paint.Align.LEFT, w - 120 * k, true);
        say(cv, txt, t.regular, 19 * k, c.sub, 94 * k, 76 * k, SECOND, Paint.Align.LEFT, w - 120 * k, true);
        float ty = 96 * k, th = 34 * k, rh = 48 * k;
        shadeBox(cv, 0, ty, w, th, 0, false, false, SHADE);
        float cP = 420 * k, cGD = 488 * k, cPTS = 556 * k, cIF = w - 26 * k;
        tracked(cv, t, txt, 15 * k, "POS", 22 * k, ty + 23 * k, SECOND, Paint.Align.LEFT, 60 * k);
        tracked(cv, t, txt, 15 * k, "CLUB", 120 * k, ty + 23 * k, SECOND, Paint.Align.LEFT, 120 * k);
        tracked(cv, t, txt, 15 * k, "P", cP, ty + 23 * k, SECOND, Paint.Align.CENTER, 50 * k);
        tracked(cv, t, txt, 15 * k, "GD", cGD, ty + 23 * k, SECOND, Paint.Align.CENTER, 60 * k);
        tracked(cv, t, txt, 15 * k, "PTS", cPTS, ty + 23 * k, SECOND, Paint.Align.CENTER, 60 * k);
        tracked(cv, t, txt, 15 * k, c.note, cIF, ty + 23 * k, SECOND, Paint.Align.RIGHT, w - cPTS - 60 * k);
        float ry = ty + th + 4 * k;
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (String[] r : c.rows) {
            if (r == null) {
                dot.setColor(0x8CFFFFFF);
                for (int i = 0; i < 3; i++) cv.drawCircle(34 * k, ry + 5 * k + i * 6 * k, 1.8f * k, dot);
                ry += 22 * k;
                continue;
            }
            boolean hl = "1".equals(r[6]), live = "1".equals(r[7]);
            float mid = ry + rh / 2f;
            if (hl) fill(cv, 10 * k, ry + 3 * k, w - 10 * k, ry + rh - 3 * k, 8 * k, WHITE);
            int ink = hl ? NAVY : WHITE, sub = hl ? GREY : SECOND;
            say(cv, txt, t.bold, 24 * k, r[0], 34 * k, mid + 9 * k, ink, Paint.Align.CENTER, 50 * k, !hl);
            Bitmap crest = live ? (hl ? c.crestA : c.crestB) : null;
            if (crest != null) crestDisc(cv, crest, 134 * k, mid, 16 * k);
            else {
                dot.setColor(hl ? 0x30132257 : 0x30FFFFFF);
                cv.drawCircle(134 * k, mid, 9 * k, dot);
            }
            float nw = Math.min(cP - 200 * k - 70 * k, tw(txt, t.semi, 24 * k, r[1]));
            say(cv, txt, t.semi, 24 * k, r[1], 160 * k, mid + 9 * k, ink, Paint.Align.LEFT, cP - 200 * k - 70 * k, !hl);
            if (live) tracked(cv, t, txt, 13 * k, "LIVE", 160 * k + nw + 12 * k, mid + 7 * k, hl ? OFF_RED : 0xFFFF9AA6, Paint.Align.LEFT, 60 * k, 0.1f, false);
            say(cv, txt, t.regular, 21 * k, r[2], cP, mid + 8 * k, sub, Paint.Align.CENTER, 50 * k, !hl);
            say(cv, txt, t.regular, 21 * k, r[3], cGD, mid + 8 * k, sub, Paint.Align.CENTER, 60 * k, !hl);
            say(cv, txt, t.bold, 24 * k, r[4], cPTS, mid + 9 * k, ink, Paint.Align.CENTER, 60 * k, !hl);
            int now = num(r[0]), then = num(r[5]);
            float ax = cIF - 70 * k;
            Path tri = new Path();
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            if (then > 0 && then < now) {
                BroadcastPop.triangle(tri, ax, mid, 16 * k, true);
                p.setColor(ON_GREEN);
                cv.drawPath(tri, p);
            } else if (then > now) {
                BroadcastPop.triangle(tri, ax, mid, 16 * k, false);
                p.setColor(OFF_RED);
                cv.drawPath(tri, p);
            } else {
                p.setColor(hl ? 0xFF9AA6C4 : 0x96FFFFFF);
                cv.drawRect(ax - 7 * k, mid - 2 * k, ax + 7 * k, mid + 2 * k, p);
            }
            say(cv, txt, t.bold, 22 * k, r[5], cIF, mid + 9 * k, ink, Paint.Align.RIGHT, 56 * k, !hl);
            ry += rh;
        }
    }

    // 10: a change of shape: before and after on two small pitches
    private static void shape(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        crestDisc(cv, c.crestA, 46 * k, 50 * k, 26 * k);
        say(cv, txt, t.semi, 30 * k, c.title, 86 * k, 48 * k, WHITE, Paint.Align.LEFT, w - 110 * k, true);
        say(cv, txt, t.regular, 20 * k, c.sub, 86 * k, 80 * k, SECOND, Paint.Align.LEFT, w - 110 * k, true);
        float pw = 290 * k, ph = 300 * k, ax = 20 * k, ay = 96 * k, bx = ax + pw + 90 * k;
        miniPitch(cv, t, txt, c, c.linesA, ax, ay, pw, ph, k);
        miniPitch(cv, t, txt, c, c.linesA2, bx, ay, pw, ph, k);
        float mx = ax + pw + 45 * k, my = ay + ph / 2f;
        BroadcastPop.arrow(cv, mx - 22 * k, mx + 26 * k, my, 5 * k, WHITE);
        say(cv, txt, t.bold, 28 * k, c.shapeA, ax + 2 * k, ay + ph + 40 * k, WHITE, Paint.Align.LEFT, pw * 0.6f, true);
        tracked(cv, t, txt, 15 * k, "BEFORE", ax + pw - 2 * k, ay + ph + 38 * k, SECOND, Paint.Align.RIGHT, pw * 0.4f);
        say(cv, txt, t.bold, 28 * k, c.shapeA2, bx + 2 * k, ay + ph + 40 * k, WHITE, Paint.Align.LEFT, pw * 0.6f, true);
        tracked(cv, t, txt, 15 * k, "NOW", bx + pw - 2 * k, ay + ph + 38 * k, SECOND, Paint.Align.RIGHT, pw * 0.4f);
    }

    private static void miniPitch(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, List<List<MatchGfx.Who>> lines, float x, float y, float w, float h, float k) {
        fill(cv, x, y, x + w, y + h, 8 * k, 0x38000A32);
        pitchLines(cv, x, y, w, h, 40, true, k);
        int n = lines.size();
        for (int li = 0; li < n; li++) {
            float cy = n <= 1 ? y + h - 26 * k : y + h - 26 * k - (h - 58 * k) * li / (n - 1);
            List<MatchGfx.Who> line = lines.get(li);
            int m = line.size();
            for (int i = 0; i < m; i++) {
                // attacking up: the side's right is the right of the picture, its lines given right to left
                float cx = x + w * (m - i) / (m + 1f);
                MatchGfx.Who p = line.get(i);
                head(cv, p.pic, c.crestA, cx, cy, 19 * k, p.hi ? ON_GREEN : WHITE, (p.hi ? 3 : 2) * k, c.kitA, k);
                numChip(cv, t, txt, p.number, cx + 15 * k, cy + 13 * k, 9.5f * k);
            }
        }
    }

    // 11: an injury: treatment, carrying on, or replaced
    private static void injury(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        float room = w - 28 * k - 110 * k;
        say(cv, txt, t.semi, 32 * k, c.title, 28 * k, 46 * k, WHITE, Paint.Align.LEFT, room, true);
        say(cv, txt, t.regular, 22 * k, c.sub, 28 * k, 80 * k, SECOND, Paint.Align.LEFT, room, true);
        float cx = w - 56 * k, cy = h / 2f;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        if (c.state == 0) {
            float s = 44 * k;
            p.setColor(WHITE);
            cv.drawRoundRect(new RectF(cx - s / 2, cy - s / 2, cx + s / 2, cy + s / 2), s * 0.22f, s * 0.22f, p);
            p.setColor(ON_GREEN);
            float a = s * 0.2f, b = s * 0.34f;
            cv.drawRoundRect(new RectF(cx - a, cy - b, cx + a, cy + b), 2 * k, 2 * k, p);
            cv.drawRoundRect(new RectF(cx - b, cy - a, cx + b, cy + a), 2 * k, 2 * k, p);
        } else if (c.state == 1) {
            p.setColor(ON_GREEN);
            cv.drawCircle(cx, cy, 24 * k, p);
            tick(cv, cx, cy, 26 * k, 4.5f * k);
        } else {
            MatchGfx.Who on = c.people.isEmpty() ? new MatchGfx.Who() : c.people.get(0);
            float hx = w - 60 * k;
            head(cv, on.pic, c.crestA, hx, cy, 30 * k, ON_GREEN, 3 * k, c.kitA, k);
            p.setColor(ON_GREEN);
            cv.drawCircle(hx + 22 * k, cy + 22 * k, 11 * k, p);
            Path tri = new Path();
            BroadcastPop.triangle(tri, hx + 22 * k, cy + 22 * k, 11 * k, true);
            p.setColor(WHITE);
            cv.drawPath(tri, p);
        }
    }

    // 12: the expected goals as each side's shots added up, minute by minute
    private static void xg(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        crestDisc(cv, c.crestA, 56 * k, 58 * k, 34 * k);
        crestDisc(cv, c.crestB, w - 56 * k, 58 * k, 34 * k);
        say(cv, txt, t.semi, 34 * k, c.title, w / 2f, 56 * k, WHITE, Paint.Align.CENTER, w - 440 * k, true);
        say(cv, txt, t.regular, 21 * k, c.sub, w / 2f, 88 * k, SECOND, Paint.Align.CENTER, w - 440 * k, true);
        float[] tot = totals(c);
        say(cv, txt, t.bold, 44 * k, MatchGfx.xg(tot[0]), 106 * k, 76 * k, WHITE, Paint.Align.LEFT, 120 * k, true);
        fill(cv, 108 * k, 88 * k, 168 * k, 93 * k, 2 * k, HOME_LINE);
        say(cv, txt, t.bold, 44 * k, MatchGfx.xg(tot[1]), w - 106 * k, 76 * k, WHITE, Paint.Align.RIGHT, 120 * k, true);
        fill(cv, w - 168 * k, 88 * k, w - 108 * k, 93 * k, 2 * k, AWAY_LINE);
        float gx0 = 80 * k, gx1 = w - 40 * k, gy0 = 150 * k, gy1 = h - 56 * k;
        float vmax = MatchGfx.graphTop(tot[0], tot[1]);
        int tmax = Math.max(1, c.lastMinute);
        Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (float v = 0; v <= vmax + 0.001f; v += vmax > 2.01f ? 1f : 0.5f) {
            float y = gy1 - (gy1 - gy0) * v / vmax;
            grid.setColor(v == 0 ? 0x5AFFFFFF : 0x28FFFFFF);
            cv.drawRect(gx0, y - 0.75f * k, gx1, y + 0.75f * k, grid);
            say(cv, txt, t.regular, 16 * k, String.format(Locale.UK, "%.1f", v), gx0 - 14 * k, y + 6 * k, SECOND, Paint.Align.RIGHT, 50 * k, false);
        }
        int step = tmax > 60 ? 15 : 15;
        for (int m = 0; m <= tmax; m += step) {
            float x = gx0 + (gx1 - gx0) * m / tmax;
            grid.setColor(0x78FFFFFF);
            cv.drawRect(x - 0.75f * k, gy1, x + 0.75f * k, gy1 + 6 * k, grid);
            say(cv, txt, t.regular, 16 * k, m + "'", x, gy1 + 28 * k, SECOND, Paint.Align.CENTER, 50 * k, false);
        }
        // each side's line: away first, home over it; the goals' tags after both
        for (int side = 1; side >= 0; side--) {
            List<float[]> shots = side == 0 ? c.shotsA : c.shotsB;
            Path path = new Path();
            float v = 0;
            path.moveTo(gx0, gy1);
            for (float[] s : shots) {
                float x = gx0 + (gx1 - gx0) * Math.min(tmax, s[0]) / tmax;
                path.lineTo(x, gy1 - (gy1 - gy0) * v / vmax);
                v += s[1];
                path.lineTo(x, gy1 - (gy1 - gy0) * v / vmax);
            }
            path.lineTo(gx1, gy1 - (gy1 - gy0) * v / vmax);
            Paint ln = stroke(0x5A000014, 6 * k);
            ln.setStrokeJoin(Paint.Join.ROUND);
            cv.drawPath(path, ln);
            ln = stroke(side == 0 ? HOME_LINE : AWAY_LINE, 4 * k);
            ln.setStrokeJoin(Paint.Join.ROUND);
            cv.drawPath(path, ln);
        }
        int tag = 0;
        for (int side = 0; side < 2; side++) {
            List<float[]> shots = side == 0 ? c.shotsA : c.shotsB;
            float v = 0;
            for (float[] s : shots) {
                v += s[1];
                if (s[2] < 1) continue;
                float x = gx0 + (gx1 - gx0) * Math.min(tmax, s[0]) / tmax, y = gy1 - (gy1 - gy0) * v / vmax;
                ball(cv, x, y, 9 * k, NAVY);
                MatchGfx.Who p = tag < c.people.size() ? c.people.get(tag) : null;
                tag++;
                String words = (int) s[0] + "'" + (p == null || p.name.isEmpty() ? "" : "  " + p.name);
                float lw = tw(txt, t.semi, 18 * k, words) + 56 * k;
                boolean up = y - 70 * k > gy0 - 20 * k;
                float ty = up ? y - 58 * k : y + 56 * k;
                float tx = Math.max(gx0, Math.min(gx1 - lw, x - (side == 0 ? 22 * k : lw - 22 * k)));
                Paint line = stroke(0xC8FFFFFF, 2 * k);
                if (up) cv.drawLine(x, ty + 18 * k, x, y - 11 * k, line);
                else cv.drawLine(x, y + 11 * k, x, ty - 18 * k, line);
                fill(cv, tx, ty - 18 * k, tx + lw, ty + 18 * k, 18 * k, WHITE);
                head(cv, p == null ? null : p.pic, side == 0 ? c.crestA : c.crestB, tx + 18 * k, ty, 15 * k, side == 0 ? HOME_LINE : AWAY_LINE, 2 * k,
                        side == 0 ? c.kitA : c.kitB, k);
                say(cv, txt, t.semi, 18 * k, words, tx + 40 * k, ty + 7 * k, NAVY, Paint.Align.LEFT, lw - 46 * k, false);
            }
        }
    }

    static float[] totals(MatchGfx.Card c) {
        float a = 0, b = 0;
        for (float[] s : c.shotsA) a += s[1];
        for (float[] s : c.shotsB) b += s[1];
        return new float[]{a, b};
    }

    // 13: where each player stood on average
    private static void positions(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        crestDisc(cv, c.crestA, 44 * k, 44 * k, 26 * k);
        crestDisc(cv, c.crestB, w - 44 * k, 44 * k, 26 * k);
        say(cv, txt, t.semi, 26 * k, c.nameA, 82 * k, 44 * k, WHITE, Paint.Align.LEFT, 220 * k, true);
        say(cv, txt, t.semi, 26 * k, c.nameB, w - 82 * k, 44 * k, WHITE, Paint.Align.RIGHT, 220 * k, true);
        Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        float aw = Math.min(220 * k, tw(txt, t.semi, 26 * k, c.nameA)), bw = Math.min(220 * k, tw(txt, t.semi, 26 * k, c.nameB));
        dot.setColor(HOME_LINE);
        cv.drawCircle(82 * k + aw + 16 * k, 35 * k, 8 * k, dot);
        dot.setColor(AWAY_LINE);
        cv.drawCircle(w - 82 * k - bw - 16 * k, 35 * k, 8 * k, dot);
        say(cv, txt, t.regular, 18 * k, "attacking", 82 * k, 72 * k, SECOND, Paint.Align.LEFT, 120 * k, true);
        float atw = tw(txt, t.regular, 18 * k, "attacking");
        BroadcastPop.arrow(cv, 82 * k + atw + 10 * k, 82 * k + atw + 48 * k, 66 * k, 2.5f * k, SECOND);
        say(cv, txt, t.regular, 18 * k, "attacking", w - 82 * k, 72 * k, SECOND, Paint.Align.RIGHT, 120 * k, true);
        BroadcastPop.arrow(cv, w - 82 * k - atw - 10 * k, w - 82 * k - atw - 48 * k, 66 * k, 2.5f * k, SECOND);
        say(cv, txt, t.semi, 30 * k, c.title, w / 2f, 52 * k, WHITE, Paint.Align.CENTER, w - 2 * 300 * k, true);
        float px = 20 * k, py = 100 * k, pw = w - 40 * k, ph = h - 120 * k;
        pitchLines(cv, px, py, pw, ph, 40, false, k);
        for (int side = 1; side >= 0; side--) {
            for (MatchGfx.Who p : c.people) {
                if (p.home != (side == 0)) continue;
                float cx = px + pw * p.x, cy = py + 14 * k + (ph - 28 * k) * p.y;
                int ring = side == 0 ? HOME_LINE : AWAY_LINE;
                head(cv, p.pic, side == 0 ? c.crestA : c.crestB, cx, cy, 22 * k, ring, 3.5f * k, side == 0 ? c.kitA : 0xFF20232B, k);
                numChipOn(cv, t, txt, p.number, cx + 17 * k, cy + 16 * k, 10 * k, ring, NAVY);
            }
        }
    }

    // 14: a shoot-out kick by kick
    private static void shootout(Canvas cv, BroadcastPop.Type t, Paint txt, MatchGfx.Card c, int w, int h, float k) {
        Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        line.setColor(0x32FFFFFF);
        int rounds = Math.max(5, Math.max(c.kicksA.size(), c.kicksB.size() + (c.next == 2 ? 1 : 0)));
        if (c.next == 1) rounds = Math.max(rounds, c.kicksA.size() + 1);
        float step = Math.min(66 * k, (w - 190 * k - 110 * k) / rounds);
        for (int i = 0; i < 2; i++) {
            float ry = 20 * k + i * 76 * k, cy = ry + 34 * k;
            if (i == 1) cv.drawRect(16 * k, ry - 4 * k, w - 16 * k, ry - 2.5f * k, line);
            crestDisc(cv, i == 0 ? c.crestA : c.crestB, 46 * k, cy, 26 * k);
            say(cv, txt, t.bold, 30 * k, i == 0 ? c.codeA : c.codeB, 86 * k, cy + 11 * k, WHITE, Paint.Align.LEFT, 90 * k, true);
            List<Integer> kicks = i == 0 ? c.kicksA : c.kicksB;
            for (int r = 0; r < rounds; r++) {
                float cx = 190 * k + r * step;
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                if (r < kicks.size()) {
                    boolean in = kicks.get(r) == 1;
                    p.setColor(in ? ON_GREEN : OFF_RED);
                    cv.drawCircle(cx, cy, 22 * k, p);
                    if (in) tick(cv, cx, cy, 24 * k, 4 * k);
                    else cross(cv, cx, cy, 24 * k, 4 * k);
                } else if (r == kicks.size() && c.next == i + 1) {
                    p.setColor(0x28FFFFFF);
                    cv.drawCircle(cx, cy, 22 * k, p);
                    cv.drawCircle(cx, cy, 24 * k, stroke(YELLOW, 3 * k));
                    ball(cv, cx, cy, 10 * k, NAVY);
                } else {
                    cv.drawCircle(cx, cy, 22 * k, stroke(0x78FFFFFF, 2.5f * k));
                }
            }
            fill(cv, w - 84 * k, ry + 2 * k, w - 20 * k, ry + 66 * k, 8 * k, 0x4000140A);
            say(cv, txt, t.bold, 44 * k, String.valueOf(MatchGfx.sum(kicks)), w - 52 * k, cy + 17 * k, WHITE, Paint.Align.CENTER, 60 * k, true);
        }
    }

    // ---- the pieces -----------------------------------------------------------------------------------------------------

    /** The white label over the top edge: its right end at x (fromRight) or its left end at x. */
    static void label(Canvas cv, BroadcastPop.Type t, Paint txt, float x, boolean fromRight, String label, String extra, float w, float k) {
        txt.clearShadowLayer();
        String l = label.toUpperCase(Locale.ROOT), e = extra == null || extra.isEmpty() ? "" : "  ·  " + extra.toUpperCase(Locale.ROOT);
        float size = 17 * k, lw = BroadcastPop.wide(txt, t.bold, size, l, 0.12f), ew = BroadcastPop.wide(txt, t.regular, size, e, 0.12f);
        float tabW = Math.min(w - 4 * k, lw + ew + 28 * k), tabH = (BroadcastPop.SUB_LIFT - 4) * k;
        float left = fromRight ? x - 2 * k - tabW : x + 2 * k;
        Paint tab = new Paint(Paint.ANTI_ALIAS_FLAG);
        tab.setColor(WHITE);
        Path tp = new Path();
        tp.addRoundRect(new RectF(left, -tabH, left + tabW, 0), new float[]{4 * k, 4 * k, 4 * k, 4 * k, 0, 0, 0, 0}, Path.Direction.CW);
        cv.drawPath(tp, tab);
        float lx = left + 14 * k, base = -tabH / 2f + size * 0.36f;
        BroadcastPop.sayWide(cv, txt, t.bold, size, l, lx, base, NAVY, tabW - 28 * k, 0.12f);
        if (!e.isEmpty() && lw + ew + 28 * k <= tabW + 0.5f) BroadcastPop.sayWide(cv, txt, t.regular, size, e, lx + lw, base, GREY, ew, 0.12f);
    }

    /** Words, shrunk to fit then cut (BroadcastPop.say), with the soft text shadow or without. */
    static void say(Canvas cv, Paint txt, Typeface tf, float size, String s, float x, float y, int colour, Paint.Align a, float max, boolean shadow) {
        if (shadow) txt.setShadowLayer(4 * size / 30f, 2 * size / 30f, 3 * size / 30f, TEXT_SHADOW);
        else txt.clearShadowLayer();
        BroadcastPop.say(cv, txt, tf, size, s, x, y, colour, a, max);
        txt.clearShadowLayer();
    }

    /** Small capitals spaced out (0.12 em), no shadow. */
    private static void tracked(Canvas cv, BroadcastPop.Type t, Paint txt, float size, String s, float x, float y, int colour, Paint.Align a, float max) {
        tracked(cv, t, txt, size, s, x, y, colour, a, max, 0.12f, false);
    }

    private static void tracked(Canvas cv, BroadcastPop.Type t, Paint txt, float size, String s, float x, float y, int colour, Paint.Align a, float max,
                                float spacing, boolean shadow) {
        txt.setLetterSpacing(spacing);
        say(cv, txt, t.bold, size, s, x, y, colour, a, max, shadow);
        txt.setLetterSpacing(0f);
    }

    private static float tw(Paint p, Typeface tf, float size, String s) {
        return BroadcastPop.width(p, tf, size, s);
    }

    private static float wide(Paint p, Typeface tf, float size, String s, float spacing) {
        return BroadcastPop.wide(p, tf, size, s, spacing);
    }

    private static int num(String s) {
        try {
            return Integer.parseInt(s == null ? "" : s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void fill(Canvas cv, float l, float t, float r, float b, float rad, int colour) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        cv.drawRoundRect(new RectF(l, t, r, b), rad, rad, p);
    }

    private static Paint stroke(int colour, float width) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(colour);
        return p;
    }

    /** A darker shade over part of the body, its top corners or its bottom corners rounded. */
    private static void shadeBox(Canvas cv, float x, float y, float w, float h, float rad, boolean top, boolean bottom, int colour) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        Path path = new Path();
        float a = top ? rad : 0, b = bottom ? rad : 0;
        path.addRoundRect(new RectF(x, y, x + w, y + h), new float[]{a, a, a, a, b, b, b, b}, Path.Direction.CW);
        cv.drawPath(path, p);
    }

    /** A white chip with a formation in navy, its left edge at x (its right edge at x when fromRight). */
    private static void chip(Canvas cv, BroadcastPop.Type t, Paint txt, String s, float x, float top, float size, float h, float k, boolean fromRight) {
        if (s == null || s.isEmpty()) return;
        float w = tw(txt, t.bold, size, s) + 22 * k;
        float l = fromRight ? x - w : x;
        fill(cv, l, top, l + w, top + h, 6 * k, WHITE);
        say(cv, txt, t.bold, size, s, l + 11 * k, top + h / 2f + size * 0.36f, NAVY, Paint.Align.LEFT, w, false);
    }

    private static void pill(Canvas cv, BroadcastPop.Type t, Paint txt, String s, boolean red, float x, float top, float k) {
        float w = wide(txt, t.bold, 15 * k, s, 0.1f) + 22 * k;
        fill(cv, x, top, x + w, top + 30 * k, 15 * k, red ? OFF_RED : CHIP_GREY);
        tracked(cv, t, txt, 15 * k, s, x + 11 * k, top + 21 * k, WHITE, Paint.Align.LEFT, w, 0.1f, false);
    }

    /** A shirt number on a small white disc. */
    private static void numChip(Canvas cv, BroadcastPop.Type t, Paint txt, String n, float cx, float cy, float r) {
        numChipOn(cv, t, txt, n, cx, cy, r, WHITE, NAVY);
    }

    private static void numChipOn(Canvas cv, BroadcastPop.Type t, Paint txt, String n, float cx, float cy, float r, int ground, int ink) {
        if (n == null || n.isEmpty()) return;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(ground);
        cv.drawCircle(cx, cy, r, p);
        say(cv, txt, t.bold, r * 1.15f, n, cx, cy + r * 0.42f, ink, Paint.Align.CENTER, r * 1.9f, false);
    }

    /** A white disc with a soft shadow. */
    private static void whiteDisc(Canvas cv, float cx, float cy, float r, float k) {
        Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
        d.setColor(0x50000014);
        d.setMaskFilter(new BlurMaskFilter(Math.max(1f, 5 * k), BlurMaskFilter.Blur.NORMAL));
        cv.drawCircle(cx, cy + 3 * k, r, d);
        d.setMaskFilter(null);
        d.setColor(WHITE);
        cv.drawCircle(cx, cy, r, d);
    }

    /** A crest on a white disc (BroadcastPop's), with a soft shadow; the disc alone without a crest. */
    private static void crestDisc(Canvas cv, Bitmap crest, float cx, float cy, float r) {
        Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
        d.setColor(0x5A000014);
        d.setMaskFilter(new BlurMaskFilter(Math.max(1f, r * 0.2f), BlurMaskFilter.Blur.NORMAL));
        cv.drawCircle(cx, cy + r * 0.08f, r, d);
        BroadcastPop.disc(cv, crest, cx, cy, r);
    }

    /**
     * A player's head on a disc of his kit's colour, ringed: his photo filling it from the top; without one his club's
     * crest on a white disc; without that a plain figure. Never a broken picture.
     */
    static void head(Canvas cv, Bitmap pic, Bitmap crest, float cx, float cy, float r, int ring, float ringW, int ground, float k) {
        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setColor(0x5A000014);
        sh.setMaskFilter(new BlurMaskFilter(Math.max(1f, 4 * k), BlurMaskFilter.Blur.NORMAL));
        cv.drawCircle(cx, cy + 2 * k, r, sh);
        if (BroadcastPop.usable(pic)) {
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setShader(new LinearGradient(0, cy - r, 0, cy + r, BoardColours.mix(ground | 0xFF000000, WHITE, 0.18f),
                    BoardColours.mix(ground | 0xFF000000, 0xFF000000, 0.3f), Shader.TileMode.CLAMP));
            cv.drawCircle(cx, cy, r, g);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            BitmapShader bs = new BitmapShader(pic, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix m = new Matrix();
            boolean cut = BroadcastPop.cutOut(pic);
            // a cut-out's head is in its top half: shown big from its top; a square photo fills the disc
            float sc = cut ? 2 * r * 1.7f / pic.getWidth() : Math.max(2 * r / pic.getWidth(), 2 * r / pic.getHeight());
            float iw = pic.getWidth() * sc;
            m.setScale(sc, sc);
            m.postTranslate(cx - iw / 2f, cut ? cy - r - 0.04f * pic.getHeight() * sc : cy - r);
            bs.setLocalMatrix(m);
            p.setShader(bs);
            cv.drawCircle(cx, cy, r, p);
        } else if (BroadcastPop.usable(crest)) {
            BroadcastPop.disc(cv, crest, cx, cy, r);
        } else {
            Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
            g.setColor(BoardColours.mix(ground | 0xFF000000, 0xFF000000, 0.15f));
            cv.drawCircle(cx, cy, r, g);
            int save = cv.save();
            Path clip = new Path();
            clip.addCircle(cx, cy, r, Path.Direction.CW);
            cv.clipPath(clip);
            figure(cv, cx, cy + r, 2 * r, 2 * r, 0x5AFFFFFF);
            cv.restoreToCount(save);
        }
        if (ringW > 0) cv.drawCircle(cx, cy, r, stroke(ring, ringW));
    }

    /** A plain figure (head and shoulders) standing on (cx, foot), about w wide and h tall. */
    static void figure(Canvas cv, float cx, float foot, float w, float h, int colour) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(colour);
        float top = foot - h;
        cv.drawCircle(cx, top + h * 0.36f, h * 0.17f, p);
        cv.drawRoundRect(new RectF(cx - w * 0.36f, top + h * 0.6f, cx + w * 0.36f, foot + h * 0.2f), h * 0.2f, h * 0.2f, p);
    }

    /** The pitch's markings, faint: across (home attacking right) or up (attacking up). */
    private static void pitchLines(Canvas cv, float x, float y, float w, float h, int alpha, boolean vertical, float k) {
        Paint p = stroke((alpha << 24) | 0xFFFFFF, Math.max(1f, 2 * k));
        p.setStrokeCap(Paint.Cap.BUTT);
        cv.drawRect(x, y, x + w, y + h, p);
        if (!vertical) {
            cv.drawLine(x + w / 2f, y, x + w / 2f, y + h, p);
            cv.drawCircle(x + w / 2f, y + h / 2f, h * 0.14f, p);
            for (int side = 0; side < 2; side++) {
                float sx = side == 0 ? x : x + w, d = side == 0 ? 1 : -1;
                float bw = w * 0.15f, bh = h * 0.58f, sw = w * 0.055f, shh = h * 0.28f;
                cv.drawRect(Math.min(sx, sx + d * bw), y + (h - bh) / 2f, Math.max(sx, sx + d * bw), y + (h + bh) / 2f, p);
                cv.drawRect(Math.min(sx, sx + d * sw), y + (h - shh) / 2f, Math.max(sx, sx + d * sw), y + (h + shh) / 2f, p);
            }
        } else {
            cv.drawLine(x, y + h / 2f, x + w, y + h / 2f, p);
            cv.drawCircle(x + w / 2f, y + h / 2f, w * 0.14f, p);
            for (int side = 0; side < 2; side++) {
                float sy = side == 0 ? y : y + h, d = side == 0 ? 1 : -1;
                float bw = w * 0.58f, bh = h * 0.15f;
                cv.drawRect(x + (w - bw) / 2f, Math.min(sy, sy + d * bh), x + (w + bw) / 2f, Math.max(sy, sy + d * bh), p);
            }
        }
    }

    private static void tick(Canvas cv, float cx, float cy, float s, float width) {
        Paint p = stroke(WHITE, width);
        p.setStrokeJoin(Paint.Join.ROUND);
        Path path = new Path();
        path.moveTo(cx - s * 0.32f, cy + s * 0.02f);
        path.lineTo(cx - s * 0.08f, cy + s * 0.26f);
        path.lineTo(cx + s * 0.34f, cy - s * 0.24f);
        cv.drawPath(path, p);
    }

    private static void cross(Canvas cv, float cx, float cy, float s, float width) {
        Paint p = stroke(WHITE, width);
        cv.drawLine(cx - s * 0.26f, cy - s * 0.26f, cx + s * 0.26f, cy + s * 0.26f, p);
        cv.drawLine(cx - s * 0.26f, cy + s * 0.26f, cx + s * 0.26f, cy - s * 0.26f, p);
    }

    /** A football: a white disc with its dark patches. */
    private static void ball(Canvas cv, float cx, float cy, float r, int ink) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(WHITE);
        cv.drawCircle(cx, cy, r, p);
        p.setColor(ink);
        Path pent = new Path();
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            float px = cx + r * 0.42f * (float) Math.cos(a), py = cy + r * 0.42f * (float) Math.sin(a);
            if (i == 0) pent.moveTo(px, py);
            else pent.lineTo(px, py);
        }
        pent.close();
        cv.drawPath(pent, p);
        int save = cv.save();
        Path clip = new Path();
        clip.addCircle(cx, cy, r, Path.Direction.CW);
        cv.clipPath(clip);
        for (int i = 0; i < 5; i++) {
            double a = -Math.PI / 2 + i * 2 * Math.PI / 5;
            cv.drawCircle(cx + r * 0.98f * (float) Math.cos(a), cy + r * 0.98f * (float) Math.sin(a), r * 0.22f, p);
        }
        cv.restoreToCount(save);
        cv.drawCircle(cx, cy, r + 0.5f, stroke(ink, 1f));
    }

    /** A plain football shirt, s tall, in its body's colour with its sleeves and collar in the second. */
    private static void shirt(Canvas cv, float cx, float cy, float s, int body, int second) {
        float w = s;
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        float[][] pts = {{-0.22f, -0.5f}, {-0.5f, -0.36f}, {-0.62f, -0.08f}, {-0.44f, 0f}, {-0.36f, -0.12f}, {-0.36f, 0.5f},
                {0.36f, 0.5f}, {0.36f, -0.12f}, {0.44f, 0f}, {0.62f, -0.08f}, {0.5f, -0.36f}, {0.22f, -0.5f}};
        Path path = new Path();
        for (int i = 0; i < pts.length; i++) {
            float x = cx + pts[i][0] * w, y = cy + pts[i][1] * s;
            if (i == 0) path.moveTo(x, y);
            else path.lineTo(x, y);
        }
        path.close();
        p.setColor(body | 0xFF000000);
        cv.drawPath(path, p);
        p.setColor(second | 0xFF000000);
        for (int side = -1; side <= 1; side += 2) {
            Path sl = new Path();
            sl.moveTo(cx + side * w * 0.5f, cy - s * 0.36f);
            sl.lineTo(cx + side * w * 0.62f, cy - s * 0.08f);
            sl.lineTo(cx + side * w * 0.44f, cy);
            sl.lineTo(cx + side * w * 0.38f, cy - s * 0.1f);
            sl.lineTo(cx + side * w * 0.46f, cy - s * 0.3f);
            sl.close();
            cv.drawPath(sl, p);
        }
        Path collar = new Path();
        collar.moveTo(cx - w * 0.22f, cy - s * 0.5f);
        collar.lineTo(cx, cy - s * 0.32f);
        collar.lineTo(cx + w * 0.22f, cy - s * 0.5f);
        collar.lineTo(cx + w * 0.14f, cy - s * 0.5f);
        collar.lineTo(cx, cy - s * 0.4f);
        collar.lineTo(cx - w * 0.14f, cy - s * 0.5f);
        collar.close();
        cv.drawPath(collar, p);
        // a light shirt keeps its edge on the pale tile
        cv.drawPath(path, stroke(0x40000000, Math.max(1f, s * 0.03f)));
    }
}
