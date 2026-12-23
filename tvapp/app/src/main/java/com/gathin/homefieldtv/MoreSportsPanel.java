package com.gathin.homefieldtv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;

import com.gathin.broadcast.OkKey;
import com.gathin.broadcast.OtherSports;
import com.gathin.homefieldtv.engine.Exec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Sports page's "More sports", drawn for the hub (SportsScreen): the list of what can be turned on (OtherSports.ALL
 * under each sport's name, a switch on each row, a card beside it saying what the row the remote is on shows and where),
 * and another sport's table under Tables (a league's standings, a tour's rankings, a leaderboard, a calendar: the
 * competition's logo and name over its columns, each row a crest or a flag, the remote's row lifted and kept in sight).
 * Everything is laid out when the list or the table changes, never each frame; the pictures are the page's (Pics).
 */
final class MoreSportsPanel {
    /** The list: where it sits and its rows (design px, the hub's own list's). */
    static final float LIST_X = 90f, LIST_W = 960f, TOP = 248f, ROW = 66f, GAP = 8f, HEAD = 35.4f, HEAD_GAP = 8f;
    static final float CARD_X = 1090f, CARD_W = 740f, CARD_H = 470f;
    /** A table: its panel, its head (logo and name), its columns' heads, a row, a group's heading. */
    static final float TABLE_X = 450f, TABLE_W = 1380f, T_HEAD = 84f, T_COLS = 40f, T_ROW = 50f, T_GROUP = 46f, T_FOOT = 18f, BOTTOM = 1066f;

    private final Runnable redraw;
    private final float[] rowY = new float[OtherSports.ALL.length];
    /** Each sport's heading: {its place from the list's top, its first row}. */
    private final List<float[]> heads = new ArrayList<>();
    private final Lift07 lift = new Lift07(), tableLift = new Lift07();
    private final Glide scroll = new Glide(Look07.SCROLL_MS), tableScroll = new Glide(Look07.SCROLL_MS);
    private final RectF r = new RectF(), box = new RectF();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final TextPaint headP = Type.label(17f, Look07.L3), nameP = Type.paint(26f, Type.SEMIBOLD, Look07.L1),
            showsP = Type.paint(19f, Type.MEDIUM, Look07.L3), switchP = Type.paint(18f, Type.BOLD, Look07.L1),
            markP = Type.paint(19f, Type.BOLD, Look07.L2), sportP = Type.label(17f, Look07.L3),
            bigP = Type.paint(40f, Type.BOLD, Look07.L1), bodyP = Type.paint(22f, Type.MEDIUM, Look07.L2),
            hintP = Type.paint(21f, Type.MEDIUM, Look07.L3), stateP = Type.paint(22f, Type.BOLD, Look07.L1),
            titleP = Type.paint(30f, Type.BOLD, Look07.L1), noteP = Type.paint(20f, Type.MEDIUM, Look07.L3),
            colP = Type.label(16f, Look07.L3), rankP = Type.paint(21f, Type.SEMIBOLD, Look07.L2),
            teamP = Type.paint(23f, Type.MEDIUM, Look07.L1), cellP = Type.paint(22f, Type.MEDIUM, Look07.L2),
            lastP = Type.paint(22f, Type.BOLD, Look07.L1), groupP = Type.label(16f, Look07.L3);
    /** The card's words for the row it was last drawn for. */
    private OtherSports.Entry cardFor;
    private boolean cardOn;
    private final List<String> cardLines = new ArrayList<>();
    /** The table laid out last: each row's place from the first row's top, each group's heading, the columns' widths. */
    private OtherSports.Table laid;
    private float[] rowAt = new float[0];
    private final List<float[]> groups = new ArrayList<>();
    private final List<String> groupWords = new ArrayList<>();
    private float tableH, colW;
    private int strong;
    private String[] names = new String[0];
    private String title = "", note = "";
    /** Previews and tests: pictures drawn in place of the ones read (by their address). */
    final Map<String, Bitmap> preview = new java.util.HashMap<>();

