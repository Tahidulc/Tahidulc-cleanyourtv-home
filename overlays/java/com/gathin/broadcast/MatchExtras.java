package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.View;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The board's three match extras, the same on Homefield TV and the phone: Player in focus (Spotlight, SpotlightBar), cards
 * and bans (Bans, BanTab) and a tie's aggregate (TwoLegs, AggBar). Each app hands it the board's game, its reads as they
 * come (each with its AsSeen stamp: nothing is used before the picture has reached it), and once a second where the board
 * and the picture are and whether anything of the board's own is out; it decides what is shown and where, and places its
 * three views in the host's layout (a FrameLayout, top-left margins).
 *
 * <p>One of the spotlight and the tabs at a time, never while anything of the board's own is out (a pop-up, the stats,
 * the line-ups, the menu: the host's busy), each yielding at once when it comes; the aggregate bar beside the board
 * (under it at the top of the picture, over it at the foot), the tabs beyond it, the spotlight where the family's
 * pop-ups go (PopUps.at), the aggregate bar stepping aside while the spotlight is over it. Nothing is read here: the
 * season's yellow cards are the host's one roster read a game (wantsSeason, seasonOf), off the main thread.
 */
public final class MatchExtras {
    /** How long after anything of the board's own a tab may come (the spotlight waits Spotlight.CLEAR_MS). */
    static final long SETTLE_MS = 4_000L;
    /** The most tabs waiting (the oldest go). */
    static final int MOST_WAITING = 4;

    public final SpotlightBar spot;
    public final BanTab ban;
    public final AggBar agg;

    /** A player's photo for the host to find (off the main thread), handed back on the main thread; nothing when none. */
    public interface Faces {
        void photo(String name, String club, String espnId, java.util.function.Consumer<Bitmap> got);
    }

    /** The board's game as the extras need it. */
    public static final class Match {
        public String id = "", slug = "", homeName = "", awayName = "", homeId = "", awayId = "";
        public int homeColour = 0xFF3A3F55, awayColour = 0xFF3A3F55;
        public Bitmap homeCrest, awayCrest;
        /** The side the family follows (1 home, 2 away, 0 neither). */
        public int followed;
        /** Each side's matchweek in the competition ({0, home, away}: Bans' rules). */
        public int[] weeks = {0, 20, 20};
    }

    /** One read as the picture reaches it: both sides' players, the cards so far, the minutes of the goals and cards. */
    static final class Snap {
        final List<Spotlight.Player> players;
        final List<Bans.Card> cards;
        final List<Integer> moments;

        Snap(List<Spotlight.Player> players, List<Bans.Card> cards, List<Integer> moments) {
            this.players = players;
            this.cards = cards;
            this.moments = moments;
        }
    }

    /** Where things stand this second, as the host has them. */
    public static final class Now {
        public long now;
        /** Where the picture is (AsSeen): the reads it has reached. */
        public AsSeen.Picture picture;
        /** The board's clock as shown ("58:20"), live or not, its half time, a shootout; its score (-1 not known). */
        public String clock = "";
        public boolean live, halftime, shootout;
        public int home = -1, away = -1;
        /** Extra time's words on the board's clock ("" none: TwoLegs.etWords). */
        public String et = "";
        /** The board up (not on its way away), and anything of its own out or moving (pop-ups, stats, line-ups, menu). */
        public boolean boardUp, busy;
        /** The picture's place in the host's layout, and the board's there, px. */
        public int frameX, frameY, frameW, frameH, boardX, boardY, boardW, boardH;
        /** The board's row (its unit), px. */
        public int row;
        /** The board's colours (PreStrip.Look), light: a white body (the Sky boards'), lite: plain fades. */
        public PreStrip.Look look;
        public boolean light, lite;
        /** Where the family's pop-ups go for a board where this one is (PopUps' kept place). */
        public String popPlace = "";
        /** The family's switches; saidByCard: a booking's own pop-up already says a ban (the phone's milestones). */
        public boolean spotOn = true, bansOn = true, aggOn = true, saidByCard;
    }

