package com.gathin.homefieldtv;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.MyTeam;
import com.gathin.broadcast.MyTeamMark;
import com.gathin.broadcast.ScoreTicker;
import com.gathin.broadcast.UpNextCard;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.TickerFeed;
import com.gathin.homefieldtv.sports.UpNext;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The board's three extras (BoardLayer keeps one): the live score ticker along the bottom (ScoreTicker, other games today
 * from the scoreboards already read: TickerFeed), the "Up next" card by the board from the 85th minute (UpNextCard: the
 * next game on this channel, or a followed game live on another, OK switching to it while the card is up), and my team's
 * colours (MyTeam: the board, its pop-outs and strip in the club's colour while it plays, the FOLLOWING tag, and a short
 * celebration as its goals reach the picture: MyTeamMark).
 *
 * <p>Each second (tick) it looks at what the board is doing and shows each only where nothing else of the board is: never
 * over the board, its pop-ups, its stats or one another. What is read is read off the main thread, from memory only.
 */
final class BoardTicker {
    /** What the extras ask of the board. */
    interface Host {
        Context context();

        /** The board's game (null: none). */
        Game game();

        /** The board up on the screen now (shown, not closing). */
        boolean boardShown();

        /** The board's rectangle on the layer, and its height unit. */
        Rect board();

        /** The minute the picture is at (-1: not known), and whether full time has reached it. */
        int minute();

        boolean fullTime();

        /** Something of the board over the picture or beside it now (a pop-up, a page, the stats, an alert, the menu). */
        boolean busy();

        /** A pop-up or page over the picture now (the ticker gives way to it). */
        boolean overPicture();

        /** The picture clear and playing (nothing of the live screen over it). */
        boolean clear();

        /** The channel on now. */
        Channel channel();

        /** Today's football as the board last read it. */
        List<Game> today();

        /** The board's other things by it, whose places the extras keep clear of (the alerts, the stats, the facts' strip, the cover). */
        View[] around();

        /** Lighter motion on this TV. */
        boolean lightMotion();

        /** The board's pop-outs' look: {ground, ink, dim, block, light (1/0)}. */
        int[] look();

        /** My team's colour on the board (0: the look's own); the board drawn again with it. */
        void teamColour(int c);
    }

    // ---- the settings (each app's "scoreboard" file; synced: TvSettingsList) ----------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("scoreboard", Context.MODE_PRIVATE);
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

    /** My team as kept ({id, name, colour}); null when off. */
    static String[] myTeam(Context c) {
        return MyTeam.parse(prefs(c).getString(MyTeam.KEY, ""));
    }

    static void setMyTeam(Context c, String value) {
        prefs(c).edit().putString(MyTeam.KEY, value == null ? "" : value).apply();
    }

    /** Pure: the menu's words for my team. */
    static String teamWords(String[] team) {
        return team == null ? "Off" : team[1].isEmpty() ? "A club picked on the phone" : team[1];
    }

    /**
     * Pure: the clubs the menu steps through: Off, then every club in today's games (and the one picked, if not among
     * them), by name; the setting step away from now.
     */
    static String nextTeam(String now, List<Game> games, int step) {
        TreeMap<String, String> byName = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (games != null) for (Game g : games) {
            if (g == null) continue;
            add(byName, g.homeId, full(g.homeFull, g.homeName, g.home), g.homeColor);
            add(byName, g.awayId, full(g.awayFull, g.awayName, g.away), g.awayColor);
        }
        String[] mine = MyTeam.parse(now);
        if (mine != null && !mine[1].isEmpty() && !byName.containsKey(mine[1])) byName.put(mine[1], MyTeam.words(mine[0], mine[1], mine[2]));
        List<String> all = new ArrayList<>();
        all.add("");
        all.addAll(byName.values());
        int at = 0;
        if (mine != null) for (int i = 1; i < all.size(); i++) {
            String[] t = MyTeam.parse(all.get(i));
            if (t != null && (!mine[0].isEmpty() && mine[0].equals(t[0]) || mine[1].equalsIgnoreCase(t[1]))) at = i;
        }
        return all.get(Math.floorMod(at + step, all.size()));
    }

