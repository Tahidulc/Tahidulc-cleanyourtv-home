package com.gathin.homefieldtv;

import static org.junit.Assume.assumeTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.gathin.broadcast.PlaylistStatus;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.List;

/**
 * The playlists' pages drawn at 1920 x 1080 with made-up playlists, each saved as a PNG in the folder PREVIEW_OUT
 * names: Settings › Playlists with each playlist's status, a playlist's page, the edit pages, a playlist lifted to be
 * moved, the question when a login doesn't work, and each notice. Skipped unless PREVIEW_OUT is set; nothing here goes
 * into the app.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlaylistsPreviewTest {
    private static final long HOUR = 3600_000L, DAY = 24 * HOUR;
    private ActivityController<TvActivity> tv;
    private Context app;
    private File out;

    @After public void after() {
        if (tv != null) tv.pause().stop().destroy();
        if (app != null) MadeUpGuide.unload(app);
        GuideScreen.forgetList();
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private void press(int code) {
        long t = SystemClock.uptimeMillis();
        tv.get().dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        tv.get().dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private void shot(String name) throws Exception {
        idle();
        View root = tv.get().getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        // Twice: what arrived during the first draw is in the second.
        root.draw(new Canvas(b));
        idle();
        b.eraseColor(0);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(out, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        b.recycle();
    }

    private static int at(List<RowList.Row> rows, String tag) {
        for (int i = 0; i < rows.size(); i++) if (tag.equals(rows.get(i).tag)) return i;
        return 0;
    }

    private SettingsScreen settings(String page, String tag) {
        TvActivity a = tv.get();
        while (a.top() instanceof SettingsScreen) press(KeyEvent.KEYCODE_BACK);
        a.push(new SettingsScreen(a, page));
        idle();
        SettingsScreen set = (SettingsScreen) a.top();
        if (tag != null) set.openAt(page, at(set.rows(page), tag));
        idle();
        return set;
    }

    @Test public void thePlaylistsPages() throws Exception {
        String dir = System.getProperty("preview.out", "");
        assumeTrue(!dir.isEmpty());
        out = new File(dir);
        //noinspection ResultOfMethodCallIgnored
        out.mkdirs();
        Exec.inline = true;
        app = RuntimeEnvironment.getApplication();
        // Five made-up playlists: Riverside (MadeUpGuide's), Garden, Attic, Harbour and Orchard.
        MadeUpGuide.load(app);
        Sources.put(app, "", "Garden", new Source(Source.M3U, "http://lists.example/get.php?username=sofa&password=cushion&type=m3u_plus", "", null, null, null));
        Sources.put(app, "", "Attic", new Source(Source.XTREAM, null, null, "http://attic.example:8080", "attic", "rafters-9"));
        Sources.put(app, "", "Harbour", new Source(Source.XTREAM, null, null, "http://harbour.example", "quay", "mooring-3"));
        Sources.put(app, "", "Orchard", new Source(Source.XTREAM, null, null, "http://orchard.example:2052", "apple", "russet-7"));
        tv = Robolectric.buildActivity(TvActivity.class).setup();
        idle();
        long now = System.currentTimeMillis();
        PlaylistStatus.clear(app);
        PlaylistStatus.note(app, "p0", PlaylistStatus.read("Active", now + 200 * DAY), now, now - 40 * 60_000L);
        PlaylistStatus.note(app, "p1", PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now - 26 * HOUR, now);
        PlaylistStatus.note(app, "p2", PlaylistStatus.failed(PlaylistStatus.NONE, 0, 0, "", 0), now - 3 * HOUR, now);
        PlaylistStatus.note(app, "p3", PlaylistStatus.read("Active", now + 5 * DAY), now, now - 40 * 60_000L);
        PlaylistStatus.note(app, "p4", PlaylistStatus.failed(PlaylistStatus.NONE, 0, 1, "Expired", now - 2 * DAY), now - 50 * HOUR, now);

        // Settings: the dot on Playlists.
        SettingsScreen set = settings(SettingsScreen.ROOT, "page:playlists");
        shot("tv-01-settings-dot-on-playlists");
        // Settings › Playlists: each playlist's line.
        set = settings("playlists", "page:playlist:p1");
        shot("tv-02-playlists-status-lines");
        // A playlist's own page, with something wrong: Status first.
        set = settings("playlist:p2", "page:playlist.edit:p2");
        shot("tv-03-playlist-page-login-refused");
        set = settings("playlist:p0", "info:status");
        shot("tv-04-playlist-page-fine");

        // Edit: an Xtream login, the password hidden; then shown, with a new one typed.
        set = settings("playlist.edit:p2", "type:pass");
        shot("tv-05-edit-xtream-password-hidden");
        set.chosen(null, set.rows("playlist.edit:p2").get(at(set.rows("playlist.edit:p2"), "tog:reveal")));
        set.previewTyped("pe:pass", "joists-4");
        set.openAt("playlist.edit:p2", at(set.rows("playlist.edit:p2"), "do:save"));
        shot("tv-06-edit-xtream-password-shown");
        // The login didn't work: asked before anything is kept (the words the page uses for each way it can end).
        String[] refused = PlaylistStatus.tried(PlaylistStatus.failed(PlaylistStatus.NONE, 0, 0, "", 0), now);
        set.ask(refused[0], refused[1] + " Nothing has been changed. Save it anyway?", "Save it anyway", "Keep it as it was", () -> { });
        shot("tv-07-edit-login-refused-question");
        press(KeyEvent.KEYCODE_BACK);
        String[] silent = PlaylistStatus.tried(PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now);
        set.ask(silent[0], silent[1] + " Nothing has been changed. Save it anyway?", "Save it anyway", "Keep it as it was", () -> { });
        shot("tv-08-edit-could-not-check-question");
        press(KeyEvent.KEYCODE_BACK);
        // The password being typed: dots.
        set = settings("playlist.edit:p2", "type:pass");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        shot("tv-09-edit-typing-password");
        press(KeyEvent.KEYCODE_BACK);
        // Edit: an M3U address with a login in it, shown by its server alone.
        set = settings("playlist.edit:p1", "type:url");
        shot("tv-10-edit-m3u-address-hidden");

        // Move playlist: Harbour lifted and carried up one place.
        set = settings("playlist:p3", "do:move");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        shot("tv-11-move-lifted");
        press(KeyEvent.KEYCODE_DPAD_UP);
        press(KeyEvent.KEYCODE_DPAD_UP);
        shot("tv-12-move-carried-up");
        press(KeyEvent.KEYCODE_DPAD_CENTER);
        shot("tv-13-move-put-down");
        while (tv.get().top() instanceof SettingsScreen) press(KeyEvent.KEYCODE_BACK);

        // Each notice, over the TV guide.
        tv.get().openGuide(null);
        idle();
        PlaylistNotice n = new PlaylistNotice(tv.get());
        tv.get().addContentView(n, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        String[][] each = {{"p1", "Garden", "tv-14-notice-could-not-refresh"}, {"p2", "Attic", "tv-15-notice-login-refused"},
                {"p4", "Orchard", "tv-16-notice-subscription-ended"}, {"p3", "Harbour", "tv-17-notice-ends-soon"}};
        for (String[] e : each) {
            n.show(PlaylistStatus.notice(PlaylistStatus.kept(app, e[0]), e[1], now));
            shot(e[2]);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(PlaylistNotice.SHOW_MS + 200));
        }
    }
}