    private final Faces faces;
    private Match match = new Match();
    private final AsSeen.Reads<Snap> reads = new AsSeen.Reads<>();
    private List<String[]> homeRows = new ArrayList<>(), awayRows = new ArrayList<>(), events = new ArrayList<>();
    private Map<String, Spotlight.Stats> fotmob;
    private Map<String, Integer> season;
    private boolean seasonAsked;
    private TwoLegs.Tie tie;
    private final Spotlight.Run spotRun = new Spotlight.Run();
    private final Bans.Run banRun = new Bans.Run();
    private long lastBusy = Long.MIN_VALUE / 4, spotUntil, banUntil;

    public MatchExtras(Context c, Faces faces) {
        this.faces = faces;
        spot = new SpotlightBar(c);
        ban = new BanTab(c);
        agg = new AggBar(c);
    }

    /** The three views, for the host to add to its layout (FrameLayout params, top-left). */
    public View[] views() {
        return new View[]{agg, ban, spot};
    }

    // ---- what the host hands it ---------------------------------------------------------------------------------------

    /** The board's game (another one: all it had goes; the same one: its names, colours and crests as they are now). */
    public void game(Match m) {
        Match g = m == null ? new Match() : m;
        if (!g.id.equals(match.id)) {
            reset();
            spotRun.game(g.id);
            banRun.game(g.id);
        }
        match = g;
    }

    public Match match() {
        return match;
    }

    /** A summary read as it came (its line-ups' rows, its events), stamped for the picture (AsSeen). */
    public void read(AsSeen.Stamp stamp, List<String[]> home, List<String[]> away, List<String[]> evs) {
        if (home != null && !home.isEmpty()) homeRows = new ArrayList<>(home);
        if (away != null && !away.isEmpty()) awayRows = new ArrayList<>(away);
        if (evs != null) events = new ArrayList<>(evs);
        snap(stamp);
    }

    /** FotMob's players' figures as read (Spotlight.fotmob: the same read the board takes), stamped for the picture. */
    public void fotmob(AsSeen.Stamp stamp, Map<String, Spotlight.Stats> stats) {
        if (stats == null || stats.isEmpty()) return;
        fotmob = stats;
        if (!homeRows.isEmpty() || !awayRows.isEmpty()) snap(stamp);
    }

    private void snap(AsSeen.Stamp stamp) {
        if (stamp == null) return;
        reads.add(stamp, new Snap(Spotlight.players(homeRows, awayRows, fotmob), Bans.cards(events), moments(events)));
    }

    /** A tie as read (ESPN's, else FotMob's): kept while it says the second leg with its first leg's score. */
    public void tie(TwoLegs.Tie t) {
        if (t != null && t.second()) tie = t;
    }

    public TwoLegs.Tie tie() {
        return tie;
    }

    /** Whether the host should read the squads' season now (once a game, a competition whose rule is known, its switch on). */
    public boolean wantsSeason(boolean bansOn) {
        if (seasonAsked || !bansOn || match.id.isEmpty() || !Bans.known(match.slug) || match.homeId.isEmpty() || match.awayId.isEmpty()) return false;
        seasonAsked = true;
        return true;
    }

    /** The squads' yellow cards this season (seasonOf), for game id. */
    public void season(String id, Map<String, Integer> yellows) {
        if (id != null && id.equals(match.id) && yellows != null && !yellows.isEmpty()) season = yellows;
    }

    /** Pure: both squads' yellow cards this season from their rosters (Bans.yellows), by id and name. */
    public static Map<String, Integer> seasonOf(JSONObject homeRoster, JSONObject awayRoster) {
        Map<String, Integer> out = new HashMap<>(Bans.yellows(homeRoster));
        out.putAll(Bans.yellows(awayRoster));
        return out;
    }

