package com.gathin.tvhomephone.live;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.gathin.broadcast.AddedTime;
import com.gathin.broadcast.BroadcastView;
import com.gathin.broadcast.CompBug;
import com.gathin.broadcast.EditorStill;
import com.gathin.broadcast.KitBoards;
import com.gathin.broadcast.TrySamples;
import com.gathin.tvhomephone.sports.Competitions;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Try scoreboards (Settings' scoreboard heading, and the scoreboard's menu over the player): the board drawn by its own
 * code on a stand-in pitch, at its true size for a phone on its side, with every look, every competition and invented
 * clubs in different kits, the sizes and place the menu sets, and each of its moments played on a tap. Nothing it does
 * reaches a match being watched or the settings (nor the TVs) until Save as my scoreboard, which saves what the menu
 * saves: the look, the size, and on a channel its place by hand; then they sync as any change does. Back keeps nothing.
 */
public final class TryBoardsActivity extends Activity {
    /** The channel whose own size and place Save keeps (the player's menu's channel); none from Settings. */
    static final String CHANNEL = "channel";

    /** The tests: no competition logos fetched, and what slides out changes at once (no fold first). */
    static boolean testing;

    final OverlayBug.Style[] styles = OverlayBug.Style.values();
    final List<String[]> comps = TrySamples.competitions(Competitions.all());
    int styleAt, compAt, teamsAt, sizeAt;
    String chKey;
    /** The place being tried by hand (a copy: kept only on Save), and whether it was changed here. */
    BoardPlace place;
    boolean placeChanged, saved;
    int hs = 1, as;
    static final int PLAYING = 0, HALF = 1, FULL = 2;
    int phase = PLAYING;
    private long clockFrom;
    private int clockStart, clockHalf = 1, announced;
    private TrySamples.Clock clock = TrySamples.Clock.RUN;
    boolean up = true;

    FrameLayout stage;
    OverlayBug bug;
    BoardDrop drop;
    BroadcastView fullTime;
    TextView note;
    private Bitmap homeCrest, awayCrest, compPic;
    /** The competition's logo asked for (its address: null when it has none), and how large it is fetched (dp). */
    String logoAsked;
    static final int LOGO_DP = 128;
    private float d;
    private int tuck, sideGap, sideMax;
    private boolean sideLeft;
    ScoreBoard.Drop lastDrop;
    private final List<List<TextView>> chipRows = new ArrayList<>();

    private final Runnable tick = this::clockTick, hideDrop = this::hideDrop;

