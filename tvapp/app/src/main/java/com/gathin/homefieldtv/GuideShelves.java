package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/**
 * The TV guide as 07's shelves (the approved still 04c), the second Guide style (Settings › Appearance › TV guide):
 * "Live Guide" and what it shows ("Tonight · All channels · Wednesday 18 November") with the lists as glass pills at
 * the right; then a shelf a channel, the remote's at the top: its label, the logo alone on its cell (ChannelLook: its
 * logo's deep colour, the amber star of a favourite small in its corner; no number, disc or name); its evening as
 * 07's cards (Card07: 400 x 225, the picture filling it round its faces), what's on now first with LIVE and how far
 * through, the later ones with their times (a bell for a reminder), each card's title and times under it; the card the
 * remote is on lifted and tilted, the shelves under it darker; at the foot a frosted sheet with the programme the remote is on: the channel, its title,
 * its times and chips, what OK does (Watch Live, Remind Me), and what it is about.
 *
 * <p>It draws the grid's own state (GuideGrid: its channels, the remote's channel and its time), so every key does
 * what it does in the grid: Up and Down a channel (Up from the first: the tab bar), Left and Right a programme (Left
 * from what's on now: the groups), OK, OK held, the channel keys, the numbers. Nothing is made a frame: the words are
 * kept (TextFit, the grid's Lines), the pictures' addresses looked up once (the grid's Art), the pictures read without
 * a new key (Pics); they are asked for only once the remote rests.
 */
final class GuideShelves extends View {
    interface Host {
        /** The channel playing (its ▶), or null. */
        Channel playing();

        /** The lists' names as pills, and which is on screen. */
        List<String> pills();

        int pillOn();

        /** What the list on screen is called ("All channels"). */
        String listName();
    }

    /** Where things go (design px, the still's .gd-*). */
    static final float SHELVES_Y = 262f, SHELF = 330f, LABEL_X = 90f, LABEL_W = 160f, CARD_X = 300f, CARD_W = 400f,
            CARD_H = 225f, CARD_GAP = 40f, SHEET_Y = 746f, SHEET_X = 48f;
    static final int CARDS = 5;

