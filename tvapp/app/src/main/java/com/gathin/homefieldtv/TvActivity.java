package com.gathin.homefieldtv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Reminders;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.prefs.ChannelEdits;

import java.util.ArrayList;
import java.util.List;

/**
 * The app: Home first, with the screens opened from it stacked over it. Three layers: the screens, the live picture
 * over them (the mini TV, or full screen), and what goes over the live picture (the channel banner).
 */
public final class TvActivity extends Activity {
    FrameLayout screens, video, over;
    LiveTv live;
    /** 07's shell: Homefield's mark, the tab bar or a screen's back line, the clock (over the pages, under overlays). */
    private TabBar tabs;
    private final List<Screen> stack = new ArrayList<>();
    /** Ambient mode: the clock, the weather and drawn landscapes after the remote rests (Settings › Appearance). */
    private Ambient ambient;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean resumed, okDown, okLong;

    private final Runnable minute = new Runnable() {
        @Override public void run() {
            for (Screen s : new ArrayList<>(stack)) s.tick();
            nextMinute();
            // The memory log's line for this minute (MemLog: written off the main thread).
            Screen t = top();
            MemLog.write(TvActivity.this, live.buffered(), t == null ? "-" : t.getClass().getSimpleName(), live.playLine());
        }
    };
    private final Runnable channels = () -> {
        for (Screen s : new ArrayList<>(stack)) {
            // Under a page of its own (out of sight): made again once it is on top again (reveal), not now.
            if (covered(s)) s.channelsStale = true;
            else channelsTo(s);
        }
        watchReminder();
    };

    /** Whether a screen is out of sight under another page (one that is not an overlay, which leaves it on screen). */
    private boolean covered(Screen s) {
        int i = stack.indexOf(s);
        for (int k = i + 1; k > 0 && k < stack.size(); k++) if (!stack.get(k).overlay()) return true;
        return false;
    }

    /**
     * A screen told the channels or the guide changed, timed (HFPerf library.screen when over Library.SLOW_LISTENER_MS),
     * what a stall's line says the main thread was doing set to it (MainWatch).
     */
    private static void channelsTo(Screen s) {
        s.channelsStale = false;
        String who = s.getClass().getSimpleName();
        com.gathin.homefieldtv.engine.Perf.tag("library.changed " + who);
        long t0 = System.nanoTime();
        s.channelsChanged();
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        if (ms > Library.SLOW_LISTENER_MS) com.gathin.homefieldtv.engine.Perf.ms("library.screen", ms, who);
    }

    /** A screen on top again: told first of the channels that changed while it was out of sight, then shown. */
    private void reveal(Screen t) {
        if (t.channelsStale) channelsTo(t);
        t.shown();
    }
    /** A reminder's card answered with OK before the playlists were in: its channel, played once they are. */
    private String reminderKey;
    /** The same for a game's card: its reminder (the game's channel is looked for once the playlists are in). */
    private Reminders.Reminder reminderGame;
    private final Runnable catalog = () -> {
        for (Screen s : new ArrayList<>(stack)) s.catalogChanged();
        // Read again (a refresh) while only live TV is on screen: let go again in a while.
        catalogueFollows();
    };
    /** An update found, gone or under way: the dots on Settings drawn again, Settings told. */
    private final Runnable updates = () -> {
        for (Screen s : new ArrayList<>(stack)) {
            if (!s.built()) continue;
            redraw(s.view());
            s.updatesChanged();
        }
    };
    /** The channels' logos changed (a new list of logos, a channel's own choice, Settings › Logos): drawn again. */
    private final Runnable logos = () -> {
        for (Screen s : new ArrayList<>(stack)) {
            if (!s.built()) continue;
            redraw(s.view());
            if (s instanceof SettingsScreen) ((SettingsScreen) s).logosChanged();
        }
    };

