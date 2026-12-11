package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicFetch;
import com.gathin.broadcast.PicFinder;
import com.gathin.broadcast.PicKeywords;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.prefs.PicturePrefs;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Change picture's Search by keywords on the TV (PictureScreen): its line first, the programme's keywords in it, OK opening
 * the on-screen keyboard with them, Done listing what they found to choose as any other picture (kept for the programme
 * or the show); and the keyword search in Settings › Programme pictures' order. Every page made up (PicFetch.fake).
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PictureKeywordsTest {
    private org.robolectric.android.controller.ActivityController<TvActivity> ctl;
    private TvActivity tv;
    private final Map<String, String> pages = new HashMap<>();
    private final Channel two = new Channel("g:9", "BBC Two HD", "UK| Entertainment", "", "http://provider.invalid/9.ts", "", null, null, 102);
    private Guide.Schedule ski;

    @Before public void setUp() throws Exception {
        PicFetch.fake = pages;
        PicFetch.fakeMissing = new HashSet<>();
        JSONArray a = new JSONArray()
                .put(new JSONObject().put("show", new JSONObject().put("name", "Sunday Brunch")
                        .put("image", new JSONObject().put("original", "https://img.invalid/maze/brunch.jpg"))))
                .put(new JSONObject().put("show", new JSONObject().put("name", "Ski Sunday")
                        .put("image", new JSONObject().put("original", "https://img.invalid/maze/ski.jpg"))));
        pages.put(String.format(PicKeywords.TVMAZE_SEARCH, "Ski+Sunday"), a.toString());
        long t = System.currentTimeMillis() - System.currentTimeMillis() % 3600_000L + 3 * 3600_000L;
        ski = MadeUpGuide.titled(new long[]{t}, new long[]{t + 3600_000L}, new String[]{"Ski Sunday Special"});
        Exec.inline = true;
        ctl = Robolectric.buildActivity(TvActivity.class).setup();
        tv = ctl.get();
        idle();
        PicturePrefs.forgetForTests();
        ProgrammePictures.newSessionForTests(tv);
    }

    @After public void tearDown() {
        if (tv != null) {
            PicturePrefs.choices(tv).clear();
            PicturePrefs.save(tv);
            PicturePrefs.forgetForTests();
            ProgrammePictures.newSessionForTests(tv);
        }
        if (ctl != null) ctl.pause().stop().destroy();
        Exec.inline = false;
        PicFetch.fake = null;
        PicFetch.fakeMissing = null;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void searchByKeywordsListsWhatTheyFindToChoose() {
        PictureScreen p = new PictureScreen(tv, two, ski, 0);
        tv.push(p);
        idle();
        // Its line first, the programme's keywords in it (its title tidied), the remote past it on the first picture.
        assertEquals(PictureScreen.SEARCH, p.source(0));
        assertEquals("Ski Sunday", p.keywords());
        assertNull(p.searched());
        // OK on it: the keyboard with the keywords, to change or keep.
        p.focusAt(0);
        p.ok();
        idle();
        assertTrue(tv.top() instanceof RenameScreen);
        ((RenameScreen) tv.top()).typeAndDone("Ski Sunday");
        idle();
        assertTrue(tv.top() == p);
        List<PicFinder.Candidate> found = p.searched();
        assertNotNull(found);
        assertEquals(1, found.size());
        assertEquals("https://img.invalid/maze/ski.jpg", found.get(0).url);
        assertEquals(PicChoice.KEYWORDS, found.get(0).source);
        // Listed under it, the remote on it: OK asks where, as any picture.
        assertEquals(1, p.focus());
        assertEquals("https://img.invalid/maze/ski.jpg", p.url(1));
        p.ok();
        assertEquals(PictureScreen.WHERE, p.step());
        p.keep(PicChoice.EVERY_TIME);
        idle();
        PicChoice.Chosen c = PicturePrefs.choices(tv).of(two.name, ski.start[0], ski.title[0]);
        assertNotNull(c);
        assertEquals("https://img.invalid/maze/ski.jpg", c.url);
        assertEquals(PicChoice.KEYWORDS, c.source);
        assertTrue(ProgrammePictures.chosen(tv, two, ski, 0));
    }

    @Test public void wordsThatFindNothingSaySo() {
        PictureScreen p = new PictureScreen(tv, two, ski, 0);
        tv.push(p);
        idle();
        p.search("Snooker on Mars");
        idle();
        assertTrue(p.searched().isEmpty());
        assertEquals("Snooker on Mars", p.keywords());
        assertEquals(0, p.focus());
    }

    @Test public void theKeywordSearchHasItsPlaceInSettings() {
        List<String> names = new ArrayList<>();
        for (RowList.Row r : PictureSettings.of(null, tv).rows(PictureSettings.PAGE)) {
            if (r.tag instanceof String && ((String) r.tag).startsWith("order:")) names.add(r.title);
        }
        int title = -1, keywords = -1, generic = -1;
        for (int k = 0; k < names.size(); k++) {
            if (names.get(k).endsWith("The title search")) title = k;
            if (names.get(k).endsWith("The keyword search")) keywords = k;
            if (names.get(k).endsWith("The generic picture")) generic = k;
        }
        assertEquals(title + 1, keywords);
        assertEquals(keywords + 1, generic);
        assertEquals("Found by its keywords", PictureScreen.about(PicChoice.KEYWORDS));
    }
}