    private static void add(Map<String, String> byName, String id, String name, String colour) {
        if (name == null || name.trim().isEmpty() || byName.containsKey(name.trim())) return;
        byName.put(name.trim(), MyTeam.words(id, name, colour));
    }

    private static String full(String a, String b, String c) {
        return a != null && !a.isEmpty() ? a : b != null && !b.isEmpty() ? b : c == null ? "" : c;
    }

    // ---- the pure parts -------------------------------------------------------------------------------------------------

    /** Pure: a game as the ticker's item, its minute carried on from when it was read. */
    static ScoreTicker.Item item(Game g, long readAt, long now) {
        int state = g.state == Game.LIVE ? ScoreTicker.LIVE : g.state == Game.POST ? ScoreTicker.POST : ScoreTicker.PRE;
        String detail = g.state == Game.LIVE && !g.halftime ? TickerFeed.minuteNow(g.detail, g.period, now - readAt) : g.detail;
        ScoreTicker.Item it = new ScoreTicker.Item(g.id, g.slug == null ? "" : g.slug, code(g.home, g.homeName), code(g.away, g.awayName),
                g.homeScore, g.awayScore, state, g.halftime, detail == null ? "" : detail);
        it.homeColour = BoardLayer.hex(g.homeColor);
        it.awayColour = BoardLayer.hex(g.awayColor);
        it.kickoff = g.kickoff;
        return it;
    }

    private static String code(String code, String name) {
        String s = code != null && !code.isEmpty() ? code : name == null ? "" : name;
        return s.length() > 4 ? s.substring(0, 3).toUpperCase(Locale.ROOT) : s.toUpperCase(Locale.ROOT);
    }

    /** Pure: the latest goal a game's read has for a side ({scorer, minute}), else empty words. */
    static String[] lastGoal(Game g, int side) {
        String want = side == 1 ? "home" : side == 2 ? "away" : "";
        String[] out = {"", ""};
        if (g == null || g.goals == null) return out;
        for (String[] x : g.goals) {
            if (x == null || x.length < 4 || !want.equals(x[3]) && !want.isEmpty()) continue;
            out[0] = x[1] == null ? "" : x[1];
            out[1] = x[2] == null ? "" : x[2];
        }
        return out;
    }

    private static final Pattern MINUTE_AT_END = Pattern.compile("^(.*?)\\s*(\\d{1,3}'(?:\\s*\\+\\s*\\d{1,2}'?)?)$");

    /** Pure: the launcher's goal alert's line ("Halden  71'") as {scorer, minute}. */
    static String[] alertGoal(String line) {
        String l = line == null ? "" : line.replaceAll("\\s{2,}", " ").trim();
        Matcher m = MINUTE_AT_END.matcher(l);
        if (m.matches()) return new String[]{m.group(1).trim(), m.group(2).replace(" ", "")};
        return new String[]{l, ""};
    }

