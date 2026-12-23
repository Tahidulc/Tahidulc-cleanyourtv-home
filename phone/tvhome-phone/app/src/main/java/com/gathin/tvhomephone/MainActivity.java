package com.gathin.tvhomephone;

import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentTransaction;

import com.gathin.tvhomephone.glass.Glass;
import com.gathin.tvhomephone.glass.Icons;
import com.gathin.tvhomephone.glass.LensBar;

/**
 * The app's one window: five tabs (Home, Sports, Live TV, Watch, Settings), each a fragment of its own part, under a
 * floating bar of liquid glass at the foot. Slide a finger along the bar and its lens follows to the tab let go on;
 * the page slides in from that side. Home, Sports and Watch are glass pages, drawn up under the status bar and down
 * under the bar, which blurs them as they scroll; Live TV fills the window too (its guide's black up under the status
 * bar and its rows on under the bar); Settings sits between the bars as before. A tablet the same, wider inside.
 */
public class MainActivity extends AppCompatActivity {
    private static final String TAB = "tab", SAVED_AT = "savedAt", TRAIL = "trail";
    /** The tabs links were followed from: Back goes to the last of them (LinkTrail). */
    private final LinkTrail trail = new LinkTrail();
    private androidx.activity.OnBackPressedCallback backToLink;
    /** Away from the screen this long, coming back counts as opening it again: Live TV (as Settings has it). */
    static final long BACK_AFTER_MS = 60_000L;
    /** When it last left the screen (not turned on its side), elapsed-time ms; 0 while it is here. */
    private long awayAt;
    /** An intent's extra: what to open (a notification's tap): OPEN_PLAYLISTS, Settings at Live TV's playlists. */
    public static final String EXTRA_OPEN = "open", OPEN_PLAYLISTS = "playlists", OPEN_LIVE = "live", OPEN_UPDATE = "update";
    /** The tabs in their order along the bar: a page slides in from the side its tab lies. */
    static final int[] ORDER = {R.id.tab_home, R.id.tab_sports, R.id.tab_live, R.id.tab_watch, R.id.tab_settings};
    private LensBar tabs;
    private FrameLayout root, content;
    private FrameLayout.LayoutParams barPlace;
    /** The tab whose page shows (0 before the first); the status bar's, the navigation bar's and the keyboard's heights. */
    private int shownId, insetTop, insetBottom, insetIme, insetLeft, insetRight;

    /** A tablet's type a little larger (Wide); a phone's as it is. */
    /** The first frame drawn (or PAINT_WAIT_MS passed): what waited for it goes now; the start's line written later. */
    private void firstPaint(android.view.View v) {
        Runnable painted = () -> com.gathin.tvhomephone.live.StartClock.mark("paint");
        android.view.ViewTreeObserver.OnDrawListener[] once = new android.view.ViewTreeObserver.OnDrawListener[1];
        once[0] = () -> {
            App.main.post(painted);
            App.main.post(() -> {
                if (v.getViewTreeObserver().isAlive()) v.getViewTreeObserver().removeOnDrawListener(once[0]);
            });
        };
        v.getViewTreeObserver().addOnDrawListener(once[0]);
        App.main.postDelayed(painted, com.gathin.tvhomephone.live.StartClock.PAINT_WAIT_MS);
        android.content.Context app = getApplicationContext();
        App.main.postDelayed(() -> com.gathin.tvhomephone.live.StartClock.write(app), 20_000L);
    }

