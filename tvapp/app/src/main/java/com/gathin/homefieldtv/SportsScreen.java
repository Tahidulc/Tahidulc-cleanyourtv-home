package com.gathin.homefieldtv;

import com.gathin.broadcast.OkKey;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextPaint;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.SkyTable;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.sports.Espn;
import com.gathin.homefieldtv.sports.F1;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.InStep;
import com.gathin.homefieldtv.sports.KitInk;
import com.gathin.homefieldtv.sports.Matching;
import com.gathin.homefieldtv.sports.SportsData;
import com.gathin.homefieldtv.sports.Squad;
import com.gathin.homefieldtv.sports.TodayFeed;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The sports hub in 07 (the approved mock-ups 15, 16 and 17), a page under the tab bar (its Sports tab): its title with
 * the sections' pills beside it (LIVE | TODAY | TOMORROW | YESTERDAY | TABLES | F1 &amp; MORE) and a line under them, over
 * the blurred picture of what the remote is on. Live: what is on now ("No football is live right now. Today's games are
 * under Today."); Tomorrow and Yesterday: the football in the competitions followed on that day ("No football tomorrow in
 * the competitions followed."), each as Today lists its games.
 *
 * <p>Today: the games and events in every sport the apps follow, live first, then later today, then those just
 * finished, under their sections' capitals with a count; a row each, washed at its ends in the two sides' colours (the
 * away side's second colour when the two are too close), the competition in small capitals, both sides with their
 * crests, the score in boxes of each side's colour (or the kick-off), how far on. The remote's row is white and lifted.
 * Beside the list the game the remote is on, big: its top split between the two sides' colours with a fine stripe, the
 * competition and LIVE, both crests and names, the score huge and the clock (a red card when one was shown), the
 * scorers and red cards, the family's own channels that show it (English first), whether the hub is in step with the
 * channel being watched, and what OK does. OK opens its page (GameScreen); Right goes on to a football game's two clubs
 * (a ring round the side), where OK opens the club's page (TeamScreen).
 *
 * <p>Tables: the leagues on a glass panel down the left, the one the remote is on as its table on glass beside them
 * (each club's place with ESPN's zone mark, crest, name, played, won, drawn, lost, goal difference and points); Right goes
 * into the table, OK on a club opens its page.
 *
 * <p>Formula 1: the drivers in championship order (place, the team's colour, formula1.com's picture of him in a round
 * frame, name, team and wins, points), the one the remote is on beside them on a card in his team's colour (him
 * standing, his number, name, team and nationality, his place and points, wins and podiums) with the next Grand Prix;
 * OK opens the driver's page (DriverScreen).
 *
 * <p>Up from the top of a list goes to the pills; Left and Right (or OK) there pick a section, Down comes back, Up goes on
 * to the tab bar; Back at a section's root goes up to the tab bar too.
 */
final class SportsScreen extends Screen implements DialogCard.Host {
    private static final long REFRESH_MS = 30_000L, REST_MS = 300L;
    /** The sections. */
    static final int LIVE = 0, TODAY = 1, TOMORROW = 2, YESTERDAY = 3, TABLES = 4, FORMULA = 5;
    /** More sports: the list of the sports that can be turned on (OtherSports), a switch each. */
    static final int MORE = 6;
    static final String[] SECTIONS = {"LIVE", "TODAY", "TOMORROW", "YESTERDAY", "TABLES", "F1 & MORE", "MORE SPORTS"},
            SECTION_NAMES = {"Live", "Today", "Tomorrow", "Yesterday", "Tables", "F1 & more", "More sports"};
    /** Where the remote is: the pills, today's games, a game's two clubs, the leagues, a table, the drivers. */
    static final int PILLS = 1, LIST = 2, SIDES = 3, LEAGUES = 4, TABLE = 5, DRIVERS = 6;
    /** Coming up on your channels: its row of panels under Live now (Live and Today). */
    static final int COMING = 7;
    /** More sports' list of what can be turned on. */
    static final int SPORTS = 8;
    /** Coming up's panels across the list at once, and their size (a share of the pop-up's). */
    static final int COMING_ACROSS = 3;
    static final float COMING_K = 0.78f;

    private Hub hub;
    /** The over-apps question, the first time a reminder is set (the guide's). */
    private DialogCard dialog;
    int zone = LIST;
    int section = TODAY;
    /** The pill the remote is on (while on the pills). */
    int pill = TODAY;
    /** The games the section shows (Live, Today, Tomorrow, Yesterday); today's every game; the other days' as read. */
    private List<SportsData.Item> items = new ArrayList<>(), today = new ArrayList<>();
    /**
     * Coming up on your channels (ComingUpTv: the games on the family's channels): those read, those shown of them (the
     * poster look: a football game only once both its players' match photos are ready, ComingUpPhotos.ready), the panel
     * the remote is on.
     */
    private List<ComingUp.Panel> comingAll = new ArrayList<>();
    List<ComingUp.Panel> coming = new ArrayList<>();
    int comingFocus;
    private boolean comingAsking;
    private final Map<Integer, List<SportsData.Item>> days = new HashMap<>();
    private final Set<Integer> dayAsking = new HashSet<>();
    int focus;
    /** On a game's clubs: 0 the home side, 1 the away side. */
    int side;
    private boolean loading = true;
    private final Map<String, List<Matching.Row>> channels = new HashMap<>();
    /** Tables: the league the remote is on (Espn.TABLES), the row in its table; each league's rows and clubs as read. */
    int league, row;
    final Map<String, List<String[]>> tables = new HashMap<>();
    /**
     * Tables' list: the football leagues (Espn.TABLES), then each sport ticked under More sports that has a table
     * ({its key, its name}); those sports' tables as read, by key; the row the remote is on in More sports' list.
     */
    private String[][] leagues = Espn.TABLES;
    final Map<String, com.gathin.broadcast.OtherSports.Table> otherTables = new HashMap<>();
    int sport;
    private final Map<String, Map<String, String[]>> clubs = new HashMap<>();
    private final Set<String> asking = new HashSet<>();
    /** Formula 1: the drivers in championship order, the next Grand Prix, the driver the remote is on. */
    List<F1.Standing> drivers = new ArrayList<>();
    F1.Weekend weekend;
    int driver;
    private boolean f1Asking;
    private long f1At;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::load;
    private final Runnable askChannels = this::askChannels;
    private final Runnable rested = this::rested;
    /**
     * The game card's poster (SportsPosters): what the fixture the remote is on would be asked for, worked out as the
     * remote moves (so one kept from before shows at once) and asked for only once the remote rests; null for none.
     */
    private com.gathin.broadcast.FixtureStills.Want posterWant;
    private String posterKey, posterGame;
    private final Runnable posterCame = () -> {
        if (hub != null) hub.invalidate();
    };

    SportsScreen(TvActivity tv) {
        super(tv);
    }

    /** For previews: the hub drawn with these, the remote on the first. */
    void preview(List<SportsData.Item> list, Map<String, List<Matching.Row>> rows) {
        today = new ArrayList<>(list);
        items = listFor(section);
        channels.clear();
        channels.putAll(rows);
        loading = false;
        focus = 0;
        if (hub != null) hub.laidOut();
    }

    /** For previews and tests: Coming up's panels as if read. */
    void previewComing(List<ComingUp.Panel> list) {
        comingAll = new ArrayList<>(list);
        coming = comingShownOf(comingAll);
        comingFocus = 0;
        if (hub != null) hub.laidOut();
    }

    /** The row's panels drawn (ComingUpRow: the look chosen, the shelf's at once), made the first time it is needed. */
    private ComingUpRow comingRow;

    ComingUpRow comingRow() {
        if (comingRow == null) comingRow = new ComingUpRow(tv, ComingUpTv.SPORTS_ROW, () -> {
            if (comingRow != null) comingRow.picturesCame();
            if (hub != null) hub.invalidate();
        });
        return comingRow;
    }

    /**
     * The panels of list the row shows now: in the poster and collage looks the ones that can be drawn at the row's size
     * (their halves asked for) or are kept on Coming up's shelf (ComingUpRow.shown).
     */
    private List<ComingUp.Panel> comingShownOf(List<ComingUp.Panel> list) {
        return comingRow().shown(list, BoardPrefs.comingUpLook(tv), Ui.f(1f) * COMING_K);
    }

    /** Coming up's row at once as the page opens: the panels read a moment ago, else as kept last (ComingUpShelf). */
    private void comingAtOnce() {
        if (!comingAll.isEmpty()) {
            comingAgain();
            return;
        }
        long now = System.currentTimeMillis();
        List<ComingUp.Panel> had = ComingUpTv.kept(now);
        if (had.isEmpty()) had = com.gathin.broadcast.ComingUpShelf.panels(tv, now);
        if (had.isEmpty()) return;
        comingAll = new ArrayList<>(had);
        coming = comingShownOf(comingAll);
        comingFocus = 0;
        if (hub != null) hub.laidOut();
    }

    /** The row's panels shown again from those read (a photo came, or went): the remote kept on its game; true when changed. */
    boolean comingAgain() {
        List<ComingUp.Panel> next = comingShownOf(comingAll);
        if (next.equals(coming)) return false;
        String was = comingFocus < coming.size() ? coming.get(comingFocus).key : "";
        coming = next;
        comingFocus = Math.max(0, Math.min(comingFocus, coming.size() - 1));
        for (int i = 0; i < coming.size(); i++) if (coming.get(i).key.equals(was)) comingFocus = i;
        if (zone == COMING && !comingShown()) zone = LIST;
        if (hub != null) hub.laidOut();
        return true;
    }

    /** Whether the page shows Coming up's row: on Live and Today, with games on the family's channels. */
    boolean comingShown() {
        return (section == LIVE || section == TODAY) && !coming.isEmpty();
    }

    /** Pure: where Coming up's row goes in a list: before its first game not live (directly under Live now). */
    static int comingAt(List<SportsData.Item> list) {
        int i = 0;
        while (i < list.size() && list.get(i).live) i++;
        return i;
    }

    /** Coming up's panels read (off the main thread, kept a few minutes: ComingUpTv), once the list is in. */
    private void askComing() {
        if (comingAsking || Exec.inline) return;
        comingAsking = true;
        Exec.io(() -> {
            List<ComingUp.Panel> got;
            try {
                got = ComingUpTv.load(tv, null);
            } catch (RuntimeException e) {
                got = new ArrayList<>();
            }
            List<ComingUp.Panel> list = got;
            Exec.main(() -> {
                comingAsking = false;
                // the panels' bitmaps of games gone let go (the others kept: drawn anew in their places only as they change)
                java.util.Set<String> keys = new java.util.HashSet<>();
                for (ComingUp.Panel p : list) keys.add(p.key);
                comingRow().keepOnly(keys);
                String was = comingFocus < coming.size() ? coming.get(comingFocus).key : "";
                comingAll = new ArrayList<>(list);
                coming = comingShownOf(comingAll);
                comingFocus = 0;
                for (int i = 0; i < coming.size(); i++) if (coming.get(i).key.equals(was)) comingFocus = i;
                if (zone == COMING && !comingShown()) zone = LIST;
                if (hub != null) hub.laidOut();
            });
        });
    }

    /** For previews and tests: a league's table and clubs as if read. */
    void previewTable(String slug, List<String[]> rows, List<String[]> teams) {
        tables.put(slug, new ArrayList<>(rows));
        Map<String, String[]> byId = new HashMap<>();
        for (String[] t : teams) byId.put(t[Espn.C_ID], t);
        clubs.put(slug, byId);
        if (hub != null) hub.invalidate();
    }

    /** For previews and tests: a competition's logo by its slug, drawn ones (no league's logo is kept in the app). */
    final Map<String, Bitmap> previewCompLogos = new HashMap<>();

    /** Previews and tests: a ticked sport's table as read, and its pictures by their address (MoreSportsPanel.preview). */
    void previewOther(String key, com.gathin.broadcast.OtherSports.Table t, Map<String, Bitmap> pictures) {
        if (key != null && t != null) otherTables.put(key, t);
        if (pictures != null && hub != null) hub.more.preview.putAll(pictures);
        if (hub != null) hub.invalidate();
    }

    /** For previews: a driver's pictures from these addresses (drawn ones) instead of formula1.com's: {him, his car}. */
    final Map<F1.Standing, String[]> previewPictures = new HashMap<>();

    /** For previews and tests: the drivers' championship and the next Grand Prix as if read. */
    void previewF1(List<F1.Standing> list, F1.Weekend next) {
        drivers = new ArrayList<>(list);
        weekend = next;
        f1At = System.currentTimeMillis();
        if (hub != null) hub.invalidate();
    }

    /** Its page draws an opaque ground over the whole screen (the window's own isn't drawn under it). */
    @Override boolean opaque() {
        return true;
    }

    @Override View build() {
        FrameLayout f = new FrameLayout(tv);
        // No background of its own: its page draws its opaque ground first (a full screen of fill saved each frame).
        hub = new Hub();
        f.addView(hub, new FrameLayout.LayoutParams(-1, -1));
        dialog = new DialogCard(tv);
        dialog.setHost(this);
        f.addView(dialog, new FrameLayout.LayoutParams(-1, -1));
        return f;
    }

    @Override void shown() {
        tv.live.stop();
        tv.live.place(null);
        showing = true;
        // the sports ticked under More sports: their feeds for TodayFeed, their tables for Tables' list
        com.gathin.homefieldtv.sports.MoreFeeds.use(tv);
        ticks.clear();
        for (com.gathin.broadcast.OtherSports.Entry e : com.gathin.homefieldtv.sports.MoreFeeds.ticked()) ticks.add(e.key);
        leaguesAgain();
        if (!Exec.inline) {
            openedAt = System.nanoTime();
            firstTimed = false;
            // What was shown last, at once (in order for now); then read again (TodayFeed).
            List<SportsData.Item> kept = TodayFeed.last();
            if (today.isEmpty() && !kept.isEmpty()) apply(kept, "memory", false);
            comingAtOnce();
            load();
            if (section == TABLES) askTable();
            if (section == FORMULA) askF1();
        }
        if (hub != null) hub.channelsKnown();
        SportsPosters.enter(tv, posterCame);
        restSoon();
    }

    /** The leagues Tables lists: football's, then the ticked sports' that have a table. */
    private void leaguesAgain() {
        List<com.gathin.broadcast.OtherSports.Entry> more = com.gathin.homefieldtv.sports.MoreFeeds.tables();
        String[][] all = new String[Espn.TABLES.length + more.size()][];
        System.arraycopy(Espn.TABLES, 0, all, 0, Espn.TABLES.length);
        for (int i = 0; i < more.size(); i++) all[Espn.TABLES.length + i] = new String[]{more.get(i).key, more.get(i).tableName()};
        leagues = all;
        if (league >= leagues.length) {
            league = 0;
            row = 0;
        }
    }

    /** The ticked sport whose table the remote's league is, null for a football league. */
    private com.gathin.broadcast.OtherSports.Entry otherLeague() {
        return league >= Espn.TABLES.length && league < leagues.length ? com.gathin.broadcast.OtherSports.of(leagues[league][0]) : null;
    }

    /** How many rows the table the remote's league shows has. */
    private int tableRows() {
        com.gathin.broadcast.OtherSports.Entry e = otherLeague();
        return e != null ? MoreSportsPanel.rows(otherTables.get(e.key)) : table().size();
    }

    /** A sport's switch pressed in More sports: ticked or not, and the page's lists read again for it. */
    private void toggleSport() {
        if (sport < 0 || sport >= com.gathin.broadcast.OtherSports.ALL.length) return;
        String key = com.gathin.broadcast.OtherSports.ALL[sport].key;
        com.gathin.homefieldtv.sports.MoreFeeds.set(tv, key, !com.gathin.homefieldtv.sports.MoreFeeds.on(tv, key));
        ticks.clear();
        for (com.gathin.broadcast.OtherSports.Entry e : com.gathin.homefieldtv.sports.MoreFeeds.ticked()) ticks.add(e.key);
        leaguesAgain();
        // tomorrow's and yesterday's are read again with it; today's on the next read (now)
        days.clear();
        if (!Exec.inline) load();
    }

    /** The keys ticked under More sports (the list's switches). */
    private final Set<String> ticks = new HashSet<>();

    /**
     * Once a second while the page shows a game being played: only its clocks' own rectangles are drawn again (the hub
     * notes them as it draws them), nothing made. It goes on from the draw that follows, so it stops by itself when no
     * running clock is on the screen, and when the page is hidden.
     */
    private final Runnable clockTick = new Runnable() {
        @Override public void run() {
            clockTicking = false;
            if (showing && hub != null) hub.clocksAgain();
        }
    };
    private boolean clockTicking;

    /** A running clock was drawn: the next second's turn asked for, once. */
    private void clockSoon() {
        if (clockTicking || !showing || Exec.inline) return;
        clockTicking = true;
        // on the next whole second, so every clock on the screen turns together
        h.postDelayed(clockTick, 1000L - System.currentTimeMillis() % 1000L + 5L);
    }

    @Override void hidden() {
        showing = false;
        h.removeCallbacks(clockTick);
        clockTicking = false;
        SportsPosters.leave();
        // the row's bitmaps let go (shown again at once from the shelf, ComingUpShelf, the next time)
        if (comingRow != null) comingRow.forget();
        h.removeCallbacks(refresh);
        h.removeCallbacks(applyLater);
        h.removeCallbacks(askChannels);
        h.removeCallbacks(rested);
    }

    @Override void tick() {
        hub.invalidate();
    }

    // ---- 07's shell -------------------------------------------------------------------------------------------------

    @Override boolean shell() {
        return true;
    }

    @Override int tab() {
        return TabBar.SPORTS;
    }

    /** Down from the tab bar: the sections' pills, the remote on the section shown. */
    @Override void fromTabs() {
        zone = PILLS;
        pill = section;
        hub.invalidate();
    }

    /** The "‹ back" words of a page opened from here: "Sports · Today". */
    String backWords() {
        return "Sports · " + SECTION_NAMES[section];
    }

    private void toTabs() {
        if (tv.tabs() != null) tv.tabs().enter();
    }

    // ---- reading ----------------------------------------------------------------------------------------------------

    /**
     * Today's games read again (TodayFeed): on the page's own threads at the ordinary priority, never behind the start's
     * quiet work or a guide's download; what was kept shown first, each competition put in as it lands.
     */
    private void load() {
        h.removeCallbacks(refresh);
        TodayFeed.open(tv.getCacheDir(), TodayFeed.FRESH_MS, (got, source, done) -> Exec.main(() -> took(got, source, done)));
    }

    /** The page's latest games from TodayFeed (main thread): put in at most every APPLY_MS; the next read after the last. */
    private void took(List<SportsData.Item> got, String source, boolean done) {
        pendingGot = got;
        pendingSource = source;
        pendingDone |= done;
        long since = SystemClock.uptimeMillis() - appliedAt;
        h.removeCallbacks(applyLater);
        if (done || since >= APPLY_MS) applyLater.run();
        else h.postDelayed(applyLater, APPLY_MS - since);
    }

    private List<SportsData.Item> pendingGot;
    private String pendingSource = "";
    private boolean pendingDone, showing, firstTimed;
    private long appliedAt, openedAt;
    /** The page's list is put in at most this often while the competitions land. */
    private static final long APPLY_MS = 250L;

    private final Runnable applyLater = () -> {
        List<SportsData.Item> got = pendingGot;
        if (got == null) return;
        boolean done = pendingDone;
        pendingGot = null;
        pendingDone = false;
        apply(got, pendingSource, done);
    };

    /** Today's games put on the page (main thread), the remote kept on the game it was on. */
    private void apply(List<SportsData.Item> got, String source, boolean done) {
        appliedAt = SystemClock.uptimeMillis();
        if (!got.isEmpty() || done) {
            String was = focus < items.size() ? items.get(focus).key : "";
            today = new ArrayList<>(got);
            items = listFor(section);
            loading = false;
            focus = 0;
            for (int i = 0; i < items.size(); i++) if (items.get(i).key.equals(was)) focus = i;
            if (zone == SIDES && !football(chosen())) zone = LIST;
            if (hub != null) hub.laidOut();
            askChannelsSoon();
            restSoon();
            if (!firstTimed && openedAt != 0) {
                firstTimed = true;
                com.gathin.homefieldtv.engine.Perf.ms("sports.open→firstGames", (System.nanoTime() - openedAt) / 1_000_000L,
                        source + " " + got.size() + " games");
            }
        }
        if (done && showing) {
            askComing();
            h.removeCallbacks(refresh);
            h.postDelayed(refresh, REFRESH_MS);
        }
    }

    private void askChannelsSoon() {
        h.removeCallbacks(askChannels);
        h.postDelayed(askChannels, 350);
    }

    /** The playlist's channels for the game the remote is on (and the next few), once each. */
    private void askChannels() {
        List<SportsData.Item> want = new ArrayList<>();
        for (int i = focus; i < Math.min(items.size(), focus + 4); i++) {
            SportsData.Item it = items.get(i);
            if (!it.over && !channels.containsKey(it.key)) want.add(it);
        }
        if (want.isEmpty()) return;
        Channel playing = tv.live.channel();
        Exec.io(() -> {
            Map<String, List<Matching.Row>> found = new HashMap<>();
            for (SportsData.Item it : want) {
                long when = it.live ? System.currentTimeMillis() : Math.max(System.currentTimeMillis(), it.start + 60_000L);
                found.put(it.key, Matching.rows(tv, it.game, playing, when));
            }
            Exec.main(() -> {
                channels.putAll(found);
                hub.channelsKnown();
                restSoon();
            });
        });
    }

    /** The league the remote is on, its table and its clubs (their colours), read once (again when it failed). */
    private void askTable() {
        com.gathin.broadcast.OtherSports.Entry other = otherLeague();
        if (other != null) {
            askOther(other);
            return;
        }
        String slug = Espn.TABLES[league][0];
        List<String[]> had = tables.get(slug);
        if (had != null && !had.isEmpty() || asking.contains(slug) || Exec.inline) return;
        asking.add(slug);
        Exec.io(() -> {
            List<String[]> rows = Espn.table(slug);
            Map<String, String[]> byId = new HashMap<>();
            for (String[] t : Espn.teams(slug)) byId.put(t[Espn.C_ID], t);
            Exec.main(() -> {
                asking.remove(slug);
                tables.put(slug, rows);
                clubs.put(slug, byId);
                if (row >= rows.size()) row = 0;
                hub.invalidate();
                restSoon();
            });
        });
    }

    /**
     * A ticked sport's table: what was kept of it shown first (from its file after a restart), then read again when it
     * was not read lately (MoreFeeds.TABLE_MS). Off the main thread.
     */
    private void askOther(com.gathin.broadcast.OtherSports.Entry e) {
        if (asking.contains(e.key) || Exec.inline) return;
        asking.add(e.key);
        boolean had = otherTables.containsKey(e.key);
        Exec.io(() -> {
            com.gathin.broadcast.OtherSports.Table kept = had ? null : com.gathin.homefieldtv.sports.MoreFeeds.keptTable(e);
            if (kept != null) Exec.main(() -> {
                if (!otherTables.containsKey(e.key)) otherTables.put(e.key, kept);
                hub.invalidate();
            });
            com.gathin.broadcast.OtherSports.Table got = com.gathin.homefieldtv.sports.MoreFeeds.table(e);
            Exec.main(() -> {
                asking.remove(e.key);
                if (got != null) otherTables.put(e.key, got);
                else if (!otherTables.containsKey(e.key)) otherTables.put(e.key, new com.gathin.broadcast.OtherSports.Table());
                if (row >= tableRows()) row = 0;
                hub.invalidate();
            });
        });
    }

    /** The drivers' championship and the next Grand Prix, read when the section opens (kept ten minutes). */
    private void askF1() {
        if (f1Asking || Exec.inline || !drivers.isEmpty() && System.currentTimeMillis() - f1At < 10 * 60_000L) return;
        f1Asking = true;
        Exec.io(() -> {
            List<F1.Standing> got = F1.drivers();
            F1.Weekend next = F1.next();
            Exec.main(() -> {
                f1Asking = false;
                if (!got.isEmpty()) {
                    drivers = new ArrayList<>(got);
                    f1At = System.currentTimeMillis();
                }
                weekend = next;
                if (driver >= drivers.size()) driver = 0;
                hub.invalidate();
                restSoon();
            });
        });
    }

    /** Once the remote rests: the page's picture behind for what it is on, and a driver's season (his podiums). */
    private void restSoon() {
        posterPeek();
        h.removeCallbacks(rested);
        if (Exec.inline) rested();
        else h.postDelayed(rested, REST_MS);
    }

    /**
     * What the fixture the remote is on now would be asked for as its card poster (a football game on the game card;
     * one still to come or on only once its channels are known, for the channel's logo). Nothing is made here: a
     * fixture passed on the way down the list never is.
     */
    private void posterPeek() {
        SportsData.Item it = hub == null || !listSection(section) || zone == COMING ? null : chosen();
        com.gathin.broadcast.FixtureStills.Want w = null;
        if (it != null && SportsData.FOOTBALL.equals(it.kind) && it.game != null && (it.over || Exec.inline || channels.containsKey(it.key))) {
            w = SportsPosters.want(tv, it.game, channels.get(it.key));
        }
        posterWant = w;
        posterKey = w == null ? null : w.key();
        posterGame = w == null ? null : it.game.id;
        if (w == null && hub != null) SportsPosters.stills(tv).rest();
    }

    private void rested() {
        if (hub == null) return;
        if (posterWant != null) SportsPosters.stills(tv).want(posterWant);
        hub.backdrop();
        if (section == FORMULA && driver >= 0 && driver < drivers.size() && !Exec.inline) {
            F1.Standing st = drivers.get(driver);
            if (!st.driverId.isEmpty() && F1.keptSeason(st.driverId) == null) {
                Exec.io(() -> {
                    F1.season(st.driverId);
                    Exec.main(hub::invalidate);
                });
            }
        }
    }

    SportsData.Item chosen() {
        return focus >= 0 && focus < items.size() ? items.get(focus) : null;
    }

    /** A football game with its clubs known: its sides can be opened. */
    static boolean football(SportsData.Item it) {
        return it != null && SportsData.FOOTBALL.equals(it.kind) && it.game != null && it.game.homeId != null && it.game.awayId != null
                && !it.game.homeId.isEmpty() && !it.game.awayId.isEmpty();
    }

    List<String[]> table() {
        List<String[]> t = league < Espn.TABLES.length ? tables.get(Espn.TABLES[league][0]) : null;
        return t == null ? new ArrayList<>() : t;
    }

    /** The section's own place for the remote: where Down from the pills goes. */
    int home() {
        return section == TABLES ? LEAGUES : section == FORMULA ? DRIVERS : section == MORE ? SPORTS : LIST;
    }

    /** A section picked: its lists read when they haven't been. */
    void choose(int s) {
        section = s;
        pill = s;
        if (s == TABLES) askTable();
        if (s == FORMULA) askF1();
        if (s == TOMORROW || s == YESTERDAY) askDay(s);
        if (listSection(s)) {
            items = listFor(s);
            focus = 0;
            if (zone == SIDES || zone == COMING && !comingShown()) zone = LIST;
            if (hub != null) hub.laidOut();
            askChannelsSoon();
        }
        restSoon();
    }

    /** Whether a section lists games (Live, Today, Tomorrow, Yesterday). */
    static boolean listSection(int s) {
        return s == LIVE || s == TODAY || s == TOMORROW || s == YESTERDAY;
    }

    /** The games a section shows now. */
    private List<SportsData.Item> listFor(int s) {
        if (s == LIVE) return SportsData.liveOf(today);
        if (s == TOMORROW || s == YESTERDAY) {
            List<SportsData.Item> l = days.get(s);
            return l == null ? new ArrayList<>() : new ArrayList<>(l);
        }
        return new ArrayList<>(today);
    }

    /** Tomorrow's or yesterday's football, read once (off the main thread). */
    private void askDay(int s) {
        if (days.containsKey(s) || dayAsking.contains(s) || Exec.inline) return;
        dayAsking.add(s);
        Exec.io(() -> {
            List<SportsData.Item> got = new ArrayList<>(SportsData.footballOn(s == TOMORROW ? 1 : -1, 10 * 60_000L));
            // the sports ticked under More sports, in with the football by their start
            got.addAll(com.gathin.homefieldtv.sports.MoreFeeds.on(s == TOMORROW ? 1 : -1, 10 * 60_000L));
            got.sort((a, b) -> Long.compare(a.start, b.start));
            Exec.main(() -> {
                dayAsking.remove(s);
                days.put(s, got);
                if (section == s) choose(s);
            });
        });
    }

    /** Pure: the line under the title for a section of games: still being read, none, or what they are. */
    static String listWords(int s, boolean reading, boolean none, String todayWords) {
        switch (s) {
            case LIVE:
                return reading ? "Today's matches come up here once they are read"
                        : none ? "No football is live right now. Today's games are under Today." : "Live now";
            case TOMORROW:
                return reading ? "Finding tomorrow's games…" : none ? "No football tomorrow in the competitions followed." : "Tomorrow's matches";
            case YESTERDAY:
                return reading ? "Finding yesterday's games…" : none ? "No football yesterday in the competitions followed."
                        : "Yesterday's matches";
            default:
                return reading ? "Today's matches come up here once they are read"
                        : none ? "No football today in the competitions followed." : todayWords;
        }
    }

    // ---- the remote -------------------------------------------------------------------------------------------------

    @Override boolean key(int code, KeyEvent e) {
        if (asking()) return dialog.key(code);
        boolean used;
        switch (zone) {
            case PILLS:
                used = pillsKey(code);
                break;
            case SIDES:
                used = sidesKey(code);
                break;
            case LEAGUES:
                used = leaguesKey(code);
                break;
            case TABLE:
                used = tableKey(code);
                break;
            case DRIVERS:
                used = driversKey(code);
                break;
            case SPORTS:
                used = sportsKey(code);
                break;
            case COMING:
                used = comingKey(code);
                break;
            default:
                used = listKey(code);
                break;
        }
        if (used) {
            hub.invalidate();
            restSoon();
        }
        return used;
    }

    private boolean pillsKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (pill > 0) choose(pill - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (pill < SECTIONS.length - 1) choose(pill + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                zone = home();
                // Coming up's row at the list's top (nothing live, or nothing listed): the remote on it first.
                if (zone == LIST && comingShown() && (items.isEmpty() || comingAt(items) == 0 && focus == 0)) zone = COMING;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                toTabs();
                return true;
            default:
                return false;
        }
    }

    private boolean listKey(int code) {
        boolean row = comingShown();
        int at = comingAt(items);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row && focus == at) zone = COMING;
                else if (focus > 0) focus--;
                else up();
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (row && focus == at - 1) zone = COMING;
                else if (focus < items.size() - 1) focus++;
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (football(chosen())) {
                    zone = SIDES;
                    side = 0;
                }
                return true;
            default:
                return false;
        }
        askChannelsSoon();
        return true;
    }

    private void up() {
        zone = PILLS;
        pill = section;
    }

    /** Coming up's row: Left and Right go along it, Up and Down back to the games either side of it. */
    private boolean comingKey(int code) {
        int at = comingAt(items);
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (comingFocus > 0) comingFocus--;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (comingFocus < coming.size() - 1) comingFocus++;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (at > 0) {
                    zone = LIST;
                    focus = at - 1;
                } else {
                    up();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (at < items.size()) {
                    zone = LIST;
                    focus = at;
                    askChannelsSoon();
                }
                return true;
            default:
                return false;
        }
    }

    /** The panel the remote is on in Coming up's row, or null. */
    ComingUp.Panel comingOn() {
        return zone == COMING && comingFocus >= 0 && comingFocus < coming.size() ? coming.get(comingFocus) : null;
    }

    private boolean sidesKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (side == 1) side = 0;
                else zone = LIST;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                side = 1;
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN:
                zone = LIST;
                return listKey(code);
            default:
                return false;
        }
    }

    private boolean leaguesKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (league > 0) {
                    league--;
                    row = 0;
                    askTable();
                } else {
                    up();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (league < leagues.length - 1) {
                    league++;
                    row = 0;
                    askTable();
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (tableRows() > 0) zone = TABLE;
                return true;
            default:
                return false;
        }
    }

    private boolean tableKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (row > 0) row--;
                else up();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (row < tableRows() - 1) row++;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                zone = LEAGUES;
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return false;
        }
    }

    /** More sports' list: Up and Down along it (Up from its top to the pills); OK flips the row's switch. */
    private boolean sportsKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (sport > 0) sport--;
                else up();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (sport < com.gathin.broadcast.OtherSports.ALL.length - 1) sport++;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return false;
        }
    }

    private boolean driversKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_UP:
                if (driver > 0) driver--;
                else up();
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (driver < drivers.size() - 1) driver++;
                return true;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return true;
            default:
                return false;
        }
    }

    /** The over-apps question up (asked once, the first reminder set). */
    private boolean asking() {
        return dialog != null && dialog.showing();
    }

    @Override public void answered(DialogCard d, RowList.Row answer) {
        d.hide(null);
        GuideActions.answered(tv, answer);
    }

    /**
     * OK held on a game in the list, as in the guide: its kick-off reminder set (a game still to start) or taken off,
     * a bell beside its kick-off while it is. Anywhere else, as OK.
     */
    @Override void okLong() {
        if (asking() || zone != LIST) {
            ok();
            return;
        }
        SportsData.Item it = chosen();
        if (it == null) return;
        if (!KickOffs.has(tv, it) && !KickOffs.upcoming(it, System.currentTimeMillis())) {
            ok();
            return;
        }
        boolean ask = KickOffs.toggle(tv, it, channels.get(it.key));
        hub.reminded();
        if (ask && tv.isTop(this)) GuideActions.ask(tv, dialog);
    }

    @Override void ok() {
        if (asking()) {
            dialog.ok();
            return;
        }
        switch (zone) {
            case PILLS:
                choose(pill);
                zone = home();
                break;
            case SIDES: {
                SportsData.Item it = chosen();
                if (football(it)) tv.push(new TeamScreen(tv, Squad.Club.of(it.game, side == 1)));
                return;
            }
            case LEAGUES:
                if (tableRows() > 0) zone = TABLE;
                break;
            case SPORTS:
                toggleSport();
                break;
            case TABLE: {
                List<String[]> t = table();
                // (another sport's table has no page behind its rows)
                if (otherLeague() == null && row >= 0 && row < t.size()) {
                    String slug = Espn.TABLES[league][0];
                    Map<String, String[]> known = clubs.get(slug);
                    String[] r = t.get(row);
                    tv.push(new TeamScreen(tv, Squad.Club.of(slug, r, known == null ? null : known.get(r[Espn.T_ID]))));
                }
                return;
            }
            case DRIVERS:
                if (driver >= 0 && driver < drivers.size()) tv.push(new DriverScreen(tv, new ArrayList<>(drivers), driver, weekend));
                return;
            case COMING: {
                // OK on a panel: its reminder set or taken off (the same as Hold OK on its row), or a game on now watched.
                ComingUp.Panel p = comingOn();
                if (p == null) return;
                boolean ask = ComingUpTv.press(tv, p);
                hub.reminded();
                if (ask && tv.isTop(this)) GuideActions.ask(tv, dialog);
                return;
            }
            default: {
                SportsData.Item it = chosen();
                if (it != null) tv.push(new GameScreen(tv, it, channels.get(it.key)));
                return;
            }
        }
        hub.invalidate();
    }

    @Override boolean back() {
        if (asking()) {
            dialog.hide(null);
            return true;
        }
        switch (zone) {
            case PILLS:
                zone = home();
                break;
            case SIDES:
                zone = LIST;
                break;
            case TABLE:
                zone = LEAGUES;
                break;
            default:
                // At a section's root: the remote up to the tab bar (Back there goes to Home's tab).
                toTabs();
                break;
        }
        hub.invalidate();
        return true;
    }

    // ---- pure helpers -----------------------------------------------------------------------------------------------

    /** Pure: whether two sides' colours are too close to tell apart (07's colour-clash check: RGB distance under 110). */
    static boolean clash(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db) < 110;
    }

    /** Pure: a table's zone mark from ESPN's note on the place: blue for the top's, orange for a play-off's, red for the drop. */
    static int zone(String note) {
        String n = note == null ? "" : note.toLowerCase(Locale.UK);
        if (n.isEmpty()) return 0;
        if (n.contains("relegat")) return 0xFFFF453A;
        if (n.contains("playoff") || n.contains("play-off") || n.contains("play off") || n.contains("qualif") || n.contains("europa")
                || n.contains("conference") || n.contains("knockout")) return 0xFFFF8A3D;
        return 0xFF3F8CFF;
    }

    /** The narrowest a long name's letters are drawn before the name is cut instead. */
    static final float NARROWEST = 0.8f;

    /** Pure: how much narrower to draw words this wide so they fit the room (1: as they are; never under NARROWEST). */
    static float squeeze(float width, float room) {
        if (width <= room || width <= 0f) return 1f;
        return Math.max(NARROWEST, room / width);
    }

    /** Pure: a competition as a row's small capitals, in at most two lines ("UEFA Nations League": NATIONS / LEAGUE). */
    static String[] tag(String comp) {
        String c = comp == null ? "" : comp.trim().toUpperCase(Locale.UK);
        if (c.contains("FRIENDL")) return new String[]{"FRIENDLY"};
        for (String lead : new String[]{"UEFA ", "FIFA ", "ENGLISH ", "SPANISH ", "ITALIAN ", "GERMAN ", "FRENCH ", "SCOTTISH "}) {
            if (c.startsWith(lead) && c.length() > lead.length()) c = c.substring(lead.length());
        }
        int sp = c.lastIndexOf(' ');
        if (c.length() <= 9 || sp < 0) return new String[]{c};
        // Two lines, broken at the space nearest the middle.
        int best = sp, mid = c.length() / 2;
        for (int i = c.indexOf(' '); i >= 0; i = c.indexOf(' ', i + 1)) if (Math.abs(i - mid) < Math.abs(best - mid)) best = i;
        return new String[]{c.substring(0, best), c.substring(best + 1)};
    }

    /** Pure: "#00359C", "00359c" or "" as a colour (0 for none). */
    static int colour(String hex) {
        return Squad.colour(hex);
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    /** A row's look on Today, worked out when the list is read or the channels come (never each frame). */
    private static final class RowLook {
        String[] cmp;
        /** Another sport's game (More sports): its competition's words drawn that much narrower, its pictures whole. */
        boolean other;
        float cmpSqueeze = 1f;
        String home = "", away = "", kickOff = "", clock = "", homeGoals = "", awayGoals = "";
        boolean scored, live, over, coloured;
        int homeC, awayC;
        /** The figures' ink on each side's box (KitInk) and whether it wants a halo, worked out with the look. */
        int homeInk, awayInk;
        boolean homeHalo, awayHalo;
        final Paint wash = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    }

    /** A driver's row: his words and picture addresses (worked out once), his round picture's shader (made when it comes). */
    private static final class DriverLook {
        String sub = "", initials = "", photo, cardPhoto;
        Bitmap made;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    }

    /** The sections and the lists, drawn in design pixels (1920 x 1080). */
    private final class Hub extends View {
        /** Today's list and the big card beside it (the mock-ups' .sh-list, .sh-big). */
        private static final float LIST_X = 90f, LIST_W = 960f, LIST_TOP = 248f, ROW = 76f, ROW_GAP = 8f, HEAD = 35.4f, HEAD_GAP = 8f;
        /** A row's competition: its mark (the two lines of its small capitals high), the gap, its words' room. */
        private static final float CMP_MARK = 24f, CMP_GAP = 7f, CMP_TEXT_W = 72f;
        private static final float CARD_X = 1090f, CARD_W = 740f, CARD_TOP = 248f, CARD_H = 690f, CARD_TOP_H = 360f;
        /** The game card's competition mark (its words' height and a little). */
        private static final float BIG_MARK = 24f;
        /**
         * The game card with the fixture's card poster for its top: under the poster a line that reads from the sofa
         * (where the game is, and the score in the sides' colours), then the card's body as ever.
         */
        private static final float POSTER_LINE = 76f;
        private final Path posterShape = new Path();
        private final TextPaint posterLineP = Type.paint(22f, Type.BOLD, Look07.L1);
        /** The poster drawn last and the game it was for: shown on while its next one (a goal, a minute) is made. */
        private String posterShown, posterShownGame;
        private final Ground ground = new Ground(this);
        private final ClubLook.Pills pills = new ClubLook.Pills(SECTIONS, 48f, 19f, 20f, 0.06f);
        private final Frost big = new Frost(Look07.MAT_DARK);
        private final Lift07 rowLift = new Lift07(), leagueLift = new Lift07(), tableLift = new Lift07(), driverLift = new Lift07();
        private final Glide listScroll = new Glide(Look07.SCROLL_MS), tableScroll = new Glide(Look07.SCROLL_MS),
                driverScroll = new Glide(Look07.SCROLL_MS);
        private final TextPaint titleP = Type.paint(Type.H2, Type.BOLD, Look07.L1), subP = Type.paint(Type.SUB, Type.MEDIUM, Look07.L2),
                headP = Type.label(16f, Look07.L3), cmpP = Type.paint(12f, Type.EXTRABOLD, Look07.L2), sideP = Type.paint(22f, Type.SEMIBOLD, Look07.L1),
                goalsP = Cine.text(30f, Cine.condensed(), 0xFFFFFFFF), koP = Type.paint(21f, Type.BOLD, Look07.L1),
                clockP = Type.paint(18f, Type.BOLD, 0xFFFFB3AE), compBigP = Type.paint(16f, Type.EXTRABOLD, Look07.L1),
                teamBigP = Type.paint(24f, Type.BOLD, Look07.L1), scoreBigP = Cine.text(112f, Cine.condensed(), Look07.L1),
                clockBigP = Type.paint(22f, Type.BOLD, Look07.L1), evP = Type.paint(19f, Type.MEDIUM, Look07.L2),
                evNameP = Type.paint(19f, Type.SEMIBOLD, Look07.L1), lblP = Type.label(15f, Look07.L3),
                btnP = Type.paint(21f, Type.SEMIBOLD, Look07.L1), stepP = Type.paint(18f, Type.MEDIUM, Look07.L2),
                hintP = Type.paint(17f, Type.MEDIUM, Look07.L3), noteP = Type.paint(19f, Type.MEDIUM, Look07.L3),
                leagueP = Type.paint(21f, Type.MEDIUM, Look07.L2),
                posP = Cine.text(26f, Cine.condensed(), Look07.L1), driverP = Type.paint(23f, Type.SEMIBOLD, Look07.L1),
                driverSubP = Type.paint(17f, Type.MEDIUM, Look07.L3), pointsP = Cine.text(32f, Cine.condensed(), Look07.L1),
                ptsUnitP = Type.paint(14f, Type.BOLD, Look07.L3), bigNumP = Cine.text(120f, Cine.condensed(), 0xE6FFFFFF),
                bigNameP = Type.paint(36f, Type.BOLD, Look07.L1), sideSubP = Type.paint(21f, Type.MEDIUM, Look07.L2),
                standP = Type.paint(26f, Type.BOLD, Look07.L1), gpP = Type.paint(32f, Type.BOLD, Look07.L1),
                gpSubP = Type.paint(19f, Type.MEDIUM, Look07.L2), initialsP = Type.paint(24f, Type.BOLD, Look07.L1);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG),
                bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG), homeTop = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG),
                awayTop = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), stripes = new Paint(Paint.ANTI_ALIAS_FLAG),
                shade = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                f1Card = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final RectF r = new RectF(), box = new RectF();
        private final Path topShape = new Path(), awayShape = new Path(), card = new Path();
        private final Matrix am = new Matrix();
        private final Runnable redraw = this::invalidate;
        /** Each row's place on Today (design px from the list's top) and each section's label: {y, first item, count}. */
        private float[] rowY = new float[0];
        private final List<float[]> heads = new ArrayList<>();
        private final Map<SportsData.Item, RowLook> looks = new IdentityHashMap<>();
        private final Map<F1.Standing, DriverLook> driverLooks = new IdentityHashMap<>();
        private final List<String> headWords = new ArrayList<>();
        /** The big card's game and what it was made for (its colours and words). */
        private SportsData.Item bigFor;
        private int bigGoals = -1, bigReds = -1;
        private String bigNote = "";
        private boolean bigOther;
        /** How much narrower each side's name is drawn on the big card (1: as it is). */
        private float bigHomeSqueeze = 1f, bigAwaySqueeze = 1f;
        private String bigComp = "", bigHome = "", bigAway = "", bigScore = "", bigClock = "", homeScorers = "", awayScorers = "",
                homeReds = "", awayReds = "", stepWords = "";
        private final List<String> buttons = new ArrayList<>();
        private boolean bigRed;
        private String todayWords = "", hintWords = "", homeEvents = "", awayEvents = "", homeRedEvents = "", awayRedEvents = "";
        private long todayMinute = -1;
        private int hintZone = -1, hintSide = -1;
        private SportsData.Item hintFor;
        private float liveW;
        /** The remote is up on the tab bar (this frame). */
        private boolean onBar;
        private String cardGiven = "", cardFamily = "", cardTeam = "";
        private int f1For = 1;
        private String tableWords = "", f1Words = "", standing = "", gpDays = "", gpHead = "", gpName = "", winsWords = "";
        private int wordsLeague = -1, wordsSeason = -1;
        /** Tables' leagues' names cut to the list's width, for the list they were cut for. */
        private String[] leagueNames = new String[0];
        private String[][] leagueNamesFor;
        private String f1Round = "";
        private F1.Standing wordsFor;
        private F1.Weekend wordsWeekend;
        private F1.Season seasonFor;

        Hub() {
            super(tv);
            // a turning clock's figures all one width, so its words do not shift as the seconds go by
            clockP.setFontFeatureSettings("tnum");
            clockBigP.setFontFeatureSettings("tnum");
            posterLineP.setFontFeatureSettings("tnum");
            cmpP.setLetterSpacing(0.08f);
            compBigP.setLetterSpacing(0.08f);
            bigNumP.setTextSkewX(-0.22f);
            pointsP.setLetterSpacing(0f);
            bigNameP.setLetterSpacing(-0.02f);
            scoreBigP.setShadowLayer(Ui.f(20f), 0, Ui.f(6f), 0x73000000);
            dot.setColor(Look07.RED);
            ring.setStyle(Paint.Style.STROKE);
            ring.setColor(0xFFFFFFFF);
            Shadows.prepare(Look07.SH_ROW, Look07.R_CARD);
            Shadows.prepare(Look07.SH_GLASS, Look07.R_PANEL);
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            com.gathin.broadcast.ComingUpPhotos.addListener(comingPhotos);
            com.gathin.broadcast.ComingUpShelf.addListener(comingShelved);
        }

        @Override protected void onDetachedFromWindow() {
            com.gathin.broadcast.ComingUpPhotos.removeListener(comingPhotos);
            com.gathin.broadcast.ComingUpShelf.removeListener(comingShelved);
            super.onDetachedFromWindow();
        }

        private float x(float d) {
            return Ui.f(d);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            pills.from(x(Look07.MARGIN) + titleP.measureText("Sports") + x(28f), x(18f), 0, SECTIONS.length - 1);
            // The big card's top: its own top corners rounded, square at its foot; the away side's part of it.
            float cw = x(CARD_W), th = x(CARD_TOP_H), rad = x(44f);
            topShape.reset();
            topShape.addRoundRect(new RectF(0, 0, cw, th), new float[]{rad, rad, rad, rad, 0, 0, 0, 0}, Path.Direction.CW);
            Path poly = new Path();
            poly.moveTo(cw * 0.56f, 0);
            poly.lineTo(cw, 0);
            poly.lineTo(cw, th);
            poly.lineTo(cw * 0.44f, th);
            poly.close();
            awayShape.reset();
            awayShape.op(topShape, poly, Path.Op.INTERSECT);
            // The fine stripes at 115 degrees (white 5 % 16 px, clear 16 px) and the shade falling down the top.
            float a = (float) Math.toRadians(115), len = x(32f);
            stripes.setShader(new LinearGradient(0, 0, (float) Math.sin(a) * len, (float) -Math.cos(a) * len,
                    new int[]{0x0DFFFFFF, 0x0DFFFFFF, 0x00FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.5f, 0.5f, 1f}, Shader.TileMode.REPEAT));
            shade.setShader(new LinearGradient(0, 0, 0, th, 0x1A000000, 0x73000000, Shader.TileMode.CLAMP));
            card.reset();
            card.addRoundRect(new RectF(0, 0, cw, x(792f)), rad, rad, Path.Direction.CW);
            posterShape.reset();
            posterShape.addRoundRect(new RectF(0, 0, cw, x(SportsPosters.H)), new float[]{rad, rad, rad, rad, 0, 0, 0, 0}, Path.Direction.CW);
            TextPaint liveP = Type.paint(16f, Type.BOLD, Look07.L1);
            liveP.setLetterSpacing(0.06f);
            liveW = x(38f) + liveP.measureText("LIVE");
            skyTables.clear();
            skyFrom.clear();
            driverLooks.clear();
            wordsFor = null;
            bigFor = null;
            f1For = 1;
            looks.clear();
            laidOut();
        }

        /** A kick-off reminder set or taken off: the rows' bells and the card's words again. */
        void reminded() {
            hintFor = null;
            invalidate();
        }

        /** Today's places worked out again (a new list): each section's label and each row, and each row's look. */
        void laidOut() {
            heads.clear();
            headWords.clear();
            rowY = new float[items.size()];
            float y = 0;
            String last = "";
            boolean row = comingShown();
            int at = comingAt(items);
            comingY = -1f;
            for (int i = 0; i < items.size(); i++) {
                if (row && i == at) {
                    if (y > 0) y += HEAD_GAP;
                    comingY = y;
                    y += comingH();
                    last = "";
                }
                String s = sectionOf(items.get(i));
                if (!s.equals(last)) {
                    if (!last.isEmpty()) y += HEAD_GAP;
                    heads.add(new float[]{y, i, 0});
                    y += HEAD;
                    last = s;
                }
                heads.get(heads.size() - 1)[2]++;
                rowY[i] = y;
                y += ROW + ROW_GAP;
            }
            if (row && at >= items.size()) comingY = y > 0 ? y + HEAD_GAP : 0f;
            for (float[] hd : heads) headWords.add(sectionOf(items.get((int) hd[1])) + " · " + (int) hd[2]);
            looks.clear();
            for (SportsData.Item it : items) looks.put(it, look(it));
            bigFor = null;
            invalidate();
        }

        void channelsKnown() {
            bigFor = null;
            invalidate();
        }

        // ---- Coming up on your channels ----

        /** Coming up's row: its place from the list's top (-1: none), its heading's height, the panels' first in sight. */
        private float comingY = -1f;
        private static final float COMING_HEAD = 50f;
        private int comingFirst;
        private com.gathin.broadcast.ComingUpArt comingArt;
        /** A side's photo found or made ready (ComingUpPhotos), or a kept poster read (ComingUpShelf): the row looks again. */
        private final com.gathin.broadcast.ComingUpPhotos.Listener comingPhotos = () -> {
            if (!comingAgain()) invalidate();
        };
        private final Runnable comingShelved = () -> {
            if (comingAll.isEmpty()) comingAtOnce();
            else if (!comingAgain()) invalidate();
        };
        private final TextPaint comingHintP = Type.paint(17f, Type.MEDIUM, Look07.L3);
        private final Paint comingChev = Dark.line(0x99FFFFFF, 2.5f);
        /** The row's first panel in sight and the remote's panel, gliding as Left and Right move (ComingUp.Slide). */
        private final ComingUp.Slide comingScroll = new ComingUp.Slide(0f), comingRing = new ComingUp.Slide(0f);
        /** The list the glides were set for (a new list: there at once). */
        private List<ComingUp.Panel> comingFor0;

        /** The row's height in design px: its heading and a panel at COMING_K with its ring's room. */
        private float comingH() {
            return COMING_HEAD + (com.gathin.broadcast.ComingUpArt.H + 2f * com.gathin.broadcast.ComingUpArt.RING) * COMING_K + 12f;
        }


        /** The hub's own row for the panel the remote is on (its colours and words on the big card), else the list's. */
        private SportsData.Item comingItem() {
            ComingUp.Panel p = comingOn();
            if (p != null) {
                for (SportsData.Item it : items) if (it.key.equals(p.key)) return it;
                if (p.tag instanceof SportsData.Item) return (SportsData.Item) p.tag;
            }
            return chosen();
        }

        /**
         * Coming up's heading ("COMING UP ON YOUR CHANNELS", the OK key's hint at its right) and its panels, three across:
         * Left and Right glide the ring and the lift to the next panel and slide the row to keep it in sight (each panel's
         * bitmap drawn once, only moved as they go); true while they move.
         */
        private boolean drawComing(Canvas c, float top) {
            float y = top + comingY;
            if (y > 1090f || y + comingH() < LIST_TOP - 20f) return false;
            float cy = x(y + 6f + 9.7f);
            OkKey.text(c, "COMING UP ON YOUR CHANNELS", x(LIST_X + 10f), Type.centred(headP, cy), headP);
            String hint = "[OK]  on a game sets a reminder";
            float gap = x(6f), hw = com.gathin.broadcast.OkKey.width(hint, comingHintP, gap);
            com.gathin.broadcast.OkKey.line(c, hint, x(LIST_X + LIST_W - 10f) - hw, Type.centred(comingHintP, cy), comingHintP, gap,
                    0xFFFFFFFF, 0, 0xFF16225C);
            if (comingArt == null) comingArt = new com.gathin.broadcast.ComingUpArt(getContext(), java.time.ZoneId.systemDefault());
            int n = coming.size();
            long t = SystemClock.uptimeMillis();
            comingFirst = ComingUp.first(comingFocus, n, COMING_ACROSS, comingFirst);
            if (comingFor0 != coming || Motion.light() || Exec.inline) {
                comingFor0 = coming;
                comingScroll.jump(comingFirst);
                comingRing.jump(comingFocus);
            } else {
                comingScroll.to(comingFirst, t);
                comingRing.to(comingFocus, t);
            }
            float scroll = comingScroll.at(t), ringAt = comingRing.at(t);
            boolean moving = comingScroll.moving(t) || comingRing.moving(t);
            float k = x(1f) * COMING_K, ring = com.gathin.broadcast.ComingUpArt.RING * COMING_K;
            String look = BoardPrefs.comingUpLook(tv);
            ComingUpRow drawer = comingRow();
            float slot = (com.gathin.broadcast.ComingUpArt.W + 2f * com.gathin.broadcast.ComingUpArt.RING) * COMING_K;
            float spare = Math.max(0f, LIST_W - COMING_ACROSS * slot) / Math.max(1, COMING_ACROSS - 1);
            boolean lit = !onBar && zone == COMING;
            long now = System.currentTimeMillis();
            float py = x(y + COMING_HEAD - ring);
            // The panels in sight as the row slides (one more either side while it moves), clipped at the list's edges.
            c.save();
            c.clipRect(x(LIST_X - ring - 12f), x(y), x(LIST_X + LIST_W + ring + 12f), x(y + comingH() + 6f));
            int from = Math.max(0, (int) Math.floor(scroll)), to = Math.min(n, (int) Math.ceil(scroll) + COMING_ACROSS);
            for (int i = from; i < to; i++) {
                ComingUp.Panel p = coming.get(i);
                // drawn once a state (ComingUpRow), or as kept on the shelf until it can be: never a crest in a player's place
                Bitmap b = drawer.bitmap(p, look, k, lit && i == comingFocus, now);
                if (b == null) continue;
                float px = x(LIST_X - ring + (i - scroll) * (slot + spare));
                float lift = lit ? 1f + ComingUp.LIFT * ComingUp.lit(i, ringAt) : 1f;
                if (lift != 1f) {
                    c.save();
                    c.scale(lift, lift, px + b.getWidth() / 2f, py + x(ring));
                    c.drawBitmap(b, px, py, bmp);
                    c.restore();
                } else {
                    c.drawBitmap(b, px, py, bmp);
                }
            }
            if (lit && n > 0) {
                // The ring, gliding from the panel it was on to the remote's.
                float rx = x(LIST_X - ring + (ringAt - scroll) * (slot + spare)), s = 1f + ComingUp.LIFT;
                float bw = x(slot);
                c.save();
                c.scale(s, s, rx + bw / 2f, py + x(ring));
                comingArt.ring(c, rx, py, k, 1f);
                c.restore();
            }
            c.restore();
            // At rest on a panel: the ones either side made ready in the remote's look, so the move onto one draws nothing.
            if (lit && !moving && n > 1 && !Exec.inline && !warming) {
                warming = true;
                post(warmComing);
            }
            // More either side: a chevron at the row's edge.
            if (comingFirst > 0) Ui.chevron(c, x(LIST_X - 30f), x(y + COMING_HEAD + slot * 0.75f), x(14f), Ui.LEFT, comingChev);
            if (comingFirst + COMING_ACROSS < n) {
                Ui.chevron(c, x(LIST_X + LIST_W + 14f), x(y + COMING_HEAD + slot * 0.75f), x(14f), Ui.RIGHT, comingChev);
            }
            return moving;
        }

        /** Coming up's panels beside the remote's being made ready (one a turn of the main thread, between frames). */
        private boolean warming;
        private final Runnable warmComing = this::warmComing;

        private void warmComing() {
            warming = false;
            if (!isShown() || onBar || zone != COMING || coming.isEmpty() || comingScroll.moving(SystemClock.uptimeMillis())) return;
            String look = BoardPrefs.comingUpLook(tv);
            float k = x(1f) * COMING_K;
            long now = System.currentTimeMillis();
            ComingUpRow row = comingRow();
            for (int d : new int[]{1, -1}) {
                int i = comingFocus + d;
                if (i < 0 || i >= coming.size() || !row.warm(coming.get(i), look, k, now)) continue;
                // One made: the other side's on the next turn (a key pressed meanwhile is answered first).
                warming = true;
                post(warmComing);
                return;
            }
        }

        private String sectionOf(SportsData.Item it) {
            return it.live ? "LIVE NOW" : it.over ? "FINISHED" : "LATER";
        }

        /** A row's look: its capitals, names cut to fit, score or kick-off, clock, and its sides' colours and wash. */
        private RowLook look(SportsData.Item it) {
            RowLook l = new RowLook();
            com.gathin.broadcast.OtherSports.Entry other = com.gathin.broadcast.OtherSports.of(it.kind);
            l.other = other != null;
            // (another sport's competition by its short name: "URC"; cricket's are the feed's own)
            l.cmp = tag(other != null && !"cricket".equals(other.key) ? other.rowName() : it.comp);
            if (l.other) {
                // one long word ("PREMIERSHIP") drawn a little narrower before any of it is cut
                float widest = 0f;
                for (String s : l.cmp) widest = Math.max(widest, cmpP.measureText(s));
                l.cmpSqueeze = widest > x(CMP_TEXT_W) ? Math.max(0.78f, x(CMP_TEXT_W) / widest) : 1f;
                cmpP.setTextScaleX(l.cmpSqueeze);
            }
            for (int i = 0; i < l.cmp.length; i++) l.cmp[i] = Ui.fit(l.cmp[i], cmpP, x(CMP_TEXT_W));
            cmpP.setTextScaleX(1f);
            l.home = Ui.fit(it.home, sideP, x(260f));
            l.away = Ui.fit(it.away, sideP, x(260f));
            l.live = it.live;
            l.over = it.over;
            int dash = it.score.indexOf('–');
            if (dash < 0) dash = it.score.indexOf('-');
            l.scored = !it.score.isEmpty() && dash > 0;
            if (l.scored) {
                l.homeGoals = it.score.substring(0, dash).trim();
                l.awayGoals = it.score.substring(dash + 1).trim();
            }
            l.kickOff = it.score.isEmpty() ? Ui.clock(it.start) : it.score;
            l.clock = it.live ? (it.status.isEmpty() ? "LIVE" : it.status) : it.over ? (it.status.isEmpty() ? "FT" : it.status) : "";
            Game g = it.game;
            int hc = g == null ? 0 : colour(g.homeColor), ac = g == null ? 0 : colour(g.awayColor);
            if (hc != 0 && ac != 0 && clash(hc, ac)) {
                int alt = g == null ? 0 : colour(g.awayAlt);
                if (alt != 0 && !clash(hc, alt)) ac = alt;
            }
            l.coloured = hc != 0 && ac != 0;
            l.homeC = hc != 0 ? hc : 0x33FFFFFF;
            l.awayC = ac != 0 ? ac : 0x33FFFFFF;
            // A side with no colour has a see-through box on the dark row: its ground is the row's.
            int hg = (l.homeC >>> 24) == 0xFF ? l.homeC : 0xFF202228, ag = (l.awayC >>> 24) == 0xFF ? l.awayC : 0xFF202228;
            l.homeInk = KitInk.on(hg);
            l.awayInk = KitInk.on(ag);
            l.homeHalo = KitInk.halo(l.homeInk, hg);
            l.awayHalo = KitInk.halo(l.awayInk, ag);
            if (l.coloured) {
                l.wash.setShader(new LinearGradient(0, 0, x(LIST_W), 0, new int[]{hc, hc & 0x00FFFFFF, ac & 0x00FFFFFF, ac},
                        new float[]{0.08f, 0.42f, 0.58f, 0.92f}, Shader.TileMode.CLAMP));
            }
            return l;
        }

        /** A game's competition mark (CompMark), size design px square, its left at left and its middle at cy. */
        private void compMark(Canvas c, SportsData.Item it, float left, float cy, float size, int ink, int alpha) {
            if (com.gathin.broadcast.OtherSports.of(it.kind) != null) {
                otherMark(c, it.kind, it.compLogo, left, cy, size, alpha);
                return;
            }
            String slug = it.game != null && it.game.slug != null && !it.game.slug.isEmpty() ? it.game.slug : it.kind;
            compMark(c, slug, it.comp, it.compLogo, left, cy, size, ink, alpha);
        }

        /**
         * Another sport's competition's logo, whole and in its own colours (football's are cut to their icons by rules made
         * for them; these have none), a dark one on a light tile. Nothing for no logo, the gap kept.
         */
        private void otherMark(Canvas c, String key, String logo, float left, float cy, float size, int alpha) {
            Bitmap b = previewCompLogos.get(key);
            if (b == null && !Exec.inline && logo != null && !logo.isEmpty()) b = pic(logo, size);
            more.logo(c, b, left + x(size) / 2f, cy, size, alpha);
        }

        /** A side's crest in a row or on the card: another sport's by MoreSportsPanel.logo, football's as ever. */
        private void crest(Canvas c, boolean other, String url, float cx, float cy, float size) {
            if (!other) image(c, url, cx, cy, size, 255);
            else if (url != null && !url.isEmpty()) more.logo(c, pic(url, size), cx, cy, size, 255);
        }

        private void compMark(Canvas c, String slug, String name, String logo, float left, float cy, float size, int ink, int alpha) {
            Bitmap b = previewCompLogos.get(slug);
            if (b == null && !Exec.inline) {
                String url = logo != null && !logo.isEmpty() ? logo : compUrls.get(slug);
                if (url == null) {
                    url = CompMark.url(null, slug);
                    compUrls.put(slug, url);
                }
                if (!url.isEmpty()) b = pic(url, size);
            }
            CompMark.draw(c, b, slug, name, left, cy, x(size), ink, alpha);
        }

        /** Each competition's logo address by its slug, worked out once. */
        private final Map<String, String> compUrls = new HashMap<>();

        /** The game card's words' inks on its top: each side's name on its colour, the score and clock across both. */
        private void inks(int hc, int ac) {
            boolean light = Motion.light();
            // Worked out again only when the colours, the look or the words change (never each frame).
            if (hc == inksH && ac == inksA && light == inksLight && bigComp == inksComp) return;
            inksH = hc;
            inksA = ac;
            inksLight = light;
            inksComp = bigComp;
            // The shade falling down the top (none in Light): what each line of words is really on.
            int hName = light ? hc : KitInk.shaded(hc, shadeAt(226f)), aName = light ? ac : KitInk.shaded(ac, shadeAt(226f));
            int hComp = light ? hc : KitInk.shaded(hc, shadeAt(40f)), aComp = light ? ac : KitInk.shaded(ac, shadeAt(40f));
            int hMid = light ? hc : KitInk.shaded(hc, shadeAt(197f)), aMid = light ? ac : KitInk.shaded(ac, shadeAt(197f));
            // A long name runs on past the slant onto the away side's colour: an ink both can read then.
            boolean crosses = x(28f + BIG_MARK + 10f) + compBigP.measureText(bigComp) > x(CARD_W * 0.5f);
            if (crosses) ink(compBigP, KitInk.onBoth(hComp, aComp), hComp, aComp);
            else ink(compBigP, KitInk.on(hComp), hComp);
            homeNameInk = KitInk.on(hName);
            awayNameInk = KitInk.on(aName);
            homeNameHalo = KitInk.halo(homeNameInk, hName);
            awayNameHalo = KitInk.halo(awayNameInk, aName);
            int mid = KitInk.onBoth(hMid, aMid);
            scoreBigP.setColor(mid);
            // The score's own soft shadow, the other colour's when it is dark on light.
            scoreBigP.setShadowLayer(Ui.f(20f), 0, Ui.f(6f), mid == KitInk.DARK ? 0x66FFFFFF : 0x73000000);
            ink(clockBigP, mid, hMid, aMid);
        }

        private int homeNameInk = 0xFFFFFFFF, awayNameInk = 0xFFFFFFFF, inksH, inksA;
        private boolean inksLight;
        private String inksComp;
        private boolean homeNameHalo, awayNameHalo;

        /** p in ink, with a soft halo of the other colour when ink is under READABLE on a ground. */
        private void ink(TextPaint p, int ink, int... grounds) {
            p.setColor(ink);
            if (KitInk.halo(ink, grounds)) p.setShadowLayer(x(3f), 0, 0, KitInk.haloOf(ink));
            else p.clearShadowLayer();
        }

        /** The card top's shade at design y (its gradient: 10 % black at the top to 45 % at its foot). */
        private float shadeAt(float y) {
            float t = Math.max(0f, Math.min(1f, y / CARD_TOP_H));
            return (0x1A + (0x73 - 0x1A) * t) / 255f;
        }

        private Bitmap pic(String url, float size) {
            int px = Math.max(1, Math.round(x(size)));
            return Pics.get(url, px, px, Pics.FIT, redraw);
        }

        private void image(Canvas c, String url, float cx, float cy, float size, int alpha) {
            if (url == null || url.isEmpty()) return;
            Bitmap b = pic(url, size);
            if (b == null) return;
            bmp.setAlpha(alpha);
            c.drawBitmap(b, cx - b.getWidth() / 2f, cy - b.getHeight() / 2f, bmp);
        }

        /** The page's picture behind, for what the remote rests on (never each frame). */
        void backdrop() {
            String url = "";
            if (listSection(section)) {
                SportsData.Item it = chosen();
                if (it != null) {
                    url = programme(it);
                    if (url == null) return;
                    if (url.isEmpty()) url = it.homeLogo;
                }
            } else if (section == TABLES) {
                List<String[]> t = table();
                if (!t.isEmpty()) url = t.get(Math.max(0, Math.min(t.size() - 1, row)))[Espn.T_LOGO];
            } else if (driver >= 0 && driver < drivers.size()) {
                F1.Standing st = drivers.get(driver);
                String[] drawn = previewPictures.get(st);
                String car = drawn != null ? drawn[1] : F1.car(st.teamId, st.season, Math.max(400, Math.round(x(1000f) / 40f) * 40));
                url = car == null ? "" : car;
            }
            ground.set(url);
        }

        /** The picture of the programme on the best channel showing the game, "" for none, null while it is asked for. */
        private String programme(SportsData.Item it) {
            List<Matching.Row> rows = channels.get(it.key);
            if (rows == null || rows.isEmpty() || rows.get(0).ch == null) return "";
            Channel ch = rows.get(0).ch;
            Guide.Schedule s = Library.get(tv).schedule(ch.key);
            int at = s == null ? -1 : s.at(System.currentTimeMillis());
            if (at < 0) return "";
            return ProgrammePictures.get(tv, ch, s, at, SportsScreen.this::restSoon);
        }

        /**
         * A game being played's clock in minutes and seconds ("67:23", "45:00 +2" in added time: GameClock, going on between
         * the scores' reads), written into clockBuf: how many characters, 0 when it has none running (before, at half time,
         * after; another sport, which keeps the words its feed gives).
         */
        private int running(SportsData.Item it) {
            if (it == null || !it.live || it.game == null || !SportsData.FOOTBALL.equals(it.kind)) return 0;
            return com.gathin.homefieldtv.sports.GameClock.write(it.game, drawNow, clockBuf);
        }

        /** A running clock drawn in this rectangle (the view's px): drawn again next second, and only it. */
        private void clockAt(float l, float t, float rr, float b) {
            if (clocks >= clockRects.length / 4) return;
            int i = clocks++ * 4;
            clockRects[i] = (int) Math.floor(l);
            clockRects[i + 1] = (int) Math.floor(t);
            clockRects[i + 2] = (int) Math.ceil(rr);
            clockRects[i + 3] = (int) Math.ceil(b);
        }

        /** The second has turned: each running clock's own rectangle drawn again. */
        void clocksAgain() {
            for (int i = 0; i < clocks; i++) invalidate(clockRects[i * 4], clockRects[i * 4 + 1], clockRects[i * 4 + 2], clockRects[i * 4 + 3]);
        }

        private final char[] clockBuf = new char[com.gathin.homefieldtv.sports.GameClock.MOST];
        private final int[] clockRects = new int[4 * 16];
        private int clocks;
        private long drawNow;

        @Override protected void onDraw(Canvas c) {
            drawNow = System.currentTimeMillis();
            clocks = 0;
            boolean moving = ground.draw(c, getWidth(), getHeight());
            // The title, the sections' pills beside it, the line under them.
            OkKey.text(c, "Sports", x(Look07.MARGIN), x(176.6f), titleP);
            // While the remote is up on the tab bar, nothing on the page is lit (its section stays chosen).
            onBar = tv.tabs() != null && tv.tabs().active();
            for (int i = 0; i < SECTIONS.length; i++) pills.draw(c, i, x(160f), i == section, !onBar && zone == PILLS && i == pill, 1f);
            if (section == TABLES) moving |= drawTables(c);
            else if (section == FORMULA) moving |= drawDrivers(c);
            else if (section == MORE) moving |= drawMore(c);
            else moving |= drawToday(c);
            if (moving) postInvalidateOnAnimation();
            if (clocks > 0) clockSoon();
        }

        private void subtitle(Canvas c, String words) {
            OkKey.text(c, words, x(Look07.MARGIN), x(218.3f), subP);
        }

        // ---- today ----

        private boolean drawToday(Canvas c) {
            long minute = System.currentTimeMillis() / 60_000L;
            if (minute != todayMinute) {
                todayMinute = minute;
                todayWords = "Live now and today · " + Ui.clock(System.currentTimeMillis());
            }
            boolean reading = section == TOMORROW || section == YESTERDAY ? !days.containsKey(section) : loading;
            subtitle(c, listWords(section, reading, items.isEmpty(), todayWords));
            SportsData.Item on = !onBar && (zone == LIST || zone == SIDES) ? chosen() : null;
            boolean moving = rowLift.step(on);
            boolean row = comingShown() && comingY >= 0f;
            if ((items.isEmpty() || rowY.length != items.size()) && !row) return moving;
            // Kept in sight round the remote (Coming up's row whole at the list's top while the remote is on it).
            float fy = zone == COMING && row ? comingY : focus < rowY.length ? rowY[focus] : 0f;
            listScroll.to(Math.max(0f, zone == COMING && row ? fy : fy - 330f));
            moving |= listScroll.step();
            float top = LIST_TOP - listScroll.value();
            c.save();
            c.clipRect(0, x(LIST_TOP - 18f), x(LIST_X + LIST_W + 30f), getHeight());
            for (int hi = 0; hi < heads.size(); hi++) {
                float[] hd = heads.get(hi);
                float y = top + hd[0];
                if (y > 1090f || y < LIST_TOP - 60f) continue;
                SportsData.Item first = items.get((int) hd[1]);
                String words = headWords.get(hi);
                float cy = x(y + 6f + 9.7f), tx = x(LIST_X + 10f);
                if (first.live) {
                    dot.setColor(Look07.RED);
                    dot.setAlpha(0x38);
                    c.drawCircle(tx + x(4.5f), cy, x(7f), dot);
                    dot.setAlpha(255);
                    c.drawCircle(tx + x(4.5f), cy, x(4.5f), dot);
                    tx += x(19f);
                }
                OkKey.text(c, words, tx, Type.centred(headP, cy), headP);
            }
            // The lifted row last, over its neighbours.
            int lifted = -1;
            for (int i = 0; i < items.size() && i < rowY.length; i++) {
                float y = top + rowY[i];
                if (y > 1090f || y < LIST_TOP - ROW - 20f) continue;
                if (items.get(i) == rowLift.on()) {
                    lifted = i;
                    continue;
                }
                row(c, items.get(i), y);
            }
            if (lifted >= 0) row(c, items.get(lifted), top + rowY[lifted]);
            if (row) moving |= drawComing(c, top);
            c.restore();
            SportsData.Item it = zone == COMING ? comingItem() : chosen();
            if (it != null) bigCard(c, it);
            return moving;
        }

        private void row(Canvas c, SportsData.Item it, float y) {
            boolean bells = Reminders.any(getContext());
            RowLook l = looks.get(it);
            if (l == null) {
                l = look(it);
                looks.put(it, l);
            }
            float k = Math.max(0f, Math.min(1f, rowLift.of(it))), up = rowLift.of(it);
            // (Light: no growing: the row lights up where it is.)
            float w = x(LIST_W), hh = x(ROW), grow = Motion.light() ? 1f : 1f + 0.02f * up;
            c.save();
            c.translate(x(LIST_X) + w / 2f, x(y) + hh / 2f);
            c.scale(grow, grow);
            c.translate(-w / 2f, -hh / 2f);
            r.set(0, 0, w, hh);
            float rad = x(22f);
            if (k > 0.01f) Shadows.draw(c, r, rad, Look07.SH_ROW, k);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(Math.round(0x12 + (0xF2 - 0x12) * k));
            c.drawRoundRect(r, rad, rad, fill);
            // (Light: the row plain, no wash of the two sides' colours over it.)
            if (l.coloured && !Motion.light()) {
                l.wash.setAlpha(Math.round(255 * (0.28f - 0.14f * k)));
                c.drawRoundRect(r, rad, rad, l.wash);
            }
            if (k < 0.99f) {
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(Math.max(1f, x(1f)));
                line.setColor(0xFFFFFFFF);
                line.setAlpha(Math.round(0x12 * (1f - k)));
                c.drawRoundRect(r, rad, rad, line);
                line.setStyle(Paint.Style.FILL);
            }
            float cy = hh / 2f;
            int ink = Theme.mix(0xFFFFFFFF, Look07.INK, k);
            // The competition in small capitals.
            cmpP.setColor(Theme.mix(Look07.L2 | 0xFF000000, 0xFF000000, k));
            cmpP.setAlpha(Math.round(0xBD + (0x99 - 0xBD) * k));
            // Its mark first (the gap kept when it has none), its words beside it.
            compMark(c, it, x(16f), cy, CMP_MARK, Theme.mix(0xFFFFFFFF, 0xFF000000, k), cmpP.getAlpha());
            float cmpX = x(16f + CMP_MARK + CMP_GAP);
            if (l.cmpSqueeze != 1f) cmpP.setTextScaleX(l.cmpSqueeze);
            if (l.cmp.length == 1) {
                OkKey.text(c, l.cmp[0], cmpX, Type.centred(cmpP, cy), cmpP);
            } else {
                OkKey.text(c, l.cmp[0], cmpX, Type.centred(cmpP, cy - x(7.8f)), cmpP);
                OkKey.text(c, l.cmp[1], cmpX, Type.centred(cmpP, cy + x(7.8f)), cmpP);
            }
            if (l.cmpSqueeze != 1f) cmpP.setTextScaleX(1f);
            // The sides with their crests (another sport's whole, a dark one on a light tile: MoreSportsPanel.logo).
            crest(c, l.other, it.homeLogo, x(137f), cy, 34f);
            sideP.setColor(ink);
            OkKey.text(c, l.home, x(166f), Type.centred(sideP, cy), sideP);
            crest(c, l.other, it.awayLogo, x(857f), cy, 34f);
            OkKey.text(c, l.away, x(828f) - sideP.measureText(l.away), Type.centred(sideP, cy), sideP);
            // The score in the sides' colours, or the kick-off.
            if (l.scored) {
                float bx = x(453f);
                bx = goalBox(c, bx, cy, l.homeGoals, l.homeC, l.homeInk, l.homeHalo) + x(4f);
                goalBox(c, bx, cy, l.awayGoals, l.awayC, l.awayInk, l.awayHalo);
            } else {
                float kw = Math.max(x(88f), koP.measureText(l.kickOff) + x(24f));
                r.set(x(497f) - kw / 2f, cy - x(23f), x(497f) + kw / 2f, cy + x(23f));
                fill.setColor(k > 0.5f ? 0x1A000000 : 0x1FFFFFFF);
                c.drawRoundRect(r, x(11f), x(11f), fill);
                koP.setColor(ink);
                OkKey.text(c, l.kickOff, r.centerX() - koP.measureText(l.kickOff) / 2f, Type.centred(koP, cy), koP);
                // A kick-off reminder set: a small bell beside the kick-off (amber; dark on the remote's white row).
                if (bells && Reminders.hasGame(getContext(), it.key)) {
                    Icons07.draw(c, Icons07.BELL, r.right + x(16f), cy, x(20f), k > 0.5f ? Look07.INK : Look07.AMBER);
                }
            }
            int ticking = running(it);
            if (ticking > 0) {
                // Being played: its clock in minutes and seconds, turning each second; the minutes added under it.
                clockP.setColor(Theme.mix(0xFFFFB3AE, 0xFFC8231B, k));
                clockP.setAlpha(255);
                int sp = 0;
                while (sp < ticking && clockBuf[sp] != ' ') sp++;
                if (sp < ticking) {
                    c.drawText(clockBuf, 0, sp, x(944f) - clockP.measureText(clockBuf, 0, sp), Type.centred(clockP, cy - x(9f)), clockP);
                    c.drawText(clockBuf, sp + 1, ticking - sp - 1, x(944f) - clockP.measureText(clockBuf, sp + 1, ticking - sp - 1),
                            Type.centred(clockP, cy + x(11f)), clockP);
                } else {
                    c.drawText(clockBuf, 0, ticking, x(944f) - clockP.measureText(clockBuf, 0, ticking), Type.centred(clockP, cy), clockP);
                }
                clockAt(x(LIST_X + 944f - 84f), x(y) - x(2f), x(LIST_X + LIST_W) + x(12f), x(y + ROW) + x(2f));
            } else if (!l.clock.isEmpty()) {
                clockP.setColor(l.live ? Theme.mix(0xFFFFB3AE, 0xFFC8231B, k) : Theme.mix(Look07.L3 | 0xFF000000, 0xFF8A8A8E, k));
                clockP.setAlpha(l.live ? 255 : Math.round(0x85 + (0xFF - 0x85) * k));
                OkKey.text(c, l.clock, x(944f) - clockP.measureText(l.clock), Type.centred(clockP, cy), clockP);
            }
            c.restore();
        }

        /** A side's goals in a box of its colour (Barlow Condensed, dark figures on a light colour); its right edge. */
        private float goalBox(Canvas c, float left, float cy, String goals, int colour, int ink, boolean halo) {
            float bw = Math.max(x(42f), goalsP.measureText(goals) + x(16f));
            r.set(left, cy - x(23f), left + bw, cy + x(23f));
            fill.setColor(colour);
            c.drawRoundRect(r, x(11f), x(11f), fill);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Math.max(1f, x(1f)));
            line.setColor(0x38FFFFFF);
            c.drawRoundRect(r, x(11f), x(11f), line);
            line.setStyle(Paint.Style.FILL);
            // Dark figures on a light kit (white, yellow, light grey), white on a dark one; a halo when neither reads well.
            goalsP.setColor(ink);
            if (halo) goalsP.setShadowLayer(x(2.5f), 0, 0, KitInk.haloOf(ink));
            OkKey.text(c, goals, r.centerX() - goalsP.measureText(goals) / 2f, Cine.mid(goalsP, cy), goalsP);
            if (halo) goalsP.clearShadowLayer();
            return r.right;
        }

        /** The big card's words for its game, worked out when it changes (the remote moved, a goal, the channels). */
        private void bigWords(SportsData.Item it) {
            Game g = it.game;
            int goals = g == null ? 0 : g.goals.size(), reds = g == null ? 0 : g.reds.size();
            if (bigFor == it && goals == bigGoals && reds == bigReds) return;
            bigFor = it;
            bigGoals = goals;
            bigReds = reds;
            RowLook l = looks.get(it);
            if (l == null) l = look(it);
            bigComp = Ui.fit(it.comp.toUpperCase(Locale.UK), compBigP, x(CARD_W - 200f - BIG_MARK - 10f));
            bigOther = com.gathin.broadcast.OtherSports.of(it.kind) != null;
            // (another sport's long name, "Gloucester Rugby", a little narrower before it is cut: football's stay as they are)
            bigHomeSqueeze = bigOther ? squeeze(teamBigP.measureText(it.home), x(190f)) : 1f;
            bigAwaySqueeze = bigOther ? squeeze(teamBigP.measureText(it.away), x(190f)) : 1f;
            teamBigP.setTextScaleX(bigHomeSqueeze);
            bigHome = Ui.fit(it.home, teamBigP, x(190f));
            teamBigP.setTextScaleX(bigAwaySqueeze);
            bigAway = Ui.fit(it.away, teamBigP, x(190f));
            teamBigP.setTextScaleX(1f);
            bigScore = l.scored ? l.homeGoals + "–" + l.awayGoals : l.kickOff;
            // (another sport's game over in its own word where its feed has one: cricket's "Result", baseball's "Final")
            String done = bigOther && !it.status.isEmpty() && !"FT".equals(it.status) ? it.status : "Full time";
            bigClock = it.live ? (it.status.isEmpty() ? "Live" : it.status) : it.over ? done : Ui.day(it.start, System.currentTimeMillis());
            // a sport that says how its match stands in words (cricket: "Scorchers won by 6 wickets"): a line of its own
            bigNote = it.note.isEmpty() ? "" : Ui.fit(it.note, clockBigP, x(CARD_W - 64f));
            bigRed = reds > 0;
            homeScorers = scorers(g, "home", g == null ? null : g.goals);
            awayScorers = scorers(g, "away", g == null ? null : g.goals);
            homeReds = scorers(g, "home", g == null ? null : g.reds);
            awayReds = scorers(g, "away", g == null ? null : g.reds);
            float half = x(CARD_W - 64f) / 2f - x(10f);
            homeEvents = Ui.fit(homeScorers, evNameP, half);
            awayEvents = Ui.fit(awayScorers, evNameP, half);
            homeRedEvents = Ui.fit(homeReds, evNameP, half - x(20f));
            awayRedEvents = Ui.fit(awayReds, evNameP, half - x(20f));
            hintFor = null;
            // The family's channels for it, English first, as buttons ("102 BBC Two · Match of the Day Wales").
            buttons.clear();
            stepWords = "";
            List<Matching.Row> rows = channels.get(it.key);
            String watched = InStep.watched(System.currentTimeMillis());
            Library lib = Library.get(tv);
            for (int i = 0; rows != null && i < rows.size() && buttons.size() < 2; i++) {
                Matching.Row row = rows.get(i);
                int n = row.ch == null ? 0 : lib.number(row.ch);
                String words = (n > 0 ? n + " " : "") + row.name + (row.uhd ? " 4K" : "") + (row.under.isEmpty() ? "" : " · " + row.under);
                buttons.add(Ui.fit(words, btnP, x(CARD_W - 64f - 18f - 64f - 14f - 24f)));
                if (row.ch != null && row.ch.key.equals(watched) && stepWords.isEmpty()) {
                    int delay = InStep.delay(tv, row.ch.key);
                    stepWords = "In step with " + (n > 0 ? String.valueOf(n) : row.name) + " · " + (delay <= 0 ? "no delay" : "held " + delay + " s behind live");
                }
            }
        }

        /** "Brooks 13', Thomas 40'": one side's goals (or red cards), as ESPN gives them so far. */
        private String scorers(Game g, String side, List<String[]> events) {
            if (g == null || events == null) return "";
            StringBuilder b = new StringBuilder();
            for (String[] e : events) {
                if (e == null || e.length < 4 || !side.equals(e[3])) continue;
                String who = e[1] == null ? "" : e[1].trim();
                int sp = who.lastIndexOf(' ');
                if (sp > 0) who = who.substring(sp + 1);
                if (b.length() > 0) b.append(", ");
                b.append(who).append(' ').append(e[2] == null ? "" : e[2].trim());
            }
            return b.toString();
        }

        /** The game the remote is on, big: its two sides' colours, the score, the scorers, its channels, what OK does. */
        private void bigCard(Canvas c, SportsData.Item it) {
            bigWords(it);
            RowLook l = looks.get(it);
            Bitmap poster = poster(it);
            boolean anyEv = !homeScorers.isEmpty() || !awayScorers.isEmpty() || !homeReds.isEmpty() || !awayReds.isEmpty();
            boolean anyReds = !homeReds.isEmpty() || !awayReds.isEmpty();
            // With its poster the body starts lower: the card is as tall as ever unless that body needs more.
            float lower = poster == null ? 0f : SportsPosters.H + POSTER_LINE - 384f;
            float tall = CARD_H + Math.max(0, buttons.size() - 1) * 72f;
            if (poster != null) tall = Math.max(tall, bodyFoot(384f + lower, anyEv, anyReds));
            float left = x(CARD_X), top = x(CARD_TOP), bottom = CARD_TOP + tall;
            box.set(left, top, left + x(CARD_W), x(bottom));
            big.draw(c, box, x(44f), 1f);
            c.save();
            c.translate(left, top);
            if (poster != null) posterTop(c, it, l, poster);
            else plainTop(c, it, l);
            body(c, it, lower, anyEv, anyReds);
            c.restore();
        }

        /**
         * The fixture's card poster for the game card: the one kept for it as it stands, else the one drawn last for the
         * same game (a goal's or the next minute's is being made); null for none, and the card keeps its plain top (also
         * while the remote is on its two clubs, which the plain top rings).
         */
        private Bitmap poster(SportsData.Item it) {
            if (zone == SIDES || zone == COMING || posterKey == null || it.game == null || !posterGame.equals(it.game.id)) return null;
            com.gathin.broadcast.FixtureStills stills = SportsPosters.stills(tv);
            Bitmap b = stills.kept(posterKey);
            if (b != null) {
                posterShown = posterKey;
                posterShownGame = posterGame;
                return b;
            }
            return posterShown != null && posterGame.equals(posterShownGame) ? stills.kept(posterShown) : null;
        }

        /** Pure-ish: where the card's body ends (design px from the card's top) when it starts at y0, its foot's margin in. */
        private float bodyFoot(float y0, boolean anyEv, boolean anyReds) {
            float y = y0 + (anyEv ? (anyReds ? 29f : 0f) + 43f : 0f) + 28.2f;
            y += buttons.isEmpty() ? 40f : buttons.size() * 72f;
            y -= 10f;
            if (!stepWords.isEmpty()) y += 38f;
            return y + 14f + 21f + 24f;
        }

        /**
         * The game card's top as the fixture's card poster (VS before kick-off, LIVE with its minute and the score,
         * FULL TIME and the score), and under it, large enough to read across the room: the competition's mark, where
         * the game is (the day, the minute beside a red dot, Full time) and the score in the sides' colours (the
         * kick-off before it starts).
         */
        private void posterTop(Canvas c, SportsData.Item it, RowLook l, Bitmap poster) {
            float cw = x(CARD_W), ph = x(SportsPosters.H);
            c.save();
            c.clipPath(posterShape);
            box.set(0, 0, cw, ph);
            bmp.setAlpha(255);
            c.drawBitmap(poster, null, box, bmp);
            c.restore();
            float cy = x(SportsPosters.H + 14f + 23f), tx = x(32f);
            compMark(c, it, tx, cy, BIG_MARK, Look07.L1 | 0xFF000000, 255);
            tx += x(BIG_MARK + 12f);
            if (it.live) {
                dot.setColor(Look07.RED);
                dot.setAlpha(0x38);
                c.drawCircle(tx + x(5f), cy, x(8f), dot);
                dot.setAlpha(255);
                c.drawCircle(tx + x(5f), cy, x(5f), dot);
                tx += x(22f);
            }
            int ticking = running(it);
            if (ticking > 0) {
                c.drawText(clockBuf, 0, ticking, tx, Type.centred(posterLineP, cy), posterLineP);
                clockAt(x(CARD_X) + tx - x(4f), x(CARD_TOP) + cy - x(20f), x(CARD_X) + tx + x(190f), x(CARD_TOP) + cy + x(20f));
            } else {
                OkKey.text(c, bigClock, tx, Type.centred(posterLineP, cy), posterLineP);
            }
            float right = cw - x(32f);
            if (l != null && l.scored) {
                float hw = Math.max(x(42f), goalsP.measureText(l.homeGoals) + x(16f)), aw = Math.max(x(42f), goalsP.measureText(l.awayGoals) + x(16f));
                float bx = goalBox(c, right - aw - x(4f) - hw, cy, l.homeGoals, l.homeC, l.homeInk, l.homeHalo) + x(4f);
                goalBox(c, bx, cy, l.awayGoals, l.awayC, l.awayInk, l.awayHalo);
            } else if (l != null) {
                float kw = Math.max(x(88f), koP.measureText(l.kickOff) + x(24f));
                r.set(right - kw, cy - x(23f), right, cy + x(23f));
                fill.setColor(0x1FFFFFFF);
                c.drawRoundRect(r, x(11f), x(11f), fill);
                koP.setColor(0xFFFFFFFF);
                OkKey.text(c, l.kickOff, r.centerX() - koP.measureText(l.kickOff) / 2f, Type.centred(koP, cy), koP);
            }
        }

        /** The game card's plain top: the two sides' colours, their crests and names, the score huge and the clock. */
        private void plainTop(Canvas c, SportsData.Item it, RowLook l) {
            // The top in the two sides' colours, split on the slant, a fine stripe over it and a shade falling down it.
            int hc = l != null && l.coloured ? l.homeC : 0xFF3A3F4F, ac = l != null && l.coloured ? l.awayC : 0xFF262A36;
            homeTop.setColor(hc);
            awayTop.setColor(ac);
            c.drawPath(topShape, homeTop);
            c.drawPath(awayShape, awayTop);
            // (Light: the colours flat, no stripes or shade over them.)
            if (!Motion.light()) {
                c.drawPath(topShape, stripes);
                c.drawPath(topShape, shade);
            }
            // The words on the two sides' colours in an ink each can read (KitInk), the shade under them counted.
            inks(hc, ac);
            // The competition (its mark, then its name: on the home side's colour) and LIVE.
            compMark(c, it, x(28f), x(40f), BIG_MARK, compBigP.getColor(), 255);
            OkKey.text(c, bigComp, x(28f + BIG_MARK + 10f), Type.centred(compBigP, x(40f)), compBigP);
            if (it.live) Pills.live(c, x(CARD_W - 28f) - liveW, x(40f));
            // The two sides: crests and names; the one the remote is on ringed (Right from the list).
            for (int s = 0; s < 2; s++) {
                float cx = s == 0 ? x(36f + 95f) : x(CARD_W - 36f - 95f);
                if (!onBar && zone == SIDES && side == s) {
                    r.set(cx - x(97f), x(86f), cx + x(97f), x(254f));
                    Shadows.draw(c, r, x(26f), Look07.SH_ROW, 1f);
                    fill.setColor(0x24FFFFFF);
                    c.drawRoundRect(r, x(26f), x(26f), fill);
                    ring.setStrokeWidth(x(3f));
                    r.inset(-x(1.5f), -x(1.5f));
                    c.drawRoundRect(r, x(27.5f), x(27.5f), ring);
                }
                crest(c, bigOther, s == 0 ? it.homeLogo : it.awayLogo, cx, x(152f), 100f);
                String nm = s == 0 ? bigHome : bigAway;
                // Each name in its own side's ink (KitInk): dark on a white or yellow kit, white on navy or red.
                teamBigP.setColor(s == 0 ? homeNameInk : awayNameInk);
                if (s == 0 ? homeNameHalo : awayNameHalo) {
                    teamBigP.setShadowLayer(x(3f), 0, 0, KitInk.haloOf(s == 0 ? homeNameInk : awayNameInk));
                } else {
                    teamBigP.clearShadowLayer();
                }
                float narrow = s == 0 ? bigHomeSqueeze : bigAwaySqueeze;
                if (narrow != 1f) teamBigP.setTextScaleX(narrow);
                OkKey.text(c, nm, cx - teamBigP.measureText(nm) / 2f, Type.centred(teamBigP, x(226f)), teamBigP);
                if (narrow != 1f) teamBigP.setTextScaleX(1f);
            }
            // The score huge, the clock under it (a red card when one has been shown).
            float mid = x(CARD_W / 2f);
            // (a score too long for the room between the two sides, cricket's "158/4–156/8", in smaller figures)
            float scoreSize = scoreBigP.getTextSize(), scoreW = scoreBigP.measureText(bigScore), scoreRoom = x(CARD_W - 2f * 236f);
            if (scoreW > scoreRoom) scoreBigP.setTextSize(scoreSize * scoreRoom / scoreW);
            OkKey.text(c, bigScore, mid - scoreBigP.measureText(bigScore) / 2f, x(197f) - (scoreSize - scoreBigP.getTextSize()) * 0.3f, scoreBigP);
            scoreBigP.setTextSize(scoreSize);
            if (!bigNote.isEmpty()) OkKey.text(c, bigNote, mid - clockBigP.measureText(bigNote) / 2f, Type.centred(clockBigP, x(300f)), clockBigP);
            int ticking = running(it);
            float cw = ticking > 0 ? clockBigP.measureText(clockBuf, 0, ticking) : clockBigP.measureText(bigClock), rw = bigRed ? x(12f + 8f) : 0f;
            float cx0 = mid - (cw + rw) / 2f;
            if (bigRed) {
                r.set(cx0, x(225f), cx0 + x(12f), x(241f));
                fill.setColor(Look07.RED_CARD);
                c.drawRoundRect(r, x(2f), x(2f), fill);
            }
            if (ticking > 0) {
                c.drawText(clockBuf, 0, ticking, cx0 + rw, Type.centred(clockBigP, x(233f)), clockBigP);
                clockAt(x(CARD_X) + mid - x(120f), x(CARD_TOP + 214f), x(CARD_X) + mid + x(120f), x(CARD_TOP + 252f));
            } else {
                OkKey.text(c, bigClock, cx0 + rw, Type.centred(clockBigP, x(233f)), clockBigP);
            }
        }

        /** The game card's body, lower by that much under a poster: the scorers and red cards, the channels, in step, what OK does. */
        private void body(Canvas c, SportsData.Item it, float lower, boolean anyEv, boolean anyReds) {
            float bx = x(32f), bw = x(CARD_W - 64f), y = 384f + lower;
            if (anyEv) {
                events(c, homeEvents, bx, x(y + 11.5f), false, false);
                events(c, awayEvents, bx + bw, x(y + 11.5f), true, false);
                if (anyReds) {
                    y += 29f;
                    events(c, homeRedEvents, bx, x(y + 11.5f), false, true);
                    events(c, awayRedEvents, bx + bw, x(y + 11.5f), true, true);
                }
                y += 23f + 20f;
            }
            OkKey.text(c, "WATCH ON YOUR CHANNELS", bx, Type.centred(lblP, x(y + 9f)), lblP);
            y += 18.2f + 10f;
            List<Matching.Row> rows = channels.get(it.key);
            if (buttons.isEmpty()) {
                String w = rows == null ? (it.over ? "Finished" : "Looking for it in your channels…") : "Not found in your channels";
                OkKey.text(c, w, bx, Type.centred(noteP, x(y + 20f)), noteP);
                y += 40f;
            }
            for (int i = 0; i < buttons.size(); i++) {
                r.set(bx, x(y), bx + bw, x(y + 62f));
                fill.setColor(0x29FFFFFF);
                c.drawRoundRect(r, x(31f), x(31f), fill);
                Matching.Row row = rows == null || i >= rows.size() ? null : rows.get(i);
                box.set(bx + x(18f), r.centerY() - x(20f), bx + x(18f + 64f), r.centerY() + x(20f));
                if (row != null && !Logos.draw(c, row.logo, box, redraw)) Logos.empty(c, box);
                OkKey.text(c, buttons.get(i), bx + x(18f + 64f + 14f), Type.centred(btnP, r.centerY()), btnP);
                y += 62f + 10f;
            }
            y -= 10f;
            if (!stepWords.isEmpty()) {
                y += 16f;
                float cy = x(y + 11f);
                dot.setColor(Look07.GREEN);
                dot.setAlpha(0x55);
                c.drawCircle(bx + x(5f), cy, x(9f), dot);
                dot.setAlpha(255);
                c.drawCircle(bx + x(5f), cy, x(5f), dot);
                OkKey.text(c, stepWords, bx + x(20f), Type.centred(stepP, cy), stepP);
                y += 22f;
            }
            int hz = zone == SIDES ? SIDES : zone == COMING ? COMING : LIST, hs = zone == COMING ? comingFocus : side;
            if (hintFor != it || hintZone != hz || hintSide != hs) {
                hintFor = it;
                hintZone = hz;
                hintSide = hs;
                String hint = zone == SIDES ? "OK  Open " + (side == 0 ? it.home : it.away) + "'s page: the squad and the players"
                        : football(it) ? "OK  The game's page  ·  Right  Its clubs' pages" : "OK  Open the game's page, live in step with your channel";
                // A game still to start: hold OK for its kick-off reminder (as in the guide).
                if (zone != SIDES && KickOffs.has(tv, it)) hint = "OK  The game's page  ·  Hold OK  Cancel the kick-off reminder";
                else if (zone != SIDES && KickOffs.upcoming(it, System.currentTimeMillis())) {
                    hint = (football(it) ? "OK  The game's page  ·  Right  Its clubs" : "OK  The game's page") + "  ·  Hold OK  Remind me at kick-off";
                }
                ComingUp.Panel cp = comingOn();
                if (cp != null) {
                    hint = cp.live ? "OK  Watch it on " + cp.channel : ComingUpTv.isSet(tv, cp) ? "OK  Take the reminder off"
                            : "OK  Remind me 5 min before, on " + cp.channel;
                }
                hintWords = Ui.fit(hint, hintP, bw);
            }
            OkKey.text(c, hintWords, bx, Type.centred(hintP, x(y + 14f + 10.5f)), hintP);
        }

        /** One side's goals or red cards on one line (fitted already): each name bold and its minute quiet (right: from x0 leftwards). */
        private void events(Canvas c, String fit, float x0, float cy, boolean right, boolean red) {
            if (fit.isEmpty()) return;
            float w = segments(c, fit, 0f, 0f, false) + (red ? x(20f) : 0f);
            float xx = right ? x0 - w : x0;
            if (red) {
                r.set(xx, cy - x(8f), xx + x(12f), cy + x(8f));
                fill.setColor(Look07.RED_CARD);
                c.drawRoundRect(r, x(2f), x(2f), fill);
                xx += x(20f);
            }
            segments(c, fit, xx, Type.centred(evNameP, cy), true);
        }

        /** The words split at each minute ("Brooks 13', Thomas 40'"): the names in evNameP, the minutes in evP; the width. */
        private float segments(Canvas c, String fit, float x0, float base, boolean draw) {
            float xx = x0;
            int start = 0, n = fit.length();
            for (int i = 0; i <= n; i++) {
                boolean end = i == n;
                if (!end && !(fit.charAt(i) == ' ' && i + 1 < n && Character.isDigit(fit.charAt(i + 1)))) continue;
                if (draw) c.drawText(fit, start, i, xx, base, evNameP);
                xx += evNameP.measureText(fit, start, i);
                if (end) break;
                int j = i + 1;
                // The minute and the ", " after it, quiet (one run: its kerning kept).
                while (j < n && fit.charAt(j) != ',') j++;
                if (j < n) j++;
                while (j < n && fit.charAt(j) == ' ') j++;
                if (draw) c.drawText(fit, i, j, xx, base, evP);
                xx += evP.measureText(fit, i, j);
                start = j;
                i = j - 1;
            }
            return xx - x0;
        }

        // ---- tables ----

        private static final float LEAGUE_X = 90f, LEAGUE_W = 330f, LEAGUE_ROW = 58f, TABLE_X = 450f, TABLE_W = 1380f;

        /** More sports: the list of what can be turned on and the card for the row the remote is on (MoreSportsPanel). */
        private boolean drawMore(Canvas c) {
            subtitle(c, "Turn on the sports you follow: their games join the lists, their tables go under Tables");
            return more.chooser(c, sport, !onBar && zone == SPORTS, ticks, getHeight());
        }

        private final MoreSportsPanel more = new MoreSportsPanel(redraw);
        /** Tables' list of leagues slid up when the remote goes past its foot (more than fit once sports are ticked). */
        private final Glide leagueScroll = new Glide(Look07.SCROLL_MS);
        private static final int LEAGUES_IN_SIGHT = 13;

        private boolean drawTables(Canvas c) {
            if (leagueNamesFor != leagues) {
                // the list changed (a sport ticked or not): its names and the line under the title worked out again
                leagueNamesFor = leagues;
                leagueNames = new String[leagues.length];
                wordsLeague = -1;
            }
            com.gathin.broadcast.OtherSports.Entry other = otherLeague();
            String slug = leagues[league][0];
            List<String[]> t = other == null ? tables.get(slug) : null;
            com.gathin.broadcast.OtherSports.Table ot = other == null ? null : otherTables.get(other.key);
            if (wordsLeague != league) {
                wordsLeague = league;
                tableWords = leagues[league][1] + (other == null || other.table == com.gathin.broadcast.OtherSports.STANDINGS ? " · the table as it stands" : "");
            }
            if (other != null) subtitle(c, ot == null ? "Reading it…" : tableWords);
            else subtitle(c, t == null ? "Reading the table…" : t.isEmpty() ? "No table just now" : tableWords);
            boolean moving = leagueLift.step(!onBar && zone == LEAGUES ? leagues[league] : null);
            // The leagues down the left, on glass (slid up to keep the remote's in sight when there are more than fit).
            int shown = Math.min(leagues.length, LEAGUES_IN_SIGHT);
            leagueScroll.to(Math.max(0, Math.min(leagues.length - shown, league - shown + 2)) * LEAGUE_ROW);
            moving |= leagueScroll.step();
            box.set(x(LEAGUE_X), x(LIST_TOP), x(LEAGUE_X + LEAGUE_W), x(LIST_TOP + 32f + shown * LEAGUE_ROW));
            Frost.glass(c, box, x(Look07.R_PANEL), 1f);
            c.save();
            c.clipRect(box.left, box.top + x(10f), box.right, box.bottom - x(10f));
            for (int i = 0; i < leagues.length; i++) {
                float y = LIST_TOP + 16f + i * LEAGUE_ROW - leagueScroll.value();
                if (y < LIST_TOP - LEAGUE_ROW || y > LIST_TOP + 32f + shown * LEAGUE_ROW) continue;
                float k = Math.max(0f, Math.min(1f, leagueLift.of(leagues[i])));
                r.set(x(LEAGUE_X + 16f), x(y), x(LEAGUE_X + LEAGUE_W - 16f), x(y + LEAGUE_ROW));
                if (k > 0.01f) {
                    Shadows.draw(c, r, x(16f), Look07.SH_ROW, k);
                    fill.setColor(Look07.FOCUS_FILL);
                    fill.setAlpha(Math.round(0xF2 * k));
                    c.drawRoundRect(r, x(16f), x(16f), fill);
                } else if (i == league) {
                    fill.setColor(0x2EFFFFFF);
                    c.drawRoundRect(r, x(16f), x(16f), fill);
                }
                boolean sel = i == league;
                leagueP.setTypeface(Type.face(sel ? Type.SEMIBOLD : Type.MEDIUM));
                leagueP.setColor(k > 0.5f ? Look07.INK : sel ? Look07.L1 : Look07.L2);
                com.gathin.broadcast.OtherSports.Entry e = i < Espn.TABLES.length ? null : com.gathin.broadcast.OtherSports.of(leagues[i][0]);
                if (e != null) {
                    otherMark(c, e.key, e.logo, x(LEAGUE_X + 30f), r.centerY(), 24f, k > 0.5f || sel ? 255 : 0xC0);
                } else {
                    compMark(c, leagues[i][0], leagues[i][1], "", x(LEAGUE_X + 30f), r.centerY(), 24f,
                            k > 0.5f ? Look07.INK : 0xFFFFFFFF, k > 0.5f || sel ? 255 : 0xC0);
                }
                if (leagueNames[i] == null) leagueNames[i] = Ui.fit(leagues[i][1], leagueP, x(LEAGUE_W - 32f - 30f - 24f - 10f - 8f));
                OkKey.text(c, leagueNames[i], x(LEAGUE_X + 30f + 24f + 10f), Type.centred(leagueP, r.centerY()), leagueP);
            }
            c.restore();
            // Another sport's table: its own panel (its logo, its columns, crests or flags), the remote's row kept in sight.
            if (other != null) return moving | more.table(c, other, ot, row, !onBar && zone == TABLE, ot == null);
            // The table in the Sky look (SkyTable, as the live table's pop-up and the match centre draw it): the competition's
            // own colours, its logo in white and its name over the body, the crests on a white strip down the left, W, D, L,
            // Pld, Pts and Gd; a row a club, kept in sight round the remote, the remote's row lifted white.
            int n = t == null ? 0 : t.size();
            String name = leagues[league][1];
            SkyTable.Data d = skyData(slug, name, t);
            float k = x(SKY_K), px = x(TABLE_X), py = x(LIST_TOP), pw = x(TABLE_W);
            float rowD = SkyTable.ROW * SKY_K, headD = SkyTable.HEAD * SKY_K, footD = SkyTable.FOOT * SKY_K;
            float panelD = Math.min(1076f - LIST_TOP, headD + Math.max(1, n) * rowD + footD);
            int[] col = SkyTable.colours(slug, name);
            sky.ground(c, px, py, pw, x(panelD), k, col);
            sky.head(c, px, py, pw, k, name, d.whiteLogo());
            String[] on = !onBar && zone == TABLE && t != null && row >= 0 && row < n ? t.get(row) : null;
            moving |= tableLift.step(on);
            if (n == 0) return moving;
            float first = LIST_TOP + headD, room = panelD - headD - footD;
            float want = Math.max(0f, row * rowD - 5f * rowD), most = Math.max(0f, n * rowD - room);
            tableScroll.to(Math.min(want, most));
            moving |= tableScroll.step();
            c.save();
            c.clipRect(px, x(first), px + pw, x(first + room));
            float y0 = first - tableScroll.value();
            for (int i = 0; i < n && i < d.rows.size(); i++) {
                float y = y0 + i * rowD;
                if (y < first - rowD || y > first + room) continue;
                String[] rr = t.get(i);
                SkyTable.Row sr = d.rows.get(i);
                float lift = Math.max(0f, Math.min(1f, tableLift.of(rr)));
                sky.row(c, sr, sr.logo.isEmpty() ? null : pic(sr.logo, SkyTable.ROW * SKY_K * 0.78f), px, x(y), pw, k, false, lift, col);
                // the places that qualify or go down: a short bar in their colour at the strip's edge
                int zc = zone(rr.length > Espn.T_NOTE ? rr[Espn.T_NOTE] : "");
                if (zc != 0) {
                    fill.setColor(zc);
                    c.drawRect(px, x(y + 8f), px + x(4f), x(y + rowD - 8f), fill);
                }
            }
            c.restore();
            return moving;
        }

        /** The Sky look's scale on the page (design px a SkyTable unit: rows 50.6 high, thirteen in sight). */
        private static final float SKY_K = 1.15f;
        private final SkyTable.Painter sky = new SkyTable.Painter(getContext()).wide(true);
        /** Each league's table as the Sky look draws it, made again when its rows are read again. */
        private final Map<String, SkyTable.Data> skyTables = new HashMap<>();
        private final Map<String, List<String[]>> skyFrom = new HashMap<>();

        /** A league's table for the Sky look: its rows (won, drawn and lost with them) and its logo, worked out once a read. */
        private SkyTable.Data skyData(String slug, String name, List<String[]> t) {
            SkyTable.Data d = skyTables.get(slug);
            if (d == null || skyFrom.get(slug) != t) {
                d = new SkyTable.Data();
                d.slug = slug;
                d.name = name;
                if (t != null) for (String[] rr : t) {
                    d.rows.add(SkyTable.ofEspn(rr, Espn.T_RANK, Espn.T_ID, Espn.T_NAME, Espn.T_LOGO, Espn.T_PLAYED, Espn.T_GD,
                            Espn.T_POINTS, Espn.T_GROUP, Espn.T_WON, Espn.T_DRAWN, Espn.T_LOST));
                }
                skyTables.put(slug, d);
                skyFrom.put(slug, t);
            }
            if (d.logo == null) {
                Bitmap b = previewCompLogos.get(slug);
                if (b == null && !Exec.inline) {
                    String url = compUrls.get(slug);
                    if (url == null) {
                        url = CompMark.url(null, slug);
                        compUrls.put(slug, url);
                    }
                    if (!url.isEmpty()) b = pic(url, SkyTable.HEAD * SKY_K);
                }
                d.logo = b;
            }
            return d;
        }

        // ---- Formula 1 ----

        private static final float DRIVER_ROW = 92f, DRIVER_GAP = 8f;

        private boolean drawDrivers(Canvas c) {
            int season = drivers.isEmpty() ? 0 : drivers.get(0).season;
            String round = drivers.isEmpty() ? "" : drivers.get(0).round;
            if (season != wordsSeason || !round.equals(f1Round)) {
                wordsSeason = season;
                f1Round = round;
                f1Words = (season > 0 ? "Drivers' championship · " + season : "Drivers' championship")
                        + (round.isEmpty() ? "" : " · after " + round + ("1".equals(round) ? " round" : " rounds"));
            }
            subtitle(c, drivers.isEmpty() ? (f1Asking || Exec.inline ? "Reading the championship…" : "The championship isn't available just now")
                    : f1Words);
            F1.Standing on = !onBar && zone == DRIVERS && driver >= 0 && driver < drivers.size() ? drivers.get(driver) : null;
            boolean moving = driverLift.step(on);
            if (drivers.isEmpty()) return moving;
            float want = Math.max(0f, driver * (DRIVER_ROW + DRIVER_GAP) - 4f * (DRIVER_ROW + DRIVER_GAP));
            float most = Math.max(0f, drivers.size() * (DRIVER_ROW + DRIVER_GAP) - (1048f - LIST_TOP));
            driverScroll.to(Math.min(want, most));
            moving |= driverScroll.step();
            c.save();
            c.clipRect(0, x(LIST_TOP - 18f), x(LIST_X + LIST_W + 30f), getHeight());
            float y0 = LIST_TOP - driverScroll.value();
            int liftedAt = -1;
            for (int i = 0; i < drivers.size(); i++) {
                float y = y0 + i * (DRIVER_ROW + DRIVER_GAP);
                if (y < LIST_TOP - DRIVER_ROW - 20f || y > 1090f) continue;
                if (drivers.get(i) == on) {
                    liftedAt = i;
                    continue;
                }
                driverRow(c, drivers.get(i), y);
            }
            if (liftedAt >= 0) driverRow(c, drivers.get(liftedAt), y0 + liftedAt * (DRIVER_ROW + DRIVER_GAP));
            c.restore();
            if (driver >= 0 && driver < drivers.size()) driverCard(c, drivers.get(driver));
            return moving;
        }

        private void driverRow(Canvas c, F1.Standing d, float y) {
            float up = driverLift.of(d), k = Math.max(0f, Math.min(1f, up)), grow = 1f + 0.02f * up;
            float w = x(LIST_W), hh = x(DRIVER_ROW);
            c.save();
            c.translate(x(LIST_X) + w / 2f, x(y) + hh / 2f);
            c.scale(grow, grow);
            c.translate(-w / 2f, -hh / 2f);
            r.set(0, 0, w, hh);
            float rad = x(24f);
            if (k > 0.01f) Shadows.draw(c, r, rad, Look07.SH_ROW, k);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(Math.round(0x12 + (0xF2 - 0x12) * k));
            c.drawRoundRect(r, rad, rad, fill);
            if (k < 0.99f) {
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(Math.max(1f, x(1f)));
                line.setColor(0xFFFFFFFF);
                line.setAlpha(Math.round(0x12 * (1f - k)));
                c.drawRoundRect(r, rad, rad, line);
                line.setStyle(Paint.Style.FILL);
            }
            boolean dark = k > 0.5f;
            float cy = hh / 2f;
            posP.setColor(dark ? Look07.INK : Look07.L1);
            OkKey.text(c, d.position, x(34f) - posP.measureText(d.position) / 2f, Cine.mid(posP, cy), posP);
            r.set(x(70f), cy - x(26f), x(76f), cy + x(26f));
            fill.setColor(F1.colour(d.teamId));
            c.drawRoundRect(r, x(3f), x(3f), fill);
            avatar(c, d, x(125f), cy, x(33f));
            driverP.setColor(dark ? Look07.INK : Look07.L1);
            OkKey.text(c, d.name, x(174f), cy - x(2f), driverP);
            DriverLook dl = driverLook(d);
            driverSubP.setColor(dark ? 0x8C000000 : Look07.L3);
            OkKey.text(c, dl.sub, x(174f), cy + x(20f), driverSubP);
            float right = w - x(22f);
            ptsUnitP.setColor(dark ? 0x8C000000 : Look07.L3);
            float uw = ptsUnitP.measureText("PTS");
            OkKey.text(c, "PTS", right - uw, Type.centred(ptsUnitP, cy) + x(5f), ptsUnitP);
            pointsP.setColor(dark ? Look07.INK : Look07.L1);
            OkKey.text(c, d.points, right - uw - x(6f) - pointsP.measureText(d.points), Cine.mid(pointsP, cy), pointsP);
            c.restore();
        }

        /** A driver's words and picture addresses, worked out the first time he is drawn. */
        private DriverLook driverLook(F1.Standing d) {
            DriverLook l = driverLooks.get(d);
            if (l != null) return l;
            l = new DriverLook();
            l.sub = Ui.fit(d.team + (d.wins.isEmpty() ? "" : " · " + d.wins + ("1".equals(d.wins) ? " win" : " wins")), driverSubP, x(560f));
            l.initials = F1.initials(d.name);
            String[] drawn = previewPictures.get(d);
            l.photo = drawn != null ? drawn[0] : F1.photo(d, Math.max(80, Math.round(x(33f) * 3f / 40f) * 40));
            l.cardPhoto = drawn != null ? drawn[0] : F1.photo(d, Math.max(200, Math.min(600, Math.round(x(300f) / 40f) * 40)));
            driverLooks.put(d, l);
            return l;
        }

        /**
         * The driver's round picture: formula1.com's (him standing, from the head, 150 % of the frame wide), else ESPN's
         * head and shoulders, else his initials on his team's colour (never a drawn person).
         */
        private void avatar(Canvas c, F1.Standing d, float cx, float cy, float rad) {
            fill.setColor(0x1AFFFFFF);
            c.drawCircle(cx, cy, rad, fill);
            DriverLook a = driverLook(d);
            int pw = Math.max(80, Math.round(rad * 3f / 40f) * 40);
            String url = a.photo;
            boolean f1 = url != null && !Pics.failed(url);
            if (!f1) url = d.headshot == null || Pics.failed(d.headshot) ? null : d.headshot;
            Bitmap b = url == null ? null : Pics.get(url, f1 ? pw : Math.round(rad * 3f), f1 ? pw * 3 : Math.round(rad * 3f), Pics.FIT, redraw);
            if (b == null) {
                if (url == null) {
                    fill.setColor(ClubLook.at(F1.colour(d.teamId), 0.12, 0.6f));
                    c.drawCircle(cx, cy, rad, fill);
                    OkKey.text(c, a.initials, cx - initialsP.measureText(a.initials) / 2f, Type.centred(initialsP, cy), initialsP);
                }
                return;
            }
            if (a.made != b) {
                a.made = b;
                BitmapShader s = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                // formula1.com's: 150 % of the frame wide, its top at the frame's top; ESPN's: the head filling it.
                float dw = f1 ? rad * 3f : rad * 2.4f, sc = dw / b.getWidth();
                am.setScale(sc, sc);
                am.postTranslate(-dw / 2f, f1 ? -rad : -rad * 0.95f);
                s.setLocalMatrix(am);
                a.paint.setShader(s);
            }
            c.save();
            c.translate(cx, cy);
            c.drawCircle(0, 0, rad, a.paint);
            c.restore();
        }

        /** The driver the remote is on, beside the list: a card in his team's colour, him standing, the next Grand Prix. */
        private void driverCard(Canvas c, F1.Standing d) {
            int colour = F1.colour(d.teamId);
            if (colour != f1For) {
                f1For = colour;
                // linear-gradient(160deg, the colour at 33 %, rgba(20,20,26,.85) at 60 %) over the dark material.
                float cw = x(CARD_W), ch = x(792f), a = (float) Math.toRadians(160);
                float len = (float) (Math.abs(cw * Math.sin(a)) + Math.abs(ch * Math.cos(a)));
                float ux = (float) Math.sin(a) * len / 2f, uy = (float) -Math.cos(a) * len / 2f;
                f1Card.setShader(new LinearGradient(cw / 2f - ux, ch / 2f - uy, cw / 2f + ux, ch / 2f + uy,
                        new int[]{Palette.alpha(colour, 0x55), 0xD914141A, 0xD914141A}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            }
            float left = x(CARD_X), top = x(CARD_TOP);
            box.set(left, top, left + x(CARD_W), top + x(792f));
            big.draw(c, box, x(44f), 1f);
            c.save();
            c.translate(left, top);
            c.drawPath(card, f1Card);
            // Him standing (formula1.com's), from the head down, in the card's top left.
            int pw = Math.max(200, Math.min(600, Math.round(x(300f) / 40f) * 40));
            String url = driverLook(d).cardPhoto;
            Bitmap b = url == null || Pics.failed(url) ? null : Pics.get(url, pw, pw * 3, Pics.FIT, redraw);
            if (b != null) {
                float fw = x(300f), fh = fw * b.getHeight() / Math.max(1f, b.getWidth());
                c.save();
                c.clipRect(x(20f), x(26f), x(320f), x(546f));
                r.set(x(20f), x(26f), x(320f), x(26f) + fh);
                bmp.setAlpha(255);
                c.drawBitmap(b, null, r, bmp);
                c.restore();
            } else if (url == null || Pics.failed(url)) {
                Bitmap head = d.headshot == null || Pics.failed(d.headshot) ? null : Pics.get(d.headshot, Ui.px(300f), Ui.px(220f), Pics.FIT, redraw);
                if (head != null) {
                    float hw = x(300f), hh = hw * head.getHeight() / Math.max(1f, head.getWidth());
                    r.set(x(20f), x(546f) - hh, x(320f), x(546f));
                    c.drawBitmap(head, null, r, bmp);
                }
            }
            // His number, names, team and nationality, place and points, wins and podiums.
            if (wordsFor != d || seasonFor != F1.keptSeason(d.driverId)) {
                wordsFor = d;
                seasonFor = F1.keptSeason(d.driverId);
                standing = "P" + d.position + " · " + d.points + " points";
                StringBuilder s = new StringBuilder();
                if (!d.wins.isEmpty()) s.append(d.wins).append("1".equals(d.wins) ? " win" : " wins");
                if (seasonFor != null && seasonFor.podiums >= 0) {
                    if (s.length() > 0) s.append(" · ");
                    s.append(seasonFor.podiums).append(seasonFor.podiums == 1 ? " podium" : " podiums");
                }
                winsWords = s.toString();
                String given = d.given.isEmpty() ? "" : d.given.substring(d.given.lastIndexOf(' ') + 1);
                cardGiven = Ui.fit(given, bigNameP, x(CARD_W - 370f));
                cardFamily = Ui.fit(d.family.isEmpty() ? d.name : d.family, bigNameP, x(CARD_W - 370f));
                cardTeam = Ui.fit(d.team + (d.nationality.isEmpty() ? "" : " · " + d.nationality), sideSubP, x(CARD_W - 370f));
            }
            float tx = x(340f);
            if (!d.number.isEmpty()) OkKey.text(c, d.number, tx, x(172f), bigNumP);
            float ny = x(226f);
            if (!cardGiven.isEmpty()) {
                OkKey.text(c, cardGiven, tx, ny, bigNameP);
                ny += x(38f);
            }
            OkKey.text(c, cardFamily, tx, ny, bigNameP);
            OkKey.text(c, cardTeam, tx, ny + x(33f), sideSubP);
            OkKey.text(c, standing, tx, ny + x(81f), standP);
            if (!winsWords.isEmpty()) OkKey.text(c, winsWords, tx, ny + x(116f), sideSubP);
            // The next Grand Prix along its foot, under a rule.
            if (weekend != null && weekend.name != null) {
                if (wordsWeekend != weekend) {
                    wordsWeekend = weekend;
                    String when = DriverScreen.days(weekend.start, weekend.race, java.time.ZoneId.systemDefault());
                    gpDays = when + (weekend.circuit == null || weekend.circuit.isEmpty() ? "" : (when.isEmpty() ? "" : " · ") + weekend.circuit);
                    gpHead = "NEXT GRAND PRIX" + (weekend.round == null || weekend.round.isEmpty() ? "" : " · ROUND " + weekend.round);
                    gpDays = Ui.fit(gpDays, gpSubP, x(CARD_W - 64f));
                    gpName = Ui.fit(weekend.name, gpP, x(CARD_W - 64f));
                }
                line.setColor(0x24FFFFFF);
                c.drawRect(x(32f), x(608f), x(CARD_W - 32f), x(608f) + Math.max(1f, x(1f)), line);
                OkKey.text(c, gpHead, x(32f), Type.centred(lblP, x(640f)), lblP);
                OkKey.text(c, gpName, x(32f), x(689f), gpP);
                if (!gpDays.isEmpty()) OkKey.text(c, gpDays, x(32f), x(721f), gpSubP);
            }
            OkKey.text(c, "OK  The driver's page", x(32f), Type.centred(hintP, x(749f)), hintP);
            c.restore();
        }
    }
}