    /** Pure: the score a goal alert's key ("game|2–1") says, {home, away}; null when it says none. */
    static int[] alertScore(String key) {
        if (key == null) return null;
        int bar = key.lastIndexOf('|');
        if (bar < 0) return null;
        String[] p = key.substring(bar + 1).split("[–-]");
        if (p.length != 2) return null;
        try {
            return new int[]{Integer.parseInt(p[0].trim()), Integer.parseInt(p[1].trim())};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Pure: whether two rectangles {l, t, r, b} meet. */
    static boolean meet(Rect a, Rect b) {
        return a != null && b != null && !a.isEmpty() && !b.isEmpty() && Rect.intersects(a, b);
    }

    /** Pure: where the Up next card goes by the board: beside it at its top on the side with room, else over or under it. */
    static Rect cardPlace(Rect board, int cw, int ch, int sw, int sh) {
        int gap = Math.max(6, Math.round(ch * 0.14f)), sx = Math.round(sw * 0.05f), sy = Math.round(sh * 0.05f);
        int roomL = board.left - gap - sx, roomR = sw - sx - board.right - gap;
        int top = Math.max(sy, Math.min(sh - sy - ch, board.top));
        if (roomR >= cw && roomR >= roomL) return new Rect(board.right + gap, top, board.right + gap + cw, top + ch);
        if (roomL >= cw) return new Rect(board.left - gap - cw, top, board.left - gap, top + ch);
        int left = Math.max(sx, Math.min(sw - sx - cw, board.left));
        boolean low = board.centerY() > sh / 2;
        int t = low ? board.top - gap - ch : board.bottom + gap;
        return new Rect(left, t, left + cw, t + ch);
    }

    // ---- the views --------------------------------------------------------------------------------------------------------

    final ScoreTicker ticker;
    final UpNextCard upNext;
    final MyTeamMark mark;
    /** The live screen's tuning (its PIN asked where the channel needs one): OK on an ON NOW card. */
    Consumer<Channel> tuner;
    private final Host host;
    private final UpNextCard.Once once = new UpNextCard.Once();

    BoardTicker(Host host) {
        this.host = host;
        Context c = host.context();
        ticker = new ScoreTicker(c);
        ticker.setVisibility(View.GONE);
        upNext = new UpNextCard(c);
        upNext.setVisibility(View.GONE);
        mark = new MyTeamMark(c);
        mark.setVisibility(View.GONE);
    }

    /** The views, added under the board's cards (BoardLayer). */
    void addTo(FrameLayout layer, int index) {
        layer.addView(mark, index, new FrameLayout.LayoutParams(-1, -1));
        layer.addView(ticker, index, new FrameLayout.LayoutParams(1, 1));
        layer.addView(upNext, index, new FrameLayout.LayoutParams(1, 1));
    }

    // ---- each second ---------------------------------------------------------------------------------------------------------

    void tick(long now) {
        Context c = host.context();
        Game g = host.game();
        team(c, g);
        tickerTick(c, g, now);
        upNextTick(c, g, now);
    }

    // my team

    private int mySide;
    private String teamGame = "";

    /** My team's side in the board's game (1 home, 2 away, 0 not playing or none picked). */
    int mySide() {
        return mySide;
    }

    private void team(Context c, Game g) {
        String[] t = myTeam(c);
        int side = g == null ? 0 : MyTeam.side(t, g.homeId, g.awayId, new String[]{g.homeFull, g.homeName, g.home},
                new String[]{g.awayFull, g.awayName, g.away});
        String gid = g == null ? "" : g.id;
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
        int kit = BoardLayer.hex(side == 1 ? g.homeColor : g.awayColor), alt = BoardLayer.hex(side == 1 ? g.homeAlt : g.awayAlt);
        if (kit == 0) kit = t[2].isEmpty() ? 0 : BoardLayer.hex(t[2]);
        if (kit == 0) {
            // no colour read for the club: the board as it is, the tag alone
            MyTeam.use(0);
            host.teamColour(0);
        } else {
            int colour = MyTeam.boardColour(kit, alt);
            MyTeam.use(colour);
            host.teamColour(colour);
            kit = colour;
        }
        String name = side == 1 ? full(g.homeName, g.home, g.homeFull) : full(g.awayName, g.away, g.awayFull);
        boolean on = host.boardShown() && host.clear();
        Rect b = host.board();
        mark.lightMotion(host.lightMotion());
        mark.board(b.left, b.top, b.right, b.bottom);
        mark.team(kit == 0 ? 0xFFE3263D : kit, name, on && !host.overPicture() && g.state != Game.PRE);
        mark.setVisibility(on || mark.celebrating() ? View.VISIBLE : View.GONE);
    }

    /** One of the board's goals reaching the picture (BoardLayer.goalNow): the celebration when it is my team's. */
    boolean goal(int side) {
        if (!MyTeam.ours(mySide, side) || !host.clear()) return false;
        Rect b = host.board();
        mark.board(b.left, b.top, b.right, b.bottom);
        mark.lightMotion(host.lightMotion());
        mark.setVisibility(View.VISIBLE);
        mark.celebrate();
        return true;
    }

    // the ticker

    private boolean reading;
    private long nextRead;
    private final Map<String, int[]> before = new HashMap<>();
    /** Scores a launcher's alert brought before the scoreboards had them read, by game. */
    private final Map<String, int[]> ahead = new HashMap<>();
    private boolean firstRead = true;
    /** How often the ticker looks at what has been read (memory only). */
    static final long READ_MS = 5_000L;

    private void tickerTick(Context c, Game g, long now) {
        if (!tickerOn(c)) {
            if (ticker.getVisibility() != View.GONE) ticker.setVisibility(View.GONE);
            if (ticker.any()) ticker.items(null);
            before.clear();
            firstRead = true;
            return;
        }
        String watched = g == null ? null : g.id;
        if (!reading && now >= nextRead) {
            reading = true;
            nextRead = now + READ_MS;
            Exec.io(() -> {
                List<ScoreTicker.Item> all = new ArrayList<>();
                Map<String, Game> games = new HashMap<>();
                try {
                    for (TickerFeed.Read r : TickerFeed.kept(now)) {
                        all.add(item(r.game, r.at, now));
                        games.put(r.game.id, r.game);
                    }
                } catch (RuntimeException | OutOfMemoryError ignored) {
                    // nothing this time
                }
                Exec.main(() -> {
                    reading = false;
                    took(all, games, watched);
                });
            });
        }
        place();
    }

    /** What was read, on the main thread: the items, and another game's goal flashed in its item. */
    void took(List<ScoreTicker.Item> all, Map<String, Game> games, String watched) {
        for (ScoreTicker.Item it : all) {
            int[] a = ahead.get(it.id);
            if (a == null) continue;
            if (it.hs + it.as >= a[0] + a[1]) ahead.remove(it.id);
            else {
                it.hs = Math.max(it.hs, a[0]);
                it.as = Math.max(it.as, a[1]);
            }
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
            String[] goal = side == 0 ? new String[]{"", ""} : lastGoal(games.get(id), side);
            ticker.flash(id, goal[0], goal[1]);
        }
        place();
    }

    /**
     * Another game's goal from the launcher (BoardLayer.fromLauncher): flashed in the ticker when it is on and carries the
     * game (true: no alert beside the board as well); false when the ticker does not say it.
     */
    boolean otherGoal(String gameId, String key, String line) {
        if (!tickerOn(host.context()) || gameId == null || !ticker.has(gameId)) return false;
        int[] s = alertScore(key);
        if (s != null) {
            ahead.put(gameId, s);
            before.put(gameId, s);
            List<ScoreTicker.Item> l = ticker.items();
            for (ScoreTicker.Item it : l) if (gameId.equals(it.id)) {
                it.hs = s[0];
                it.as = s[1];
            }
            ticker.items(l);
        }
        String[] w = alertGoal(line);
        ticker.flash(gameId, w[0], w[1]);
        place();
        return true;
    }

    private final Rect tickerAt = new Rect(), cardAt = new Rect(), other = new Rect();

    /** The ticker where it goes now, shown only where nothing of the board is. */
    private void place() {
        View p = (View) ticker.getParent();
        if (p == null) return;
        int sw = p.getWidth(), sh = p.getHeight();
        boolean want = tickerOn(host.context()) && ticker.any() && host.clear() && sw > 0 && !host.overPicture();
        if (want) {
            Rect b = host.board();
            int barH = Math.max(12, Math.round(sh * ScoreTicker.BAR));
            boolean boardUp = host.boardShown();
            int[] at = boardUp ? ScoreTicker.place(sw, sh, b.left, b.top, b.right, b.bottom, barH) : ScoreTicker.place(sw, sh, 0, 0, 0, 0, barH);
            int proud = Math.round(barH * ScoreTicker.PROUD);
            tickerAt.set(at[0], at[1] - proud, at[2], at[3]);
            if (tickerAt.width() < sw * 0.25f) want = false;
            for (View v : host.around()) if (want && v != null && v.getVisibility() == View.VISIBLE && meet(tickerAt, rectOf(v, other))) want = false;
            if (want && upNext.getVisibility() == View.VISIBLE && meet(tickerAt, cardAt)) want = false;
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
    /** Previews and tests: what the card would say for the board's game ({data, channel or null}), in place of the guide's. */
    static volatile java.util.function.Function<Game, Object[]> finder;
    /** Card's words found and waiting for a clear moment: given up after this long. */
    static final long WAIT_MS = 3 * 60_000L;

    private void upNextTick(Context c, Game g, long now) {
        if (g == null || !upNextOn(c)) {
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
        // up: kept for UP_MS, away at once if anything else of the board comes
        if (upNext.getVisibility() == View.VISIBLE) {
            if (now >= upUntil || !host.clear() || host.busy() || !host.boardShown() || crowded()) away();
            return;
        }
        boolean ft = host.fullTime();
        if (!UpNextCard.due(host.minute(), ft) || !once.may(g.id)) return;
        if (found == null && !finding && tries < (ft ? 2 : 1)) {
            tries = ft ? 2 : 1;
            find(c, g, now);
            return;
        }
        if (found == null) return;
        if (now - foundAt > WAIT_MS) {
            found = null;
            return;
        }
        if (!host.clear() || host.busy() || !host.boardShown()) return;
        show(found, foundChannel, now);
    }

    private void find(Context c, Game g, long now) {
        finding = true;
        Channel ch = host.channel();
        List<Game> all = new ArrayList<>(host.today());
        Set<String> teams = new LinkedHashSet<>(HighlightsRow.starred(c));
        String[] mine = myTeam(c);
        if (mine != null && !mine[0].isEmpty()) teams.add(mine[0]);
        Library lib = Library.get(c);
        String id = g.id;
        java.util.function.Function<Game, Object[]> f = finder;
        Exec.io(() -> {
            Object[] d = null;
            try {
                d = f != null ? f.apply(g) : cardFor(c, lib, ch, all, teams, id, now);
            } catch (RuntimeException | OutOfMemoryError ignored) {
                // none this time
            }
            Object[] got = d;
            Exec.main(() -> {
                finding = false;
                if (!id.equals(findingFor)) return;
                found = got == null ? null : (UpNextCard.Data) got[0];
                foundChannel = got == null || got.length < 2 ? null : (Channel) got[1];
                foundAt = now;
            });
        });
    }

    /**
     * The card's words and the channel to switch to ({data, channel or null}; null: nothing to say): a followed game live
     * on another channel first, else the next one on this.
     */
    static Object[] cardFor(Context c, Library lib, Channel ch, List<Game> all, Set<String> teams, String boardId, long now) {
        Object[] on = UpNext.onNow(c, ch, all, teams, boardId, now);
        if (on != null) {
            Game g = (Game) on[0];
            Channel other = (Channel) on[1];
            UpNextCard.Data d = data(g);
            d.onNow = true;
            d.channel = UpNextCard.channelWords(other.number, com.gathin.homefieldtv.prefs.ChannelEdits.name(other));
            d.channelKey = other.key;
            d.score = g.homeScore + "–" + g.awayScore;
            d.minute = g.detail == null ? "" : g.detail;
            return new Object[]{d, other};
        }
        if (ch == null) return null;
        Game next = UpNext.next(lib, ch, all, boardId, now, UpNextCard.NEXT_WITHIN_MS);
        if (next == null) return null;
        UpNextCard.Data d = data(next);
        d.time = UpNextCard.clock(next.kickoff, ZoneId.systemDefault());
        d.soon = UpNextCard.soon(next.kickoff, now);
        d.channel = "on this channel";
        return new Object[]{d, null};
    }

    private static UpNextCard.Data data(Game g) {
        UpNextCard.Data d = new UpNextCard.Data();
        d.gameId = g.id;
        d.home = full(g.homeName, g.home, g.homeFull);
        d.away = full(g.awayName, g.away, g.awayFull);
        d.homeCode = code(g.home, g.homeName);
        d.awayCode = code(g.away, g.awayName);
        d.homeColour = BoardLayer.hex(g.homeColor);
        d.awayColour = BoardLayer.hex(g.awayColor);
        return d;
    }

    /** The card up now (once for the board's game). */
    void show(UpNextCard.Data d, Channel to, long now) {
        View p = (View) upNext.getParent();
        if (p == null || p.getWidth() <= 0) return;
        Rect b = host.board();
        int sw = p.getWidth(), sh = p.getHeight();
        float u = Math.max(sh * 0.045f, Math.min(sh * 0.06f, b.height() / 3.05f));
        int[] s = UpNextCard.size(u);
        cardAt.set(cardPlace(b, s[0], s[1], sw, sh));
        if (crowded()) return;
        int[] l = host.look();
        upNext.look(l[3], l[0], l[1], l[2], l[4] != 0);
        size(upNext, cardAt);
        upNext.set(d);
        upNext.setVisibility(View.VISIBLE);
        upChannel = to;
        upUntil = now + UpNextCard.UP_MS;
        once.shown(findingFor);
        found = null;
        place();
    }

    /** Whether the card's place meets anything of the board's shown by it. */
    private boolean crowded() {
        for (View v : host.around()) if (v != null && v.getVisibility() == View.VISIBLE && meet(cardAt, rectOf(v, other))) return true;
        return meet(cardAt, mark.tagRect());
    }

    private void away() {
        if (upNext.getVisibility() != View.GONE) {
            upNext.setVisibility(View.GONE);
            upNext.set(null);
        }
        upChannel = null;
    }

    /** Whether the card is up now. */
    boolean cardUp() {
        return upNext.getVisibility() == View.VISIBLE && upNext.data() != null;
    }

    /** OK: on an ON NOW card that is up, to that channel (true); anything else is the board's. */
    boolean ok() {
        if (!cardUp() || tuner == null) return false;
        UpNextCard.Data d = upNext.data();
        Channel to = upChannel;
        if (!d.onNow || to == null) return false;
        away();
        tuner.accept(to);
        return true;
    }

    // ---- the board's moments -------------------------------------------------------------------------------------------------

    /** Everything away at once (the board hidden, covered, another channel). */
    void hide() {
        away();
        ticker.setVisibility(View.GONE);
        mark.stopCelebrating();
        mark.setVisibility(View.GONE);
    }

    /** The game let go. */
    void letGo() {
        hide();
        mySide = 0;
        MyTeam.use(0);
        host.teamColour(0);
    }

    /** The layer laid out again: the ticker and the card follow the board. */
    void layout() {
        Rect b = host.board();
        mark.board(b.left, b.top, b.right, b.bottom);
        place();
    }

    // ---- menu lines (BoardMenu.M_TICKER, M_UPNEXT, M_MYTEAM) --------------------------------------------------------------

    void state(BoardMenu.MenuState m) {
        Context c = host.context();
        m.ticker = tickerOn(c);
        m.upNext = upNextOn(c);
        m.myTeam = teamWords(myTeam(c));
    }

    /** A menu line stepped; true when it was one of these. */
    boolean step(int line, int step) {
        Context c = host.context();
        switch (line) {
            case BoardMenu.M_TICKER:
                setTickerOn(c, !tickerOn(c));
                if (!tickerOn(c)) ticker.setVisibility(View.GONE);
                nextRead = 0;
                return true;
            case BoardMenu.M_UPNEXT:
                setUpNextOn(c, !upNextOn(c));
                if (!upNextOn(c)) away();
                return true;
            case BoardMenu.M_MYTEAM:
                setMyTeam(c, nextTeam(prefs(c).getString(MyTeam.KEY, ""), host.today(), step));
                return true;
            default:
                return false;
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------

    /** A view's place on the layer: as laid out (its drift with it), else as asked for. */
    private static Rect rectOf(View v, Rect into) {
        if (v.getWidth() > 0) {
            into.set(v.getLeft(), v.getTop(), v.getRight(), v.getBottom());
            into.offset(Math.round(v.getTranslationX()), Math.round(v.getTranslationY()));
        } else if (v.getLayoutParams() instanceof FrameLayout.LayoutParams && v.getLayoutParams().width > 0 && v.getLayoutParams().height > 0) {
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
            into.set(l.leftMargin, l.topMargin, l.leftMargin + l.width, l.topMargin + l.height);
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