    @Override protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(com.gathin.tvhomephone.glass.Wide.wrap(base));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        // The start timed (live.StartClock): the playlists' refreshes wait for the first screen to be drawn. (Not in the JVM
        // tests, which don't draw; the gate is tested on its own.)
        if (!"robolectric".equals(Build.FINGERPRINT)) com.gathin.tvhomephone.live.StartClock.begin();
        root = new FrameLayout(this);
        root.setBackgroundColor(Glass.GROUND);
        content = new FrameLayout(this);
        content.setId(R.id.content_frame);
        root.addView(content, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        tabs = new LensBar(this, LensBar.TABS);
        tabs.tab(R.id.tab_home, Icons.HOME, getString(R.string.tab_home))
                .tab(R.id.tab_sports, Icons.SPORTS, getString(R.string.tab_sports))
                .tab(R.id.tab_live, Icons.LIVE, getString(R.string.tab_live))
                .tab(R.id.tab_watch, Icons.WATCH, getString(R.string.tab_watch))
                .tab(R.id.tab_settings, Icons.SETTINGS, getString(R.string.tab_settings));
        tabs.setSources(content);
        tabs.setElevation(Glass.dp(this, 10));
        int side = Glass.dp(this, 14);
        // A tablet: the bar floats in the middle of the foot, no wider than its five tabs need (Wide).
        boolean tablet = com.gathin.tvhomephone.glass.Wide.tablet(this);
        barPlace = new FrameLayout.LayoutParams(com.gathin.tvhomephone.glass.Wide.barWidth(this), FrameLayout.LayoutParams.WRAP_CONTENT,
                tablet ? Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL : Gravity.BOTTOM);
        barPlace.setMargins(side, 0, side, Glass.dp(this, Glass.BAR_GAP_DP));
        root.addView(tabs, barPlace);
        setContentView(root);
        firstPaint(root);
        // Edge to edge: the glass pages and Live TV draw under the status bar and the camera's cutout (upright or on its
        // side, no black band where the notch is); the others are kept between the bars and the cutout (fitPage).
        com.gathin.tvhomephone.live.FullScreen.intoCutout(getWindow());
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        WindowCompat.getInsetsController(getWindow(), root).setAppearanceLightStatusBars(false);
        WindowCompat.getInsetsController(getWindow(), root).setAppearanceLightNavigationBars(false);
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, ins) -> {
            Insets s = ins.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            insetTop = s.top;
            insetLeft = s.left;
            insetRight = s.right;
            insetBottom = s.bottom;
            insetIme = ins.getInsets(WindowInsetsCompat.Type.ime()).bottom;
            barPlace.bottomMargin = s.bottom + Glass.dp(this, Glass.BAR_GAP_DP);
            // In the middle of a tablet's screen, the same each side (clear of a navigation bar at either).
            barPlace.leftMargin = side + (tablet ? Math.max(s.left, s.right) : s.left);
            barPlace.rightMargin = side + (tablet ? Math.max(s.left, s.right) : s.right);
            tabs.setLayoutParams(barPlace);
            fitPage(false);
            return ins;
        });
        // A page that fills the window gets the insets to fit itself; the others are padded here and see none.
        ViewCompat.setOnApplyWindowInsetsListener(content, (v, ins) -> fillsWindow(shownId) ? ins : WindowInsetsCompat.CONSUMED);
        // Closed unexpectedly last time: said once, the details to copy.
        CrashNote.offer(this);
        tabs.setOnPick(this::picked);
        // Back, when a link on one tab's page opened another: the tab it was on (under the pages' own Back, which are
        // added after this one: a search or a panel closes first).
        if (state != null) trail.restore(state.getIntArray(TRAIL));
        backToLink = new androidx.activity.OnBackPressedCallback(trail.any()) {
            @Override public void handleOnBackPressed() {
                int to = trail.back();
                setEnabled(trail.any());
                if (to != 0) go(to);
            }
        };
        getOnBackPressedDispatcher().addCallback(this, backToLink);
        int start = state != null ? state.getInt(TAB, R.id.tab_home) : R.id.tab_home;
        // Opened afresh from its icon: Live TV (it goes on with the channel last watched), or where Settings' Start on
        // says (live.StartOn; Home: as it was).
        int startOn = com.gathin.tvhomephone.live.StartOn.tab(this);
        if (state == null && opening(getIntent()) && startOn != 0) start = startOn;
        // Made again after Android let it go while it was away a while (not only turned on its side): the same.
        if (state != null && opening(getIntent()) && backToLive(System.currentTimeMillis() - state.getLong(SAVED_AT, System.currentTimeMillis()))
                && startOn != 0) start = startOn;
        if (state == null && OPEN_PLAYLISTS.equals(getIntent().getStringExtra(EXTRA_OPEN))) {
            com.gathin.tvhomephone.settings.SettingsFragment.toPlaylists = true;
            start = R.id.tab_settings;
        }
        if (OPEN_LIVE.equals(getIntent().getStringExtra(EXTRA_OPEN))) start = R.id.tab_live;
        tabs.select(start, false);
        show(start);
        // The "Homefield X is ready" note tapped: its question (Update or Later).
        if (state == null && OPEN_UPDATE.equals(getIntent().getStringExtra(EXTRA_OPEN))) com.gathin.tvhomephone.update.AppUpdate.ask(this, true);
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        // Turned on its side with rotation on (the page made again): a picture playing small goes full screen.
        if (state != null) com.gathin.tvhomephone.live.SideFull.remade(this, state.getBoolean(UPRIGHT, true));
    }

    private static final String UPRIGHT = "upright";

    /** With rotation locked: the phone turned on its side while a picture plays small, wherever in the app: full screen. */
    @Override protected void onResume() {
        super.onResume();
        com.gathin.tvhomephone.live.SideFull.watch(this, true);
        // Back from letting Homefield install its own updates: the update it was starting goes on.
        com.gathin.tvhomephone.update.AppUpdate.resumed(this);
    }

    @Override protected void onPause() {
        com.gathin.tvhomephone.live.SideFull.watch(this, false);
        super.onPause();
    }

    /** Back on the screen after a while away (its icon, the app switcher): Live TV, as when it opens afresh. */
    @Override protected void onStart() {
        super.onStart();
        // Homefield's own updates: a word if it just updated; the TVs looked at for a newer version (AppUpdate).
        com.gathin.tvhomephone.update.AppUpdate.opened(this);
        long away = awayAt;
        awayAt = 0;
        int startOn = com.gathin.tvhomephone.live.StartOn.tab(this);
        if (away > 0 && backToLive(android.os.SystemClock.elapsedRealtime() - away) && tabs != null
                && startOn != 0 && tabs.selected() != startOn) {
            sent(startOn);
        }
    }

    @Override protected void onStop() {
        super.onStop();
        com.gathin.tvhomephone.update.AppUpdate.closed();
        if (!isChangingConfigurations()) awayAt = android.os.SystemClock.elapsedRealtime();
    }

    /** Pure: away this long, coming back is opening the app again. */
    static boolean backToLive(long awayMs) {
        return awayMs >= BACK_AFTER_MS;
    }

    /** Pure-ish: an intent that just opens the app (its icon, or nothing asked for), not one pointing somewhere. */
    static boolean opening(android.content.Intent i) {
        if (i == null || i.getStringExtra(EXTRA_OPEN) != null) return false;
        boolean icon = android.content.Intent.ACTION_MAIN.equals(i.getAction()) && i.hasCategory(android.content.Intent.CATEGORY_LAUNCHER);
        return icon || i.getAction() == null && (i.getExtras() == null || i.getExtras().isEmpty());
    }

    /** A notification tapped while the app is open: its place shown (the playlists in Settings). */
    @Override protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        // A notification or a link says where to go: that, not Live TV for having been away (onStart comes after this).
        awayAt = 0;
        // The "Homefield X is ready" note tapped while the app was open: its question, over whatever is on.
        if (intent != null && OPEN_UPDATE.equals(intent.getStringExtra(EXTRA_OPEN))) {
            com.gathin.tvhomephone.update.AppUpdate.ask(this, true);
            return;
        }
        // Its icon tapped while it was open in the background: Live TV again (or Start on's), as when it opens afresh.
        int startOn = com.gathin.tvhomephone.live.StartOn.tab(this);
        if (intent != null && android.content.Intent.ACTION_MAIN.equals(intent.getAction()) && intent.hasCategory(android.content.Intent.CATEGORY_LAUNCHER)
                && intent.getStringExtra(EXTRA_OPEN) == null && startOn != 0) {
            if (tabs.selected() != startOn) sent(startOn);
            return;
        }
        // The full screen's "TV guide": the Live TV tab, the channel going on in its picture.
        if (OPEN_LIVE.equals(intent.getStringExtra(EXTRA_OPEN))) {
            if (tabs.selected() != R.id.tab_live) sent(R.id.tab_live);
            return;
        }
        if (OPEN_PLAYLISTS.equals(intent.getStringExtra(EXTRA_OPEN))) {
            com.gathin.tvhomephone.settings.SettingsFragment.toPlaylists = true;
            if (tabs.selected() == R.id.tab_settings) show(R.id.tab_settings);
            else sent(R.id.tab_settings);
        }
    }

    /** Home or a swipe away while Live TV's guide plays: on in picture in picture (LiveLinks.leaving). */
    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        com.gathin.tvhomephone.live.LiveLinks.leaving(this);
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(TAB, tabs.selected());
        out.putIntArray(TRAIL, trail.save());
        out.putLong(SAVED_AT, System.currentTimeMillis());
        out.putBoolean(UPRIGHT, com.gathin.tvhomephone.live.SideFull.upright(this));
    }

    /**
     * Opens a tab from a link on another's page (Home's cards and search, a page's "playlists" link): the lens slides
     * there, and Back comes back to the tab the link was on (LinkTrail).
     */
    public void open(int tabId) {
        if (tabId != shownId) trail.followed(shownId, tabId);
        if (backToLink != null) backToLink.setEnabled(trail.any());
        go(tabId);
    }

    /** A tab shown with the lens slid there, no link remembered (Back from a link, a notification, the app's icon). */
    private void go(int tabId) {
        tabs.select(tabId, true);
        if (tabId != shownId) show(tabId);
    }

    /** A tab tapped on the bar: the family's own choice of section, so no link is left to go back along. */
    private void picked(int id) {
        trail.clear();
        if (backToLink != null) backToLink.setEnabled(false);
        show(id);
    }

    /** A notification or the app's icon says where to go: there, with no link to go back along. */
    private void sent(int tabId) {
        trail.clear();
        if (backToLink != null) backToLink.setEnabled(false);
        go(tabId);
    }

    private void show(int id) {
        String tag = "tab" + id;
        Fragment f = getSupportFragmentManager().findFragmentByTag(tag);
        if (f == null) f = make(id);
        FragmentTransaction tx = getSupportFragmentManager().beginTransaction();
        int from = place(shownId), to = place(id);
        if (shownId != 0 && from >= 0 && to >= 0 && from != to) {
            if (to > from) tx.setCustomAnimations(R.anim.page_in_right, R.anim.page_out_left);
            else tx.setCustomAnimations(R.anim.page_in_left, R.anim.page_out_right);
        }
        tx.replace(R.id.content_frame, f, tag).commitAllowingStateLoss();
        shownId = id;
        // The same tab bar on every page, the new Home included (it shows the guide's bar, not one of its own).
        barShown(true);
        // Live TV's picture can't be drawn twice: the bar's tint alone over it.
        tabs.setBlurOn(id != R.id.tab_live);
        fitPage(true);
    }

    /** Pure: where a tab sits along the bar (-1 for none). */
    static int place(int id) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == id) return i;
        return -1;
    }

    /** Pure: the pages drawn in glass, under the status bar and the tab bar (Home, Sports and Watch). */
    static boolean glassPage(int id) {
        return id == R.id.tab_home || id == R.id.tab_sports || id == R.id.tab_watch;
    }

    /** Pure: the pages that fill the whole window, fitting themselves to the bars: the glass ones and Live TV. */
    static boolean fillsWindow(int id) {
        return glassPage(id) || id == R.id.tab_live;
    }

    /**
     * A glass page or Live TV fills the window (it fits itself); any other sits between the status bar and the tab bar.
     * Asked (a new page), the insets are sent round again for it; never from the insets' own listener, which would loop.
     */
    private void fitPage(boolean ask) {
        if (content == null) return;
        boolean fills = fillsWindow(shownId);
        int room = Glass.dp(this, Glass.BAR_DP + Glass.BAR_GAP_DP + 6);
        // The keyboard, when up, lifts the page's foot above it (Settings' playlist fields).
        content.setPadding(fills ? 0 : insetLeft, fills ? 0 : insetTop, fills ? 0 : insetRight,
                fills ? 0 : Math.max(insetBottom + room, insetIme));
        // Under the page as it slides in or out: the glass's ground, the guide's black (GuideLook) or the navy (the
        // colour theme's ground on a tinted one: live.Theme).
        root.setBackgroundColor(glassPage(shownId) ? Glass.GROUND : shownId == R.id.tab_live ? Color.BLACK
                : com.gathin.tvhomephone.live.Theme.page());
        if (ask) ViewCompat.requestApplyInsets(content);
    }

    /** The tab bar shown, or faded away (the new Home's own bar takes its place). */
    private void barShown(boolean on) {
        tabs.animate().cancel();
        if (on) {
            tabs.setVisibility(android.view.View.VISIBLE);
            tabs.animate().alpha(1f).setDuration(180).start();
        } else if (tabs.getVisibility() == android.view.View.VISIBLE) {
            tabs.animate().alpha(0f).setDuration(140).withEndAction(() -> tabs.setVisibility(android.view.View.GONE)).start();
        }
    }

    private Fragment make(int id) {
        if (id == R.id.tab_home && com.gathin.tvhomephone.home.HomeStyle.cover(this)) return new com.gathin.tvhomephone.home.CoverHomeFragment();
        if (id == R.id.tab_home && !com.gathin.tvhomephone.home.HomeStyle.classic(this)) return new com.gathin.tvhomephone.home.NewHomeFragment();
        if (id == R.id.tab_watch) return new com.gathin.tvhomephone.watch.WatchFragment();
        if (id == R.id.tab_sports) return new com.gathin.tvhomephone.sports.SportsFragment();
        if (id == R.id.tab_live) return new com.gathin.tvhomephone.live.LiveTvFragment();
        if (id == R.id.tab_settings) return new com.gathin.tvhomephone.settings.SettingsFragment();
        return new com.gathin.tvhomephone.home.HomeFragment();
    }
}
