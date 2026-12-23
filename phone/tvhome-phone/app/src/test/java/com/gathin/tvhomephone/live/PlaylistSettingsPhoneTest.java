package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.Looper;
import android.text.method.PasswordTransformationMethod;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import com.gathin.broadcast.FakeHttp;
import com.gathin.broadcast.PlaylistStatus;
import com.gathin.tvhomephone.R;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The phone's playlists in Settings: each card's line on how its last refresh went, a login changed in the form (its
 * password as dots until asked for, tried before it is kept, the playlist the same one after), the order kept, and a
 * problem told once. With PREVIEW_OUT set the pages are also saved as pictures. The provider, its names and its
 * logins are invented.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w360dp-h780dp-xxhdpi")
public class PlaylistSettingsPhoneTest {
    private static final long DAY = 86_400_000L;
    private static final String USER = "harbourfamily", PASS = "s3cret-Pass", WRONG = "wr0ng-Pass", NEXT = "harbour2027";
    private Application c;
    private FakeHttp http;
    private long now;

    /** The playlists' section of Settings, as its page holds it. */
    public static class Host extends Fragment {
        @Override public View onCreateView(LayoutInflater inflater, ViewGroup parent, Bundle saved) {
            ScrollView s = new ScrollView(requireContext());
            s.setBackgroundColor(Ui.GROUND);
            s.setPadding(Ui.dp(requireContext(), 16), 0, Ui.dp(requireContext(), 16), 0);
            s.addView(LiveTvSettings.build(this, s));
            return s;
        }
    }

    @Before public void fresh() throws Exception {
        c = RuntimeEnvironment.getApplication();
        // The library is made once and keeps its app: made again here, for this test's own.
        set(Library.class, "instance", null);
        set(PlaylistNotices.class, "front", null);
        set(PlaylistNotices.class, "started", 0);
        Sources.clear(c);
        PlaylistStatus.clear(c);
        now = System.currentTimeMillis();
        http = new FakeHttp(0, 0, 0, 0);
        PlaylistNotices.inTests = true;
    }

    @After public void after() throws Exception {
        PlaylistNotices.inTests = false;
        Sources.clear(c);
        PlaylistStatus.clear(c);
        http.close();
        set(Library.class, "instance", null);
    }

    private static void set(Class<?> k, String field, Object v) throws Exception {
        java.lang.reflect.Field f = k.getDeclaredField(field);
        f.setAccessible(true);
        f.set(null, v);
    }

    private static String api(String user, String pass, String action) {
        return "/player_api.php?username=" + user + "&password=" + pass + (action == null ? "" : "&action=" + action);
    }