    /** Runs work at the lowest priority this thread allows, then as it was (the hosts' pool threads are shared). */
    public static void lowly(Runnable r) {
        int tid = android.os.Process.myTid(), was = android.os.Process.THREAD_PRIORITY_DEFAULT;
        try {
            was = android.os.Process.getThreadPriority(tid);
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_LOWEST);
        } catch (RuntimeException ignored) {
            // as it is
        }
        try {
            r.run();
        } finally {
            try {
                android.os.Process.setThreadPriority(was);
            } catch (RuntimeException ignored) {
                // as it was
            }
        }
    }

    /**
     * Pure: each side's matchweek ({0, home, away}) from the summary's table rows ({team id, name, rank, points, played}),
     * else from the date (Bans.matchweek).
     */
    public static int[] weeks(List<String[]> table, String homeId, String awayId, long kickoff) {
        Calendar cal = Calendar.getInstance();
        if (kickoff > 0) cal.setTimeInMillis(kickoff);
        int month = cal.get(Calendar.MONTH) + 1, day = cal.get(Calendar.DAY_OF_MONTH);
        int[] out = {0, 0, 0};
        String[] ids = {"", homeId, awayId};
        for (int side = 1; side <= 2; side++) {
            int played = 0;
            if (table != null) {
                for (String[] row : table) {
                    if (row == null || row.length < 5 || ids[side] == null || !ids[side].equals(row[0])) continue;
                    try {
                        played = Integer.parseInt(row[4].trim());
                    } catch (RuntimeException ignored) {
                        played = 0;
                    }
                }
            }
            out[side] = Bans.matchweek(played, month, day);
        }
        return out;
    }

    /** Pure: the minutes of the goals and cards among a summary's events (Spotlight.quiet). */
    static List<Integer> moments(List<String[]> events) {
        List<Integer> out = new ArrayList<>();
        if (events == null) return out;
        for (String[] e : events) {
            if (e == null || e.length < 2 || e[1] == null) continue;
            String w = e[1].toLowerCase(Locale.ROOT);
            boolean goal = w.contains("goal") && !w.contains("goal kick") || w.contains("penalty - scored");
            if (!goal && !w.contains("card")) continue;
            int m = Spotlight.minute(e[0]);
            if (m >= 0) out.add(m);
        }
        return out;
    }

    /** The game let go: everything it had, the views away. */
    public void reset() {
        reads.clear();
        homeRows = new ArrayList<>();
        awayRows = new ArrayList<>();
        events = new ArrayList<>();
        fotmob = null;
        season = null;
        seasonAsked = false;
        tie = null;
        spotRun.game("");
        banRun.game("");
        spotUntil = banUntil = 0;
        spot.gone();
        ban.gone();
        agg.gone();
    }

    /** Whether the spotlight or a tab is out (the host's own pop-ups go first: it yields to them at once). */
    public boolean out() {
        return spot.up() || ban.up();
    }

    // ---- each second ----------------------------------------------------------------------------------------------------

    /** This second: what is due as the picture is, shown or away, placed beside the board or where the pop-ups go. */
    public void tick(Now n) {
        if (n == null || !n.boardUp || match.id.isEmpty() || n.frameW <= 0 || n.frameH <= 0 || n.boardW <= 0) {
            if (n != null && n.busy) lastBusy = n.now;
            spot.show(false, 0, 0);
            ban.show(false, 0, 0);
            agg.show(false, 0, 0);
            return;
        }
        boolean lite = n.lite;
        spot.lite(lite);
        ban.lite(lite);
        agg.lite(lite);
        if (n.look != null) {
            spot.look(n.look);
            ban.look(n.look, n.light);
            agg.look(n.look, n.light);
        }
        if (n.busy) lastBusy = n.now;
        long since = n.now - lastBusy;
        Snap s = reads.pick(n.picture);
        int minute = n.live ? Spotlight.minute(n.clock) : -1;
        boolean inPlay = n.live && !n.halftime && !n.shootout && minute >= 0;
        // what is out goes when its time is up, something of the board's own comes, or its switch goes off
        if (spot.up() && (n.busy || n.now >= spotUntil || !n.spotOn || !inPlay)) spot.show(false, 0, 0);
        if (ban.up() && (n.busy || n.now >= banUntil || !n.bansOn)) ban.show(false, 0, 0);
        // the tabs the picture brings, each once
        if (s != null && inPlay) {
            banRun.at(minute, match.slug, s.players, season, match.weeks, s.cards, n.bansOn, n.bansOn, n.saidByCard);
            while (banRun.waiting.size() > MOST_WAITING) banRun.waiting.poll();
        }
        if (!n.bansOn) banRun.waiting.clear();
        int line = lineOf(n);
        boolean free = !n.busy && !spot.up() && !ban.up() && inPlay;
        if (free && since >= SETTLE_MS && !banRun.waiting.isEmpty()) {
            tab(banRun.waiting.poll(), n);
        } else if (free && n.spotOn && s != null && spotRun.due(minute, true, s.moments, since)) {
            Spotlight.Player p = Spotlight.pick(s.players, match.followed, spotRun.shown);
            if (p != null) {
                spotRun.took(minute, p);
                spotlight(p, n);
            }
        }
        if (spot.up()) placeSpot(n);
        if (ban.up()) placeTab(n, line);
        aggregate(n, line);
    }

    /** The line height of the bar and the tabs: half the board's row, within the picture's few per cent. */
    static int lineOf(Now n) {
        int least = Math.round(n.frameH * 0.03f), most = Math.round(n.frameH * 0.055f);
        return Math.max(8, Math.max(least, Math.min(most, Math.round(n.row * 0.5f))));
    }

    /** Whether the board stands in the top half of the picture (the extras then under it). */
    static boolean boardTop(Now n) {
        return n.boardY - n.frameY + n.boardH / 2f < n.frameH / 2f;
    }

    private static boolean boardLeft(Now n) {
        return n.boardX - n.frameX + n.boardW / 2f < n.frameW / 2f;
    }

    private void aggregate(Now n, int line) {
        TwoLegs.Line l = barLine(tie, match, n);
        if (l == null || n.busy) {
            agg.show(false, 0, 0);
            return;
        }
        AggBar.Data d = new AggBar.Data();
        d.line = l;
        d.crest = l.secondSide == 1 ? match.homeCrest : l.secondSide == 2 ? match.awayCrest : null;
        d.colour = l.secondSide == 1 ? match.homeColour : match.awayColour;
        agg.set(d);
        int[] r = aggRect(n, line);
        // stepping aside while the spotlight stands over its place
        if (spot.up() && overlaps(r, rectOf(spot))) {
            agg.show(false, 0, 0);
            return;
        }
        place(agg, r);
        agg.show(true, 0, boardTop(n) ? -r[3] * 0.4f : r[3] * 0.4f);
    }

    /**
     * Pure: what the aggregate bar says this second, or null for none: its switch on, a second leg known, the game in play
     * or at a break (not before kick-off nor over), never in a shootout (its own strip says it); the score the board's.
     */
    public static TwoLegs.Line barLine(TwoLegs.Tie tie, Match m, Now n) {
        if (tie == null || m == null || n == null || !n.aggOn || n.shootout || !(n.live || n.halftime)) return null;
        boolean et = n.et != null && !n.et.isEmpty();
        return TwoLegs.line(tie, n.home, n.away, m.homeName, m.awayName, et, TwoLegs.awayGoals(m.slug));
    }

    /** The aggregate bar's place {left, top, w, h}: by the board on the picture's side of it, on its near edge. */
    private int[] aggRect(Now n, int line) {
        int h = agg.tallFor(line), margin = Math.round(n.frameW * 0.02f);
        int w = Math.min(n.frameW - 2 * margin, Math.max(agg.widthFor(h), Math.round(n.boardW * 0.6f)));
        return beside(n, w, h, 0);
    }

    /** {left, top, w, h} for w x h by the board, past offset px of what is there already, inside the picture. */
    private static int[] beside(Now n, int w, int h, int offset) {
        int gap = Math.max(2, Math.round(n.row * 0.12f)), margin = Math.round(n.frameW * 0.02f);
        int x = boardLeft(n) ? n.boardX : n.boardX + n.boardW - w;
        x = Math.max(n.frameX + margin, Math.min(n.frameX + n.frameW - margin - w, x));
        int y = boardTop(n) ? n.boardY + n.boardH + gap + offset : n.boardY - gap - offset - h;
        return new int[]{x, y, w, h};
    }

    private void tab(Bans.Tab t, Now n) {
        if (t == null) return;
        BanTab.Data d = new BanTab.Data();
        d.tab = t;
        d.club = t.side == 1 ? match.homeName : match.awayName;
        d.colour = t.side == 1 ? match.homeColour : match.awayColour;
        d.crest = t.side == 1 ? match.homeCrest : match.awayCrest;
        ban.set(d);
        if (t.kind != Bans.TEAM && faces != null) {
            BanTab.Data mine = d;
            faces.photo(t.player, d.club, t.espnId, b -> {
                if (ban.data() == mine && b != null) ban.photo(b);
            });
        }
        banUntil = n.now + t.showFor();
        int[] r = tabRect(n, lineOf(n));
        place(ban, r);
        ban.show(true, 0, boardTop(n) ? -r[3] * 0.3f : r[3] * 0.3f);
    }

    private int[] tabRect(Now n, int line) {
        int h = ban.tallFor(Math.round(line * 1.25f)), margin = Math.round(n.frameW * 0.02f);
        int w = Math.min(n.frameW - 2 * margin, ban.widthFor(h));
        int offset = agg.up() ? agg.getLayoutParams().height + Math.max(2, Math.round(n.row * 0.12f)) : 0;
        return beside(n, w, h, offset);
    }

    private void placeTab(Now n, int line) {
        place(ban, tabRect(n, line));
    }

    private void spotlight(Spotlight.Player p, Now n) {
        SpotlightBar.Data d = new SpotlightBar.Data();
        d.player = p;
        d.club = p.side == 1 ? match.homeName : match.awayName;
        d.colour = p.side == 1 ? match.homeColour : match.awayColour;
        d.crest = p.side == 1 ? match.homeCrest : match.awayCrest;
        spot.set(d);
        if (faces != null) {
            SpotlightBar.Data mine = d;
            faces.photo(p.name, d.club, p.espnId, b -> {
                if (spot.data() == mine && b != null) spot.photo(b);
            });
        }
        spotUntil = n.now + Spotlight.SHOW_MS;
        placeSpot(n);
        int[] r = rectOf(spot);
        spot.show(true, 0, boardTop(n) ? r[3] * 0.3f : -r[3] * 0.3f);
    }

    /** The spotlight's place: where the family's pop-ups go (PopUps.at), clear of the board. */
    private void placeSpot(Now n) {
        int bar = Math.max(16, Math.round(n.frameH * 0.12f));
        int h = SpotlightBar.tallFor(bar), w = Math.min(Math.round(n.frameW * 0.9f), spot.widthFor(bar));
        int[] at = PopUps.at(n.popPlace, n.frameW, n.frameH, n.boardX - n.frameX, n.boardY - n.frameY, n.boardW, n.boardH, w, h);
        place(spot, new int[]{n.frameX + at[0], n.frameY + at[1], w, h});
    }

    /** A view's place {left, top, w, h} as last set. */
    private static int[] rectOf(View v) {
        android.view.ViewGroup.LayoutParams p = v.getLayoutParams();
        if (!(p instanceof FrameLayout.LayoutParams)) return new int[]{0, 0, 0, 0};
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) p;
        return new int[]{l.leftMargin, l.topMargin, l.width, l.height};
    }

    /** Pure: whether two places {left, top, w, h} overlap. */
    static boolean overlaps(int[] a, int[] b) {
        return a[2] > 0 && b[2] > 0 && a[0] < b[0] + b[2] && b[0] < a[0] + a[2] && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    /** A view to {left, top, w, h}: laid out again only when that changed. */
    private static void place(View v, int[] r) {
        android.view.ViewGroup.LayoutParams p = v.getLayoutParams();
        if (!(p instanceof FrameLayout.LayoutParams)) return;
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) p;
        if (l.leftMargin == r[0] && l.topMargin == r[1] && l.width == r[2] && l.height == r[3]) return;
        l.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
        l.leftMargin = r[0];
        l.topMargin = r[1];
        l.width = r[2];
        l.height = r[3];
        v.setLayoutParams(l);
    }

    // ---- previews and tests ---------------------------------------------------------------------------------------------

    /** Previews: this player in focus now, placed as the second n has it. */
    public void showSpotlight(Spotlight.Player p, Now n) {
        if (p == null || n == null) return;
        spotlight(p, n);
        spot.gone();
        spot.setVisibility(View.VISIBLE);
    }

    /** Previews: this tab out now. */
    public void showTab(Bans.Tab t, Now n) {
        if (t == null || n == null) return;
        tab(t, n);
        ban.gone();
        ban.setVisibility(View.VISIBLE);
    }

    /** Tests: the tabs waiting. */
    public int tabsWaiting() {
        return banRun.waiting.size();
    }

    /** Tests: the spotlights shown this game. */
    public int spotlights() {
        return spotRun.count();
    }
}
