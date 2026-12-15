package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.MyTeam;
import com.gathin.broadcast.MyTeamMark;
import com.gathin.broadcast.ScoreTicker;
import com.gathin.broadcast.UpNextCard;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.Clubs;
import com.gathin.tvhomephone.sports.Competitions;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Events;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.OnAir;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The player's board's three extras, as Homefield TV's (its BoardExtras): the live score ticker along the foot of the
 * picture (ScoreTicker: other games today, from the scoreboards the app has read already, never a read of its own), the
 * "Up next" card by the board from the 85th minute (UpNextCard: the next game on this channel, or a followed club's game
 * live on another channel, a tap switching to it), and my team's colours (MyTeam: the board, its pop-outs and strip in
 * the club's colour while it plays, the FOLLOWING tag, a short celebration as its goals reach the picture).
 *
 * <p>ScoreOverlay keeps one, its views on the player's layout just over the board's; each shows only where nothing of the
 * board is, and never over a page or pop-up on the picture.
 */
final class MatchExtras {
    /** What it asks of the player's board. */
    interface Host {
        /** The football game on the board as the picture shows it (null: none). */
        Game game();

        /** The board up (shown, not closing) and where it is on the layout {x, y, w, h}; null: not laid out. */
        boolean boardShown();

        int[] board();

        /** The picture on the layout {x, y, w, h}. */
        float[] picture();

        /** The minute the board's clock shows (-1: none), and whether its full time is shown. */
        int minute();

        boolean fullTime();

        /** Something out of the board (an alert, the stats, the line-ups) or over the picture (a pop-up, a page, a menu). */
        boolean busy();

        /** A page or pop-up over the picture, a menu, Move and resize, the small window: the ticker gives way. */
        boolean overPicture();

        /** The board's things on the layout the extras keep clear of (the pop-ups on screen, the logo's cover). */
        View[] around();

        Channel channel();

        /** The player to another channel (a tap on an ON NOW card). */
        void play(Channel ch);

        /** The board's pop-outs' look: {ground, ink, dim, block, light (1/0)}. */
        int[] look();

        /** My team's colour on the board (0: the look's own). */
        void teamColour(int c);
    }