    private static void redraw(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) redraw(g.getChildAt(i));
        }
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Probe.read(getIntent());
        // What the scoreboard has said is remembered from here (BoardOnce): a new start says what comes from now on.
        BoardOnce.clear();
        // The start timed (engine.StartClock): the refreshes wait for the first screen to be drawn. (Not in the JVM tests,
        // which drive the screens without drawing them; StartClock's gate is tested on its own.)
        if (!Guard.underTest()) com.gathin.homefieldtv.engine.StartClock.begin();
        Ui.init(this);
        // Channel changes timed from the key to the first frame (debug builds, or log.tag.HomefieldZap set to DEBUG).
        if (!com.gathin.homefieldtv.engine.ZapClock.on) {
            com.gathin.homefieldtv.engine.ZapClock.on = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 || android.util.Log.isLoggable(com.gathin.homefieldtv.engine.ZapClock.TAG, android.util.Log.DEBUG);
        }
        // Settings → Appearance, read before any screen draws; and whether this start is a fresh one (General → Start on).
        com.gathin.homefieldtv.prefs.Look.load(this);
        boolean fresh = state == null && reopenSettings < 0;
        // The TV launcher's channel (PlayChannel): the picture first. Only what playing needs is made now; Home, the
        // films' catalogue and the update check once the channel is on (afterChannel), What's new and a problem's note
        // at the next ordinary start, the playlists' refresh once the picture has started (Library.holdRefresh).
        channelFirst = reopenSettings < 0 && PlayChannel.asks(getIntent());
        // What's new read now (it comes up over Home): a start that shows it opens as before, not on a channel.
        String[] news = channelFirst ? null : Updates.whatsNew(this);
        // Start on: Last channel, its picture first (QuickStart): the stream kept as it was last tuned to plays at once,
        // before the channels, the guide, the catalogue or Home are read or made; checked once the channels are in.
        Channel quick = channelFirst || Guard.underTest() && !QuickStart.inTests ? null
                : QuickStart.atStart(this, getIntent(), fresh, news != null && reopenSettings < 0);
        boolean lean = channelFirst || quick != null;
        // Start on: TV guide, the guide first (StartUp.guideFirst): Home left unbuilt under it, so nothing of Home or of
        // the films is read or drawn before the guide; Home is made out of sight once the guide has settled (afterGuide).
        boolean guideFirst = (!Guard.underTest() || StartUp.inTests)
                && StartUp.guideFirst(fresh, lean, news != null, com.gathin.homefieldtv.prefs.General.start(this));
        // The live picture first (StartQuiet): what can wait (the films' catalogue, the refreshes, the update look, the
        // launcher's cards) is held until the channel the app opens on has played a few seconds, then done quietly.
        if (!Guard.underTest()) {
            com.gathin.homefieldtv.engine.StartQuiet.begin(lean
                    || fresh && com.gathin.homefieldtv.prefs.General.start(this) == com.gathin.homefieldtv.prefs.General.START_LIVE);
        }
        // The theme's colours before any screen is made, its dark ground behind them all.
        Theme.apply(this);
        // Settings → Appearance → Animations: Full or Lite (Automatic: Lite on a slower TV), before any screen draws.
        Motion.load(this);
        // The scoreboard's pop-up and goal sounds under the commentary (about -8 dB), never ducking the programme.
        com.gathin.broadcast.Sfx.level = com.gathin.broadcast.Sfx.UNDER_PROGRAMME;
        getWindow().setBackgroundDrawable(windowGround = new WindowGround(Dark.GROUND));
        Dark.init(this);
        PosterArt.init(this);
        Pics.init(this);
        // The family's own edits to their channels, and the new logos (their list read, asked for again weekly).
        com.gathin.homefieldtv.prefs.ChannelEdits.load(this);
        com.gathin.homefieldtv.engine.LogoPack.failed = Pics::failed;
        com.gathin.homefieldtv.engine.LogoPack.init(this);
        com.gathin.homefieldtv.engine.LogoPack.addListener(logos);
        Cast.hello(this);
        // The family's playlists, favourites, Continue watching and settings, through the launcher on this TV.
        com.gathin.homefieldtv.sync.TvSync.start(this);
        FrameLayout root = new FrameLayout(this);
        screens = new FrameLayout(this);
        video = new FrameLayout(this);
        over = new FrameLayout(this);
        root.addView(screens, full());
        root.addView(video, full());
        root.addView(over, full());
        setContentView(root);
        // Each screen's frame times, for the memory log and for Automatic's Lite (FrameStats).
        FrameStats.start(this);
        live = new LiveTv(this, video);
        live.addListener(awake);
        // The quick start: the player made and told to play now, before anything is read (the screen for it below).
        if (quick != null) {
            live.play(quick);
            quickPerf();
        }
        ambient = new Ambient(this, root);
        Library lib = Library.get(this);
        if (lean) lib.holdRefresh(PlayChannel.QUIET_MS);
        lib.addListener("TvActivity.channels", channels);
        lib.ensure();
        Catalog cat = Catalog.get(this);
        cat.addListener(catalog);
        // Home's rows from the light row index at once (not "none" while the catalogue is read).
        if (!lean && !guideFirst) cat.indexNow();
        if (!lean && !guideFirst) catalogueAtStart();
        // The shell first, so every page is put under it (push raises it); the app starts with the remote on its Home.
        tabs = new TabBar(this);
        screens.addView(tabs, full());
        // A channel from the launcher, or the quick start's: Home in its place under it, made only when it is first needed
        // (or afterChannel).
        if (lean || guideFirst) homeUnbuilt(new HomeScreen(this));
        else push(new HomeScreen(this));
        // (The guide's start looks for updates as any start does, below: nothing of it is put off.)
        if (guideFirst) checkLater = false;
        tabs.enter();
        if (quick != null) {
            // Its full screen (its card up as on any start), and the check once the channels are in (quickChecked).
            checkLater = false;
            quickPlayed = quick;
            lib.addListener("TvActivity.quickCheck", quickCheck);
            fromHome(new LiveScreen(this, quick));
            // Home made out of sight, the update look and the rest, once the picture has settled (never over its start).
            com.gathin.homefieldtv.engine.StartQuiet.after(() -> Exec.main(afterChannel));
            if (lib.ready()) quickCheck.run();
        }
        if (!Guard.underTest()) {
            // Coming up's posters as kept last (ComingUpShelf) read in now, off the main thread, so Home's and Sports'
            // rows of them are there the moment they open; then, once the picture has settled, the games read again and
            // their photos and collages made ready in the background at those rows' sizes (ComingUpTv.prebuild).
            android.content.Context app = getApplicationContext();
            Exec.io(() -> ComingUpTv.warmShelf(app));
            com.gathin.homefieldtv.engine.StartQuiet.after(() -> ComingUpTv.prebuild(app, Ui.f(1f) * SportsScreen.COMING_K,
                    Ui.f(1f) * LoungeView.COMING_K));
        }
        // A Kids profile in use: Kids Home over Home, and nothing it doesn't allow (ProfileFlow).
        ProfileFlow.kidsAtStart(this);
        // Homefield TV's own updates: the folder made (for one to be put in), a quiet look, What's new once after one.
        Updates.folder(this);
        Updates.addListener(updates);
        if (!channelFirst) {
            // The update folder looked in, and (Automatic updates) the update address as the app opens (Settings › About ›
            // Updates): once the live picture has settled (StartQuiet), never over its start.
            com.gathin.homefieldtv.engine.StartQuiet.after(updatesSettled);
            // If something goes wrong: a line once when the app had a problem last time (its note in Settings › About).
            Exec.io(() -> {
                if (com.gathin.homefieldtv.engine.Problems.takeUntold() == null) return;
                Exec.main(() -> {
                    if (!isFinishing()) {
                        android.widget.Toast.makeText(this, "Homefield TV had a problem last time. Settings › About has a note of it.",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                });
            });
            if (news != null && reopenSettings < 0) push(new WhatsNewScreen(this, news[0], news[1]));
        }
        // Started again for a new theme: back on Settings where it was chosen, its panel there at once.
        if (reopenSettings >= 0) {
            push(new SettingsScreen(this, reopenSettings));
            reopenSettings = -1;
        }
        handleCast(getIntent());
        handleReminder(getIntent());
        handleDetails(getIntent());
        // The TV launcher's channel (PlayChannel): straight on to that channel, Home kept out of sight meanwhile.
        boolean asked = PlayChannel.handle(this, getIntent(), true);
        if (channelFirst) {
            h.removeCallbacks(afterChannel);
            h.postDelayed(afterChannel, AFTER_CHANNEL_MS);
        }
        // The first screen drawn: what was waiting for it (the refreshes that are due) goes now; at most PAINT_WAIT_MS on.
        firstPaint(root);
        // The cards the launcher shows for this app (ChannelCards, served by ChannelCardsProvider) kept up to date.
        ChannelCards.start(this);
        // Reminders' alarm made again (Android forgets it when the app is updated or stopped).
        ReminderAlarm.schedule(this);
        // Settings → General → Start on: Live TV, the guide, films or TV shows over Home (not over What's new, a cast or
        // the channel a reminder's card or the launcher's card was for, still waiting for the channels to be read).
        // (Not in the JVM tests, which drive the screens from Home themselves; StartUp is tested on its own.)
        // Several profiles: Who's watching? first, on a fresh start that asked for nothing of its own (StartUp's screen
        // opens once one is chosen).
        boolean whosWatching = quick == null && StartUp.atStart(fresh, asked || reminderKey != null || reminderGame != null, top() instanceof HomeScreen)
                && ProfileFlow.askAtStart(this);
        if (quick == null && !whosWatching && StartUp.atStart(fresh, asked || reminderKey != null || reminderGame != null, top() instanceof HomeScreen)
                && (!Guard.underTest() || StartUp.inTests)) StartUp.open(this);
        if (guideFirst) {
            if (top() == stack.get(0)) {
                // Home is what shows after all (something of its own was asked for and has not opened yet): made now.
                cat.indexNow();
                homeView();
            } else {
                h.postDelayed(afterGuide, AFTER_CHANNEL_MS);
            }
        }
    }

    /**
     * Start on: TV guide, the guide up and settled: Home made out of sight under it (its rows from the light index), so
     * Back or the Home tab shows it at once. Not while Who's watching? or a Kids profile is over it (made when needed).
     */
    private final Runnable afterGuide = () -> {
        if (isFinishing() || isDestroyed() || stack.isEmpty() || stack.get(0).built()) return;
        if (!(top() instanceof GuideScreen) && !(top() instanceof LiveScreen)) return;
        Catalog.get(this).indexNow();
        homeView();
        catalogueFollows();
    };

    // ---- the quick start: the last channel's picture before the channels are read (QuickStart) ------------------------

    /** The channel the quick start played from what was kept, until the channels are in and it is checked (null: none). */
    private Channel quickPlayed;
    private final Runnable quickCheck = this::quickChecked;

    /** The HFPerf line: from the process's start to the player told to play, before any channel was read. */
    private static void quickPerf() {
        long process = -1;
        try {
            process = android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis();
        } catch (RuntimeException ignored) {
            // not known here
        }
        com.gathin.homefieldtv.engine.Perf.ms("start.play", process, "quick (before the channels are read)");
    }

    /**
     * The channels are in: the quick start's channel checked against them, quietly. Still the same channel and stream:
     * the library's copy of it takes its place, nothing starts again; its stream changed: the new one; gone from the
     * playlists, hidden or locked since: the channel Start on would have played, else Home. Nothing when the family has
     * moved on meanwhile (another channel, the archive, a film).
     */
    private void quickChecked() {
        Channel q = quickPlayed;
        Library lib = Library.get(this);
        if (q == null || !lib.ready()) return;
        quickPlayed = null;
        lib.removeListener(quickCheck);
        if (isFinishing() || isDestroyed() || live.channel() != q) return;
        Channel want = channelToPlay();
        if (want != null && want.key.equals(q.key)) {
            // Its screen not shown yet (the channels read before onResume): it shows the library's copy.
            Screen t = top();
            if (t instanceof LiveScreen) ((LiveScreen) t).adopted(want);
            boolean same = live.adopt(want);
            com.gathin.homefieldtv.engine.Perf.ms("start.quick.checked", 0, same ? "same" : "stream changed");
            return;
        }
        com.gathin.homefieldtv.engine.Perf.ms("start.quick.checked", 0, want == null ? "gone: home" : "gone: another");
        if (want == null) {
            stopPlayback();
            return;
        }
        Screen t = top();
        if (t instanceof LiveScreen) ((LiveScreen) t).switchTo(want);
        else live.play(want);
    }

    /** The first frame of the screens drawn (or PAINT_WAIT_MS passed): StartClock told; its line written later. */
    private void firstPaint(View root) {
        Runnable painted = () -> com.gathin.homefieldtv.engine.StartClock.mark("paint");
        android.view.ViewTreeObserver.OnDrawListener[] once = new android.view.ViewTreeObserver.OnDrawListener[1];
        once[0] = () -> {
            // Not from inside the draw: the listener taken off and the waiting work started after it.
            h.post(painted);
            h.post(() -> {
                if (root.getViewTreeObserver().isAlive()) root.getViewTreeObserver().removeOnDrawListener(once[0]);
            });
        };
        root.getViewTreeObserver().addOnDrawListener(once[0]);
        h.postDelayed(painted, com.gathin.homefieldtv.engine.StartClock.PAINT_WAIT_MS);
        h.postDelayed(com.gathin.homefieldtv.engine.StartClock::write, 20_000L);
    }

    // ---- the launcher's channel first (PlayChannel) -----------------------------------------------------------------

    /** What the launcher's channel put off is done this long after it was asked for (the picture up by then). */
    static final long AFTER_CHANNEL_MS = 6_000L;
    /** A channel from the launcher is on its way (from onCreate or onNewIntent until onResume): what can wait, waits. */
    private boolean channelFirst;
    /** Started afresh for the launcher's channel: Updates' quiet look still to come (afterChannel). */
    private boolean checkLater;
    private final Runnable afterChannel = this::afterChannel;

    /**
     * The launcher's channel is on: what it put off, done now. The films' catalogue read (and refreshed when due), the
     * update folder looked in, Home made out of sight under the picture so Back to it is at once. What's new and a note of
     * a problem last time wait for the next ordinary start (a page over the channel would cover it).
     */
    private void afterChannel() {
        h.removeCallbacks(afterChannel);
        if (isFinishing() || isDestroyed()) return;
        // The films and series once a screen shows them (not while the launcher's channel plays: Catalog.sleep).
        catalogueFollows();
        if (checkLater) {
            checkLater = false;
            com.gathin.homefieldtv.engine.StartQuiet.after(folderSettled);
        }
        homeView();
    }

    /** The start's update look (Updates' folder, the update address), once the live picture has settled (StartQuiet). */
    private final Runnable updatesSettled = () -> Exec.main(() -> {
        if (isFinishing() || isDestroyed()) return;
        Updates.check(this, null);
        AutoUpdate.opened(this, true);
    });
    /** The launcher's channel's: the update folder only (its installer would come over the picture). */
    private final Runnable folderSettled = () -> Exec.main(() -> {
        if (!isFinishing() && !isDestroyed()) Updates.check(this, null);
    });

    /** Home put in its place at the foot of the stack without its page made (homeView makes it when first needed). */
    private void homeUnbuilt(HomeScreen home) {
        stack.add(home);
        checkLater = true;
        if (tabs != null) tabs.pushed(home);
    }

    /**
     * Home's page, made and put in its place under every other page the first time it is needed (a start for the
     * launcher's channel leaves it till then): shown when it is on top, else out of sight.
     */
    View homeView() {
        Screen home = stack.get(0);
        if (home.built()) return home.view();
        View v = home.view();
        v.setVisibility(top() == home ? View.VISIBLE : View.GONE);
        screens.addView(v, 0, full());
        return v;
    }

    /** The phone stopped what it sent: Home comes back without its mini TV playing, once. */
    private boolean miniTvHeld;

    /** Whether Home should leave its mini TV off this time (the phone's Stop); asked once. */
    boolean takeMiniTvHeld() {
        boolean held = miniTvHeld;
        miniTvHeld = false;
        return held;
    }

    /** Settings' section to open again after the screens start again for a theme (-1: none). */
    private static int reopenSettings = -1;

    /** A new theme: every screen made again in its colours, Settings open where it was. */
    void restartLook(int section) {
        reopenSettings = section;
        recreate();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (Probe.read(intent)) Probe.redraw(getWindow().getDecorView());
        // Opened again from the TV's Home (Start on: Last channel plays it as the app comes back: onResume).
        // A reminder's card or the phone's channel brings its own channel instead.
        boolean own = intent == null || intent.hasExtra(ReminderCard.EXTRA_KEY) || intent.hasExtra(Cast.EXTRA_KEY)
                || intent.hasExtra(Cast.EXTRA_STOP) || intent.hasExtra(VodActivity.DETAILS);
        if (!own && Intent.ACTION_MAIN.equals(intent.getAction())) reopened = true;
        else leftForOwn = true;
        handleCast(intent);
        handleReminder(intent);
        handleDetails(intent);
        // The launcher's channel: changed in place when the picture is up; what can wait (onResume's catalogue and
        // update look) waits until it is on (afterChannel).
        if (PlayChannel.handle(this, intent, false)) {
            channelFirst = true;
            h.removeCallbacks(afterChannel);
            h.postDelayed(afterChannel, AFTER_CHANNEL_MS);
        }
    }

    /**
     * View Details in the film player (its Info card, or a title in More Like This): that title's page, the one already
     * open under the player when it is that title's.
     */
    private void handleDetails(Intent i) {
        if (i == null || !i.hasExtra(VodActivity.DETAILS)) return;
        String key = i.getStringExtra(VodActivity.DETAILS);
        i.removeExtra(VodActivity.DETAILS);
        Catalog.Title t = key == null ? null : Catalog.get(this).title(key);
        if (t == null) return;
        if (top() instanceof TitleScreen && ((TitleScreen) top()).shows(t)) return;
        openTitle(t);
    }

    /**
     * OK on a reminder's card: its channel full screen (once the playlists are in); a game's, the channel that shows it
     * best then (else its page); an old one is let go.
     */
    private void handleReminder(Intent i) {
        if (i == null || !i.hasExtra(ReminderCard.EXTRA_KEY)) return;
        String key = i.getStringExtra(ReminderCard.EXTRA_KEY), game = i.getStringExtra(ReminderCard.EXTRA_GAME);
        long at = i.getLongExtra(ReminderCard.EXTRA_AT, 0L);
        i.removeExtra(ReminderCard.EXTRA_KEY);
        i.removeExtra(ReminderCard.EXTRA_GAME);
        if (Math.abs(System.currentTimeMillis() - at) > 10 * 60_000L) return;
        if (game != null && !game.isEmpty()) {
            List<Reminders.Reminder> got = Reminders.parse(game);
            if (got.isEmpty()) return;
            reminderGame = got.get(0);
            watchReminder();
            return;
        }
        if (key == null || key.isEmpty()) return;
        reminderKey = key;
        watchReminder();
    }

    private void watchReminder() {
        if (reminderGame != null) {
            // The channels read first (the game's are looked for among them).
            if (Library.get(this).all().isEmpty()) return;
            Reminders.Reminder g = reminderGame;
            reminderGame = null;
            KickOffs.watch(this, g);
            return;
        }
        if (reminderKey == null) return;
        Channel c = Library.get(this).byKey(reminderKey);
        if (c == null) return;
        reminderKey = null;
        watch(c);
    }

    /** A channel sent from the family's phone (Cast): watched at once, a note of where it came from. */
    private void handleCast(Intent i) {
        if (i != null && i.hasExtra(Cast.EXTRA_STOP)) {
            // The phone's Stop: only the channel it sent, and only while that is what plays.
            String key = i.getStringExtra(Cast.EXTRA_STOP);
            long at = i.getLongExtra(Cast.EXTRA_AT, 0L);
            i.removeExtra(Cast.EXTRA_STOP);
            Channel playing = live.channel();
            if (Math.abs(System.currentTimeMillis() - at) <= Cast.FRESH_MS && playing != null && playing.key.equals(key)
                    && top() instanceof LiveScreen) {
                miniTvHeld = true;
                live.stop();
                home();
            }
            return;
        }
        if (i == null || !i.hasExtra(Cast.EXTRA_KEY)) return;
        String key = i.getStringExtra(Cast.EXTRA_KEY), from = i.getStringExtra(Cast.EXTRA_FROM);
        long at = i.getLongExtra(Cast.EXTRA_AT, 0L);
        i.removeExtra(Cast.EXTRA_KEY);
        if (Math.abs(System.currentTimeMillis() - at) > Cast.FRESH_MS) return;
        Channel c = Library.get(this).byKey(key);
        if (c == null) return;
        watch(c);
        android.widget.Toast.makeText(this, "Playing " + ChannelEdits.name(c) + (from == null || from.isEmpty() ? "" : " from " + from),
                android.widget.Toast.LENGTH_LONG).show();
    }

    private static FrameLayout.LayoutParams full() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    /**
     * While a channel or a programme from the archive plays (or is starting, or reconnecting), the screen is kept on, so
     * the TV's screensaver never comes over what is being watched; stopped, failed or paused, the TV may sleep as usual.
     */
    private final LiveTv.Listener awake = this::keepAwake;
    /** Whether the screen is kept on now: the window's flags are changed only when this changes (each change is a call to Android's window manager). */
    private Boolean awakeOn;

    private void keepAwake() {
        // The picture coming or going: whether the window's own ground is covered.
        covered();
        int s = live.state();
        boolean on = !live.held() && (s == LiveTv.LOADING || s == LiveTv.PLAYING || s == LiveTv.RETRYING);
        if (awakeOn != null && awakeOn == on) return;
        awakeOn = on;
        if (on) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    /**
     * Android is short of memory: the pictures not on screen let go (all of them once the app is out of sight), the
     * guide kept only around now (read back from its disk copy when the app is used again: Library.trim), Sky's
     * programme lists and the text measured for the screens forgotten.
     */
    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Pics.trim(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            // The trailers' WebView, unless one is playing now (made again for the next).
            if (!Trailer.onScreen()) Trailer.release();
            Library.get(this).trim(System.currentTimeMillis());
            com.gathin.homefieldtv.engine.SkyGuide.trim();
            ProgrammePictures.trim(this);
            // Only live TV on screen: the films and series let go now, not in a while.
            if (onlyLiveTv()) Catalog.get(this).sleep();
        }
    }

    // ---- the films and series while only live TV is on screen (Catalog.sleep) ---------------------------------

    /** How long only live TV is on screen before the films and series are let go (read back when a screen shows them). */
    static final long CATALOGUE_SLEEP_MS = 30_000L;
    private final Runnable catalogueSleep = () -> {
        if (onlyLiveTv()) Catalog.get(this).sleep();
    };

    /**
     * Whether only live TV is on screen: the screen that decides is live TV's, and no screen that shows the films and
     * series is open under it but Home (Movies under the guide would show nothing while they were read back).
     */
    private boolean onlyLiveTv() {
        Screen t = beneath(top());
        if (!liveOnly(t)) return false;
        // A picture a page's link opened (watch): the pages kept under it are out of sight and keep what they show
        // (Catalog.sleep tells no screen), so the films and series are let go as under any picture, and read back when
        // one of those pages is come back to.
        if (t instanceof LiveScreen && ((LiveScreen) t).linked) return true;
        for (int i = 1; i < stack.size(); i++) if (showsCatalogue(stack.get(i))) return false;
        return true;
    }

    /**
     * Whether a screen shows only live TV (the picture full screen, a programme from the archive, the guide, the channel
     * lists, what was watched): nothing on it needs the films and series.
     */
    static boolean liveOnly(Screen s) {
        return s instanceof LiveScreen || s instanceof CatchupScreen || s instanceof GuideScreen || s instanceof ChannelListScreen
                || s instanceof HistoryScreen;
    }

    /** Whether a screen shows the films and series: Home, Movies and TV shows, a title, Search, My list, Settings. */
    static boolean showsCatalogue(Screen s) {
        return s instanceof HomeScreen || s instanceof BrowseScreen || s instanceof TitleScreen || s instanceof SearchScreen
                || s instanceof MyListScreen || s instanceof ListScreen || s instanceof SettingsScreen;
    }

    /** The screen that decides: an overlay's (a menu over the guide) is the screen under it, unless it shows them itself. */
    private Screen beneath(Screen s) {
        while (s != null && s.overlay() && !showsCatalogue(s) && below(s) != null) s = below(s);
        return s;
    }

    /**
     * The top screen changed (or the app came back): the films and series read back for a screen that shows them, or let
     * go once only live TV has been on screen CATALOGUE_SLEEP_MS (the TCL's 200,000 titles are some 70 MB of its 192: room
     * for the player, and far fewer collections while a channel plays).
     */
    private void catalogueFollows() {
        h.removeCallbacks(catalogueSleep);
        h.removeCallbacks(catalogueWake);
        Screen t = beneath(top());
        if (onlyLiveTv()) {
            if (!Exec.inline) h.postDelayed(catalogueSleep, CATALOGUE_SLEEP_MS);
        } else if (showsCatalogue(t)) {
            Catalog cat = Catalog.get(this);
            // Home, Movies and TV Shows draw from the light row index at once: the whole catalogue is read back a moment
            // later, after their first rows and posters, not before them (the family's "taking ages").
            boolean rows = t instanceof HomeScreen || t instanceof BrowseScreen;
            // As the app starts, the rows' light index is on screen already: the whole catalogue waits for the live
            // picture to settle (StartQuiet), so its read never competes with the stream's first seconds.
            if (rows && com.gathin.homefieldtv.engine.StartQuiet.holding()) com.gathin.homefieldtv.engine.StartQuiet.after(catalogueSettled);
            else if (rows && cat.asleep() && cat.fromIndex() && (!Exec.inline || deferWakeInTests)) h.postDelayed(catalogueWake, WAKE_AFTER_MS);
            else cat.wake();
        }
    }

    /**
     * The films and series read (Catalog.ensure): at once, or while the start is held (StartQuiet) once the live picture
     * has settled, on the quiet thread.
     */
    private void catalogueAtStart() {
        if (com.gathin.homefieldtv.engine.StartQuiet.holding()) com.gathin.homefieldtv.engine.StartQuiet.after(catalogueSettled);
        else Catalog.get(this).ensure();
    }

    /**
     * The start's catalogue read, the live picture settled: only while a screen that shows the films and series is still
     * up (live TV alone would let them go again: catalogueSleep; Home reads them when it comes back: catalogueFollows).
     */
    private final Runnable catalogueSettled = () -> Exec.main(() -> {
        if (isFinishing() || isDestroyed() || onlyLiveTv()) return;
        Catalog.get(this).wakeQuietly();
    });

    /** How long Home, Movies or TV Shows show the light row index before the catalogue is read back (after live TV). */
    static final long WAKE_AFTER_MS = 1_500L;
    /** Tests: the catalogue read back later even while everything runs at once (Exec.inline). */
    static volatile boolean deferWakeInTests;
    private final Runnable catalogueWake = () -> {
        if (showsCatalogue(beneath(top()))) Catalog.get(this).wake();
    };

    @Override public void onLowMemory() {
        super.onLowMemory();
        onTrimMemory(TRIM_MEMORY_COMPLETE);
    }

    @Override protected void onResume() {
        long began = android.os.SystemClock.uptimeMillis();
        // Coming back to a process already up (out of sight since onStop): timed as a warm start (MainWatch).
        boolean warm = stoppedAt > 0;
        super.onResume();
        resumed = true;
        MainWatch.tag("resume");
        MainWatch.start();
        Cast.hold(this);
        Updates.resumed(this);
        // Coming back for the launcher's channel: no update looked for (its installer would come over the picture), the
        // catalogue once the channel is on (afterChannel).
        boolean channel = channelFirst;
        channelFirst = false;
        // (Not while the start's own look is still held: StartQuiet, updatesSettled.)
        if (!channel && !com.gathin.homefieldtv.engine.StartQuiet.holding()) AutoUpdate.opened(this, false);
        // A reminder due now comes as a panel inside the app (ReminderScreen).
        ReminderCard.front = new java.lang.ref.WeakReference<>(this);
        nextMinute();
        Library.get(this).ensure();
        if (!channel) {
            // The films and series read again when a day old, but not read back while only live TV is on screen.
            if (!onlyLiveTv()) catalogueAtStart();
            catalogueFollows();
        }
        // Coming back (Settings → General → Start on: Last channel): the channel watched last, full screen with its card.
        boolean back = stoppedAt > 0 && StartUp.playOnReturn(com.gathin.homefieldtv.prefs.General.start(this), reopened,
                android.os.SystemClock.elapsedRealtime() - stoppedAt, leftForOwn);
        boolean guide = stoppedAt > 0 && StartUp.guideOnReturn(com.gathin.homefieldtv.prefs.General.start(this), reopened,
                android.os.SystemClock.elapsedRealtime() - stoppedAt, leftForOwn);
        reopened = false;
        leftForOwn = false;
        stoppedAt = 0;
        ambient.resumed();
        if (back && StartUp.cameBack(this)) {
            if (warm) MainWatch.resumed(began, "channel", 0);
            return;
        }
        // Coming back (Start on: TV guide): the guide, where it was left (GuideSpot).
        if (guide && StartUp.guideBack(this)) {
            if (warm) MainWatch.resumed(began, "guide", 0);
            return;
        }
        Screen t = top();
        long shownAt = android.os.SystemClock.uptimeMillis();
        if (t != null) reveal(t);
        if (warm) MainWatch.resumed(began, t == null ? "" : t.getClass().getSimpleName(), android.os.SystemClock.uptimeMillis() - shownAt);
    }

    /** Coming back: opened again from the TV's Home, when it went out of sight, whether to one of its own screens. */
    private boolean reopened, leftForOwn;
    private long stoppedAt;

    /** One of its own screens over it (a film, Android's installer or file chooser, voice search): not a coming back. */
    @Override public void startActivityForResult(Intent intent, int requestCode, Bundle options) {
        leftForOwn = true;
        super.startActivityForResult(intent, requestCode, options);
    }

    @Override protected void onPause() {
        super.onPause();
        resumed = false;
        MainWatch.stop();
        ReminderCard.front = null;
        Cast.release();
        h.removeCallbacks(minute);
        ambient.paused();
        Screen t = top();
        if (t != null) t.hidden();
        // The stream let go whenever the app isn't on screen: the provider allows one at a time.
        live.stop();
    }

    @Override protected void onStop() {
        super.onStop();
        stoppedAt = android.os.SystemClock.elapsedRealtime();
        // Settings → Parental control: whatever the PIN opened is locked again once Homefield TV is left.
        if (!isChangingConfigurations()) com.gathin.homefieldtv.prefs.Parental.relock();
    }

    /** Settings → Backup's file chooser answered: the file read, and Settings on it to confirm. */
    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        // Search's microphone: Android's voice input answered.
        if (SearchScreen.heard(this, request, result, data)) return;
        if (VoiceScreen.heard(this, request, result, data)) return;
        String said = com.gathin.homefieldtv.backups.BackupStore.picked(this, request, result, data);
        if (said != null) ExtraSettings.picked(this, said);
    }

    /** Voice search's microphone allowed or not. */
    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        VoiceScreen.permission(this, request, results);
    }

    @Override protected void onDestroy() {
        ambient.release();
        h.removeCallbacks(afterChannel);
        h.removeCallbacks(afterGuide);
        h.removeCallbacks(catalogueSleep);
        h.removeCallbacks(catalogueWake);
        // A closed (or recreated) screen's sleep timer does not go off later, and its first-start check is let go.
        h.removeCallbacks(sleep);
        FrameStats.stop(this);
        Library.get(this).removeListener(quickCheck);
        Library.get(this).removeListener(channels);
        Catalog.get(this).removeListener(catalog);
        Updates.removeListener(updates);
        com.gathin.homefieldtv.engine.LogoPack.removeListener(logos);
        live.stop();
        super.onDestroy();
    }

    private void nextMinute() {
        h.removeCallbacks(minute);
        long now = System.currentTimeMillis();
        h.postDelayed(minute, 60_000L - now % 60_000L + 50);
    }

    Screen top() {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    boolean isTop(Screen s) {
        return top() == s;
    }

    /** Whether s is on top and on the screen now (not while another app is in front). */
    boolean showing(Screen s) {
        return resumed && top() == s;
    }

    /** The screen under s (null: none, or s isn't open). */
    Screen below(Screen s) {
        int i = stack.indexOf(s);
        return i > 0 ? stack.get(i - 1) : null;
    }

    /**
     * A screen opened over the one on top: it fades in over it, and the one under goes when it has. An overlay (Settings'
     * panel) is put over it instead, the one under staying on screen, and takes itself in.
     */
    void push(Screen s) {
        MainWatch.tag("screen.push");
        // A Kids profile in use: only what it allows (ProfileFlow).
        if (!ProfileFlow.allows(this, s)) {
            ProfileFlow.refused(this, s);
            return;
        }
        Screen was = top();
        if (was != null && resumed) was.hidden();
        stack.add(s);
        View v = s.view();
        (s.overVideo() ? over : screens).addView(v, full());
        if (tabs != null) tabs.pushed(s);
        FrameStats.on(s);
        if (s.overlay()) {
            v.animate().cancel();
            v.setAlpha(1f);
            v.setVisibility(View.VISIBLE);
            s.opening();
        } else if (was != null && was.built() && !Exec.inline && enterOver(s, v, was.view())) {
            // Its own way in over the page under it (T3: the poster flying into its cover).
        } else {
            crossFade(v, was == null || !was.built() ? null : was.view(), false);
        }
        covered();
        if (resumed) s.shown();
        // Its shown() may have put the live picture up (or taken it away).
        covered();
        catalogueFollows();
    }

    /**
     * The top screen closed (at Home: the app goes to the background): it fades away over the one under it, or (an
     * overlay) takes itself out.
     */
    void pop() {
        if (stack.size() <= 1 || kidsHome != null && top() == kidsHome) {
            moveTaskToBack(true);
            return;
        }
        Screen s = stack.remove(stack.size() - 1);
        if (resumed) s.hidden();
        Screen t = top();
        if (tabs != null) tabs.follow(t);
        // Home's page made now when the launcher's channel started the app without it.
        View under = t == stack.get(0) ? homeView() : t.view();
        FrameStats.on(t);
        under.animate().cancel();
        under.setAlpha(1f);
        under.setVisibility(View.VISIBLE);
        View gone = s.view();
        gone.animate().cancel();
        if (Exec.inline) {
            detach(gone);
        } else if (s.leavesOver(() -> {
            detach(gone);
            gone.setVisibility(View.VISIBLE);
            covered();
        })) {
            // Its own way out over the page under it (T3: the poster flying home).
            covered();
            if (resumed) reveal(t);
            catalogueFollows();
            return;
        } else if (s.overlay() && s.closing(() -> detach(gone))) {
            // The overlay goes its own way (its panel sliding out), then is taken away.
            covered();
            if (resumed) reveal(t);
            catalogueFollows();
            return;
        } else {
            gone.animate().alpha(0f).setStartDelay(0).setDuration(PAGE_MS).setInterpolator(Fade.EASE).withLayer()
                    .withEndAction(() -> {
                        detach(gone);
                        gone.setAlpha(1f);
                        covered();
                    }).start();
        }
        covered();
        if (resumed) reveal(t);
        covered();
        catalogueFollows();
    }

    /** s takes itself in over out (whole under it until s says it is in, then hidden): false when it doesn't. */
    private boolean enterOver(Screen s, View in, View out) {
        in.animate().cancel();
        out.animate().cancel();
        boolean took = s.entersOver(() -> {
            if (top() == s && out.getParent() != null) {
                out.setAlpha(1f);
                out.setVisibility(View.GONE);
                covered();
            }
        });
        if (!took) return false;
        in.setAlpha(1f);
        in.setVisibility(View.VISIBLE);
        out.setAlpha(1f);
        return true;
    }

    /** Back to Home, then s over it, fading in over the screen that was on top. */
    void fromHome(Screen s) {
        if (!ProfileFlow.allows(this, s)) {
            ProfileFlow.refused(this, s);
            return;
        }
        // A Kids profile: back to Kids Home (Home is never shown), then s over it.
        if (kidsHome != null && stack.contains(kidsHome)) {
            home();
            push(s);
            return;
        }
        Screen was = top();
        if (was != null && resumed) was.hidden();
        // (Home not made yet, for the launcher's channel: nothing of it to fade or hide.)
        View showing = was == null || !was.built() ? null : was.view();
        boolean homeShowing = was == stack.get(0);
        while (stack.size() > 1) {
            Screen x = stack.remove(stack.size() - 1);
            if (x.view() != showing) detach(x.view());
        }
        if (!homeShowing && stack.get(0).built()) stack.get(0).view().setVisibility(View.GONE);
        stack.add(s);
        (s.overVideo() ? over : screens).addView(s.view(), full());
        if (tabs != null) tabs.pushed(s);
        FrameStats.on(s);
        crossFade(s.view(), showing, !homeShowing);
        covered();
        if (resumed) s.shown();
        // Its shown() may have put the live picture up (or taken it away).
        covered();
        catalogueFollows();
    }

    /** 07's shell (TabBar): a page sends the remote up to it with tabs().enter(). */
    TabBar tabs() {
        return tabs;
    }

    private static final long PAGE_MS = 220;

    /**
     * in fades up as out fades away (whichever layer each is in); then out is removed (gone) or hidden. Coming back to
     * out before then cancels its going (pop).
     */
    private void crossFade(View in, View out, boolean gone) {
        in.animate().cancel();
        in.setVisibility(View.VISIBLE);
        if (Exec.inline || out == null) {
            in.setAlpha(1f);
            if (out != null) {
                if (gone) detach(out);
                else out.setVisibility(View.GONE);
            }
            return;
        }
        in.setAlpha(0f);
        out.animate().cancel();
        Runnable done = () -> {
            out.setAlpha(1f);
            if (gone) detach(out);
            else out.setVisibility(View.GONE);
            covered();
        };
        if (above(in, out)) {
            // The new page fades in over the one it leaves, which stays whole under it until then: the same cross-fade
            // (in at k over out), with one page drawn through a layer, not two.
            out.setAlpha(1f);
            in.animate().alpha(1f).setStartDelay(0).setDuration(PAGE_MS).setInterpolator(Fade.EASE).withLayer().withEndAction(done).start();
        } else {
            in.animate().alpha(1f).setStartDelay(0).setDuration(PAGE_MS).setInterpolator(Fade.EASE).withLayer().start();
            out.animate().alpha(0f).setStartDelay(0).setDuration(PAGE_MS).setInterpolator(Fade.EASE).withLayer().withEndAction(done).start();
        }
    }

    /** Whether a is drawn over b (the layers: the screens, the live picture, what goes over it; then their order). */
    private boolean above(View a, View b) {
        int la = layerOf(a), lb = layerOf(b);
        if (la != lb) return la > lb;
        ViewGroup p = (ViewGroup) a.getParent();
        return p != null && p == b.getParent() && p.indexOfChild(a) > p.indexOfChild(b);
    }

    private int layerOf(View v) {
        Object p = v.getParent();
        return p == over ? 2 : p == video ? 1 : 0;
    }

    // ---- the window's own ground --------------------------------------------------------------------------------

    /**
     * The window's ground, drawn only where no page covers the screen: under a page that draws its own opaque ground
     * (Screen.opaque) it would be a full screen of fill wasted on every frame. Still there (as before) whenever a page
     * fades or nothing opaque is up (the live picture over a hidden Home).
     */
    private static final class WindowGround extends android.graphics.drawable.ColorDrawable {
        boolean covered;

        WindowGround(int colour) {
            super(colour);
        }

        @Override public void draw(android.graphics.Canvas c) {
            if (!covered) super.draw(c);
        }
    }

    private WindowGround windowGround;

    /** Whether an opaque page is whole on screen now (in the screens' layer, shown, not fading): then no window ground. */
    private void covered() {
        if (windowGround == null) return;
        boolean c = false;
        for (Screen s : stack) {
            if (s.overlay() || s.overVideo() || !s.opaque() || !s.built()) continue;
            View v = s.view();
            if (v.getParent() == screens && v.getVisibility() == View.VISIBLE && v.getAlpha() >= 0.999f) c = true;
        }
        // A channel full screen: the live picture covers the window (its own ground would be drawn only to be cut away).
        Screen t = top();
        if (!c && live != null && t != null && t.overVideo() && video.getVisibility() == View.VISIBLE && live.covering()) c = true;
        if (c != windowGround.covered) {
            windowGround.covered = c;
            windowGround.invalidateSelf();
        }
    }

    private static void detach(View v) {
        ViewGroup parent = (ViewGroup) v.getParent();
        if (parent != null) parent.removeView(v);
    }

    HomeScreen homeScreen() {
        return (HomeScreen) stack.get(0);
    }

    /** Back to Home, every screen over it closed (a Kids profile: back to Kids Home). */
    void home() {
        int floor = kidsHome != null && stack.contains(kidsHome) ? stack.indexOf(kidsHome) + 1 : 1;
        while (stack.size() > floor) pop();
    }

    /** Kids Home while a Kids profile is in use (over Home, which is then never shown), else null. */
    private Screen kidsHome;

    /** A Kids profile put in use: every screen closed, Kids Home over Home. */
    void enterKids() {
        kidsHome = null;
        home();
        KidsHomeScreen k = new KidsHomeScreen(this);
        kidsHome = k;
        push(k);
    }

    /** Out of a Kids profile: Kids Home goes with the next home(). */
    void leaveKids() {
        kidsHome = null;
    }

    /** The channel for the mini TV: the one playing while it is still in the playlists, else the last one watched. */
    Channel channelToPlay() {
        Library lib = Library.get(this);
        Channel c = live.channel();
        c = c != null && lib.byKey(c.key) != null ? lib.byKey(c.key) : lib.lastChannel();
        // Settings → Categories and Parental control: never a hidden or locked channel started by itself (at once).
        return lib.playable(c);
    }

    // ---- where the screens go ----------------------------------------------------------------------------------

    /**
     * A channel full screen, with its banner, asked for on a page (a card on Home, a result in Search, a game in Sports,
     * My list…): that page is kept under the picture as it was, and Back from the picture is that page again (the family:
     * "if I click on a link from the home section and it takes me to another section, I should be able to click back and
     * it will take me back to the home section. The same with the search section too. Make sure the same logic is
     * followed for every section"). From live TV's own screens (the guide, the picture, the archive: Screen
     * .keptUnderLive), under a Kids profile, or with a picture already under the page: over Home, Back the TV guide, as
     * tune() has it.
     */
    void watch(Channel c) {
        if (c == null) return;
        // Settings → Parental control: a locked channel after its PIN.
        PinScreen.forChannel(this, c, () -> play(new LiveScreen(this, c)));
    }

    /**
     * A channel full screen that no page's link asked for (the start, coming back to the app, the launcher's channel):
     * over Home, and Back from its picture is the TV guide, as TiviMate's.
     */
    void tune(Channel c) {
        if (c == null) return;
        PinScreen.forChannel(this, c, () -> fromHome(new LiveScreen(this, c)));
    }

    /** watch()'s: the picture over the page its link was followed on (linkPage), else over Home. */
    private void play(LiveScreen s) {
        Screen from = linkPage();
        if (from == null) {
            fromHome(s);
            return;
        }
        s.linked = true;
        if (from == stack.get(0)) {
            // Home is under every page already.
            fromHome(s);
            return;
        }
        // What is over the page (a card, the voice panel) taken away; the page itself stays as it is, out of sight.
        Screen was = top();
        if (was != from && resumed) was.hidden();
        while (top() != from) {
            Screen x = stack.remove(stack.size() - 1);
            x.view().animate().cancel();
            detach(x.view());
        }
        push(s);
    }

    /**
     * The page a link is being followed on: the page on top (under any overlay: a card, the voice panel), unless it is
     * one of live TV's own (Screen.keptUnderLive), a Kids profile is in use, or a picture or a film is already open
     * under it (one picture at a time). Null for none.
     */
    private Screen linkPage() {
        if (kidsHome != null && stack.contains(kidsHome)) return null;
        Screen s = top();
        while (s != null && s.overlay() && below(s) != null) s = below(s);
        if (s == null || !s.keptUnderLive()) return null;
        for (Screen x : stack) if (x instanceof LiveScreen || x instanceof CatchupScreen || x instanceof PlayerScreen) return null;
        return s;
    }

    /**
     * Back from the plain picture of a channel a page's link opened (LiveScreen.linked): that page again, as it was
     * left. False when it was not (LiveScreen then goes to the TV guide).
     */
    boolean backToLink(LiveScreen s) {
        if (!s.linked || top() != s || stack.size() < 2) return false;
        pop();
        return true;
    }

    /** A programme on a channel from its start (catch-up, CatchupScreen), over the channel's live screen. */
    void watchFrom(Channel c, long start, long end) {
        if (c == null) return;
        PinScreen.forChannel(this, c, () -> fromHome(new LiveScreen(this, c, start, end)));
    }

    void openGuide(String category) {
        push(new GuideScreen(this, category));
    }

    void openBrowse(boolean series) {
        push(new BrowseScreen(this, series));
    }

    void openTitle(Catalog.Title t) {
        if (t != null) push(new TitleScreen(this, t));
    }

    void openSearch() {
        push(new SearchScreen(this));
    }

    /** Voice search over the screen on top (the remote's microphone or search key, Search's microphone). */
    void openVoice() {
        if (!(top() instanceof VoiceScreen)) push(new VoiceScreen(this));
    }

    /** Ambient mode (Settings tells it of a new choice). */
    Ambient ambient() {
        return ambient;
    }

    /** Search from the TV guide on one playlist (its id; null: every playlist's channels). */
    void openSearch(String playlist) {
        push(new SearchScreen(this, playlist));
    }

    void openSettings() {
        // From a Kids profile: after the parents' PIN, every time.
        if (ProfileFlow.settings(this)) return;
        // Settings → Parental control → Lock Settings: after the PIN.
        PinScreen.forSettings(this, () -> push(new SettingsScreen(this)));
    }

    /**
     * Continue watching (Home's row and big cards, Movies' and TV Shows' rows, the carousel, My List): the title's page,
     * its cover B with the remote on Resume (fromStart: on From the start), Resume one OK away. False when the title
     * has gone from the playlists.
     */
    boolean carryOn(Resume.Point p, boolean fromStart) {
        Catalog.Title t = p == null ? null : Catalog.get(this).title(p.title);
        if (t == null) return false;
        push(new TitleScreen(this, t, fromStart));
        return true;
    }

    /**
     * A film (episode null) or an episode, full screen, from start ms in: an episode chosen on its own cover first,
     * every source on it (choose: a series' episodes, Home's row of them, a series' Play and From the start), or straight
     * away from the copy it was started on (a film from its page, which is its cover; a series' Resume).
     */
    void play(Catalog.Title t, Catalog.Episode e, long startMs, boolean choose) {
        if (t == null) return;
        live.stop();
        Intent i = new Intent(this, VodActivity.class)
                .putExtra(VodActivity.TITLE, t.key)
                .putExtra(VodActivity.EPISODE, e == null ? "" : e.id)
                .putExtra(VodActivity.START, startMs)
                .putExtra(VodActivity.CHOOSE, choose);
        startActivity(i);
    }

    /**
     * A clip that is no title of the playlists (Home's goals and highlights: ESPN's own mp4), full screen in the films'
     * player, its name and line in its overlay; never kept for Continue watching. Only an https address is played.
     */
    void playClip(String url, String name, String line) {
        if (url == null || !url.startsWith("https://")) return;
        live.stop();
        startActivity(new Intent(this, VodActivity.class).putExtra(VodActivity.CLIP, url)
                .putExtra(VodActivity.CLIP_NAME, name == null ? "" : name).putExtra(VodActivity.CLIP_LINE, line == null ? "" : line));
    }

    /** The whole screen, for the live picture. */
    Rect fullScreen() {
        return new Rect(0, 0, getWindow().getDecorView().getWidth() > 0 ? getWindow().getDecorView().getWidth()
                : getResources().getDisplayMetrics().widthPixels,
                getWindow().getDecorView().getHeight() > 0 ? getWindow().getDecorView().getHeight()
                        : getResources().getDisplayMetrics().heightPixels);
    }

    // ---- the remote ---------------------------------------------------------------------------------------------

    /** A key held this long is held (OK's too). */
    static final long LONG_MS = 600;
    /** The key down now that the screen tells apart pressed and held, whether its hold has been given, to whom. */
    private int holdCode;
    private boolean holdFired;
    private Screen holdScreen;
    private KeyEvent holdDown;

    /** A press of a key held apart (holds): Back as Back, any other as a key. */
    private void press(Screen s, KeyEvent down) {
        int code = down.getKeyCode();
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B) {
            if (!s.back()) pop();
        } else {
            s.key(code, down);
        }
    }

    // ---- the player's sleep timer, and leaving the player ------------------------------------------------------

    /** When the sleep timer stops the picture (elapsedRealtime; 0: off), and the minutes chosen. */
    private long sleepAt;
    private int sleepChosen;
    private final Runnable sleep = this::sleepNow;

    /** The player's Sleep timer: the picture stops after minutes (0: off). */
    void sleep(int minutes) {
        h.removeCallbacks(sleep);
        sleepChosen = Math.max(0, minutes);
        sleepAt = sleepChosen == 0 ? 0 : android.os.SystemClock.elapsedRealtime() + sleepChosen * 60_000L;
        if (sleepChosen > 0) h.postDelayed(sleep, sleepChosen * 60_000L);
    }

    /** The minutes chosen on the sleep timer (0: off). */
    int sleepChosen() {
        return sleepAt == 0 ? 0 : sleepChosen;
    }

    /** What is left on the sleep timer in ms (0: off). */
    long sleepLeft() {
        return sleepAt == 0 ? 0 : Math.max(0, sleepAt - android.os.SystemClock.elapsedRealtime());
    }

    private void sleepNow() {
        sleepAt = 0;
        sleepChosen = 0;
        if (live.channel() == null) return;
        stopPlayback();
        android.widget.Toast.makeText(this, "Sleep timer: the picture has stopped", android.widget.Toast.LENGTH_LONG).show();
    }

    /** Back from the player, as TiviMate's: the TV guide, the channel in its picture (the guide decides what plays). */
    void toGuide() {
        fromHome(new GuideScreen(this, null));
    }

    /** The picture stopped (Back held, Exit, the sleep timer): Home, its mini TV not started again. */
    void stopPlayback() {
        miniTvHeld = true;
        live.stop();
        home();
    }

    /** The keys that can change channel as they are pressed (Up, Down, Right for the channel before, OK, the numbers). */
    private static boolean zapKey(int code) {
        return code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_CHANNEL_UP || code == KeyEvent.KEYCODE_CHANNEL_DOWN || isOk(code)
                || code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9;
    }

    /** The remote's search and microphone keys. */
    private static boolean voiceKey(int code) {
        return code == KeyEvent.KEYCODE_SEARCH || code == KeyEvent.KEYCODE_VOICE_ASSIST;
    }

    private static boolean isOk(int code) {
        return code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
                || code == KeyEvent.KEYCODE_BUTTON_A;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        Screen s = top();
        int code = e.getKeyCode();
        MainWatch.tag("key");
        if (s == null) return super.dispatchKeyEvent(e);
        // The ambient screen up: any key takes it away and does nothing else; otherwise its wait starts again.
        if (ambient != null && ambient.key(e)) return true;
        // A key that may change channel: the change's clock starts as it goes down (ZapClock, debug only).
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && zapKey(code)) {
            if (com.gathin.homefieldtv.engine.ZapClock.on) com.gathin.homefieldtv.engine.ZapClock.key();
            // HFPerf's change line timed from here; the channels either side kept ready a while longer (ZapAhead).
            com.gathin.homefieldtv.engine.PerfMarks.zapKey();
            com.gathin.homefieldtv.engine.ZapAhead.active();
        }
        if (isOk(code)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    okDown = true;
                    okLong = false;
                } else if (okDown && !okLong && e.getEventTime() - e.getDownTime() > 600) {
                    okLong = true;
                    if (tabs.active()) tabs.ok();
                    else s.okLong();
                }
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (okDown && !okLong) {
                    if (tabs.active()) tabs.ok();
                    else s.ok();
                }
                okDown = false;
            }
            return true;
        }
        // The remote on 07's tab bar: its keys (Left, Right, Down, Up, MENU) and Back are the bar's; the guide and search
        // keys open the guide and Search (below); the others (the channel keys, the numbers) go on as from the page.
        if (tabs.active()) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B) {
                if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && !tabs.back()) pop();
                return true;
            }
            if (e.getAction() == KeyEvent.ACTION_DOWN && tabs.key(code, e)) return true;
            if (e.getAction() == KeyEvent.ACTION_UP && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN)) {
                return true;
            }
        }
        // A key the screen tells apart pressed and held (the player's, as TiviMate's remote has them): a press when it is
        // let go, held once LONG_MS have gone by with it down.
        if (code == holdCode || e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && s.holds(code)) {
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                if (e.getRepeatCount() == 0) {
                    holdCode = code;
                    holdFired = false;
                    holdScreen = s;
                    holdDown = new KeyEvent(e);
                } else if (!holdFired && (e.getEventTime() - e.getDownTime() >= LONG_MS
                        || (e.getFlags() & KeyEvent.FLAG_LONG_PRESS) != 0)) {
                    holdFired = true;
                    if (holdScreen == top() && !holdScreen.keyLong(code)) press(holdScreen, holdDown);
                }
            } else if (e.getAction() == KeyEvent.ACTION_UP) {
                if (!holdFired && holdScreen == top() && holdDown != null) press(holdScreen, holdDown);
                holdCode = 0;
                holdScreen = null;
                holdDown = null;
            }
            return true;
        }
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE || code == KeyEvent.KEYCODE_BUTTON_B) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0 && !s.back()) pop();
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            // On 07's tab bar the guide and search keys are the shortcuts below (the page under it hasn't the remote).
            boolean onBar = tabs.active() && (code == KeyEvent.KEYCODE_GUIDE || voiceKey(code));
            if (!onBar && s.key(code, e)) return true;
            // The remote's own shortcuts, from any screen.
            if (code == KeyEvent.KEYCODE_GUIDE) {
                if (!(s instanceof GuideScreen)) fromHome(new GuideScreen(this, null));
                return true;
            }
            // The remote's microphone or search key: voice search over the screen (VoiceScreen).
            if (voiceKey(code)) {
                if (e.getRepeatCount() == 0) openVoice();
                return true;
            }
        } else if (e.getAction() == KeyEvent.ACTION_UP && (code == KeyEvent.KEYCODE_GUIDE || voiceKey(code))) {
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
