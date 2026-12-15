package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.AddedTime;
import com.gathin.broadcast.BroadcastView;
import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.CompIcons;
import com.gathin.broadcast.EditorStill;
import com.gathin.broadcast.KitBoards;
import com.gathin.broadcast.Sfx;
import com.gathin.broadcast.TrySamples;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.BoardClock;
import com.gathin.homefieldtv.sports.Competitions;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Try scoreboards (Settings › Other, and the scoreboard menu's last line): the board itself, drawn by its own code, over the
 * channel playing (else a stand-in pitch), with every look, every competition and invented clubs in different kits, the
 * size and place the menu sets, and each of its moments played on demand. Nothing it does reaches the match on the
 * channel or the settings until Save as my scoreboard, which saves what the menu saves (the look, the size and the place);
 * Back leaves with everything as it was.
 */
final class TryBoardsScreen extends Screen {
    /** The rows, top to bottom. */
    static final int R_STYLE = 0, R_COMP = 1, R_TEAMS = 2, R_SIZE = 3, R_HEIGHT = 4, R_WIDTH = 5, R_MOVE = 6, R_MOMENT = 7,
            R_CLOCK = 8, R_SAVE = 9, R_LEAVE = 10, ROWS = 11;

    /** The channel whose place Save keeps (the menu's own channel; null or "": every channel's last place only). */
    private final String chKey;
    final BoardBug.Style[] styles = BoardPrefs.looks();
    final List<String[]> comps = TrySamples.competitions(Competitions.all());
    final TrySamples.Moment[] moments = TrySamples.Moment.values();
    final TrySamples.Clock[] clocks = TrySamples.Clock.values();
    int styleAt, compAt, teamsAt, momentAt, clockAt, row;
    /** The size and place being tried: a copy, the one kept only on Save. */
    final BoardPrefs.Place place;
    boolean moving, saved;
    /** The score, and the game's phase on the board: playing, half time, full time. */
    int hs = 1, as;
    static final int PLAYING = 0, HALF = 1, FULL = 2;
    int phase = PLAYING;
    /** The clock: its choice, when it started (uptime), the minutes put up for the half. */
    private TrySamples.Clock clock = TrySamples.Clock.RUN;
    private long clockFrom;
    private int clockStart, clockHalf = 1, announced;
    /** Whether the board is up (Open) or put away (Close). */
    boolean up = true;

    private Stage stage;
    BoardBug bug;
    BoardDrop drop;
    private Panel panel;
    BroadcastView fullTime;
    private Bitmap homeCrest, awayCrest, compPic, compLight;
    /** The competition's logo asked for (its address: null when it has none), and how large it is fetched (dp). */
    String logoAsked;
    static final int LOGO_PX = 192;
    /** The live picture under it (a channel playing), and where it was before, put back on the way out. */
    private boolean live;
    private Rect liveWas;
    private int edge = 2, tuck, sideGap, boardH;
    private boolean sideLeft;
    private int sideMax;
    private String note = "";

    private final Runnable tick = this::clockTick, hideDrop = this::hideDrop;

    TryBoardsScreen(TvActivity tv, String chKey) {
        super(tv);
        this.chKey = chKey == null ? "" : chKey;
        BoardBug.Style now = BoardPrefs.style(tv);
        for (int i = 0; i < styles.length; i++) if (styles[i] == now) styleAt = i;
        for (int i = 0; i < comps.size(); i++) if ("eng.1".equals(comps.get(i)[0])) compAt = i;
        BoardPrefs.Place p = BoardPrefs.Place.parse(BoardPrefs.place(tv, this.chKey).words());
        place = p != null ? p : BoardPrefs.Place.standard();
    }

    @Override boolean overVideo() {
        return true;
    }

    @Override View build() {
        stage = new Stage(tv);
        bug = new BoardBug(tv);
        drop = new BoardDrop(tv);
        panel = new Panel(tv);
        stage.addView(drop, new FrameLayout.LayoutParams(1, 1));
        stage.addView(bug, new FrameLayout.LayoutParams(1, 1));
        stage.addView(panel, new FrameLayout.LayoutParams(-1, -1));
        bug.game(TrySamples.GAME_ID);
        bug.crests(true);
        bug.goalLook(BoardPrefs.goalLook(tv));
        applyStyle();
        applyTeams();
        applyComp();
        restartClock(TrySamples.Clock.RUN);
        bug.set(look());
        bug.shownAt(1f);
        return stage;
    }

    @Override void shown() {
        Channel ch = tv.live.channel();
        live = ch != null && tv.live.state() == LiveTv.PLAYING;
        if (live) {
            if (liveWas == null) liveWas = new Rect(tv.live.where());
            tv.live.place(tv.fullScreen());
        }
        stage.invalidate();
        stage.removeCallbacks(tick);
        stage.post(tick);
    }

    @Override void hidden() {
        stage.removeCallbacks(tick);
        stage.removeCallbacks(hideDrop);
        endFullTime();
        if (liveWas != null) {
            tv.live.place(liveWas.isEmpty() ? null : liveWas);
            liveWas = null;
        }
    }

    // ---- the remote ---------------------------------------------------------------------------------------------------

    @Override boolean key(int code, KeyEvent e) {
        boolean left = code == KeyEvent.KEYCODE_DPAD_LEFT, right = code == KeyEvent.KEYCODE_DPAD_RIGHT;
        boolean upKey = code == KeyEvent.KEYCODE_DPAD_UP, down = code == KeyEvent.KEYCODE_DPAD_DOWN;
        if (!left && !right && !upKey && !down) return false;
        if (moving) {
            moveBy(left ? -1 : right ? 1 : 0, upKey ? -1 : down ? 1 : 0);
            return true;
        }
        if (upKey || down) {
            row = Math.max(0, Math.min(ROWS - 1, row + (down ? 1 : -1)));
            panel.invalidate();
            return true;
        }
        step(row, right ? 1 : -1);
        return true;
    }

    @Override void ok() {
        if (moving) {
            endMove();
            return;
        }
        switch (row) {
            case R_MOVE:
                moving = true;
                bug.outline(true);
                panel.invalidate();
                break;
            case R_MOMENT: play(moments[momentAt]); break;
            case R_CLOCK: restartClock(clocks[clockAt]); break;
            case R_SAVE: save(); break;
            case R_LEAVE: tv.pop(); break;
            default: step(row, 1); break;
        }
    }

    @Override boolean back() {
        if (moving) {
            endMove();
            return true;
        }
        if (fullTime != null) {
            endFullTime();
            return true;
        }
        // Leaving: nothing was kept.
        return false;
    }

    /** Left (-1) or Right (+1) on a row. */
    void step(int r, int by) {
        switch (r) {
            case R_STYLE: styleAt = Math.floorMod(styleAt + by, styles.length); applyStyle(); break;
            case R_COMP: compAt = Math.floorMod(compAt + by, comps.size()); applyComp(); break;
            case R_TEAMS: teamsAt = Math.floorMod(teamsAt + by, TrySamples.PAIRINGS.length); applyTeams(); break;
            case R_SIZE:
            case R_HEIGHT:
            case R_WIDTH: resize(r, by); break;
            case R_MOMENT: momentAt = Math.floorMod(momentAt + by, moments.length); break;
            case R_CLOCK: clockAt = Math.floorMod(clockAt + by, clocks.length); break;
            default: break;
        }
        note = "";
        panel.invalidate();
    }

    // ---- what is tried ------------------------------------------------------------------------------------------------

    BoardBug.Style style() {
        return styles[styleAt];
    }

    String[] comp() {
        return comps.get(compAt);
    }

    TrySamples.Pairing pairing() {
        return TrySamples.PAIRINGS[teamsAt];
    }

    private void applyStyle() {
        bug.custom(null);
        bug.style(style());
        layoutBoard();
    }

    private void applyComp() {
        String[] c = comp();
        bug.competition(c[0], c[1]);
        // the competition's own logo, as the board draws it over a match (ESPN's, through the app's picture cache; kept once
        // fetched; none fetched in the tests): its icon cut from it (CompIcons), the competition's monogram until it comes
        logoAsked = Competitions.logo(c[0]);
        int px = Math.max(96, Ui.px(LOGO_PX));
        compPic = Exec.inline || logoAsked == null ? null : Pics.get(logoAsked, px, px, Pics.FIT, () -> {
            if (stage != null) stage.post(this::applyComp);
        });
        bug.images(homeCrest, awayCrest, compPic);
        // where the icon is solid only on the logo for light grounds (the Premier League's lion), that one too
        String light = CompIcons.wantsLight(c[0], c[1]) ? CompIcons.lightUrl(logoAsked) : null;
        compLight = Exec.inline || light == null ? null : Pics.get(light, px, px, Pics.FIT, () -> {
            if (stage != null) stage.post(this::applyComp);
        });
        bug.competitionLight(compLight);
        bug.set(look());
        layoutBoard();
    }

    private void applyTeams() {
        TrySamples.Pairing p = pairing();
        bug.names(p.home.name, p.away.name);
        bug.teams(p.home.id, p.away.id);
        int px = Math.max(48, Ui.px(96));
        homeCrest = TrySamples.crest(p.home, px);
        awayCrest = TrySamples.crest(p.away, px);
        bug.images(homeCrest, awayCrest, compPic);
        if (drop.isOut()) drop.gone();
        bug.set(look());
        layoutBoard();
    }

    /** The board's words now: the pairing, the score, the clock (or HT, FT), the minutes added. */
    BoardBug.Look look() {
        TrySamples.Pairing p = pairing();
        BoardBug.Look l = new BoardBug.Look();
        l.home = p.home.code;
        l.away = p.away.code;
        l.tag = BoardClock.tag(comp()[1]);
        l.homeColour = BoardBug.colour(p.home.body, p.home.alt);
        l.awayColour = BoardBug.colour(p.away.body, p.away.alt);
        l.homeOwn = BoardBug.onWhite(p.home.body, p.home.alt);
        l.awayOwn = BoardBug.onWhite(p.away.body, p.away.alt);
        l.homeBody = p.home.body;
        l.homeAlt = p.home.alt;
        l.awayBody = p.away.body;
        l.awayAlt = p.away.alt;
        l.score = hs + "–" + as;
        if (phase == HALF) {
            l.clock = "HT";
        } else if (phase == FULL) {
            l.clock = "FT";
        } else {
            l.live = true;
            long secs = clockStart + (SystemClock.uptimeMillis() - clockFrom) / 1000;
            String[] w = TrySamples.clockAt(secs, clockHalf, announced);
            l.clock = w[0];
            l.added = AddedTime.boardAdded(w[1], false);
            l.stoppage = !w[2].isEmpty();
        }
        return l;
    }

    /** The clock from a choice's start, running; the shootout off the board. */
    void restartClock(TrySamples.Clock c) {
        clock = c;
        clockStart = c.start;
        clockHalf = c.half;
        announced = c.added;
        clockFrom = SystemClock.uptimeMillis();
        phase = PLAYING;
        bug.pens(null, null);
        bug.set(look());
    }

    /** Each second: the clock's words, drawn again only when they changed (BoardBug.set). */
    private void clockTick() {
        if (stage == null) return;
        bug.set(look());
        stage.postDelayed(tick, 500);
    }

    // ---- the moments --------------------------------------------------------------------------------------------------

    /** A moment on the board, by the board's own entry points (as BoardLayer plays it over a match). */
    void play(TrySamples.Moment m) {
        Context c = tv;
        TrySamples.Pairing p = pairing();
        switch (m) {
            case OPEN:
                up = true;
                bug.setVisibility(View.VISIBLE);
                bug.shownAt(0f);
                bug.open();
                break;
            case CLOSE:
                up = false;
                drop.fold(null);
                bug.close(() -> {
                    if (!up) bug.setVisibility(View.INVISIBLE);
                });
                break;
            case GOAL_HOME:
            case GOAL_AWAY: {
                int side = m == TrySamples.Moment.GOAL_HOME ? 1 : 2;
                if (phase != PLAYING) restartClock(clock);
                boardUp();
                bug.goalLook(BoardPrefs.goalLook(c));
                bug.teams(p.home.id, p.away.id);
                bug.goal(side);
                if (!Exec.inline) Sfx.goal(c, BoardPrefs.goalSound(c));
                if (side == 1) hs++;
                else as++;
                bug.set(look());
                BoardDrop.Drop d = own("GOAL", BoardLayer.GOAL);
                d.side = side;
                d.line = TrySamples.SCORER + " " + minute();
                d.title = d.line;
                d.photo = TrySamples.player(side == 1 ? p.home.crestColour() : p.away.crestColour(), Math.max(64, Ui.px(160)));
                stage.postDelayed(() -> show(d), Math.max(0, bug.bandLeft(System.currentTimeMillis())) + 300);
                break;
            }
            case YELLOW: {
                BoardDrop.Drop d = own("YELLOW CARD", BoardPrefs.YELLOW);
                d.side = 2;
                d.line = TrySamples.BOOKED + " " + minute();
                d.title = d.line;
                show(d);
                break;
            }
            case RED: {
                BoardDrop.Drop d = own("RED CARD", BoardLayer.RED);
                d.side = 1;
                d.line = TrySamples.SENT_OFF + " " + minute();
                d.title = d.line;
                show(d);
                break;
            }
            case SUB: {
                BoardDrop.Drop d = own("SUBSTITUTION", BoardLayer.SUB);
                d.side = 1;
                d.subs = SubsPage.of(TrySamples.subRows("home"));
                d.subs.colour = d.homeColour;
                // the player coming on has a (stand-in) photo, the one going off none: his initials on the club's colour
                if (d.subs.onFaces.length > 0) d.subs.onFaces[0] = TrySamples.player(p.home.crestColour(), Math.max(64, Ui.px(160)));
                d.title = String.join(", ", d.subs.on);
                d.line = d.subs.minute;
                show(d);
                break;
            }
            case ADDED: {
                // the clock on from the half's end (as the phone's test of it), the minutes put up beside it and out of the board
                int end = clockHalf <= 1 ? 45 : 90;
                long secs = clockStart + (SystemClock.uptimeMillis() - clockFrom) / 1000;
                if (phase != PLAYING || secs < end * 60L) {
                    clockStart = end * 60;
                    clockFrom = SystemClock.uptimeMillis();
                    phase = PLAYING;
                }
                announced = TrySamples.ADDED_MINS;
                bug.set(look());
                BoardDrop.Drop d = own("ADDED TIME", bug.addedRed());
                d.addedMins = TrySamples.ADDED_MINS;
                d.title = "+" + d.addedMins + " minutes";
                show(d);
                break;
            }
            case HALF_TIME:
                phase = HALF;
                bug.set(look());
                show(momentDrop("HALF TIME"));
                break;
            case FULL_TIME:
                phase = FULL;
                bug.set(look());
                show(momentDrop("FULL TIME"));
                break;
            case TABLE:
                phase = FULL;
                bug.set(look());
                fullTimeTable();
                break;
            case PENS: {
                List<Boolean> h = new ArrayList<>(), a = new ArrayList<>();
                for (boolean b : TrySamples.PENS_HOME) h.add(b);
                for (boolean b : TrySamples.PENS_AWAY) a.add(b);
                phase = FULL;
                bug.set(look());
                bug.pens(h, a);
                layoutBoard();
                break;
            }
            default:
                break;
        }
        panel.invalidate();
    }

    private String minute() {
        long secs = clockStart + (SystemClock.uptimeMillis() - clockFrom) / 1000;
        return Math.max(1, secs / 60 + 1) + "'";
    }

    private void boardUp() {
        if (up && bug.getVisibility() == View.VISIBLE) return;
        play(TrySamples.Moment.OPEN);
    }

    /** What slides out of the board, as the board's own game's (BoardLayer.own): the clubs' colours and crests. */
    private BoardDrop.Drop own(String chip, int colour) {
        TrySamples.Pairing p = pairing();
        BoardDrop.Drop d = new BoardDrop.Drop();
        d.gameId = TrySamples.GAME_ID;
        d.chip = chip;
        d.colour = colour;
        d.own = true;
        d.homeColour = BoardBug.colour(p.home.body, p.home.alt);
        d.awayColour = BoardBug.colour(p.away.body, p.away.alt);
        d.homeCrest = homeCrest;
        d.awayCrest = awayCrest;
        d.what = chip;
        return d;
    }

    private BoardDrop.Drop momentDrop(String chip) {
        TrySamples.Pairing p = pairing();
        BoardDrop.Drop d = own(chip, BoardDrop.PLAIN);
        d.title = p.home.name + " " + hs + "–" + as + " " + p.away.name;
        d.what = chip + " " + d.title;
        return d;
    }

    /** The last drop shown (tests). */
    BoardDrop.Drop lastDrop;

    /** Out beside the board as BoardLayer puts its alerts out (what is out folds first), for DROP_MS. */
    void show(BoardDrop.Drop d) {
        if (d == null || stage == null) return;
        lastDrop = d;
        stage.removeCallbacks(hideDrop);
        if (drop.isOut() && !Exec.inline) {
            drop.fold(() -> out(d));
            return;
        }
        if (drop.isOut()) drop.gone();
        out(d);
    }

    private void out(BoardDrop.Drop d) {
        if (d != lastDrop) return;
        layoutBoard();
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        int bh = b.height;
        drop.place(bug.stripLook(), boardH * BoardLayer.TEXT, tuck, sideLeft, dropHead());
        boolean many = d.subs != null && Math.max(d.subs.on.length, d.subs.off.length) > 1;
        int dh = dropHeight(bh);
        int dw = drop.widthFor(d, dh, many ? Math.max(BoardLayer.shortRoom(bh, sideMax), Math.min(sideMax, bh * 16))
                : BoardLayer.shortRoom(bh, sideMax));
        beside(dw);
        drop.show(d);
        stage.postDelayed(hideDrop, drop.showFor(BoardLayer.DROP_MS));
    }

    private void hideDrop() {
        if (drop.isOut()) drop.fold(null);
    }

    /** The full-time table and stats, dressed as the look tried, over the picture until it ends (or Back). */
    private void fullTimeTable() {
        endFullTime();
        TrySamples.Pairing p = pairing();
        try {
            org.json.JSONObject cfg = TrySamples.fullTime(p, comp()[0], comp()[1], hs, as, style().name(), Math.max(48, Ui.px(96)));
            fullTime = BroadcastView.page(tv, "fulltime", cfg, v -> {
                if (v == fullTime) endFullTime();
            });
            stage.addView(fullTime, stage.indexOfChild(panel), new FrameLayout.LayoutParams(-1, -1));
        } catch (org.json.JSONException | RuntimeException e) {
            fullTime = null;
            note = "The full-time table could not be shown";
        }
    }

    void endFullTime() {
        BroadcastView v = fullTime;
        fullTime = null;
        if (v != null) {
            v.stop();
            if (stage != null) stage.removeView(v);
        }
    }

    // ---- the size and the place (the menu's own steps) ----------------------------------------------------------------

    private float aspect() {
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        int w = stage.getWidth(), h = stage.getHeight();
        return b.height > 0 && h > 0 ? b.width / (float) b.height * h / (float) Math.max(1, w) : 3f;
    }

    void resize(int r, int by) {
        float k = by > 0 ? BoardLayer.SIZE_STEP : 1f / BoardLayer.SIZE_STEP;
        float aspect = aspect();
        if (r == R_SIZE) place.sizeBoard(k, aspect);
        else if (r == R_HEIGHT) place.heightBoard(k, aspect);
        else place.widthBoard(k, aspect);
        layoutBoard();
    }

    private void moveBy(int dx, int dy) {
        place.moveBoard(dx * BoardLayer.MOVE_STEP, dy * BoardLayer.MOVE_STEP, aspect());
        layoutBoard();
    }

    private void endMove() {
        moving = false;
        bug.outline(false);
        panel.invalidate();
    }

    /** Save as my scoreboard: what the scoreboard menu saves, the look and the board's size and place (this channel's too). */
    void save() {
        BoardPrefs.setStyle(tv, style());
        BoardPrefs.setPlace(tv, chKey, place);
        saved = true;
        note = "Saved: " + style().label + ", " + sizeWords(R_SIZE) + " · the scoreboard over your matches looks like this now";
        panel.invalidate();
    }

    String sizeWords(int r) {
        BoardPrefs.Place std = BoardPrefs.Place.standard();
        if (r == R_WIDTH) return Math.round(place.ww * 100) + "%";
        return Math.round(place.bh / std.bh * 100) + "%";
    }

    /** The board as BoardLayer lays it out for its place, and the room beside it for what slides out. */
    void layoutBoard() {
        if (stage == null) return;
        int sw = stage.getWidth(), sh = stage.getHeight();
        if (sw <= 0 || sh <= 0) return;
        edge = Math.max(2, Math.round(2f * sw / 1920f));
        bug.inset(edge);
        int[] at = BoardLayer.placeOf(place, sw, sh, bug.tall(), bug::natural);
        int bx = at[0], by = at[1], bw = at[2], bh = at[3];
        boardH = Math.max(8, Math.round(place.bh * sh));
        int vw = bw + 2 * edge, vh = bh + 2 * edge;
        size(bug, vw, vh, bx - edge, by - edge);
        BoardBug.StripLook look = bug.stripLook();
        tuck = look.apart ? 0 : Math.max(2, Math.round(vh * look.round)) + 1;
        sideGap = look.apart ? Math.max(2, Math.round(boardH * 0.1f)) : 0;
        if (bug.kind() == CompBug.Kind.TILES) {
            tuck = Math.round(com.gathin.broadcast.TilesBoard.join(bh / com.gathin.broadcast.TilesBoard.TALL).plug);
            sideGap = 0;
        }
        int margin = Math.round(sw * 0.02f), left = bx - edge, right = bx + bw + edge;
        int roomR = sw - margin - right, roomL = left - margin;
        sideLeft = roomR < boardH * 6 && roomL > roomR;
        int room = Math.max(boardH * 3, Math.min(Math.round(boardH * BoardLayer.STRIP_W), sideLeft ? roomL : roomR) - sideGap);
        if (bug.kind() == CompBug.Kind.TILES) room = Math.min(room, Math.max(boardH * 3, Math.round(sw * 0.45f)));
        sideMax = room + tuck;
        if (drop.isOut()) beside(drop.getLayoutParams().width);
    }

    private int dropHeight(int bh) {
        if (bug.kind() != CompBug.Kind.TILES) return bh;
        return Math.round(com.gathin.broadcast.TilesBoard.join((bh - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL).height);
    }

    private int dropHead() {
        if (bug.kind() != CompBug.Kind.TILES) return 0;
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join((b.height - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL);
        return com.gathin.broadcast.TilesBoard.standUp(j.height, b.topMargin + edge + Math.round(j.top));
    }

    private void beside(int w) {
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        if (bug.kind() == CompBug.Kind.TILES) {
            com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join((b.height - 2 * edge) / com.gathin.broadcast.TilesBoard.TALL);
            int inset = Math.round(j.tileInset);
            int at = sideLeft ? b.leftMargin + edge + inset : b.leftMargin + b.width - edge - inset;
            int stripTop = b.topMargin + edge + Math.round(j.top), head = com.gathin.broadcast.TilesBoard.standUp(j.height, stripTop);
            size(drop, w, Math.round(j.height) + head, sideLeft ? at + tuck - w : at - tuck, stripTop - head);
            return;
        }
        int left = sideLeft ? b.leftMargin + tuck - sideGap - w : b.leftMargin + b.width - tuck + sideGap;
        size(drop, w, b.height, left, b.topMargin);
    }

    private static void size(View v, int w, int hh, int left, int top) {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (l.width == w && l.height == hh && l.leftMargin == left && l.topMargin == top) return;
        l.width = w;
        l.height = hh;
        l.leftMargin = left;
        l.topMargin = top;
        v.setLayoutParams(l);
    }

    // ---- the rows' words ----------------------------------------------------------------------------------------------

    /** Pure enough for the tests: each row's words as they stand. */
    String[] rowWords() {
        String[] out = new String[ROWS];
        out[R_STYLE] = "Style:  ‹  " + style().label + "  ›   " + (styleAt + 1) + " of " + styles.length;
        out[R_COMP] = "Competition:  ‹  " + comp()[1] + "  ›   " + (compAt + 1) + " of " + comps.size();
        out[R_TEAMS] = "Teams:  ‹  " + pairing().label() + "  ›";
        out[R_SIZE] = "Size:  ‹  " + sizeWords(R_SIZE) + "  ›  ·  the whole board";
        out[R_HEIGHT] = "Height:  ‹  " + sizeWords(R_HEIGHT) + "  ›";
        out[R_WIDTH] = "Width:  ‹  " + sizeWords(R_WIDTH) + "  ›";
        out[R_MOVE] = moving ? "Position  ·  the arrows move it, OK when it's in place" : "Position  ·  OK: move it with the arrows";
        out[R_MOMENT] = "Play:";
        out[R_CLOCK] = "Clock:";
        out[R_SAVE] = "Save as my scoreboard  ·  the look, size and place, as the scoreboard menu keeps them";
        out[R_LEAVE] = "Leave without saving  ·  or Back";
        return out;
    }

    // ---- the views ----------------------------------------------------------------------------------------------------

    /** The ground: the live picture through it, else a stand-in pitch (drawn once for its size). */
    private final class Stage extends FrameLayout {
        private Bitmap pitch;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect whole = new Rect();

        Stage(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            if (pitch != null) pitch.recycle();
            pitch = null;
            post(TryBoardsScreen.this::layoutBoard);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (changed) layoutBoard();
        }

        @Override protected void onDraw(Canvas c) {
            if (live) return;
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            // drawn at a quarter of the screen and scaled up: a soft picture, a small bitmap
            if (pitch == null) pitch = EditorStill.pitch(Math.max(8, w / 2), Math.max(8, h / 2));
            whole.set(0, 0, w, h);
            c.drawBitmap(pitch, null, whole, paint);
        }
    }

    /** The controls along the foot of the screen: a row a line, the chosen one ringed; chips for the moments and the clock. */
    private final class Panel extends View {
        private final TextPaint headP = Dark.text(19, Type.REGULAR, 0xB3FFFFFF), rowP = Dark.text(20, Type.SEMIBOLD, 0xFFFFFFFF),
                chipP = Dark.text(17, Type.SEMIBOLD, 0xFFFFFFFF), noteP = Dark.text(17, Type.REGULAR, 0xFFFFD08A);
        private final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG), hi = Dark.fill(0x33FFFFFF), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                chipFill = Dark.fill(0x26FFFFFF), chipOn = Dark.fill(0xFFFFFFFF), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
                image = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF(), row = new RectF(), chip = new RectF(), logo = new RectF();
        private final android.graphics.PorterDuffColorFilter whiteInk = new android.graphics.PorterDuffColorFilter(0xFFFFFFFF, android.graphics.PorterDuff.Mode.SRC_IN);
        private LinearGradient shade;
        private float shadeTop = -1;
        private float[] widths = new float[16];
        private final String[] momentNames = new String[moments.length], clockNames = new String[clocks.length];

        Panel(Context c) {
            super(c);
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(0xFFFFFFFF);
        }

        @Override protected void onDraw(Canvas c) {
            if (moving) return;
            float w = getWidth(), hh = getHeight(), pad = Ui.f(20);
            float rowH = lineH(rowP) + Ui.f(12), headH = lineH(headP) + Ui.f(8);
            float boxH = 2 * pad + headH + ROWS * rowH + (note.isEmpty() ? 0 : lineH(noteP) + Ui.f(6));
            float boxW = Math.min(w - Ui.f(48), Ui.f(1500)), left = (w - boxW) / 2f, top = hh - Ui.f(24) - boxH;
            r.set(left, top, left + boxW, top + boxH);
            if (shade == null || shadeTop != r.top) {
                shade = new LinearGradient(0, r.top, 0, r.bottom, 0xE6141B3A, 0xF00A0E22, Shader.TileMode.CLAMP);
                shadeTop = r.top;
                ground.setShader(shade);
            }
            c.drawRoundRect(r, Ui.f(24), Ui.f(24), ground);
            float x = r.left + pad, y = r.top + pad;
            OkKey.text(c, "Try scoreboards  ·  Up and Down, Left and Right, OK  ·  Back leaves without saving", x + Ui.f(10),
                    y - headP.getFontMetrics().top, headP);
            y += headH;
            if (!note.isEmpty()) {
                OkKey.text(c, Ui.fit(note, noteP, boxW - 2 * pad), x + Ui.f(10), y - noteP.getFontMetrics().top, noteP);
                y += lineH(noteP) + Ui.f(6);
            }
            String[] words = rowWords();
            float ringW = Math.max(2f, Math.round(Ui.f(3))), rowsW = boxW - 2 * pad;
            ring.setStrokeWidth(ringW);
            for (int i = 0; i < ROWS; i++) {
                float rt = y + i * rowH;
                row.set(x, rt, x + rowsW, rt + rowH - Ui.f(3));
                boolean on = i == TryBoardsScreen.this.row;
                if (on) {
                    c.drawRoundRect(row, Ui.f(14), Ui.f(14), hi);
                    row.inset(ringW / 2f, ringW / 2f);
                    c.drawRoundRect(row, Ui.f(14), Ui.f(14), ring);
                }
                rowP.setColor(on ? 0xFFFFFFFF : 0xCCFFFFFF);
                float base = rt + Ui.f(6) - rowP.getFontMetrics().top, tx = x + Ui.f(18);
                if (i == R_COMP) {
                    // the competition's colour and its logo before its name
                    String[] cp = comp();
                    dot.setColor(KitBoards.compColour(CompBug.forGame(cp[0], cp[1]), cp[1]));
                    float cy = rt + (rowH - Ui.f(3)) / 2f, d = Ui.f(9);
                    float lx = x + rowsW - Ui.f(18) - rowH - 2 * d;
                    c.drawCircle(lx + d, cy, d, dot);
                    float s = rowH - Ui.f(9), sx = lx + 2 * d + Ui.f(8);
                    // its icon as the boards draw it (white), else its monogram on its colour until the logo comes
                    CompIcons.Icon ic = CompIcons.icon(compPic, compLight, cp[0], cp[1]);
                    if (ic != null && !ic.bitmap.isRecycled() && ic.bitmap.getHeight() > 0) {
                        float iw = Math.min(s, s * ic.bitmap.getWidth() / ic.bitmap.getHeight()), ih = iw * ic.bitmap.getHeight() / ic.bitmap.getWidth();
                        logo.set(sx + (s - iw) / 2f, cy - ih / 2f, sx + (s + iw) / 2f, cy + ih / 2f);
                        image.setColorFilter(ic.white ? whiteInk : null);
                        c.drawBitmap(ic.bitmap, null, logo, image);
                        image.setColorFilter(null);
                    } else {
                        CompIcons.drawMonogram(c, CompIcons.monogram(cp[0], cp[1]), sx + s / 2f, cy, s, 0xFFFFFFFF, 1f, CompIcons.colour(cp[0], cp[1]));
                    }
                }
                OkKey.text(c, Ui.fit(words[i], rowP, rowsW - Ui.f(120)), tx, base, rowP);
                if (i == R_MOMENT || i == R_CLOCK) {
                    float cx = tx + rowP.measureText(words[i]) + Ui.f(14);
                    String[] names = i == R_MOMENT ? momentNames : clockNames;
                    for (int k = 0; k < names.length; k++) names[k] = i == R_MOMENT ? moments[k].label : clocks[k].label;
                    chips(c, names, i == R_MOMENT ? momentAt : clockAt, on, cx, rt, x + rowsW - Ui.f(12), rowH - Ui.f(3));
                }
            }
        }

        /** A row's chips from x0 to x1, the chosen one white; along so the chosen one is always in sight. */
        private void chips(Canvas c, String[] names, int at, boolean rowOn, float x0, float top, float x1, float h) {
            float gap = Ui.f(8), padX = Ui.f(12), ch = h - Ui.f(10);
            float[] w = widths.length >= names.length ? widths : (widths = new float[names.length]);
            float total = 0, before = 0;
            for (int i = 0; i < names.length; i++) {
                w[i] = chipP.measureText(names[i]) + 2 * padX;
                if (i < at) before += w[i] + gap;
                total += w[i] + gap;
            }
            float room = x1 - x0, shift = 0;
            if (total > room) shift = Math.max(0, Math.min(total - room, before + w[at] + gap - room / 2f - w[at] / 2f));
            c.save();
            c.clipRect(x0, top, x1, top + h);
            float x = x0 - shift, cy = top + h / 2f;
            for (int i = 0; i < names.length; i++) {
                chip.set(x, cy - ch / 2f, x + w[i], cy + ch / 2f);
                boolean chosen = i == at;
                c.drawRoundRect(chip, ch / 2f, ch / 2f, chosen && rowOn ? chipOn : chipFill);
                chipP.setColor(chosen && rowOn ? 0xFF0A0E22 : chosen ? 0xFFFFFFFF : 0xB3FFFFFF);
                OkKey.text(c, names[i], x + padX, cy - (chipP.descent() + chipP.ascent()) / 2f, chipP);
                x += w[i] + gap;
            }
            c.restore();
        }

        private float lineH(TextPaint p) {
            Paint.FontMetrics m = p.getFontMetrics();
            return m.bottom - m.top;
        }
    }

    /** For the tests: the board's words now in lower case. */
    String lookWords() {
        BoardBug.Look l = bug.look();
        return (l.home + " " + l.score + " " + l.away + " " + l.clock + " " + l.added).toLowerCase(Locale.ROOT);
    }
}