    private final Library lib;
    private final GuideGrid grid;
    private Host host;
    private final Card07 cards = new Card07(Look07.R_CARD);
    private final Card07.Marks marks = new Card07.Marks();
    private final Frost sheet = new Frost(Look07.MAT);
    private final GuideGrid.Art art = new GuideGrid.Art();
    private final GuideGrid.Lines lines = new GuideGrid.Lines();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), dark = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint titleP = Type.paint(Type.H2, Type.BOLD, Look07.L1), subP = Type.paint(Type.SUB, Type.MEDIUM, Look07.L2);
    private final TextPaint kickP = Type.paint(21f, Type.SEMIBOLD, Look07.L2), bigP = Type.paint(54f, Type.BOLD, Look07.L1);
    private final TextPaint metaP = Type.clock(22f, Type.MEDIUM, Look07.L2), descP = Type.paint(23f, Type.REGULAR, Look07.L2);
    private final TextPaint progP = Type.clock(20f, Type.MEDIUM, Look07.L2);
    private final TextFit bigs = new TextFit(bigP, 32), kicks = new TextFit(kickP, 32), metas = new TextFit(metaP, 32);
    private final RectF r = new RectF(), o = new RectF();
    private final Runnable redraw = this::invalidate;
    private final Runnable artKnown = () -> {
        art.generation++;
        invalidate();
    };
    /** Where the shelves are drawn (rows, gliding to the remote's), and the remote's shelf's cards (cards, gliding). */
    private final Glide down = new Glide(420, SHELF), along = new Glide(300, CARD_W + CARD_GAP);
    private Channel lastFocus;
    /** The card lifted (its shelf's channel's place and its programme's start) and the one settling. */
    private int liftRow = -1, wasRow = -1;
    private long liftAt = Long.MIN_VALUE, wasAt = Long.MIN_VALUE;
    private Glide up = spring(), settle = spring();
    private String headKey = "", headSub = "", sheetKey = "", sheetKick = "", sheetMeta = "", sheetMain = "", sheetQuality = "";
    private int sheetIcon;
    private StaticLayout descL;
    /** What's left of the programmes on now, kept by programme and minute (a few at a time: nothing made a frame). */
    private final String[] liveFor = new String[8];
    private final long[] liveMinute = new long[8];
    private final Guide.Schedule[] liveSched = new Guide.Schedule[8];
    private final int[] liveIndex = new int[8];
    private int liveNext;

    GuideShelves(Context c, Library lib, GuideGrid grid) {
        super(c);
        this.lib = lib;
        this.grid = grid;
        dark.setColor(0x80000000);
        Shadows.prepare(Look07.SH_CARD, Look07.R_CARD);
        Shadows.prepare(Look07.SH_CARD_UP, Look07.R_CARD);
        Shadows.prepare(Look07.SH_PANEL, Look07.R_SHEET);
    }

    void setHost(Host h) {
        host = h;
    }

    private static Glide spring() {
        Glide g = new Glide(Look07.LIFT_MS, 100f).springy(Look07.BOUNCE, Look07.BOUNCE_KICK);
        g.jump(0f);
        return g;
    }

    /** The programme on now on a channel (else the next one), the first card of its shelf; -1 for none. */
    private static int first(Guide.Schedule s, long now) {
        if (s == null || s.start.length == 0) return -1;
        int i = s.at(now);
        return i >= 0 ? i : s.after(now);
    }

    /** The remote's card's place along its shelf (0 the first), or -1. */
    private int focusCard() {
        Channel ch = grid.channel();
        Guide.Schedule s = ch == null ? null : lib.schedule(ch.key);
        int i0 = first(s, System.currentTimeMillis()), i = s == null ? -1 : s.at(grid.cursor());
        if (i0 < 0) return -1;
        if (i < 0) i = s.after(grid.cursor());
        return i < 0 ? -1 : Math.max(0, i - i0);
    }

    // ---- what GuideScreen asks ----------------------------------------------------------------------------------------

    /** The remote has rested: the pictures of the cards on screen asked for (Sky's guide, through ProgrammePictures). */
    void askPictures() {
        if (Exec.inline || grid.count() == 0) return;
        long now = System.currentTimeMillis();
        for (int d = -1; d <= 2; d++) {
            Channel ch = grid.channelAt(d);
            Guide.Schedule s = ch == null ? null : lib.schedule(ch.key);
            int i0 = first(s, now);
            if (i0 < 0) continue;
            int from = d == 0 ? Math.max(0, focusCard() - 3) : 0;
            for (int k = from; k < from + CARDS && i0 + k < s.start.length; k++) ProgrammePictures.get(getContext(), ch, s, i0 + k, artKnown);
        }
    }

    /** Where the remote's card is (screen px, before the guide is pushed right), for the small menu under it. */
    RectF focusedCard(RectF out) {
        int j = Math.max(0, focusCard());
        float x = CARD_X + j * (CARD_W + CARD_GAP) - along.target() * (CARD_W + CARD_GAP);
        out.set(Ui.f(x), Ui.f(SHELVES_Y), Ui.f(x + CARD_W), Ui.f(SHELVES_Y + CARD_H));
        return out;
    }

    /** The remote's shelf (its label and cards), for the menus to leave undimmed. */
    RectF focusedShelf(RectF out) {
        out.set(Ui.f(LABEL_X - 14f), Ui.f(SHELVES_Y - 18f), Ui.f(1920f), Ui.f(SHELVES_Y + SHELF - 12f));
        return out;
    }

    void refresh() {
        art.clear();
        invalidate();
    }

    /** The channel number being typed ("10-" until it is done), in a frosted box at the top right; "" for none. */
    void typed(String digits) {
        typed = digits == null ? "" : digits;
        invalidate();
    }

    private String typed = "";
    private final Frost typedBox = new Frost(Look07.MAT_DARK);
    private final TextPaint typedP = Type.clock(46f, Type.BOLD, Look07.L1), typedLabel = Type.label(Type.LABEL, Look07.L3);

    private void drawTyped(Canvas c) {
        float right = 1830f, top = 240f;
        r.set(Ui.f(right - 220f), Ui.f(top), Ui.f(right), Ui.f(top + 112f));
        typedBox.draw(c, r, Ui.f(26f), 1f);
        OkKey.text(c, "CHANNEL", r.left + Ui.f(24f), r.top + Ui.f(34f), typedLabel);
        String d = typed.length() >= 3 ? typed : (typed + "---").substring(0, 3);
        OkKey.text(c, d, r.left + Ui.f(24f), r.top + Ui.f(88f), typedP);
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------

    @Override protected void onDraw(Canvas c) {
        long now = System.currentTimeMillis();
        Channel here = grid.channel();
        if (here != lastFocus && here != null) {
            // The channel and its number (its label no longer draws it), for accessibility.
            setContentDescription(GuideGrid.describe(lib.number(here), ChannelEdits.name(here), ""));
        }
        if (here != lastFocus) {
            // Another channel: the shelves glide to it (at once for another list).
            int was = lastFocus == null ? -1 : indexNear(lastFocus);
            lastFocus = here;
            if (was < 0 || Exec.inline) down.jump(0f);
            else {
                // The new one starts where it was drawn (a shelf below when Down went to it), then glides up.
                down.shift(-was);
                down.to(0f);
            }
        }
        int fc = focusCard();
        along.to(Math.max(0, fc - 2));
        boolean moving = down.step() | along.step();
        moving |= stepCard(here == null ? -1 : 0, fc < 0 || here == null ? Long.MIN_VALUE : startOf(here, fc, now));
        drawHead(c, now);
        if (grid.count() == 0) {
            r.set(0, Ui.f(SHELVES_Y), Ui.f(1920f), getHeight());
            EmptyState.draw(c, r, Dark.TV, 120f, "No channels here", "");
            if (moving) postInvalidateOnAnimation();
            return;
        }
        c.save();
        c.clipRect(0, Ui.f(SHELVES_Y - 40f), getWidth(), Ui.f(SHEET_Y + 80f));
        float off = down.value();
        // Below first (the sheet hides most of them), the remote's last, over them.
        for (int d = 2; d >= -1; d--) {
            Channel ch = grid.channelAt(d);
            if (ch == null) continue;
            float y = SHELVES_Y + (d + off) * SHELF;
            if (y > SHEET_Y + 40f || y + SHELF < SHELVES_Y - 330f) continue;
            if (d == 0) continue;
            drawShelf(c, ch, d, y, now);
        }
        if (here != null) drawShelf(c, here, 0, SHELVES_Y + off * SHELF, now);
        c.restore();
        if (here != null) drawSheet(c, here, now);
        if (!typed.isEmpty()) drawTyped(c);
        if (moving) postInvalidateOnAnimation();
    }

    /** The channel's place relative to the remote's now (-2 to 2), or -1 far away. */
    private int indexNear(Channel ch) {
        for (int d = -2; d <= 2; d++) if (grid.channelAt(d) == ch) return d;
        return -1;
    }

    private long startOf(Channel ch, int k, long now) {
        Guide.Schedule s = lib.schedule(ch.key);
        int i0 = first(s, now);
        return i0 < 0 || i0 + k >= s.start.length ? Long.MIN_VALUE : s.start[i0 + k];
    }

    /** The card lift (07's spring) following the remote's card. */
    private boolean stepCard(int row, long at) {
        if (row != liftRow || at != liftAt) {
            Glide t = settle;
            settle = up;
            up = t;
            if (!(at != Long.MIN_VALUE && row == wasRow && at == wasAt)) up.jump(0f);
            wasRow = liftRow;
            wasAt = liftAt;
            liftRow = row;
            liftAt = at;
            up.to(at == Long.MIN_VALUE ? 0f : 1f);
            settle.to(0f);
        }
        return up.step() | settle.step();
    }

    private float liftOf(int row, long at) {
        if (row == liftRow && at == liftAt && at != Long.MIN_VALUE) return up.value();
        if (row == wasRow && at == wasAt) return settle.value();
        return 0f;
    }

    /**
     * The header's room (design px): the pills' glass from HEAD_RIGHT leftwards, at most PILLS_W wide, each pill's name cut
     * to PILL_W at most (a playlist's long group name); "what it shows" keeps SUB_MIN of the width from HEAD_X and stops
     * HEAD_GAP short of the pills, cut with an ellipsis if it is longer (a long playlist name): nothing overlaps or runs
     * off the screen.
     */
    static final float HEAD_X = 90f, HEAD_RIGHT = 1830f, PILLS_W = 900f, PILL_W = 320f, SUB_MIN = 560f, HEAD_GAP = 36f;

    /** The pills drawn (their names cut to fit) and how many, worked out when the lists or the remote's list change. */
    private final java.util.ArrayList<String> pillsCut = new java.util.ArrayList<>();
    /** The pills' names they were laid out for (a copy: the host's list changes in place). */
    private final java.util.ArrayList<String> pillsCutFor = new java.util.ArrayList<>();
    private int pillsCutOn = -1, pillsN;
    private float pillsTotal;
    private String subCut = "";
    private float subCutFor = -1f;

    /** "Live Guide", what it shows, and the lists as glass pills at the right. */
    private void drawHead(Canvas c, long now) {
        OkKey.text(c, "Live Guide", Ui.f(HEAD_X), Ui.f(180f), titleP);
        String list = host == null ? "" : host.listName();
        long day = Words.dayIndex(now);
        String key = list + "|" + day;
        if (!key.equals(headKey)) {
            headKey = key;
            java.time.LocalDate d = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
            headSub = "Tonight · " + list + " · " + d.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK) + " " + d.getDayOfMonth() + " "
                    + d.getMonth().getDisplayName(TextStyle.FULL, Locale.UK);
            subCutFor = -1f;
        }
        List<String> pills = host == null ? null : host.pills();
        int on = host == null ? 0 : host.pillOn();
        float h = 52f, pad = 6f;
        if (on != pillsCutOn || (pills == null ? !pillsCutFor.isEmpty() : !pills.equals(pillsCutFor))) layPills(pills, on, pad);
        // What it shows: up to the pills, cut with an ellipsis where a long name would run under them.
        float subW = (pillsN > 0 ? HEAD_RIGHT - pillsTotal - HEAD_GAP : HEAD_RIGHT) - HEAD_X;
        if (subW != subCutFor) {
            subCutFor = subW;
            subCut = cut(headSub, subP, Ui.f(subW));
        }
        OkKey.text(c, subCut, Ui.f(HEAD_X), Ui.f(218f), subP);
        if (pillsN == 0) return;
        float x = HEAD_RIGHT - pillsTotal, cy = 150f + 32f;
        r.set(Ui.f(x), Ui.f(150f), Ui.f(HEAD_RIGHT), Ui.f(150f + h + pad * 2));
        Frost.glass(c, r, r.height() / 2f, 1f);
        float px = Ui.f(x + pad);
        for (int i = 0; i < pillsN; i++) px += Pills.pill(c, px, Ui.f(cy), pillsCut.get(i), null, i == on, false, h) + Ui.f(2f);
    }

    /**
     * The pills that fit: each name cut to PILL_W, as many as fit in PILLS_W (and leave "what it shows" SUB_MIN), each
     * measured as it is drawn (the remote's list in its bolder ink).
     */
    private void layPills(List<String> pills, int on, float pad) {
        pillsCutFor.clear();
        if (pills != null) pillsCutFor.addAll(pills);
        pillsCutOn = on;
        pillsCut.clear();
        pillsN = 0;
        pillsTotal = pad * 2;
        if (pills == null || pills.isEmpty()) return;
        float room = Math.min(PILLS_W, HEAD_RIGHT - HEAD_X - SUB_MIN - HEAD_GAP);
        for (int i = 0; i < pills.size(); i++) {
            String p = fitPill(pills.get(i), i == on);
            float w = Pills.pillWidth(p, i == on) / Ui.s;
            if (pillsTotal + w + 2f > room) break;
            pillsCut.add(p);
            pillsTotal += w + 2f;
            pillsN++;
        }
    }

    /** Words cut (with an ellipsis) to be at most w wide in p (screen px): the longest start that fits, found by halves. */
    static String cut(String s, TextPaint p, float w) {
        if (p.measureText(s) <= w) return s;
        int lo = 0, hi = s.length();
        while (lo < hi) {
            int mid = (lo + hi + 1) / 2;
            if (p.measureText(s.substring(0, mid).trim() + "…") <= w) lo = mid;
            else hi = mid - 1;
        }
        return lo == 0 ? "" : s.substring(0, lo).trim() + "…";
    }

    /** Pure-ish: a pill's name cut (with an ellipsis) so the pill is at most PILL_W wide. */
    static String fitPill(String name, boolean on) {
        if (Pills.pillWidth(name, on) / Ui.s <= PILL_W) return name;
        String s = name.trim();
        while (s.length() > 1 && Pills.pillWidth(s + "…", on) / Ui.s > PILL_W) s = s.substring(0, s.length() - 1).trim();
        return s + "…";
    }

    /** Tests: the header's pills as drawn (their names), and where "what it shows" ends and the pills begin (design px). */
    List<String> previewPills() {
        return new java.util.ArrayList<>(pillsCut.subList(0, pillsN));
    }

    float[] previewHead() {
        return new float[]{HEAD_X + subP.measureText(subCut) / Ui.s, pillsN > 0 ? HEAD_RIGHT - pillsTotal : HEAD_RIGHT};
    }

    /** A shelf: its channel's label, then its cards; shelves under the remote's darker, the one above leaving. */
    private void drawShelf(Canvas c, Channel ch, int d, float y, long now) {
        boolean here = d == 0;
        float dim = d > 0 ? 0.5f : d < 0 ? Math.min(1f, Math.max(0f, (SHELVES_Y - y) / SHELF)) : 0f;
        drawLabel(c, ch, y);
        if (d != 0) {
            // Darker, the colours staying true (the label's cell darkened rather than faded).
            r.set(Ui.f(LABEL_X - 10f), Ui.f(y - 14f), Ui.f(LABEL_X + LABEL_W + 10f), Ui.f(y + 221f));
            dark.setAlpha(Math.round(0x61 * (d > 0 ? 1f : 1f - dim) + (d < 0 ? 0xC0 * dim : 0)));
            c.drawRoundRect(r, Ui.f(30f), Ui.f(30f), dark);
        }
        Guide.Schedule s = lib.schedule(ch.key);
        int i0 = first(s, now);
        if (i0 < 0) return;
        float shift = here ? along.value() : 0f;
        int fromCard = Math.max(0, (int) Math.floor(shift));
        int fc = here ? focusCard() : -1;
        for (int k = fromCard; k < fromCard + CARDS + 1 && i0 + k < s.start.length; k++) {
            float x = CARD_X + (k - shift) * (CARD_W + CARD_GAP);
            if (x > 1920f) break;
            if (k == fc) continue;
            drawCard(c, ch, s, i0 + k, k, x, y, d, now);
        }
        if (fc >= 0 && i0 + fc < s.start.length) drawCard(c, ch, s, i0 + fc, fc, CARD_X + (fc - shift) * (CARD_W + CARD_GAP), y, d, now);
    }

    /**
     * The channel's label: its cell, the logo alone (ChannelLook: on its logo's deep colour, no number, no disc or tile,
     * no name), as large as the label allows, the favourite's star small in its corner. The remote's card carries the
     * focus, so the label itself stays as it is (its number is the shelves' content description, for accessibility).
     */
    private void drawLabel(Canvas c, Channel ch, float y) {
        r.set(Ui.f(LABEL_X - 10f), Ui.f(y - 14f), Ui.f(LABEL_X + LABEL_W + 10f), Ui.f(y + 221f));
        ChannelLook.cell(c, r, Ui.f(30f), ch, 0f, favourite(ch) ? ChannelLook.FAVOURITE : 0, "", true, redraw);
    }

    private final java.util.Map<Channel, Boolean> favourites = new java.util.WeakHashMap<>();

    private boolean favourite(Channel ch) {
        Boolean f = favourites.get(ch);
        if (f == null) {
            f = lib.isFavourite(ch);
            favourites.put(ch, f);
        }
        return f;
    }

    void favouritesChanged() {
        favourites.clear();
        invalidate();
    }

    /** One card: the programme's picture fitted round its faces (else its channel's logo), its marks, its words under it. */
    private void drawCard(Canvas c, Channel ch, Guide.Schedule s, int i, int k, float x, float y, int d, long now) {
        float w = Ui.f(CARD_W), h = Ui.f(CARD_H), sx = Ui.f(x), sy = Ui.f(y);
        float upv = d == 0 ? liftOf(0, s.start[i]) : 0f;
        String url = art.url(ch, s, i);
        Bitmap pic = url == null || url.isEmpty() ? null : Pics.get(url, cards.picW(w), cards.picH(h), Pics.FACE_MID, redraw);
        boolean live = s.start[i] <= now && now < s.stop[i];
        marks.clear();
        if (live) {
            marks.live = true;
            if (com.gathin.homefieldtv.prefs.Look.progress) marks.progress = LiveText.progress(now, s.start[i], s.stop[i]);
        } else {
            marks.time = Words.hm(s.start[i]);
            marks.bell = s.start[i] > now && Reminders.any(getContext()) && Reminders.has(getContext(), ch.key, s.start[i]);
        }
        cards.begin(c, sx, sy, w, h, upv, pic);
        if (pic == null) {
            // No picture: the channel's logo on its tile in the middle.
            float lh = h * 0.36f, lw = lh * 1.69f;
            o.set(w / 2f - lw / 2f, h / 2f - lh / 2f, w / 2f + lw / 2f, h / 2f + lh / 2f);
            Logos.draw(c, ch, o, redraw);
        }
        cards.marks(c, w, h, marks);
        cards.end(c);
        if (d > 0) {
            // Under the remote's shelf: darker.
            r.set(sx, sy, sx + w, sy + h);
            dark.setAlpha(0x80);
            c.drawRoundRect(r, Ui.f(Look07.R_CARD), Ui.f(Look07.R_CARD), dark);
        }
        if (d < 0) return;
        String sub = live ? leftOf(s, i, now) : lines.of(s.start[i], s.stop[i], -1);
        cards.caption(c, sx, sy + h, w, upv, s.title[i], sub);
    }

    /** "40 min left" for a programme on now (kept by programme and minute). */
    private String leftOf(Guide.Schedule s, int i, long now) {
        long minute = now / 60_000L;
        for (int k = 0; k < liveFor.length; k++) {
            if (liveSched[k] == s && liveIndex[k] == i && liveMinute[k] == minute && liveFor[k] != null) return liveFor[k];
        }
        int slot = liveNext;
        liveNext = (liveNext + 1) % liveFor.length;
        liveSched[slot] = s;
        liveIndex[slot] = i;
        liveMinute[slot] = minute;
        liveFor[slot] = GuideGrid.leftWords((int) Math.max(1L, (s.stop[i] - now + 59_999L) / 60_000L));
        return liveFor[slot];
    }

    /** The frosted sheet at the foot: the programme the remote is on, what OK does, what it is about. */
    private void drawSheet(Canvas c, Channel ch, long now) {
        sheet.sheet(c, Ui.f(SHEET_X), Ui.f(SHEET_Y), Ui.f(1920f - 2 * SHEET_X), getHeight(), Ui.f(Look07.R_SHEET), 1f);
        Guide.Schedule s = lib.schedule(ch.key);
        int i = s == null ? -1 : s.at(grid.cursor());
        if (i < 0 && s != null) i = s.after(grid.cursor());
        boolean live = i >= 0 && s.start[i] <= now && now < s.stop[i];
        String key = ch.key + "|" + (i >= 0 ? s.start[i] : 0) + "|" + live;
        if (!key.equals(sheetKey)) {
            sheetKey = key;
            int n = lib.number(ch);
            sheetKick = ChannelEdits.name(ch) + (n > 0 ? " · " + n : "");
            sheetMeta = i < 0 ? "No information" : LiveText.hm(s.start[i]) + " – " + LiveText.hm(s.stop[i]);
            sheetQuality = LiveText.quality(ch.name);
            boolean reminded = i >= 0 && s.start[i] > now && Reminders.has(getContext(), ch.key, s.start[i]);
            sheetMain = live ? "Watch Live" : i >= 0 && s.start[i] > now ? (reminded ? "Cancel Reminder" : "Remind Me") : "Watch";
            sheetIcon = live ? Icons07.PLAY : i >= 0 && s.start[i] > now ? Icons07.BELL : Icons07.PLAY;
            String d = i >= 0 ? s.desc[i] : "";
            descL = d.isEmpty() ? null : StaticLayout.Builder.obtain(d, 0, d.length(), descP, Ui.px(586f)).setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.42f / 1.21f).setIncludePad(false).setMaxLines(4).setEllipsize(TextUtils.TruncateAt.END).build();
        }
        float x0 = SHEET_X + 64f, top = SHEET_Y + 40f;
        // The channel: its logo on its tile, its name and number, LIVE.
        r.set(Ui.f(x0), Ui.f(top), Ui.f(x0 + 70f), Ui.f(top + 42f));
        Logos.draw(c, ch, r, redraw);
        float kx = Ui.f(x0 + 70f + 14f), kcy = Ui.f(top + 21f);
        float kw = kicks.line(c, sheetKick, kx, Type.centred(kickP, kcy), Ui.f(700f));
        if (live) Pills.live(c, kx + kw + Ui.f(14f), kcy);
        // Its title, its times and chips.
        bigs.line(c, i >= 0 ? s.title[i] : ChannelEdits.name(ch), Ui.f(x0), Ui.f(top + 42f + 12f + 52f), Ui.f(1040f));
        float my = Ui.f(top + 42f + 12f + 56f + 12f + 15f), mx = Ui.f(x0);
        float mw = metas.line(c, sheetMeta, mx, Type.centred(metaP, my), Ui.f(600f));
        if (!sheetQuality.isEmpty()) Pills.chip(c, mx + mw + Ui.f(12f), my, sheetQuality);
        // What OK does, a second way, My list.
        float by = Ui.f(top + 42f + 12f + 56f + 12f + 30f + 24f + 35f), bx = Ui.f(x0);
        bx += Pills.button(c, bx, by, sheetMain, sheetIcon, true, false) + Ui.f(18f);
        if (live) bx += Pills.button(c, bx, by, "Start Over", Icons07.RESTART, false, false) + Ui.f(18f);
        else bx += Pills.button(c, bx, by, "Watch Channel", Icons07.PLAY, false, false) + Ui.f(18f);
        Pills.circle(c, bx + Ui.f(35f), by, Icons07.PLUS, false, false);
        // What it is about; how far through the one on now is.
        float rx = Ui.f(x0 + 1040f + 70f);
        if (descL != null) Ui.draw(c, descL, rx, Ui.f(top + 4f));
        if (live) {
            float py = Ui.f(top + 4f + 4 * 32.7f + 22f);
            String a = Words.hm(s.start[i]);
            OkKey.text(c, a, rx, Type.centred(progP, py), progP);
            float bx0 = rx + progP.measureText(a) + Ui.f(16f), bw = Ui.f(300f);
            Pills.progress(c, bx0, py, bw, LiveText.progress(now, s.start[i], s.stop[i]));
            OkKey.text(c, leftOf(s, i, now), bx0 + bw + Ui.f(16f), Type.centred(progP, py), progP);
        }
    }
}