    // ---- the settings (score_overlay; synced as on Homefield TV: SyncSettingsList) ----------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("score_overlay", Context.MODE_PRIVATE);
    }

    static boolean tickerOn(Context c) {
        return prefs(c).getBoolean(ScoreTicker.KEY, false);
    }

    static void setTickerOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(ScoreTicker.KEY, on).apply();
    }

    static boolean upNextOn(Context c) {
        return prefs(c).getBoolean(UpNextCard.KEY, true);
    }

    static void setUpNextOn(Context c, boolean on) {
        prefs(c).edit().putBoolean(UpNextCard.KEY, on).apply();
    }

    static String myTeamValue(Context c) {
        return prefs(c).getString(MyTeam.KEY, "");
    }

    static String[] myTeam(Context c) {
        return MyTeam.parse(myTeamValue(c));
    }

    static void setMyTeam(Context c, String value) {
        prefs(c).edit().putString(MyTeam.KEY, value == null ? "" : value).apply();
    }

    /**
     * Pure: the clubs the menu's My team offers, {setting, name}: Off, the starred clubs, then those in today's games,
     * each once, and the one picked if it is none of them.
     */
    static List<String[]> teamChoices(List<String[]> starred, List<Game> today, String now) {
        Map<String, String[]> byKey = new LinkedHashMap<>();
        byKey.put("", new String[]{"", "Off"});
        if (starred != null) for (String[] s : starred) if (s != null && s.length > 1) put(byKey, s[0], s[1], "");
        List<Game> games = today == null ? new ArrayList<>() : new ArrayList<>(today);
        List<String[]> rest = new ArrayList<>();
        for (Game g : games) {
            if (g == null) continue;
            rest.add(new String[]{g.homeId, full(g.homeFull, g.homeName, g.home), g.homeColor});
            rest.add(new String[]{g.awayId, full(g.awayFull, g.awayName, g.away), g.awayColor});
        }
        Collections.sort(rest, (a, b) -> a[1].compareToIgnoreCase(b[1]));
        for (String[] r : rest) put(byKey, r[0], r[1], r[2]);
        String[] mine = MyTeam.parse(now);
        if (mine != null) {
            boolean in = false;
            for (String[] v : byKey.values()) {
                String[] t = MyTeam.parse(v[0]);
                if (t != null && (!mine[0].isEmpty() && mine[0].equals(t[0]) || mine[1].equalsIgnoreCase(t[1]))) in = true;
            }
            if (!in) byKey.put("mine", new String[]{now, mine[1].isEmpty() ? "My team" : mine[1]});
        }
        return new ArrayList<>(byKey.values());
    }

    private static void put(Map<String, String[]> byKey, String id, String name, String colour) {
        if (name == null || name.trim().isEmpty()) return;
        String k = id != null && !id.isEmpty() ? id : name.trim().toLowerCase(Locale.ROOT);
        if (byKey.containsKey(k)) return;
        byKey.put(k, new String[]{MyTeam.words(id, name, colour), name.trim()});
    }

    private static String full(String a, String b, String c) {
        return a != null && !a.isEmpty() ? a : b != null && !b.isEmpty() ? b : c == null ? "" : c;
    }

    static int hex(String hex) {
        if (hex == null) return 0;
        String s = hex.trim().replace("#", "");
        if (s.length() != 6) return 0;
        try {
            return 0xFF000000 | Integer.parseInt(s, 16);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- the pure parts -------------------------------------------------------------------------------------------------

    /** A scoreboard read longer ago than this is not shown. */
    static final long STALE_MS = 15 * 60_000L;

    /** Pure: a game as the ticker's item. */
    static ScoreTicker.Item item(Game g) {
        int state = g.state == Game.LIVE ? ScoreTicker.LIVE : g.state == Game.POST ? ScoreTicker.POST : ScoreTicker.PRE;
        ScoreTicker.Item it = new ScoreTicker.Item(g.id, g.slug == null ? "" : g.slug, code(g.home, g.homeName), code(g.away, g.awayName),
                g.homeScore, g.awayScore, state, g.halftime, g.detail == null ? "" : g.detail);
        it.homeColour = hex(g.homeColor);
        it.awayColour = hex(g.awayColor);
        it.kickoff = g.kickoff;
        return it;
    }

    private static String code(String code, String name) {
        String s = code != null && !code.isEmpty() ? code : name == null ? "" : name;
        return s.length() > 4 ? s.substring(0, 3).toUpperCase(Locale.ROOT) : s.toUpperCase(Locale.ROOT);
    }

    /** Today's football as already read (memory only), in the competitions switched on. Off the main thread. */
    static List<Game> kept(Context c, long now) {
        List<Game> out = new ArrayList<>();
        Set<String> ids = new HashSet<>();
        LocalDate today = java.time.Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
        for (String[] l : Espn.LEAGUES) {
            if (c != null && !Competitions.on(c, l[0])) continue;
            Object[] k = Espn.kept(l[0], today);
            if (k == null || now - (Long) k[0] > STALE_MS) continue;
            @SuppressWarnings("unchecked") List<Game> games = (List<Game>) k[1];
            for (Game g : games) if (g.id != null && ids.add(g.id)) out.add(g);
        }
        return out;
    }

    /** Pure: the latest goal a game's read has for a side ({scorer, minute}). */
    static String[] lastGoal(Game g, int side) {
        String want = side == 1 ? "home" : "away";
        String[] out = {"", ""};
        if (g == null || g.goals == null) return out;
        for (String[] x : g.goals) {
            if (x == null || x.length < 4 || !want.equals(x[3])) continue;
            out[0] = x[1] == null ? "" : x[1];
            out[1] = x[2] == null ? "" : x[2];
        }
        return out;
    }

    /** Pure: the games that could be next on a channel: not started, within within of now, not the board's; soonest first. */
    static List<Game> upcoming(List<Game> all, String boardId, long now, long within) {
        List<Game> out = new ArrayList<>();
        if (all != null) for (Game g : all) {
            if (g == null || g.id == null || g.id.equals(boardId) || g.state != Game.PRE) continue;
            if (g.kickoff <= now || g.kickoff - now > within) continue;
            out.add(g);
        }
        out.sort((a, b) -> Long.compare(a.kickoff, b.kickoff));
        return out;
    }

    /** Pure: followed clubs' games live now (not at half time), not the board's; the latest to kick off first. */
    static List<Game> followedLive(List<Game> all, Collection<String> teams, String boardId) {
        List<Game> out = new ArrayList<>();
        if (all == null || teams == null || teams.isEmpty()) return out;
        for (Game g : all) {
            if (g == null || g.id == null || g.id.equals(boardId) || g.state != Game.LIVE || g.halftime) continue;
            if (g.involves(teams)) out.add(g);
        }
        out.sort((a, b) -> Long.compare(b.kickoff, a.kickoff));
        return out;
    }

    /** Whether game g is on channel ch: an event channel named for it, or its guide having it at its kick-off. */
    static boolean onChannel(Library lib, Channel ch, Game g) {
        if (ch == null || g == null) return false;
        String[][] clubs = {AlsoShowing.clubNames(g.homeName, g.homeFull), AlsoShowing.clubNames(g.awayName, g.awayFull)};
        if (AlsoShowing.names(AlsoShowing.channelWords(ch.name), clubs)) return true;
        Guide.Schedule s = lib == null ? null : lib.schedule(ch.key);
        int at = s == null ? -1 : s.at(g.kickoff + 60_000L);
        if (at < 0) return false;
        List<Game> one = new ArrayList<>();
        one.add(g);
        return OnAir.match(s.title[at], s.desc[at], s.start[at], s.stop[at], one) == g;
    }

    // ---- the views ---------------------------------------------------------------------------------------------------

    final ScoreTicker ticker;
    final UpNextCard upNext;
    final MyTeamMark mark;
    private final Context c;
    private final Host host;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final UpNextCard.Once once = new UpNextCard.Once();
    private boolean running;

    MatchExtras(Context c, Host host) {
        this.c = c;
        this.host = host;
        ticker = new ScoreTicker(c);
        ticker.setVisibility(View.GONE);
        upNext = new UpNextCard(c);
        upNext.tap(true);
        upNext.setVisibility(View.GONE);
        upNext.setOnClickListener(v -> tapped());
        mark = new MyTeamMark(c);
        mark.setVisibility(View.GONE);
    }

    /** Its views on the player's layout at index (the mark under the other two). */
    void addTo(FrameLayout root, int index) {
        root.addView(mark, index, new FrameLayout.LayoutParams(-1, -1));
        root.addView(ticker, index + 1, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
        root.addView(upNext, index + 2, new FrameLayout.LayoutParams(1, 1, Gravity.TOP | Gravity.START));
    }

    void start() {
        if (running) return;
        running = true;
        h.post(tick);
    }

    void stop() {
        running = false;
        h.removeCallbacksAndMessages(null);
        hide();
        MyTeam.use(0);
        host.teamColour(0);
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!running) return;
            try {
                tick(System.currentTimeMillis());
            } catch (RuntimeException ignored) {
                // the extras away this second; the board goes on
                hide();
            }
            h.postDelayed(this, 1_000L);
        }
    };

    void tick(long now) {
        Game g = host.game();
        team(g);
        tickerTick(g, now);
        upNextTick(g, now);
    }

    /** Everything away at once. */
    void hide() {
        away();
        ticker.setVisibility(View.GONE);
        mark.stopCelebrating();
        mark.setVisibility(View.GONE);
    }

    // my team

    private int mySide;
    private String teamGame = "";

    int mySide() {
        return mySide;
    }

    private void team(Game g) {
        String[] t = myTeam(c);
        int side = g == null ? 0 : MyTeam.side(t, g.homeId, g.awayId, new String[]{g.homeFull, g.homeName, g.home},
                new String[]{g.awayFull, g.awayName, g.away});
        String gid = g == null || g.id == null ? "" : g.id;
        if (!gid.equals(teamGame)) {
            mark.stopCelebrating();
            teamGame = gid;
        }
        mySide = side;
        if (side == 0) {
            if (MyTeam.colour() != 0) MyTeam.use(0);
            host.teamColour(0);
            mark.tagOff();
            if (!mark.celebrating()) mark.setVisibility(View.GONE);
            return;
        }
        int kit = hex(side == 1 ? g.homeColor : g.awayColor), alt = hex(side == 1 ? g.homeAlt : g.awayAlt);
        if (kit == 0 && !t[2].isEmpty()) kit = hex(t[2]);
        int colour = kit == 0 ? 0 : MyTeam.boardColour(kit, alt);
        MyTeam.use(colour);
        host.teamColour(colour);
        String name = side == 1 ? full(g.homeName, g.home, g.homeFull) : full(g.awayName, g.away, g.awayFull);
        int[] b = host.board();
        boolean on = host.boardShown() && b != null;
        if (b != null) mark.board(b[0], b[1], b[0] + b[2], b[1] + b[3]);
        mark.team(colour == 0 ? 0xFFE3263D : colour, name, on && !host.overPicture() && g.state != Game.PRE);
        mark.setVisibility(on || mark.celebrating() ? View.VISIBLE : View.GONE);
    }

    /** A goal of the board's game reaching the picture: the celebration when it is my team's. */
    boolean goal(int side) {
        int[] b = host.board();
        if (!MyTeam.ours(mySide, side) || b == null || !running) return false;
        mark.board(b[0], b[1], b[0] + b[2], b[1] + b[3]);
        mark.setVisibility(View.VISIBLE);
        mark.celebrate();
        return true;
    }

    // the ticker

    private boolean reading;
    private long nextRead;
    private final Map<String, int[]> before = new HashMap<>();
    private final Map<String, int[]> ahead = new HashMap<>();
    private boolean firstRead = true;
    /** Today's games as last looked at (memory only), for the menu's clubs and Up next. */
    private volatile List<Game> today = new ArrayList<>();
    static final long READ_MS = 5_000L;

    List<Game> today() {
        return today;
    }

    private void tickerTick(Game g, long now) {
        boolean on = tickerOn(c);
        if (!on) {
            if (ticker.getVisibility() != View.GONE) ticker.setVisibility(View.GONE);
            if (ticker.any()) ticker.items(null);
            before.clear();
            firstRead = true;
        }
        String watched = g == null ? null : g.id;
        if (!reading && now >= nextRead) {
            reading = true;
            nextRead = now + (on ? READ_MS : 30_000L);
            App.io.execute(() -> {
                List<Game> all = new ArrayList<>();
                try {
                    all = kept(c, now);
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // nothing this time
                }
                List<Game> got = all;
                App.main.post(() -> {
                    reading = false;
                    today = got;
                    if (tickerOn(c)) took(got, watched);
                });
            });
        }
        place();
    }

    /** What was read, on the main thread: the items, and another game's goal flashed in its item. */
    void took(List<Game> games, String watched) {
        List<ScoreTicker.Item> all = new ArrayList<>();
        Map<String, Game> byId = new HashMap<>();
        for (Game x : games) {
            ScoreTicker.Item it = item(x);
            int[] a = ahead.get(it.id);
            if (a != null) {
                if (it.hs + it.as >= a[0] + a[1]) ahead.remove(it.id);
                else {
                    it.hs = Math.max(it.hs, a[0]);
                    it.as = Math.max(it.as, a[1]);
                }
            }
            all.add(it);
            byId.put(x.id, x);
        }
        List<ScoreTicker.Item> shown = ScoreTicker.pick(all, watched);
        Map<String, int[]> was = new HashMap<>(before);
        List<String> scored = firstRead ? new ArrayList<>() : ScoreTicker.scored(before, shown);
        firstRead = false;
        for (ScoreTicker.Item it : shown) before.put(it.id, new int[]{it.hs, it.as});
        ticker.items(shown);
        for (String id : scored) {
            int[] w = was.get(id), n = before.get(id);
            int side = w == null || n == null ? 0 : n[0] > w[0] && n[1] <= w[1] ? 1 : n[1] > w[1] && n[0] <= w[0] ? 2 : 0;
            String[] goal = side == 0 ? new String[]{"", ""} : lastGoal(byId.get(id), side);
            ticker.flash(id, goal[0], goal[1]);
        }
        place();
    }

    /** Another game's goal alert (ScoreBoard.tickerTakes): flashed in the ticker when it carries the game. */
    boolean otherGoal(Events.Alert a) {
        if (a == null || a.game == null || a.game.id == null || !tickerOn(c) || !ticker.has(a.game.id)) return false;
        Game g = a.game;
        int[] s = {g.homeScore, g.awayScore};
        ahead.put(g.id, s);
        before.put(g.id, s);
        List<ScoreTicker.Item> l = ticker.items();
        for (ScoreTicker.Item it : l) if (g.id.equals(it.id)) {
            it.hs = s[0];
            it.as = s[1];
        }
        ticker.items(l);
        String[] who = ScoreBoard.player(a);
        ticker.flash(g.id, who == null ? "" : who[1], who == null ? "" : who[2]);
        place();
        return true;
    }

    private final Rect tickerAt = new Rect(), cardAt = new Rect(), other = new Rect();

    private void place() {
        float[] p = host.picture();
        boolean want = running && tickerOn(c) && ticker.any() && p != null && p[2] > 10 && p[3] > 10 && !host.overPicture();
        if (want) {
            int sw = Math.round(p[2]), sh = Math.round(p[3]), ox = Math.round(p[0]), oy = Math.round(p[1]);
            int barH = Math.max(12, Math.round(sh * ScoreTicker.BAR));
            int[] b = host.board();
            boolean boardUp = host.boardShown() && b != null;
            int[] at = boardUp ? ScoreTicker.place(sw, sh, b[0] - ox, b[1] - oy, b[0] + b[2] - ox, b[1] + b[3] - oy, barH)
                    : ScoreTicker.place(sw, sh, 0, 0, 0, 0, barH);
            int proud = Math.round(barH * ScoreTicker.PROUD);
            tickerAt.set(at[0] + ox, at[1] - proud + oy, at[2] + ox, at[3] + oy);
            if (tickerAt.width() < sw * 0.25f) want = false;
            for (View v : host.around()) if (want && v != null && v.getVisibility() == View.VISIBLE && meet(tickerAt, rectOf(v, other))) want = false;
            if (want && upNext.getVisibility() == View.VISIBLE && meet(tickerAt, cardAt)) want = false;
            // what slides out of the board level with the ticker: the ticker waits
            if (want && boardUp && host.busy() && tickerAt.top < b[1] + b[3] * 2 && tickerAt.bottom > b[1] - b[3]) want = false;
            if (want) {
                int[] l = host.look();
                ticker.look(l[0], l[1], l[2], l[3], l[4] != 0);
                size(ticker, tickerAt);
            }
        }
        int vis = want ? View.VISIBLE : View.GONE;
        if (ticker.getVisibility() != vis) ticker.setVisibility(vis);
    }

    // up next

    private boolean finding;
    private String findingFor = "";
    private int tries;
    private long upUntil, foundAt;
    private UpNextCard.Data found;
    private Channel foundChannel, upChannel;
    static final long WAIT_MS = 3 * 60_000L;

    private void upNextTick(Game g, long now) {
        if (g == null || g.id == null || !upNextOn(c)) {
            away();
            found = null;
            return;
        }
        if (!g.id.equals(findingFor)) {
            findingFor = g.id;
            tries = 0;
            found = null;
            away();
        }
        if (upNext.getVisibility() == View.VISIBLE) {
            if (now >= upUntil || host.busy() || !host.boardShown()) away();
            return;
        }
        boolean ft = host.fullTime();
        if (!UpNextCard.due(host.minute(), ft) || !once.may(g.id)) return;
        if (found == null && !finding && tries < (ft ? 2 : 1)) {
            tries = ft ? 2 : 1;
            find(g, now);
            return;
        }
        if (found == null) return;
        if (now - foundAt > WAIT_MS) {
            found = null;
            return;
        }
        if (host.busy() || !host.boardShown()) return;
        show(found, foundChannel, now);
    }

    private void find(Game g, long now) {
        finding = true;
        Channel ch = host.channel();
        List<Game> all = new ArrayList<>(today);
        Set<String> teams = new LinkedHashSet<>(Clubs.starred(c));
        String[] mine = myTeam(c);
        if (mine != null && !mine[0].isEmpty()) teams.add(mine[0]);
        String id = g.id;
        App.io.execute(() -> {
            Object[] d = null;
            try {
                d = cardFor(c, ch, all, teams, id, now);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none this time
            }
            Object[] got = d;
            App.main.post(() -> {
                finding = false;
                if (!id.equals(findingFor)) return;
                found = got == null ? null : (UpNextCard.Data) got[0];
                foundChannel = got == null ? null : (Channel) got[1];
                foundAt = now;
            });
        });
    }

    /** The card's words and the channel to switch to ({data, channel or null}); null: nothing to say. Off the main thread. */
    static Object[] cardFor(Context c, Channel ch, List<Game> all, Set<String> teams, String boardId, long now) {
        for (Game g : followedLive(all, teams, boardId)) {
            for (AlsoShowing.Row r : AlsoShowing.rows(c, g, ch)) {
                if (r.ch == null || r.now || ch != null && ch.key.equals(r.ch.key)) continue;
                UpNextCard.Data d = data(g);
                d.onNow = true;
                d.channel = UpNextCard.channelWords(r.ch.number, r.ch.name);
                d.channelKey = r.ch.key;
                d.score = g.homeScore + "–" + g.awayScore;
                d.minute = g.detail == null ? "" : g.detail;
                return new Object[]{d, r.ch};
            }
        }
        if (ch == null) return null;
        Library lib = Library.get(c);
        List<Game> up = upcoming(all, boardId, now, UpNextCard.NEXT_WITHIN_MS);
        for (int i = 0; i < up.size() && i < 8; i++) {
            Game g = up.get(i);
            if (!onChannel(lib, ch, g)) continue;
            UpNextCard.Data d = data(g);
            d.time = UpNextCard.clock(g.kickoff, ZoneId.systemDefault());
            d.soon = UpNextCard.soon(g.kickoff, now);
            d.channel = "on this channel";
            return new Object[]{d, null};
        }
        return null;
    }

    private static UpNextCard.Data data(Game g) {
        UpNextCard.Data d = new UpNextCard.Data();
        d.gameId = g.id;
        d.home = full(g.homeName, g.home, g.homeFull);
        d.away = full(g.awayName, g.away, g.awayFull);
        d.homeCode = code(g.home, g.homeName);
        d.awayCode = code(g.away, g.awayName);
        d.homeColour = hex(g.homeColor);
        d.awayColour = hex(g.awayColor);
        return d;
    }

    void show(UpNextCard.Data d, Channel to, long now) {
        int[] b = host.board();
        float[] p = host.picture();
        if (b == null || p == null || p[2] <= 10) return;
        float u = Math.max(p[3] * 0.045f, Math.min(p[3] * 0.07f, b[3] / 3.05f));
        int[] s = UpNextCard.size(u);
        Rect at = cardPlace(new Rect(b[0], b[1], b[0] + b[2], b[1] + b[3]), s[0], s[1], p);
        cardAt.set(at);
        for (View v : host.around()) if (v != null && v.getVisibility() == View.VISIBLE && meet(cardAt, rectOf(v, other))) return;
        if (meet(cardAt, mark.tagRect())) return;
        int[] l = host.look();
        upNext.look(l[3], l[0], l[1], l[2], l[4] != 0);
        size(upNext, cardAt);
        upNext.set(d);
        upNext.setClickable(d.onNow);
        upNext.setContentDescription(d.onNow ? "On now on " + d.channel + ": tap to switch" : "Up next: " + d.home + " v " + d.away + ", " + d.time);
        upNext.setVisibility(View.VISIBLE);
        upChannel = to;
        upUntil = now + UpNextCard.UP_MS;
        once.shown(findingFor);
        found = null;
        place();
    }

    /** Pure: the card's place by the board, inside the picture: beside it at its top on the side with room, else over or under it. */
    static Rect cardPlace(Rect board, int cw, int ch, float[] p) {
        int px = Math.round(p[0]), py = Math.round(p[1]), pw = Math.round(p[2]), ph = Math.round(p[3]);
        int gap = Math.max(6, Math.round(ch * 0.14f)), sx = px + Math.round(pw * 0.03f), ex = px + pw - Math.round(pw * 0.03f);
        int sy = py + Math.round(ph * 0.04f), ey = py + ph - Math.round(ph * 0.04f);
        int roomL = board.left - gap - sx, roomR = ex - board.right - gap;
        int top = Math.max(sy, Math.min(ey - ch, board.top));
        if (roomR >= cw && roomR >= roomL) return new Rect(board.right + gap, top, board.right + gap + cw, top + ch);
        if (roomL >= cw) return new Rect(board.left - gap - cw, top, board.left - gap, top + ch);
        int left = Math.max(sx, Math.min(ex - cw, board.left));
        boolean low = board.centerY() > py + ph / 2;
        int t = low ? board.top - gap - ch : board.bottom + gap;
        return new Rect(left, t, left + cw, t + ch);
    }

    private void away() {
        if (upNext.getVisibility() != View.GONE) {
            upNext.setVisibility(View.GONE);
            upNext.set(null);
        }
        upChannel = null;
    }

    boolean cardUp() {
        return upNext.getVisibility() == View.VISIBLE && upNext.data() != null;
    }

    /** The card tapped: an ON NOW card switches the player to its channel; only while it is up. */
    boolean tapped() {
        if (!cardUp()) return false;
        UpNextCard.Data d = upNext.data();
        Channel to = upChannel;
        if (!d.onNow || to == null) return false;
        away();
        host.play(to);
        return true;
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------

    static boolean meet(Rect a, Rect b) {
        return a != null && b != null && !a.isEmpty() && !b.isEmpty() && Rect.intersects(a, b);
    }

    private static Rect rectOf(View v, Rect into) {
        if (v.getWidth() > 0) {
            into.set(v.getLeft(), v.getTop(), v.getRight(), v.getBottom());
            into.offset(Math.round(v.getTranslationX()), Math.round(v.getTranslationY()));
        } else {
            into.setEmpty();
        }
        return into;
    }

    private static void size(View v, Rect r) {
        FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
        if (l.width == r.width() && l.height == r.height() && l.leftMargin == r.left && l.topMargin == r.top) return;
        l.width = r.width();
        l.height = r.height();
        l.leftMargin = r.left;
        l.topMargin = r.top;
        v.setLayoutParams(l);
    }
}
