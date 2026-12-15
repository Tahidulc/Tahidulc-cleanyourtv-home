package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;

/**
 * Cards and bans' tab by the board (Bans; the approved mock-ups 04 and 04-b), the same on Homefield TV and the phone, in
 * the board's look: a player's (a yellow header "ONE FROM A BAN · NEXT YELLOW = 1 GAME", a red one "BANNED NEXT GAME"
 * when he is booked into it; his photo, name, club and number, his yellows this season and a card for each, the next one
 * still to come), or a side's (its crest on its colour, "Harbourside:" with a card for each yellow, "3 yellows" and a red
 * RED-CARD RISK chip). Its size from its height (widthFor); nothing measured while drawing.
 */
public final class BanTab extends ExtrasView {
    /** A player's tab is this many times as high as a side's. */
    public static final float PLAYER_TALL = 1.8f;
    /** The most cards it draws in a row. */
    static final int MOST_CARDS = 5;

    /** What it shows: the tab, and its side's club, colour, crest; the player's photo. */
    public static final class Data {
        public Bans.Tab tab;
        public String club = "";
        public int colour = 0xFF3A3F55;
        public Bitmap crest, photo;
    }

    private Data data = new Data();
    private PreStrip.Look look = new PreStrip.Look();
    private boolean light;

    public BanTab(Context c) {
        super(c);
    }

    public void set(Data d) {
        data = d == null ? new Data() : d;
        invalidate();
    }

    public Data data() {
        return data;
    }

    public void photo(Bitmap b) {
        data.photo = b;
        invalidate();
    }

    /** The board's look; light: a white body (the Sky boards'). */
    public void look(PreStrip.Look l, boolean light) {
        if (l == null || l.equals(look) && light == this.light) return;
        look = l;
        this.light = light;
        invalidate();
    }

    private boolean team() {
        return data.tab != null && data.tab.kind == Bans.TEAM;
    }

    /** Its height for a side's tab line high (a player's is PLAYER_TALL times it). */
    public int tallFor(int line) {
        return team() ? line : Math.round(line * PLAYER_TALL);
    }

    /** The width it wants at hh high. */
    public int widthFor(int hh) {
        Bans.Tab t = data.tab;
        if (t == null) return 0;
        float u = Math.max(8f, hh);
        if (t.kind == Bans.TEAM) {
            float cw = u * 0.3f, cards = Math.min(MOST_CARDS, t.teamYellows) * (cw + u * 0.1f);
            float chip = ExtrasInk.width(ink.heavy, "RED-CARD RISK", u * 0.24f, 0.08f) + u * 0.72f;
            return Math.round(u * 1.15f + u * 0.28f + ExtrasInk.width(ink.heavy, club(), u * 0.36f, 0f) + u * 0.25f + cards
                    + u * 0.18f + ExtrasInk.width(ink.semi, yellowsWords(t.teamYellows), u * 0.32f, 0f) + u * 0.3f + chip + u * 0.2f);
        }
        float head = u * 0.36f, body = u - head;
        float words = Math.max(ExtrasInk.width(ink.heavy, t.player, body * 0.34f, 0f) + body * 0.12f
                + ExtrasInk.width(ink.semi, clubLine(), body * 0.2f, 0f), ExtrasInk.width(ink.semi, Bans.seasonWords(t.kind, t.yellows), body * 0.24f, 0f));
        float cards = Math.min(MOST_CARDS, Math.max(1, t.kind == Bans.ONE_FROM ? t.yellows + 1 : t.yellows)) * body * 0.34f;
        float headWords = head * 0.6f + ExtrasInk.width(ink.heavy, Bans.head(t.kind), head * 0.46f, 0.12f) + head * 0.6f
                + ExtrasInk.width(ink.bold, Bans.far(t.kind), head * 0.36f, 0.08f) + head * 0.4f;
        return Math.round(Math.max(headWords, body * 0.2f + body * 0.8f + body * 0.24f + words + body * 0.3f + cards + body * 0.2f));
    }

    private String club() {
        return (data.club == null || data.club.isEmpty() ? "" : data.club) + ":";
    }

    private String clubLine() {
        Bans.Tab t = data.tab;
        String n = t == null || t.number.isEmpty() ? "" : "No. " + t.number;
        String c = data.club == null ? "" : data.club;
        return c.isEmpty() ? n : n.isEmpty() ? c : c + " · " + n;
    }

    private static String yellowsWords(int n) {
        return n + (n == 1 ? " yellow" : " yellows");
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        Bans.Tab t = data.tab;
        if (w <= 0 || hh <= 0 || t == null) return;
        if (t.kind == Bans.TEAM) team(c, t, w, hh);
        else player(c, t, w, hh);
    }