    /** Opens it, for a channel's own place (null: from Settings, the look and the size for every channel). */
    static void open(Context c, String channelKey) {
        Intent i = new Intent(c, TryBoardsActivity.class);
        if (channelKey != null) i.putExtra(CHANNEL, channelKey);
        if (!(c instanceof Activity)) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(i);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        d = getResources().getDisplayMetrics().density;
        chKey = getIntent().getStringExtra(CHANNEL);
        OverlayBug.Style now = ScoreBoard.style(this);
        for (int i = 0; i < styles.length; i++) if (styles[i] == now) styleAt = i;
        for (int i = 0; i < comps.size(); i++) if ("eng.1".equals(comps.get(i)[0])) compAt = i;
        sizeAt = sizeIndex(sizeNow());
        place = BoardPlace.from(chKey == null ? null : BoardPlace.get(this, chKey).json());

        stage = new Stage(this);
        bug = new OverlayBug(this);
        drop = new BoardDrop(this);
        stage.addView(drop, new FrameLayout.LayoutParams(1, 1));
        stage.addView(bug, new FrameLayout.LayoutParams(-2, Math.round(30 * d)));
        bug.game(TrySamples.GAME_ID);
        bug.goalLook(ScoreBoard.goalLook(this));
        drag();

        boolean wide = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(com.gathin.tvhomephone.R.color.ground));
        FrameLayout box = new FrameLayout(this);
        box.addView(stage, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER));
        root.addView(box, wide ? new LinearLayout.LayoutParams(0, -1, 3f) : new LinearLayout.LayoutParams(-1, -2));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(controls());
        root.addView(scroll, wide ? new LinearLayout.LayoutParams(0, -1, 2f) : new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        getWindow().getDecorView().setBackgroundColor(getColor(com.gathin.tvhomephone.R.color.ground));

        applyStyle();
        applyTeams();
        applyComp();
        restartClock(TrySamples.Clock.RUN);
    }

    @Override protected void onStart() {
        super.onStart();
        stage.removeCallbacks(tick);
        stage.post(tick);
    }

    @Override protected void onStop() {
        super.onStop();
        stage.removeCallbacks(tick);
        stage.removeCallbacks(hideDrop);
    }

    @Override protected void onDestroy() {
        endFullTime();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (fullTime != null) {
            endFullTime();
            return;
        }
        // Leaving: nothing kept.
        super.onBackPressed();
    }

    // ---- the controls -------------------------------------------------------------------------------------------------

    private View controls() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(16 * d);
        col.setPadding(pad, pad / 2, pad, pad * 2);
        col.addView(Ui.text(this, "Try scoreboards", 20, 0xFFFFFFFF, true));
        TextView line = Ui.text(this, "Every look, size and competition on a test board. Nothing changes until you save.", 13, 0x99FFFFFF, false);
        line.setPadding(0, Math.round(4 * d), 0, Math.round(4 * d));
        col.addView(line);
        note = Ui.text(this, "", 13, 0xFFFFD08A, false);
        col.addView(note);

        String[] names = new String[styles.length];
        for (int i = 0; i < names.length; i++) names[i] = styles[i].label;
        chips(col, "Style", names, styleAt, i -> {
            styleAt = i;
            applyStyle();
        }, null);
        names = new String[comps.size()];
        int[] dots = new int[comps.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = comps.get(i)[1];
            dots[i] = KitBoards.compColour(CompBug.forGame(comps.get(i)[0], comps.get(i)[1]), comps.get(i)[1]);
        }
        chips(col, "Competition", names, compAt, i -> {
            compAt = i;
            applyComp();
        }, dots);
        names = new String[TrySamples.PAIRINGS.length];
        for (int i = 0; i < names.length; i++) names[i] = TrySamples.PAIRINGS[i].label();
        chips(col, "Teams", names, teamsAt, i -> {
            teamsAt = i;
            applyTeams();
        }, null);
        chips(col, "Size", ScoreBoard.SIZE_NAMES, sizeAt, i -> {
            sizeAt = i;
            // a size named: the board back in its own corner at that size, as the menu's Size does when not placed by hand
            if (place.board()) {
                place.bx = -1;
                placeChanged = true;
            }
            layoutBoard();
        }, null);
        if (chKey != null) {
            heading(col, "Height, width and position");
            TextView how = Ui.text(this, "Kept for this channel. Drag the board on the picture to move it.", 12, 0x99FFFFFF, false);
            col.addView(how);
            slider(col, "Height", v -> {
                pickUp();
                place.bh = BoardPlace.clamp(BoardPlace.MIN_H + (BoardPlace.MAX_H - BoardPlace.MIN_H) * v, BoardPlace.MIN_H, BoardPlace.MAX_H);
                place.by = BoardPlace.clamp(place.by, 0, Math.max(0, 1 - place.bh));
            });
            slider(col, "Width", v -> {
                pickUp();
                place.bw = BoardPlace.clamp(BoardPlace.MIN_BW + (BoardPlace.MAX_BW - BoardPlace.MIN_BW) * v, BoardPlace.MIN_BW, BoardPlace.MAX_BW);
                place.bx = BoardPlace.clamp(place.bx, 0, Math.max(0, 1 - place.bw));
            });
        } else {
            TextView how = Ui.text(this, "Height, width and position are kept for a channel: open Try scoreboards from the "
                    + "scoreboard's menu while a channel plays.", 12, 0x99FFFFFF, false);
            how.setPadding(0, Math.round(8 * d), 0, 0);
            col.addView(how);
        }
        names = new String[TrySamples.Moment.values().length];
        for (int i = 0; i < names.length; i++) names[i] = TrySamples.Moment.values()[i].label;
        chips(col, "Play", names, -1, i -> play(TrySamples.Moment.values()[i]), null);
        names = new String[TrySamples.Clock.values().length];
        for (int i = 0; i < names.length; i++) names[i] = TrySamples.Clock.values()[i].label;
        chips(col, "Clock", names, -1, i -> restartClock(TrySamples.Clock.values()[i]), null);

        TextView save = Ui.chip(this, "Save as my scoreboard", true);
        save.setOnClickListener(v -> save());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = Math.round(20 * d);
        col.addView(save, sp);
        TextView leave = Ui.chip(this, "Leave without saving", false);
        leave.setOnClickListener(v -> finish());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Math.round(10 * d);
        col.addView(leave, lp);
        return col;
    }

    interface Pick {
        void at(int i);
    }

    interface Slide {
        void to(float v);
    }

    private void heading(LinearLayout col, String s) {
        TextView t = Ui.text(this, s.toUpperCase(Locale.UK), 12, 0xCCE4E6F5, true);
        t.setLetterSpacing(0.1f);
        t.setPadding(0, Math.round(16 * d), 0, Math.round(6 * d));
        col.addView(t);
    }

    /** A heading and a line of chips, the chosen one white (at -1: buttons, none chosen). */
    private void chips(LinearLayout col, String title, String[] names, int at, Pick pick, int[] dots) {
        heading(col, title);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout line = new LinearLayout(this);
        hsv.addView(line);
        List<TextView> row = new ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            int k = i;
            TextView t = Ui.chip(this, names[i], i == at);
            if (dots != null) {
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(dots[i]);
                int s = Math.round(10 * d);
                dot.setSize(s, s);
                t.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
                t.setCompoundDrawablePadding(Math.round(8 * d));
            }
            t.setOnClickListener(v -> {
                pick.at(k);
                if (at >= 0) for (int j = 0; j < row.size(); j++) restyle(row.get(j), j == k);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.rightMargin = Math.round(8 * d);
            line.addView(t, lp);
            row.add(t);
        }
        chipRows.add(row);
        col.addView(hsv, new LinearLayout.LayoutParams(-1, -2));
    }

    private void restyle(TextView t, boolean on) {
        t.setTextColor(on ? 0xFF0A0D33 : 0xFFFFFFFF);
        t.setBackground(Ui.touch(this, false, on ? 0xFFFFFFFF : 0x1FFFFFFF, 20));
    }

    private void slider(LinearLayout col, String label, Slide slide) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Ui.text(this, label, 14, 0xFFFFFFFF, false);
        r.addView(t, new LinearLayout.LayoutParams(Math.round(64 * d), -2));
        SeekBar s = new SeekBar(this);
        s.setMax(100);
        s.setProgress(30);
        s.setContentDescription(label);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int v, boolean user) {
                if (!user) return;
                slide.to(v / 100f);
                placeChanged = true;
                layoutBoard();
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}

            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        r.addView(s, new LinearLayout.LayoutParams(0, -2, 1f));
        col.addView(r);
    }

    /** Moved on the picture with a finger (a channel's own place: placed by hand from where it is). */
    private void drag() {
        float[] from = new float[4];
        bug.setOnTouchListener((v, e) -> {
            if (chKey == null || stage.getWidth() <= 0) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                pickUp();
                from[0] = e.getRawX();
                from[1] = e.getRawY();
                from[2] = place.bx;
                from[3] = place.by;
                return true;
            }
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float w = place.bw > 0 ? place.bw : bug.getWidth() / (float) stage.getWidth();
                place.moveBoard(from[2] + (e.getRawX() - from[0]) / stage.getWidth(), from[3] + (e.getRawY() - from[1]) / stage.getHeight(), w);
                placeChanged = true;
                layoutBoard();
                return true;
            }
            return e.getActionMasked() == MotionEvent.ACTION_UP;
        });
    }

    /** Placed by hand from where it is now (as the menu's Height and Width pick it up). */
    void pickUp() {
        if (place.board() || stage.getWidth() <= 0 || stage.getHeight() <= 0) return;
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        int h = bug.getHeight() > 0 ? bug.getHeight() : Math.max(1, b.height);
        place.bh = BoardPlace.clamp(h / (float) stage.getHeight(), BoardPlace.MIN_H, BoardPlace.MAX_H);
        place.bx = 0;
        place.moveBoard(b.leftMargin / (float) stage.getWidth(), b.topMargin / (float) stage.getHeight(),
                Math.max(1, bug.getWidth()) / (float) stage.getWidth());
    }

    // ---- what is tried -----------------------------------------------------------------------------------------------

    OverlayBug.Style style() {
        return styles[styleAt];
    }

    String[] comp() {
        return comps.get(compAt);
    }

    TrySamples.Pairing pairing() {
        return TrySamples.PAIRINGS[teamsAt];
    }

    private float sizeNow() {
        String own = chKey == null ? null : ChannelOverlays.opt(this, chKey, "size");
        try {
            return own != null ? Float.parseFloat(own) : ScoreBoard.size(this);
        } catch (NumberFormatException e) {
            return ScoreBoard.size(this);
        }
    }

    static int sizeIndex(float v) {
        int best = 1;
        for (int i = 0; i < ScoreBoard.SIZES.length; i++) if (Math.abs(ScoreBoard.SIZES[i] - v) < Math.abs(ScoreBoard.SIZES[best] - v)) best = i;
        return best;
    }

    private void applyStyle() {
        bug.custom(null);
        bug.style(style());
        layoutBoard();
    }

    private void applyComp() {
        String[] c = comp();
        bug.competition(c[0], c[1]);
        // the board shows the competition's monogram until its logo comes (CompIcons cuts its icon from it)
        compPic = null;
        bug.crests(homeCrest, awayCrest, null);
        bug.competitionLight(null);
        logoAsked = Competitions.logo(c[0]);
        if (!testing) logo(logoAsked, c[0], false);
        // where the icon is solid only on the logo for light grounds (the Premier League's lion), that one too
        String light = com.gathin.broadcast.CompIcons.wantsLight(c[0], c[1]) ? com.gathin.broadcast.CompIcons.lightUrl(logoAsked) : null;
        if (!testing && light != null) logo(light, c[0], true);
        bug.set(look());
        layoutBoard();
    }

    /**
     * The competition's own logo for the board (Glide's cache, as the app's pictures), set if it is still the one tried: for
     * dark grounds, or (light) for light grounds.
     */
    private void logo(String url, String slug, boolean light) {
        if (url == null) return;
        int px = Math.round(LOGO_DP * d);
        try {
            com.bumptech.glide.Glide.with(this).asBitmap().load(url).into(new com.bumptech.glide.request.target.CustomTarget<Bitmap>(px, px) {
                @Override public void onResourceReady(Bitmap b, com.bumptech.glide.request.transition.Transition<? super Bitmap> t) {
                    if (isDestroyed() || !slug.equals(comp()[0])) return;
                    if (light) {
                        bug.competitionLight(b);
                        bug.invalidate();
                    } else {
                        compPic = b;
                        bug.crests(homeCrest, awayCrest, compPic);
                    }
                    layoutBoard();
                }

                @Override public void onLoadCleared(android.graphics.drawable.Drawable p) {}
            });
        } catch (RuntimeException ignored) {
            // its name then
        }
    }

    private void applyTeams() {
        TrySamples.Pairing p = pairing();
        bug.names(p.home.name, p.away.name);
        bug.teams(p.home.id, p.away.id);
        int px = Math.round(64 * d);
        homeCrest = TrySamples.crest(p.home, px);
        awayCrest = TrySamples.crest(p.away, px);
        bug.crests(homeCrest, awayCrest, compPic);
        if (drop.isOut()) drop.gone();
        bug.set(look());
        layoutBoard();
    }

    private static String hex(int c) {
        return c == 0 ? "" : String.format(Locale.ROOT, "%06x", c & 0xFFFFFF);
    }

    /** The made-up game the pop-outs are built for (ScoreBoard's own builders take one). */
    Game game() {
        TrySamples.Pairing p = pairing();
        Game g = new Game();
        g.id = TrySamples.GAME_ID;
        g.slug = comp()[0];
        g.leagueName = comp()[1];
        g.home = p.home.code;
        g.away = p.away.code;
        g.homeName = p.home.name;
        g.awayName = p.away.name;
        g.homeId = p.home.id;
        g.awayId = p.away.id;
        g.homeColor = hex(p.home.body);
        g.homeAlt = hex(p.home.alt);
        g.awayColor = hex(p.away.body);
        g.awayAlt = hex(p.away.alt);
        g.homeScore = hs;
        g.awayScore = as;
        g.state = phase == FULL ? Game.POST : Game.LIVE;
        return g;
    }

    /** The board's words now: the clubs, the score, the clock or HT and FT, the minutes added. */
    OverlayBug.Look look() {
        TrySamples.Pairing p = pairing();
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = p.home.code;
        l.away = p.away.code;
        l.tag = tag(comp());
        l.homeColour = OverlayBug.colour(hex(p.home.body), hex(p.home.alt));
        l.awayColour = OverlayBug.colour(hex(p.away.body), hex(p.away.alt));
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

    private static String tag(String[] comp) {
        for (String[] l : Espn.LEAGUES) if (l[0].equals(comp[0])) return l[1];
        return comp[1].toUpperCase(Locale.ROOT);
    }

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

    private void clockTick() {
        bug.set(look());
        stage.postDelayed(tick, 500);
    }

    // ---- the moments --------------------------------------------------------------------------------------------------

    /** A moment by the board's own entry points (as ScoreBoard plays it over a match). */
    void play(TrySamples.Moment m) {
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
                if (!up || bug.getVisibility() != View.VISIBLE) play(TrySamples.Moment.OPEN);
                bug.goalLook(ScoreBoard.goalLook(this));
                bug.teams(p.home.id, p.away.id);
                bug.goal(side);
                try {
                    com.gathin.broadcast.Sfx.goal(this, PlayerIntro.goalSound(this));
                } catch (RuntimeException ignored) {
                    // no sound this time
                }
                if (side == 1) hs++;
                else as++;
                bug.set(look());
                ScoreBoard.Drop dr = ScoreBoard.goalDrop(game(), new String[]{"try|" + hs + "-" + as, TrySamples.SCORER, minute(),
                        side == 1 ? "home" : "away", ""});
                dr.photo = TrySamples.player(side == 1 ? p.home.crestColour() : p.away.crestColour(), Math.round(96 * d));
                stage.postDelayed(() -> show(dr), Math.max(0, bug.bandLeft(System.currentTimeMillis())) + 300);
                break;
            }
            case YELLOW:
                show(card("YELLOW CARD", BoardDrop.CARD_YELLOW, 2, TrySamples.BOOKED));
                break;
            case RED:
                show(card("RED CARD", ScoreBoard.colour("red"), 1, TrySamples.SENT_OFF));
                break;
            case SUB: {
                List<String[]> rows = new ArrayList<>();
                for (String[] r : TrySamples.subRows("1")) rows.add(new String[]{r[0], r[1].replace("'", ""), r[2], r[3], r[4], r[5], r[6]});
                ScoreBoard.Drop dr = ScoreBoard.subDrop(game(), rows);
                dr.own = true;
                if (dr.subs.onFaces.length > 0) dr.subs.onFaces[0] = TrySamples.player(p.home.crestColour(), Math.round(96 * d));
                show(dr);
                break;
            }
            case ADDED: {
                int end = clockHalf <= 1 ? 45 : 90;
                long secs = clockStart + (SystemClock.uptimeMillis() - clockFrom) / 1000;
                if (phase != PLAYING || secs < end * 60L) {
                    clockStart = end * 60;
                    clockFrom = SystemClock.uptimeMillis();
                    phase = PLAYING;
                }
                announced = TrySamples.ADDED_MINS;
                bug.set(look());
                ScoreBoard.Drop dr = ScoreBoard.addedDrop(game(), "+" + TrySamples.ADDED_MINS);
                if (dr != null) dr.own = true;
                show(dr);
                break;
            }
            case HALF_TIME:
                phase = HALF;
                bug.set(look());
                show(moment("ht"));
                break;
            case FULL_TIME:
                phase = FULL;
                bug.set(look());
                show(moment("ft"));
                break;
            case TABLE:
                phase = FULL;
                bug.set(look());
                fullTimeTable();
                break;
            case PENS: {
                List<Boolean> h = new ArrayList<>(), a = new ArrayList<>();
                for (boolean x : TrySamples.PENS_HOME) h.add(x);
                for (boolean x : TrySamples.PENS_AWAY) a.add(x);
                phase = FULL;
                bug.set(look());
                bug.pens(h, a);
                layoutBoard();
                break;
            }
            default:
                break;
        }
    }

    private String minute() {
        long secs = clockStart + (SystemClock.uptimeMillis() - clockFrom) / 1000;
        return Math.max(1, secs / 60 + 1) + "'";
    }

    private ScoreBoard.Drop own(String chip, int colour) {
        TrySamples.Pairing p = pairing();
        ScoreBoard.Drop dr = new ScoreBoard.Drop();
        dr.chip = chip;
        dr.colour = colour;
        dr.own = true;
        dr.gameId = TrySamples.GAME_ID;
        dr.homeColour = OverlayBug.colour(hex(p.home.body), hex(p.home.alt));
        dr.awayColour = OverlayBug.colour(hex(p.away.body), hex(p.away.alt));
        return dr;
    }

    private ScoreBoard.Drop card(String chip, int colour, int side, String who) {
        ScoreBoard.Drop dr = own(chip, colour);
        dr.side = side;
        dr.line = who + " " + minute();
        dr.title = dr.line;
        return dr;
    }

    private ScoreBoard.Drop moment(String kind) {
        TrySamples.Pairing p = pairing();
        ScoreBoard.Drop dr = own(ScoreBoard.chip(kind), ScoreBoard.PLAIN);
        dr.title = p.home.name + " " + hs + "–" + as + " " + p.away.name;
        return dr;
    }

    /** Out beside the board (what is out folds first), for the alerts' time. */
    void show(ScoreBoard.Drop dr) {
        if (dr == null) return;
        dr.homeCrest = homeCrest;
        dr.awayCrest = awayCrest;
        lastDrop = dr;
        stage.removeCallbacks(hideDrop);
        if (drop.isOut() && !testing) {
            drop.fold(() -> out(dr));
            return;
        }
        if (drop.isOut()) drop.gone();
        out(dr);
    }

    private void out(ScoreBoard.Drop dr) {
        if (dr != lastDrop) return;
        layoutBoard();
        int bh = boardH();
        float unit = unit();
        boolean pictured = dr.photo != null || dr.subs != null;
        int head = Math.min(Math.round(bh * 0.55f), ((FrameLayout.LayoutParams) bug.getLayoutParams()).topMargin);
        drop.place(bug.stripLook(), unit * ScoreBoard.TEXT, tuck, sideLeft, pictured ? head : 0);
        drop.alone(false);
        drop.strap(0);
        boolean many = dr.subs != null && Math.max(dr.subs.on.length, dr.subs.off.length) > 1;
        int w = drop.widthFor(dr, bh, many ? Math.max(ScoreBoard.shortRoom(bh, sideMax), Math.min(sideMax, bh * 16)) : ScoreBoard.shortRoom(bh, sideMax));
        beside(w, pictured ? head : 0);
        drop.show(dr);
        stage.postDelayed(hideDrop, drop.showFor(7_000L));
    }

    private void hideDrop() {
        if (drop.isOut()) drop.fold(null);
    }

    private void fullTimeTable() {
        endFullTime();
        TrySamples.Pairing p = pairing();
        try {
            org.json.JSONObject cfg = TrySamples.fullTime(p, comp()[0], comp()[1], hs, as, style().name(), Math.round(64 * d));
            fullTime = BroadcastView.page(this, "fulltime", cfg, v -> {
                if (v == fullTime) endFullTime();
            });
            stage.addView(fullTime, new FrameLayout.LayoutParams(-1, -1));
        } catch (org.json.JSONException | RuntimeException e) {
            fullTime = null;
            note.setText("The full-time table could not be shown");
        }
    }

    void endFullTime() {
        BroadcastView v = fullTime;
        fullTime = null;
        if (v != null) {
            v.stop();
            stage.removeView(v);
        }
    }

    // ---- saving -------------------------------------------------------------------------------------------------------

    /**
     * Save as my scoreboard: what the scoreboard's menu saves: the look (every channel), the size named (this channel's
     * own from the player's menu, else every channel's), and on a channel the place by hand; only what was changed here.
     */
    void save() {
        ScoreBoard.setStyle(this, style());
        float size = ScoreBoard.SIZES[sizeAt];
        if (sizeIndex(sizeNow()) != sizeAt) {
            if (chKey != null) ChannelOverlays.setOpt(this, chKey, "size", Float.toString(size));
            else ScoreBoard.setSize(this, size);
        }
        if (chKey != null && placeChanged) {
            BoardPlace kept = BoardPlace.get(this, chKey);
            kept.bx = place.bx;
            kept.by = place.by;
            kept.bh = place.bh;
            kept.bw = place.bw;
            BoardPlace.put(this, chKey, kept);
        }
        saved = true;
        note.setText("Saved: " + style().label + ", " + ScoreBoard.SIZE_NAMES[sizeAt] + ". Your scoreboard looks like this now.");
    }

    // ---- the board on the picture -------------------------------------------------------------------------------------

    /** The picture's scale: the stage as wide as a phone on its side, its sizes in proportion. */
    private float scale() {
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        int across = Math.max(dm.widthPixels, dm.heightPixels);
        return stage.getWidth() > 0 && across > 0 ? stage.getWidth() / (float) across : 1f;
    }

    private int boardH() {
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        return Math.max(1, b.height);
    }

    private float unit() {
        if (bug.kind() == CompBug.Kind.TILES) return boardH() / com.gathin.broadcast.TilesBoard.TALL;
        return boardH() / Math.max(1f, bug.tall());
    }

    /** Where ScoreOverlay puts it: placed by hand, else its own corner at the size named (Stacked taller). */
    void layoutBoard() {
        int fw = stage.getWidth(), fh = stage.getHeight();
        if (fw <= 0 || fh <= 0) return;
        float s = scale();
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        int w, h, left, top;
        if (place.board()) {
            h = Math.max(Math.round(12 * d * s), Math.round(place.bh * fh));
            w = place.bw > 0 ? Math.max(Math.round(20 * d * s), Math.round(place.bw * fw)) : FrameLayout.LayoutParams.WRAP_CONTENT;
            int ww = w > 0 ? w : bug.natural(h);
            left = Math.max(0, Math.min(Math.round(place.bx * fw), fw - Math.min(ww, fw)));
            top = Math.max(0, Math.min(Math.round(place.by * fh), fh - Math.min(h, fh)));
        } else {
            h = Math.max(1, Math.round(30 * d * ScoreBoard.SIZES[sizeAt] * bug.tall() * s));
            w = FrameLayout.LayoutParams.WRAP_CONTENT;
            left = Math.round(14 * d * s);
            top = Math.round(12 * d * s);
        }
        w = bug.withTab(w, h);
        if (b.width != w || b.height != h || b.leftMargin != left || b.topMargin != top) {
            b.width = w;
            b.height = h;
            b.leftMargin = left;
            b.topMargin = top;
            bug.setLayoutParams(b);
        }
        int bw = w > 0 ? w : bug.natural(h);
        float unit = unit();
        OverlayBug.StripLook look = bug.stripLook();
        tuck = look.apart ? 0 : Math.round(Math.min(8 * d, h * look.round)) + 1;
        sideGap = look.apart ? Math.round(3 * d) : 0;
        if (bug.kind() == CompBug.Kind.TILES) {
            tuck = Math.round(com.gathin.broadcast.TilesBoard.join(unit).plug);
            sideGap = 0;
        }
        int margin = Math.round(4 * d), roomL = left - margin, roomR = fw - margin - (left + bw);
        sideLeft = ScoreBoard.outLeft(roomL, roomR, unit);
        int room = Math.max(Math.round(unit * 3), Math.min(Math.round(unit * 15), sideLeft ? roomL : roomR) - sideGap);
        if (bug.kind() == CompBug.Kind.TILES) room = Math.min(room, Math.max(Math.round(unit * 3), Math.round(fw * 0.45f)));
        sideMax = room + tuck;
        if (drop.isOut()) beside(drop.getLayoutParams().width, 0);
    }

    private void beside(int w, int head) {
        FrameLayout.LayoutParams b = (FrameLayout.LayoutParams) bug.getLayoutParams();
        int bh = boardH(), bw = b.width > 0 ? b.width : bug.getWidth() > 0 ? bug.getWidth() : bug.natural(bh);
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) drop.getLayoutParams();
        if (bug.kind() == CompBug.Kind.TILES) {
            com.gathin.broadcast.TilesBoard.Join j = com.gathin.broadcast.TilesBoard.join(unit());
            int inset = Math.round(j.tileInset), at = sideLeft ? b.leftMargin + inset : b.leftMargin + bw - inset;
            int stripTop = b.topMargin + Math.round(j.top);
            l.width = w;
            l.height = Math.round(j.height) + head;
            l.leftMargin = sideLeft ? at + tuck - w : at - tuck;
            l.topMargin = stripTop - head;
        } else {
            l.width = w;
            l.height = bh + head;
            l.leftMargin = sideLeft ? b.leftMargin + tuck - sideGap - w : b.leftMargin + bw - tuck + sideGap;
            l.topMargin = b.topMargin - head;
        }
        drop.setLayoutParams(l);
    }

    /** The picture: a stand-in pitch, 16:9, drawn once for its size. */
    private final class Stage extends FrameLayout {
        private Bitmap pitch;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect whole = new Rect();

        Stage(Context c) {
            super(c);
            setWillNotDraw(false);
            setClipChildren(false);
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            int fw = w, fh = Math.round(w * 9f / 16f);
            if (MeasureSpec.getMode(hs) != MeasureSpec.UNSPECIFIED && h > 0 && fh > h) {
                fh = h;
                fw = Math.round(h * 16f / 9f);
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(fw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(fh, MeasureSpec.EXACTLY));
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            pitch = null;
            post(TryBoardsActivity.this::layoutBoard);
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            if (pitch == null) pitch = EditorStill.pitch(w, h);
            whole.set(0, 0, w, h);
            c.drawBitmap(pitch, null, whole, paint);
        }
    }

    /** For the tests: the board's words now, in lower case. */
    String lookWords() {
        OverlayBug.Look l = bug.look();
        return (l.home + " " + l.score + " " + l.away + " " + l.clock + " " + l.added).toLowerCase(Locale.ROOT);
    }
}