    MoreSportsPanel(Runnable redraw) {
        this.redraw = redraw;
        line.setStyle(Paint.Style.STROKE);
        float y = 0f;
        String last = "";
        for (int i = 0; i < OtherSports.ALL.length; i++) {
            String s = OtherSports.ALL[i].sport;
            if (!s.equals(last)) {
                if (!last.isEmpty()) y += HEAD_GAP;
                heads.add(new float[]{y, i});
                y += HEAD;
                last = s;
            }
            rowY[i] = y;
            y += ROW + GAP;
        }
    }

    private static float x(float d) {
        return Ui.f(d);
    }

    private Bitmap pic(String url, float size) {
        if (url == null || url.isEmpty()) return null;
        Bitmap drawn = preview.get(url);
        if (drawn != null) return drawn;
        // the tests never ask the network for a picture
        if (Exec.inline && !url.startsWith("file:")) return null;
        int px = Math.max(1, Math.round(x(size)));
        return Pics.get(url, px, px, Pics.FIT, redraw);
    }

    /** A picture drawn whole inside a size-square slot with its middle at cx, cy. */
    private void image(Canvas c, String url, float cx, float cy, float size, int alpha) {
        logo(c, pic(url, size), cx, cy, size, alpha);
    }

    /**
     * A logo or a crest drawn whole in a size-square slot round cx, cy (design px). One too dark to read on the page's dark
     * glass (a navy wordmark, a black crest) stands on a light tile of its own, a little smaller. Nothing for no picture.
     */
    void logo(Canvas c, Bitmap b, float cx, float cy, float size, int alpha) {
        if (b == null || b.isRecycled() || b.getWidth() < 1 || b.getHeight() < 1) return;
        float side = x(size);
        if (dark(b)) {
            r.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f);
            fill.setColor(0xFFF4F4F6);
            fill.setAlpha(alpha);
            c.drawRoundRect(r, side * 0.24f, side * 0.24f, fill);
            side *= 0.8f;
        }
        float s = side / Math.max(b.getWidth(), b.getHeight()), bw = b.getWidth() * s, bh = b.getHeight() * s;
        r.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f);
        bmp.setAlpha(alpha);
        c.drawBitmap(b, null, r, bmp);
    }

    /**
     * Pure: whether a picture's pixels (alpha in the top byte) are too dark to read on dark glass: what is not see-through
     * is dark on the whole, by its brightest channel (a red or a green logo is not dark) and by its lightness.
     */
    static boolean dark(int[] px) {
        long value = 0, luma = 0;
        int n = 0;
        for (int p : px) {
            if ((p >>> 24) < 96) continue;
            int rr = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
            value += Math.max(rr, Math.max(g, b));
            luma += (rr * 54 + g * 183 + b * 19) >> 8;
            n++;
        }
        return n > 0 && value / n < 150 && luma / n < 70;
    }

    /** Whether a picture is dark (above), looked at once: a small copy of it read, then let go. */
    private boolean dark(Bitmap b) {
        Boolean d = darkness.get(b);
        if (d == null) {
            try {
                Bitmap small = Bitmap.createScaledBitmap(b, PROBE, PROBE, true);
                small.getPixels(probe, 0, PROBE, 0, 0, PROBE, PROBE);
                if (small != b) small.recycle();
                d = dark(probe);
            } catch (RuntimeException e) {
                d = false;
            }
            darkness.put(b, d);
        }
        return d;
    }

    private static final int PROBE = 24;
    private final int[] probe = new int[PROBE * PROBE];
    private final java.util.WeakHashMap<Bitmap, Boolean> darkness = new java.util.WeakHashMap<>();

    // ---- what can be turned on ---------------------------------------------------------------------------------------------

    /**
     * The list of sports with their switches, the remote on row focus (lit: not up on the tab bar), and the card for that
     * row. True while anything is moving.
     */
    boolean chooser(Canvas c, int focus, boolean lit, Set<String> on, int height) {
        OtherSports.Entry[] all = OtherSports.ALL;
        int at = Math.max(0, Math.min(all.length - 1, focus));
        boolean moving = lift.step(lit ? all[at] : null);
        scroll.to(Math.max(0f, rowY[at] - 330f));
        moving |= scroll.step();
        float top = TOP - scroll.value();
        c.save();
        c.clipRect(0, x(TOP - 18f), x(LIST_X + LIST_W + 30f), height);
        for (float[] hd : heads) {
            float y = top + hd[0];
            if (y > 1090f || y < TOP - 60f) continue;
            OkKey.text(c, all[(int) hd[1]].sport.toUpperCase(Locale.UK), x(LIST_X + 10f), Type.centred(headP, x(y + 6f + 9.7f)), headP);
        }
        int lifted = -1;
        for (int i = 0; i < all.length; i++) {
            float y = top + rowY[i];
            if (y > 1090f || y < TOP - ROW - 20f) continue;
            if (all[i] == lift.on()) {
                lifted = i;
                continue;
            }
            row(c, all[i], y, on.contains(all[i].key));
        }
        // the lifted row last, over its neighbours
        if (lifted >= 0) row(c, all[lifted], top + rowY[lifted], on.contains(all[lifted].key));
        c.restore();
        card(c, all[at], on.contains(all[at].key), on.size());
        return moving;
    }

    private void row(Canvas c, OtherSports.Entry e, float y, boolean ticked) {
        float up = lift.of(e), k = Math.max(0f, Math.min(1f, up)), grow = Motion.light() ? 1f : 1f + 0.02f * up;
        float w = x(LIST_W), hh = x(ROW), rad = x(22f), cy = hh / 2f;
        c.save();
        c.translate(x(LIST_X) + w / 2f, x(y) + hh / 2f);
        c.scale(grow, grow);
        c.translate(-w / 2f, -hh / 2f);
        r.set(0, 0, w, hh);
        if (k > 0.01f) Shadows.draw(c, r, rad, Look07.SH_ROW, k);
        fill.setColor(0xFFFFFFFF);
        fill.setAlpha(Math.round(0x12 + (0xF2 - 0x12) * k));
        c.drawRoundRect(r, rad, rad, fill);
        boolean dark = k > 0.5f;
        mark(c, e, x(44f), cy, 36f, dark);
        nameP.setColor(dark ? Look07.INK : Look07.L1);
        OkKey.text(c, e.name, x(78f), Type.centred(nameP, cy), nameP);
        // its switch at the right, what it shows before it
        float sw = x(84f), sh = x(38f), right = w - x(22f);
        r.set(right - sw, cy - sh / 2f, right, cy + sh / 2f);
        if (ticked) {
            fill.setColor(0xFF30D158);
            c.drawRoundRect(r, sh / 2f, sh / 2f, fill);
            switchP.setColor(0xFF062B10);
        } else {
            line.setStrokeWidth(Math.max(1f, x(1.5f)));
            line.setColor(dark ? 0x40000000 : 0x47FFFFFF);
            c.drawRoundRect(r, sh / 2f, sh / 2f, line);
            switchP.setColor(dark ? 0x99000000 : Look07.L3);
        }
        String word = ticked ? "On" : "Off";
        OkKey.text(c, word, r.centerX() - switchP.measureText(word) / 2f, Type.centred(switchP, cy), switchP);
        showsP.setColor(dark ? 0x8C000000 : Look07.L3);
        String shows = e.shows();
        OkKey.text(c, shows, right - sw - x(20f) - showsP.measureText(shows), Type.centred(showsP, cy), showsP);
        c.restore();
    }

    /** An entry's logo in a size-square slot round cx, cy; where it has none, its first letter on a soft square (the app's own mark). */
    private void mark(Canvas c, OtherSports.Entry e, float cx, float cy, float size, boolean dark) {
        Bitmap b = pic(e.logo, size);
        if (b != null && !b.isRecycled()) {
            logo(c, b, cx, cy, size, 255);
            return;
        }
        // (also while its logo is on its way, or cannot be had: never an empty square)
        float half = x(size) / 2f;
        r.set(cx - half, cy - half, cx + half, cy + half);
        fill.setColor(dark ? 0x1F000000 : 0x1FFFFFFF);
        c.drawRoundRect(r, half * 0.36f, half * 0.36f, fill);
        String letter = e.sport.substring(0, 1);
        TextPaint p = size > 60f ? bigP : markP;
        int was = p.getColor();
        p.setColor(dark ? 0xB3000000 : Look07.L2);
        OkKey.text(c, letter, cx - p.measureText(letter) / 2f, Type.centred(p, cy), p);
        p.setColor(was);
    }

    /** Pure: what the card says about an entry: where its games and its table show. */
    static List<String> about(OtherSports.Entry e) {
        List<String> out = new ArrayList<>();
        if (e.hasGames()) out.add("Its fixtures and results join Live, Today, Tomorrow and Yesterday, with the channel showing each game where one of yours has it.");
        if (e.hasTable()) {
            String what = e.table == OtherSports.STANDINGS ? "Its table is" : e.table == OtherSports.RANKINGS || e.table == OtherSports.FIGHTERS ? "The rankings are"
                    : e.table == OtherSports.LEADERBOARD ? "The leaderboard is" : e.table == OtherSports.F1_CALENDAR ? "The calendar is" : "The standings are";
            out.add(what + " under Tables.");
        }
        return out;
    }

    /** Pure: words broken into lines no wider than width (a word longer than a line stays whole). */
    static List<String> wrap(String words, Paint p, float width) {
        List<String> out = new ArrayList<>();
        StringBuilder l = new StringBuilder();
        for (String w : words.split(" ")) {
            if (l.length() > 0 && p.measureText(l + " " + w) > width) {
                out.add(l.toString());
                l.setLength(0);
            }
            if (l.length() > 0) l.append(' ');
            l.append(w);
        }
        if (l.length() > 0) out.add(l.toString());
        return out;
    }

    private void card(Canvas c, OtherSports.Entry e, boolean ticked, int count) {
        if (cardFor != e || cardOn != ticked) {
            cardFor = e;
            cardOn = ticked;
            cardLines.clear();
            for (String s : about(e)) {
                if (!cardLines.isEmpty()) cardLines.add("");
                cardLines.addAll(wrap(s, bodyP, x(CARD_W - 80f)));
            }
        }
        float left = x(CARD_X), top = x(TOP);
        box.set(left, top, left + x(CARD_W), top + x(CARD_H));
        Frost.glass(c, box, x(Look07.R_PANEL), 1f);
        c.save();
        c.translate(left, top);
        mark(c, e, x(40f + 42f), x(40f + 42f), 84f, false);
        OkKey.text(c, e.sport.toUpperCase(Locale.UK), x(148f), Type.centred(sportP, x(62f)), sportP);
        OkKey.text(c, Ui.fit(e.name, bigP, x(CARD_W - 188f)), x(148f), x(112f), bigP);
        float y = 176f;
        for (String s : cardLines) {
            if (s.isEmpty()) {
                y += 12f;
                continue;
            }
            OkKey.text(c, s, x(40f), x(y), bodyP);
            y += 31f;
        }
        // whether it is on, and what OK does
        float cy = x(CARD_H - 96f);
        fill.setColor(ticked ? 0xFF30D158 : 0x52FFFFFF);
        c.drawCircle(x(48f), cy, x(7f), fill);
        String state = ticked ? "On" : "Off";
        OkKey.text(c, state, x(66f), Type.centred(stateP, cy), stateP);
        String all = count == 0 ? "None of these is on yet" : count == 1 ? "1 on" : count + " on";
        OkKey.text(c, all, x(CARD_W - 40f) - noteP.measureText(all), Type.centred(noteP, cy), noteP);
        OkKey.text(c, ticked ? "OK  Turn it off" : "OK  Turn it on", x(40f), Type.centred(hintP, x(CARD_H - 46f)), hintP);
        c.restore();
    }

    // ---- another sport's table ----------------------------------------------------------------------------------------------

    /** How many rows a table has (the remote goes down no further). */
    static int rows(OtherSports.Table t) {
        return t == null ? 0 : t.rows.size();
    }

    private void layout(OtherSports.Entry e, OtherSports.Table t) {
        laid = t;
        groups.clear();
        groupWords.clear();
        int n = t.rows.size();
        rowAt = new float[n];
        names = new String[n];
        float y = 0f;
        String last = "";
        // the columns share what the names leave: narrower when there are many
        colW = t.heads.length >= 6 ? 96f : t.heads.length >= 4 ? 112f : t.heads.length >= 2 ? 150f : 220f;
        float nameW = TABLE_W - 28f - 64f - 50f - 28f - t.heads.length * colW - 20f;
        for (int i = 0; i < n; i++) {
            OtherSports.Row row = t.rows.get(i);
            if (!row.group.isEmpty() && !row.group.equals(last)) {
                groups.add(new float[]{y});
                groupWords.add(row.group.toUpperCase(Locale.UK));
                y += T_GROUP;
                last = row.group;
            }
            rowAt[i] = y;
            names[i] = Ui.fit(row.name, teamP, x(nameW));
            y += T_ROW;
        }
        tableH = y;
        // the column that decides the order in bold: a league's points (its last), a ranking's or a leaderboard's first
        strong = e.table == OtherSports.STANDINGS ? t.heads.length - 1 : 0;
        title = Ui.fit(t.title.isEmpty() ? e.tableName() : t.title, titleP, x(TABLE_W - 28f - 56f - 14f - 420f));
        note = Ui.fit(t.note, noteP, x(380f));
    }

    /**
     * An entry's table on its panel beside the leagues: words while it is read or when it has none, else its rows, the
     * remote's (focus, when lit) lifted and kept in sight. True while anything is moving.
     */
    boolean table(Canvas c, OtherSports.Entry e, OtherSports.Table t, int focus, boolean lit, boolean reading) {
        if (t != null && t != laid) layout(e, t);
        int n = rows(t);
        float bodyRoom = BOTTOM - TOP - T_HEAD - T_COLS - T_FOOT;
        float panelH = n == 0 ? T_HEAD + 96f : T_HEAD + T_COLS + Math.min(bodyRoom, tableH) + T_FOOT;
        float px = x(TABLE_X), py = x(TOP), pw = x(TABLE_W);
        box.set(px, py, px + pw, py + x(panelH));
        Frost.glass(c, box, x(Look07.R_PANEL), 1f);
        // its head: the competition's logo and the table's name, a note at the right (the season, the round, when updated)
        float hy = py + x(T_HEAD / 2f + 4f);
        mark(c, e, px + x(28f + 28f), hy, 56f, false);
        String name = n == 0 || t == null ? e.tableName() : title;
        OkKey.text(c, name, px + x(28f + 56f + 14f), Type.centred(titleP, hy), titleP);
        if (n == 0) {
            String words = reading ? "Reading it…" : t != null && !t.note.isEmpty() ? t.note : "Nothing to show just now";
            OkKey.text(c, words, px + x(28f), py + x(T_HEAD + 44f), bodyP);
            return tableLift.step(null);
        }
        if (!note.isEmpty()) OkKey.text(c, note, px + pw - x(28f) - noteP.measureText(note), Type.centred(noteP, hy), noteP);
        // the columns' heads
        float cy = py + x(T_HEAD + T_COLS / 2f), right = px + pw - x(28f);
        for (int k = 0; k < t.heads.length; k++) {
            String hd = t.heads[k].toUpperCase(Locale.UK);
            float cr = right - x((t.heads.length - 1 - k) * colW);
            OkKey.text(c, hd, cr - colP.measureText(hd) + colP.getLetterSpacing() * colP.getTextSize(), Type.centred(colP, cy), colP);
        }
        line.setStrokeWidth(Math.max(1f, x(1f)));
        line.setColor(0x24FFFFFF);
        c.drawLine(px + x(28f), py + x(T_HEAD + T_COLS), px + pw - x(28f), py + x(T_HEAD + T_COLS), line);
        // the rows, the remote's kept in sight
        int at = Math.max(0, Math.min(n - 1, focus));
        OtherSports.Row onRow = lit ? t.rows.get(at) : null;
        boolean moving = tableLift.step(onRow);
        float most = Math.max(0f, tableH - bodyRoom);
        tableScroll.to(Math.max(0f, Math.min(most, rowAt[at] - bodyRoom / 2f + T_ROW)));
        moving |= tableScroll.step();
        float first = TOP + T_HEAD + T_COLS, room = Math.min(bodyRoom, tableH), y0 = first - tableScroll.value();
        c.save();
        c.clipRect(px, x(first + 1f), px + pw, x(first + room + 4f));
        for (int g = 0; g < groups.size(); g++) {
            float gy = y0 + groups.get(g)[0];
            if (gy < first - T_GROUP || gy > first + room) continue;
            OkKey.text(c, groupWords.get(g), px + x(28f), Type.centred(groupP, x(gy + T_GROUP / 2f + 5f)), groupP);
        }
        for (int i = 0; i < n; i++) {
            float y = y0 + rowAt[i];
            if (y < first - T_ROW || y > first + room) continue;
            tableRow(c, t, i, px, x(y), pw);
        }
        c.restore();
        return moving;
    }

    private void tableRow(Canvas c, OtherSports.Table t, int i, float px, float y, float pw) {
        OtherSports.Row row = t.rows.get(i);
        float k = Math.max(0f, Math.min(1f, tableLift.of(row))), hh = x(T_ROW), cy = y + hh / 2f;
        if (k > 0.01f) {
            r.set(px + x(14f), y + x(2f), px + pw - x(14f), y + hh - x(2f));
            Shadows.draw(c, r, x(14f), Look07.SH_ROW, k);
            fill.setColor(Look07.FOCUS_FILL);
            fill.setAlpha(Math.round(0xF2 * k));
            c.drawRoundRect(r, x(14f), x(14f), fill);
        }
        boolean dark = k > 0.5f;
        int alpha = row.dim && !dark ? 0x80 : 0xFF;
        rankP.setColor(dark ? Look07.INK : Look07.L2);
        rankP.setAlpha(Math.round((dark ? 255 : 0xBD) * alpha / 255f));
        OkKey.text(c, row.rank, px + x(28f + 32f) - rankP.measureText(row.rank) / 2f, Type.centred(rankP, cy), rankP);
        float nx = px + x(28f + 64f);
        if (!row.logo.isEmpty()) {
            image(c, row.logo, nx + x(18f), cy, row.flag ? 30f : 36f, alpha);
            nx += x(50f);
        } else if (anyLogo(t)) {
            // one with no picture among those that have one: its first letter on a soft disc, the names kept in line
            fill.setColor(dark ? 0x1F000000 : 0x1FFFFFFF);
            c.drawCircle(nx + x(18f), cy, x(16f), fill);
            if (!row.name.isEmpty()) {
                String letter = row.name.substring(0, 1).toUpperCase(Locale.UK);
                markP.setColor(dark ? 0xB3000000 : Look07.L2);
                OkKey.text(c, letter, nx + x(18f) - markP.measureText(letter) / 2f, Type.centred(markP, cy), markP);
                markP.setColor(Look07.L2);
            }
            nx += x(50f);
        }
        teamP.setColor(dark ? Look07.INK : Look07.L1);
        teamP.setAlpha(alpha);
        OkKey.text(c, names[i], nx, Type.centred(teamP, cy), teamP);
        float right = px + pw - x(28f);
        for (int col = 0; col < row.cells.length && col < t.heads.length; col++) {
            boolean last = col == strong;
            TextPaint p = last ? lastP : cellP;
            p.setColor(dark ? Look07.INK : last ? Look07.L1 : Look07.L2);
            if (!dark) p.setAlpha(Math.round((last ? 255 : 0xBD) * alpha / 255f));
            String v = row.cells[col];
            float cr = right - x((t.heads.length - 1 - col) * colW);
            OkKey.text(c, v, cr - p.measureText(v), Type.centred(p, cy), p);
        }
    }

    /** Whether any of a table's rows has a picture (the names then stay in line where one has none). */
    private boolean anyLogo(OtherSports.Table t) {
        if (t != logoFor) {
            logoFor = t;
            logoAny = false;
            for (OtherSports.Row row : t.rows) logoAny |= !row.logo.isEmpty();
        }
        return logoAny;
    }

    private OtherSports.Table logoFor;
    private boolean logoAny;
}