    private static byte[] b(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** The made-up provider's answers to one login: its account, and (when it is let in) one category of channels. */
    private void serve(String user, String pass, int auth, int channels) {
        String json = "application/json";
        http.put(api(user, pass, null), b("{\"user_info\":{\"auth\":" + auth + (auth == 1 ? ",\"status\":\"Active\",\"exp_date\":\""
                + (now / 1000 + 200L * 86400) + "\"" : "") + ",\"max_connections\":\"1\"},\"server_info\":{}}"), json, true);
        if (auth != 1) return;
        http.put(api(user, pass, "get_live_categories"), b("[{\"category_id\":\"1\",\"category_name\":\"News\"}]"), json, true);
        StringBuilder live = new StringBuilder("[");
        for (int i = 0; i < channels; i++) {
            if (i > 0) live.append(',');
            live.append("{\"name\":\"Harbour ").append(i + 1).append("\",\"stream_type\":\"live\",\"stream_id\":").append(501 + i)
                    .append(",\"epg_channel_id\":\"\",\"category_id\":\"1\"}");
        }
        http.put(api(user, pass, "get_live_streams"), b(live.append(']').toString()), json, true);
        for (String a : new String[]{"get_vod_categories", "get_series_categories", "get_vod_streams", "get_series"}) {
            http.put(api(user, pass, a), b("[]"), json, true);
        }
    }

    private Source xtream(String user, String pass) {
        return new Source(Source.XTREAM, "", "", http.base(), user, pass);
    }

    private static void idle(int times) throws InterruptedException {
        for (int i = 0; i < times; i++) {
            Thread.sleep(25);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
            shadowOf(Looper.getMainLooper()).idle();
        }
    }

    private interface Until {
        boolean yes();
    }

    private static void waitFor(String what, Until u) throws InterruptedException {
        long t0 = System.currentTimeMillis();
        while (!u.yes()) {
            if (System.currentTimeMillis() - t0 > 30_000) throw new AssertionError("never: " + what);
            idle(1);
        }
    }

    private FragmentActivity page() throws Exception {
        FragmentActivity a = Robolectric.buildActivity(FragmentActivity.class).setup().get();
        a.setTheme(R.style.Theme_TvHome);
        android.widget.FrameLayout box = new android.widget.FrameLayout(a);
        box.setId(View.generateViewId());
        a.setContentView(box);
        a.getSupportFragmentManager().beginTransaction().replace(box.getId(), new Host()).commitNow();
        idle(4);
        return a;
    }

    private static View root(Activity a) {
        return a.findViewById(android.R.id.content);
    }

    /** The first view in sight under root that says exactly this. */
    private static TextView saying(View root, String text) {
        if (root.getVisibility() != View.VISIBLE) return null;
        if (root instanceof TextView && !(root instanceof EditText) && text.contentEquals(((TextView) root).getText())) return (TextView) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                TextView t = saying(g.getChildAt(i), text);
                if (t != null) return t;
            }
        }
        return null;
    }

    private static EditText field(View root, String hint) {
        if (root instanceof EditText && hint.contentEquals(String.valueOf(((EditText) root).getHint()))) return (EditText) root;
        if (root instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) root;
            for (int i = 0; i < g.getChildCount(); i++) {
                EditText t = field(g.getChildAt(i), hint);
                if (t != null) return t;
            }
        }
        return null;
    }

    private String s(int id) {
        return c.getString(id);
    }

    private List<String> ids() {
        List<String> out = new ArrayList<>();
        for (Sources.Entry e : Sources.list(c)) out.add(e.id);
        return out;
    }

    private static File out() {
        String dir = System.getProperty("preview.out", "");
        if (dir.isEmpty()) return null;
        File f = new File(dir);
        return f.isDirectory() || f.mkdirs() ? f : null;
    }

    private static void draw(View root, String name, int w, int h) throws Exception {
        File dir = out();
        if (dir == null) return;
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        b.eraseColor(Ui.GROUND);
        root.draw(new Canvas(b));
        try (FileOutputStream o = new FileOutputStream(new File(dir, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }

    /** The page drawn with this view near the top (the playlists sit below the page's first choices). */
    private static void shot(Activity a, View near, String name) throws Exception {
        if (out() == null) return;
        View decor = a.getWindow().getDecorView();
        draw(decor, name, 1080, 2340);
        ScrollView scroll = (ScrollView) ((ViewGroup) ((ViewGroup) root(a)).getChildAt(0)).getChildAt(0);
        int y = 0;
        for (View v = near; v != null && v != scroll; v = (View) v.getParent()) y += v.getTop();
        scroll.scrollTo(0, Math.max(0, y - 420));
        draw(decor, name, 1080, 2340);
    }

    /** Three playlists as a family might have them, all at the made-up provider (nothing here leaves this machine). */
    private Sources.Entry[] family() {
        Sources.Entry a = Sources.put(c, null, "Harbour TV", xtream(USER, PASS));
        Sources.Entry b = Sources.put(c, null, "Riverside", xtream("riverside4", "an0ther-Pass"));
        Sources.Entry m = Sources.put(c, null, "Weekend lists", new Source(Source.M3U,
                http.base() + "/get.php?username=weekend&password=made-up&type=m3u_plus", "", "", "", ""));
        // All three answer, so the page's own first read finds nothing wrong.
        serve(USER, PASS, 1, 4);
        serve("riverside4", "an0ther-Pass", 1, 3);
        http.put("/get.php?username=weekend&password=made-up&type=m3u_plus", b("#EXTM3U\n#EXTINF:-1 tvg-id=\"weekend1.uk\" "
                + "group-title=\"Films\",Weekend 1\nhttp://stream.invalid/weekend1.ts\n"), "audio/x-mpegurl", true);
        Sources.Entry[] f = {a, b, m};
        states(f);
        return f;
    }

    /** How their last refreshes went: one fine, one whose login is refused, one that didn't answer. */
    private void states(Sources.Entry[] f) {
        PlaylistStatus.clear(c);
        PlaylistStatus.note(c, f[0].id, PlaylistStatus.read("Active", now + 200 * DAY), now - 3_600_000L, now - 3_600_000L);
        PlaylistStatus.note(c, f[1].id, PlaylistStatus.failed(PlaylistStatus.NONE, 200, 0, "", 0), now - 2 * DAY, now - 1_800_000L);
        PlaylistStatus.note(c, f[2].id, PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now - DAY, now - 600_000L);
    }

    /**
     * The page up and quiet: opening it reads the playlists once (as the app does with nothing kept yet), which ends
     * before a test sets how the refreshes went.
     */
    private FragmentActivity quietPage() throws Exception {
        FragmentActivity a = page();
        Library lib = Library.get(c);
        idle(8);
        waitFor("the page's own read", () -> !lib.busy());
        idle(8);
        waitFor("the page's own read", () -> !lib.busy());
        http.resetCounts();
        return a;
    }

    /** The page told that the statuses changed, as a refresh tells it. */
    private static void told() throws InterruptedException {
        PlaylistStatus.changed();
        idle(4);
    }

    @Test public void theSameLoginIsItsAddressAndAccountNotItsName() {
        Source one = new Source(Source.XTREAM, "", "", "http://tv.example.invalid:8080", USER, PASS);
        assertTrue(LiveTvSettings.sameLogin(one, new Source(Source.XTREAM, "", "", "http://tv.example.invalid:8080", USER, PASS)));
        assertFalse(LiveTvSettings.sameLogin(one, new Source(Source.XTREAM, "", "", "http://tv.example.invalid:8080", USER, WRONG)));
        assertFalse(LiveTvSettings.sameLogin(one, new Source(Source.XTREAM, "", "", "http://tv.example.invalid:8080", NEXT, PASS)));
        assertFalse(LiveTvSettings.sameLogin(one, new Source(Source.XTREAM, "", "", "http://other.example.invalid", USER, PASS)));
        Source list = new Source(Source.M3U, "http://lists.example.invalid/a.m3u", "", "", "", "");
        assertTrue(LiveTvSettings.sameLogin(list, new Source(Source.M3U, "http://lists.example.invalid/a.m3u", "", "", "", "")));
        assertFalse(LiveTvSettings.sameLogin(list, new Source(Source.M3U, "http://lists.example.invalid/a.m3u", "http://guide.example.invalid/g.xml", "", "", "")));
    }

    @Test public void aProblemIsToldOnceAndAgainOnlyWhenItChanges() {
        Sources.Entry[] f = family();
        List<PlaylistNotices.Due> due = PlaylistNotices.due(c, now);
        assertEquals(2, due.size());
        assertEquals(f[1].id, due.get(0).id);
        assertEquals("The login for Riverside was refused", due.get(0).title);
        assertTrue(due.get(0).words, due.get(0).words.startsWith("The login for Riverside was refused."));
        assertTrue(due.get(1).words, due.get(1).words.startsWith("Couldn't refresh Weekend lists: the server didn't answer."));
        for (PlaylistNotices.Due d : due) {
            assertFalse(d.words.contains("riverside4") || d.words.contains("an0ther-Pass") || d.words.contains("password="));
            PlaylistStatus.told(c, d.id);
        }
        assertTrue(PlaylistNotices.due(c, now).isEmpty());
        // The same failure at the next refresh: not told again.
        PlaylistStatus.note(c, f[2].id, PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now - DAY, now + 3_600_000L);
        assertTrue(PlaylistNotices.due(c, now + 3_600_000L).isEmpty());
        // It reads again, then its login is refused: a different problem, told.
        PlaylistStatus.note(c, f[2].id, PlaylistStatus.read("", 0), now + 2 * 3_600_000L, now + 2 * 3_600_000L);
        assertTrue(PlaylistNotices.due(c, now + 2 * 3_600_000L).isEmpty());
        PlaylistStatus.note(c, f[2].id, PlaylistStatus.failed(PlaylistStatus.NONE, 403, -1, "", 0), now + 2 * 3_600_000L, now + 3 * 3_600_000L);
        due = PlaylistNotices.due(c, now + 3 * 3_600_000L);
        assertEquals(1, due.size());
        assertEquals("The login for Weekend lists was refused", due.get(0).title);
    }

    @Test public void withTheAppAwayItIsOneNotificationWithoutTheLogin() {
        shadowOf(c).grantPermissions("android.permission.POST_NOTIFICATIONS");
        Sources.Entry[] f = family();
        PlaylistStatus.told(c, f[2].id);
        PlaylistNotices.tell(c, PlaylistNotices.due(c, now));
        NotificationManager m = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        List<Notification> all = shadowOf(m).getAllNotifications();
        assertEquals(1, all.size());
        Notification n = all.get(0);
        assertEquals("The login for Riverside was refused", String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TITLE)));
        String text = String.valueOf(n.extras.getCharSequence(Notification.EXTRA_TEXT));
        assertTrue(text, text.contains("edit it in Settings"));
        assertFalse(text.contains("riverside4") || text.contains("an0ther-Pass") || text.contains("example.invalid"));
        assertEquals(Expiry.CHANNEL, n.getChannelId());
        // Told: neither due nor notified a second time.
        assertTrue(PlaylistNotices.due(c, now).isEmpty());
        PlaylistNotices.tell(c, PlaylistNotices.due(c, now));
        assertEquals(1, shadowOf(m).getAllNotifications().size());
    }

    @Test public void theOrderIsKeptAndEveryListFollowsIt() throws Exception {
        Sources.Entry[] f = family();
        Library lib = Library.get(c);
        assertNull(Sources.arranged(c));
        assertTrue(PlaylistOrderSheet.keep(c, lib, Arrays.asList(f[2].id, f[0].id, f[1].id)));
        assertEquals(Arrays.asList(f[2].id, f[0].id, f[1].id), ids());
        List<String> inUse = new ArrayList<>();
        for (Sources.Entry e : Sources.inUse(c)) inUse.add(e.id);
        assertEquals(Arrays.asList(f[2].id, f[0].id, f[1].id), inUse);
        assertNotNull(Sources.arranged(c));
        assertFalse("every playlist once, or nothing changes", PlaylistOrderSheet.keep(c, lib, Arrays.asList(f[0].id, f[1].id)));
        assertEquals(Arrays.asList(f[2].id, f[0].id, f[1].id), ids());
        // The sheet itself, the playlists by name with a handle each.
        FragmentActivity a = quietPage();
        Dialog sheet = PlaylistOrderSheet.open(a, lib, null);
        sheet.show();
        idle(6);
        View decor = sheet.getWindow().getDecorView();
        assertNotNull(saying(decor, s(R.string.pl_order_title)));
        draw(decor, "phone-05-change-order.png", 1080, 2340);
        assertNotNull(saying(decor, "Weekend lists"));
        sheet.dismiss();
    }

    @Test public void eachCardSaysHowItsRefreshWentAndAProblemOpensItsForm() throws Exception {
        Sources.Entry[] f = family();
        FragmentActivity a = quietPage();
        states(f);
        told();
        View root = root(a);
        TextView fine = root.findViewWithTag("status:" + f[0].id);
        TextView refused = root.findViewWithTag("status:" + f[1].id);
        TextView silent = root.findViewWithTag("status:" + f[2].id);
        assertTrue(String.valueOf(fine.getText()), fine.getText().toString().startsWith("Refreshed "));
        assertTrue(String.valueOf(refused.getText()), refused.getText().toString().contains("refused"));
        assertTrue(String.valueOf(silent.getText()), silent.getText().toString().startsWith("Couldn't refresh"));
        assertFalse(fine.hasOnClickListeners());
        assertNotNull(saying(root, s(R.string.pl_order)));
        shot(a, fine, "phone-01-playlists-status.png");

        // A tap on the problem opens that playlist to be changed: its password as dots until asked for.
        assertTrue(refused.performClick());
        idle(2);
        assertNotNull(saying(root, c.getString(R.string.live_edit_title, "Riverside")));
        EditText pass = field(root, s(R.string.live_pass));
        assertEquals("an0ther-Pass", pass.getText().toString());
        assertTrue(pass.getTransformationMethod() instanceof PasswordTransformationMethod);
        assertNotNull(saying(root, s(R.string.pl_same_playlist)));
        TextView reveal = saying(root, s(R.string.pl_show_password));
        shot(a, saying(root, c.getString(R.string.live_edit_title, "Riverside")), "phone-02-edit-password-hidden.png");
        assertTrue(reveal.performClick());
        assertNull(pass.getTransformationMethod());
        assertEquals(s(R.string.pl_hide_password), reveal.getText().toString());
        shot(a, saying(root, c.getString(R.string.live_edit_title, "Riverside")), "phone-03-edit-password-shown.png");
        // Cancel takes the login out of the fields.
        assertTrue(saying(root, s(R.string.live_cancel)).performClick());
        assertEquals("", pass.getText().toString());
    }

    @Test public void anAddressWithALoginInItStartsAsDots() throws Exception {
        Sources.Entry[] f = family();
        Sources.Entry plain = Sources.put(c, null, "Free lists", new Source(Source.M3U, http.base() + "/free.m3u", "", "", "", ""));
        FragmentActivity a = quietPage();
        states(f);
        told();
        View root = root(a);
        TextView silent = root.findViewWithTag("status:" + f[2].id);
        assertTrue(silent.performClick());
        idle(2);
        EditText url = field(root, s(R.string.live_m3u_url));
        assertTrue(url.getTransformationMethod() instanceof PasswordTransformationMethod);
        TextView reveal = saying(root, s(R.string.pl_show_address));
        assertNotNull(reveal);
        shot(a, saying(root, c.getString(R.string.live_edit_title, "Weekend lists")), "phone-04-edit-m3u-address-hidden.png");
        assertTrue(reveal.performClick());
        assertNull(url.getTransformationMethod());
        assertTrue(saying(root, s(R.string.live_cancel)).performClick());
        assertNotNull(plain);
    }

    @Test public void aNameAloneIsKeptAtOnceWithNothingAsked() throws Exception {
        Sources.Entry[] f = family();
        FragmentActivity a = quietPage();
        states(f);
        told();
        View root = root(a);
        assertTrue(((TextView) root.findViewWithTag("status:" + f[1].id)).performClick());
        idle(2);
        EditText name = field(root, s(R.string.live_name));
        name.setText("");
        assertTrue(saying(root, s(R.string.live_test_save)).performClick());
        assertNotNull("a name is asked for", saying(root, s(R.string.pl_name_first)));
        assertEquals("Riverside", Sources.get(c, f[1].id).name);
        name.setText("Riverside sport");
        assertTrue(saying(root, s(R.string.live_test_save)).performClick());
        idle(2);
        Sources.Entry kept = Sources.get(c, f[1].id);
        assertEquals("Riverside sport", kept.name);
        assertEquals("riverside4", kept.source.user);
        assertEquals(3, Sources.list(c).size());
        assertEquals("nothing asked of any server", 0, http.requests.get());
        // Its status is its own still.
        assertTrue(PlaylistStatus.kept(c, f[1].id).troubled());
    }

    @Test public void aRefusedLoginChangesNothingUnlessTheFamilyKeepsItAnyway() throws Exception {
        serve(USER, PASS, 1, 4);
        serve(USER, WRONG, 0, 0);
        Sources.Entry e = Sources.put(c, null, "Harbour TV", xtream(USER, PASS));
        Sources.put(c, null, "Free lists", new Source(Source.M3U, http.base() + "/free.m3u", "", "", "", ""));
        Picks.toggle(c, "x:501");
        FragmentActivity a = quietPage();
        PlaylistStatus.note(c, e.id, PlaylistStatus.failed(PlaylistStatus.NO_ANSWER, 0, -1, "", 0), now - DAY, now - 600_000L);
        told();
        View root = root(a);
        assertTrue(((TextView) root.findViewWithTag("status:" + e.id)).performClick());
        idle(2);
        EditText pass = field(root, s(R.string.live_pass));
        pass.setText(WRONG);
        assertTrue(saying(root, s(R.string.live_test_save)).performClick());
        waitFor("the question", () -> ShadowDialog.getLatestDialog() instanceof AlertDialog && ShadowDialog.getLatestDialog().isShowing());
        AlertDialog ask = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals("nothing changed yet", PASS, Sources.get(c, e.id).source.pass);
        idle(4);
        draw(ask.getWindow().getDecorView(), "phone-06-login-refused-question.png", 1080, 900);
        shot(a, saying(root, c.getString(R.string.live_edit_title, "Harbour TV")), "phone-07-edit-login-refused.png");
        // Keep it as it was: the old login stays.
        ask.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        idle(2);
        assertEquals(PASS, Sources.get(c, e.id).source.pass);
        // Asked again and kept as typed: the same playlist with the new password, and not told about it afterwards.
        assertTrue(saying(root, s(R.string.live_test_save)).performClick());
        waitFor("the question again", () -> ShadowDialog.getLatestDialog() != ask && ShadowDialog.getLatestDialog() instanceof AlertDialog
                && ShadowDialog.getLatestDialog().isShowing());
        ((AlertDialog) ShadowDialog.getLatestDialog()).getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        idle(4);
        Sources.Entry kept = Sources.get(c, e.id);
        assertEquals(WRONG, kept.source.pass);
        assertEquals(e.id, kept.id);
        assertEquals(2, Sources.list(c).size());
        assertEquals(PlaylistStatus.REFUSED, PlaylistStatus.kept(c, e.id).state);
        assertFalse(PlaylistStatus.tell(PlaylistStatus.kept(c, e.id)));
        assertTrue("its favourites are its own still", Picks.isFavourite(c, "x:501"));
        idle(20);
    }

    @Test public void aLoginThatWorksIsKeptUnderTheSameIdWithItsFavourites() throws Exception {
        serve(USER, PASS, 1, 4);
        serve(NEXT, PASS, 1, 6);
        Sources.Entry e = Sources.put(c, null, "Harbour TV", xtream(USER, PASS));
        Library lib = Library.get(c);
        boolean[] done = {false};
        lib.refreshNow((n, error) -> done[0] = true);
        waitFor("the first read", () -> done[0]);
        assertEquals(4, lib.count());
        assertNotNull(lib.byKey("x:502"));
        Picks.toggle(c, "x:502");

        String[] said = {null};
        boolean[] tried = {false};
        lib.test(e.id, "Harbour TV", xtream(NEXT, PASS), (n, error, end) -> {
            said[0] = error;
            tried[0] = true;
        });
        waitFor("the new login tried", () -> tried[0]);
        assertNull(said[0], said[0]);
        Sources.Entry kept = Sources.get(c, e.id);
        assertEquals("the playlist it was", 1, Sources.list(c).size());
        assertEquals(NEXT, kept.source.user);
        assertEquals(Arrays.asList(Sources.syncKey(xtream(USER, PASS))), kept.was);
        waitFor("its channels read with the new login", () -> lib.count() == 6);
        assertNotNull("the same channel under the same key", lib.byKey("x:502"));
        assertTrue(Picks.isFavourite(c, "x:502"));
        assertEquals(PlaylistStatus.OK, PlaylistStatus.kept(c, e.id).state);
    }

    @Test public void theNoticeInTheAppHasEditOnIt() throws Exception {
        Sources.Entry[] f = family();
        FragmentActivity a = quietPage();
        set(PlaylistNotices.class, "front", a);
        states(f);
        PlaylistStatus.told(c, f[2].id);
        // As a refresh ends: the page draws its cards again, and what is due is told (here at once, were it not already).
        told();
        idle(10);
        PlaylistNotices.tell(c, PlaylistNotices.due(c, now));
        idle(30);
        View root = root(a);
        assertNotNull(saying(a.getWindow().getDecorView(), s(R.string.live_edit)));
        assertTrue("told", PlaylistNotices.due(c, now).isEmpty());
        if (out() != null) draw(a.getWindow().getDecorView(), "phone-08-notice-login-refused.png", 1080, 2340);
        assertNotNull(root);
    }
}