    private void player(Canvas c, Bans.Tab t, int w, int hh) {
        float u = hh, head = u * 0.36f, body = u - head, rad = u * 0.08f;
        boolean banned = t.kind == Bans.BANNED;
        int headGround = banned ? ExtrasInk.RED : ExtrasInk.YELLOW, headInk = banned ? ExtrasInk.WHITE : ExtrasInk.OBSIDIAN;
        int ground = light ? ExtrasInk.WHITE : 0xFF000000 | look.ground, inkC = light ? ExtrasInk.OBSIDIAN : look.ink,
                dim = light ? ExtrasInk.SKY_DIM : look.dim;
        ink.fill.setShader(null);
        ink.fill.setColor(0x38000000);
        ink.r.set(u * 0.02f, u * 0.04f, w, hh);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        ink.fill.setColor(ground);
        ink.r.set(0, 0, w - u * 0.02f, hh - u * 0.03f);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        // the header: its colour on the top corners only
        int saved = c.save();
        c.clipRect(0, 0, w, head);
        ink.fill.setColor(headGround);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        c.restoreToCount(saved);
        float x = head * 0.36f, cy = head / 2f;
        ink.card(c, x + head * 0.17f, cy, head * 0.34f, headInk, !banned);
        x += head * 0.62f;
        ink.words(c, ink.heavy, Bans.head(t.kind), x, cy, head * 0.46f, 0.12f, 0f, headInk, -1);
        ink.words(c, ink.bold, Bans.far(t.kind), w - u * 0.02f - head * 0.4f, cy, head * 0.36f, 0.08f, 0f, headInk, 1);
        // the body: his photo, his name, club and number, his season's yellows; the cards
        float by = head + (body - u * 0.03f) / 2f, fd = body * 0.8f, fx = body * 0.2f;
        ink.face(c, data.photo, data.colour, fx + fd / 2f, by, fd);
        float nx = fx + fd + body * 0.24f;
        int n = Math.min(MOST_CARDS, Math.max(1, banned ? t.yellows : t.yellows + 1));
        float cw = body * 0.24f, cardsW = n * body * 0.34f, room = w - nx - cardsW - body * 0.5f;
        float nw = ink.words(c, ink.heavy, t.player, nx, by - body * 0.18f, body * 0.34f, 0f, room * 0.62f, inkC, -1);
        ink.words(c, ink.semi, clubLine(), nx + nw + body * 0.12f, by - body * 0.16f, body * 0.2f, 0f, room - nw - body * 0.12f, dim, -1);
        ink.words(c, ink.semi, Bans.seasonWords(t.kind, t.yellows), nx, by + body * 0.22f, body * 0.24f, 0f, room, inkC, -1);
        float cx = w - u * 0.02f - body * 0.2f - cardsW + body * 0.17f;
        int first = (banned ? t.yellows : t.yellows + 1) - n + 1;
        for (int i = 0; i < n; i++) {
            boolean next = !banned && i == n - 1, last = banned && i == n - 1;
            ink.card(c, cx, by, cw, next ? dim : ExtrasInk.YELLOW, next);
            if (last) {
                ink.stroke.setColor(ExtrasInk.RED);
                ink.stroke.setStrokeWidth(Math.max(1.5f, cw * 0.14f));
                ink.r.set(cx - cw / 2f, by - cw * 0.7f, cx + cw / 2f, by + cw * 0.7f);
                c.drawRoundRect(ink.r, cw * 0.14f, cw * 0.14f, ink.stroke);
            }
            if (next || last) ink.words(c, ink.bold, String.valueOf(first + i), cx, by, cw * 0.62f, 0f, cw, next ? dim : ExtrasInk.OBSIDIAN, 0);
            cx += body * 0.34f;
        }
    }

    private void team(Canvas c, Bans.Tab t, int w, int hh) {
        float u = hh, rad = u * 0.14f, cy = (hh - u * 0.04f) / 2f;
        ink.fill.setShader(null);
        ink.fill.setColor(0x38000000);
        ink.r.set(u * 0.03f, u * 0.06f, w, hh);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        ink.fill.setColor(light ? ExtrasInk.WHITE : 0xFF000000 | look.ground);
        ink.r.set(0, 0, w - u * 0.03f, hh - u * 0.04f);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        int inkC = light ? ExtrasInk.OBSIDIAN : look.ink;
        // its crest on its colour at the near end
        int saved = c.save();
        c.clipRect(0, 0, u * 1.15f, hh);
        ink.fill.setColor(0xFF000000 | data.colour);
        c.drawRoundRect(ink.r, rad, rad, ink.fill);
        c.restoreToCount(saved);
        ink.crest(c, data.crest, data.colour, u * 0.575f, cy, u * 0.66f);
        float x = u * 1.15f + u * 0.28f;
        x += ink.words(c, ink.heavy, club(), x, cy, u * 0.36f, 0f, 0f, inkC, -1) + u * 0.25f;
        float cw = u * 0.3f;
        for (int i = 0; i < Math.min(MOST_CARDS, t.teamYellows); i++) {
            ink.card(c, x + cw / 2f, cy, cw, ExtrasInk.YELLOW, false);
            x += cw + u * 0.1f;
        }
        x += u * 0.08f;
        x += ink.words(c, ink.semi, yellowsWords(t.teamYellows), x, cy, u * 0.32f, 0f, 0f, inkC, -1) + u * 0.3f;
        float chipW = ExtrasInk.width(ink.heavy, "RED-CARD RISK", u * 0.24f, 0.08f) + u * 0.72f;
        ink.fill.setColor(ExtrasInk.RED);
        ink.r.set(x, cy - u * 0.28f, x + chipW, cy + u * 0.28f);
        c.drawRoundRect(ink.r, u * 0.1f, u * 0.1f, ink.fill);
        ink.card(c, x + u * 0.26f, cy, u * 0.2f, ExtrasInk.WHITE, true);
        ink.words(c, ink.heavy, "RED-CARD RISK", x + u * 0.46f, cy, u * 0.24f, 0.08f, 0f, ExtrasInk.WHITE, -1);
    }
}
