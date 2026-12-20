package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.PicChoice;
import com.gathin.broadcast.PicSources;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Guide;
import com.gathin.homefieldtv.engine.MadeUpGuide;
import com.gathin.homefieldtv.engine.SkyGuide;
import com.gathin.homefieldtv.prefs.PicturePrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Homefield TV's programme pictures the same on every version of a channel (Sky Sports Main Event UHD and HD one key, one
 * picture), and the family's own: a picture chosen by hand shown before the automatic one on every version, for this
 * programme or every time the show is on (any channel), until reset; a changed preference letting go of what was found.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class ChosenPicturesTest {
    private Context app;
    private final Channel uhd = new Channel("g:1", "Sky Sports Main Event UHD", "UK| Sports", "", "http://provider.invalid/1.ts", "", null, null, 401);
    private final Channel hd = new Channel("g:2", "Sky Sports Main Event HD", "UK| Sports", "", "http://provider.invalid/2.ts", "", null, null, 402);
    private final Channel c4 = new Channel("g:3", "UK: Channel 4 HD", "UK| Entertainment", "", "http://provider.invalid/3.ts", "", null, null, 104);
    private final Channel more4 = new Channel("g:4", "More4", "UK| Entertainment", "", "http://provider.invalid/4.ts", "", null, null, 118);
    private long t;
    private Guide.Schedule game, show, showLater;
    private final String auto = PicSources.chain("https://img.invalid/sky/arsenal-chelsea.jpg", PicSources.genre(PicSources.SPORT));
    private final String autoShow = PicSources.chain("https://img.invalid/epg/gogglebox.jpg", PicSources.genre(PicSources.NEWS));

    @Before public void setUp() throws Exception {
        app = RuntimeEnvironment.getApplication();
        t = System.currentTimeMillis() - System.currentTimeMillis() % 3600_000L;
        game = MadeUpGuide.titled(new long[]{t}, new long[]{t + 7200_000L}, new String[]{"Live: Arsenal v Chelsea"});
        show = MadeUpGuide.titled(new long[]{t}, new long[]{t + 3600_000L}, new String[]{"Gogglebox"});
        showLater = MadeUpGuide.titled(new long[]{t + 3 * 3600_000L}, new long[]{t + 4 * 3600_000L}, new String[]{"Gogglebox"});
        //noinspection ResultOfMethodCallIgnored
        new File(new File(app.getFilesDir(), "live"), "picture-choices.tsv").delete();
        PicturePrefs.forgetForTests();
        ProgrammePictures.newSessionForTests(app);
        // What was found before, kept by the HD version and by Channel 4 (as the last session left them).
        File dir = new File(app.getFilesDir(), "live");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, "pictures.tsv"))) {
            o.write((ProgrammePictures.keptKey(hd, game, 0) + "\t" + auto + "\n" + ProgrammePictures.keptKey(c4, show, 0) + "\t" + autoShow
                    + "\n" + ProgrammePictures.keptKey(more4, showLater, 0) + "\t" + autoShow + "\n").getBytes(StandardCharsets.UTF_8));
        }
        ProgrammePictures.newSessionForTests(app);
    }

    @After public void tearDown() {
        PicturePrefs.choices(app).clear();
        PicturePrefs.save(app);
        PicturePrefs.forgetForTests();
        ProgrammePictures.newSessionForTests(app);
    }

    /** Programme i's picture once its look-up has answered (what was kept, nothing asked of any catalogue). */
    private String shown(Channel ch, Guide.Schedule s) throws Exception {
        String got = ProgrammePictures.get(app, ch, s, 0, null);
        long t0 = System.currentTimeMillis();
        while (got == null && System.currentTimeMillis() - t0 < 10_000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            got = ProgrammePictures.peek(ch, s, 0);
            Thread.sleep(5);
        }
        return got;
    }

    private static String first(String chain) {
        return PicSources.parts(chain).get(0);
    }

    @Test public void theHdAndUhdVersionsAreOneProgrammeWithOnePicture() throws Exception {
        assertEquals(ProgrammePictures.keptKey(hd, game, 0), ProgrammePictures.keptKey(uhd, game, 0));
        assertEquals(auto, shown(uhd, game));
        assertEquals(auto, shown(hd, game));
    }

    @Test public void skysFamilysKeptPicturesAreLookedForAgainOnce() throws Exception {
        // Sky's and TNT Sports' channels are kept under the new way of looking (Sky's first, found by slot): what was kept
        // before under the old one ("|v3") is not shown again, so they are looked for once more.
        Channel tnt = new Channel("g:5", "UK: TNT Sports 1 HD", "UK| Sports", "", "http://provider.invalid/5.ts", "", null, null, 410);
        assertTrue(ProgrammePictures.keptKey(hd, game, 0).endsWith("|v4"));
        assertTrue(ProgrammePictures.keptKey(tnt, game, 0).endsWith("|v4"));
        assertTrue(ProgrammePictures.keptKey(c4, show, 0).endsWith("|v3"));
        String old = ProgrammePictures.keptKey(hd, game, 0).replaceAll("\\|v4$", "|v3");
        File dir = new File(app.getFilesDir(), "live");
        try (FileOutputStream o = new FileOutputStream(new File(dir, "pictures.tsv"))) {
            o.write((old + "\t" + auto + "\n" + ProgrammePictures.keptKey(c4, show, 0) + "\t" + autoShow + "\n").getBytes(StandardCharsets.UTF_8));
        }
        ProgrammePictures.newSessionForTests(app);
        assertEquals(autoShow, shown(c4, show));
        assertNull(ProgrammePictures.peek(hd, game, 0));
    }

    @Test public void aChosenPictureBeatsTheAutomaticOneOnEveryVersion() throws Exception {
        assertEquals(auto, shown(hd, game));
        assertFalse(ProgrammePictures.chosen(app, uhd, game, 0));
        String mine = "https://img.invalid/mine.jpg";
        ProgrammePictures.choose(app, uhd, game, 0, mine, PicChoice.GUIDE, PicChoice.THIS_AIRING);
        assertTrue(ProgrammePictures.chosen(app, hd, game, 0));
        for (Channel v : new Channel[]{uhd, hd}) {
            String got = shown(v, game);
            assertEquals(v.name, mine, first(got));
            // The automatic ones after it, in case it can't be read.
            assertTrue(v.name, PicSources.parts(got).contains(first(auto)));
        }
        // Kept: the next start shows it too.
        PicturePrefs.forgetForTests();
        ProgrammePictures.newSessionForTests(app);
        assertEquals(mine, first(shown(hd, game)));
    }

    @Test public void rapidChangesKeepTheLastPictureAcrossRestart() throws Exception {
        String url = "https://img.invalid/choice-";
        for (int i = 0; i < 40; i++) {
            ProgrammePictures.choose(app, hd, game, 0, url + i + ".jpg", PicChoice.GUIDE, PicChoice.THIS_AIRING);
        }
        PicturePrefs.forgetForTests();
        ProgrammePictures.newSessionForTests(app);
        assertEquals(url + "39.jpg", first(shown(uhd, game)));
        assertFalse(new File(app.getFilesDir(), "live/picture-choices.tsv.tmp").exists());
    }

    @Test public void everyTimeTheShowIsOnAppliesOnOtherChannels() throws Exception {
        String mine = "https://img.invalid/gogglebox-mine.jpg";
        assertEquals(autoShow, shown(more4, showLater));
        ProgrammePictures.choose(app, c4, show, 0, mine, PicChoice.SKY, PicChoice.EVERY_TIME);
        assertEquals(mine, first(shown(c4, show)));
        assertEquals(mine, first(shown(more4, showLater)));
        // A programme of another name keeps its own.
        assertEquals(auto, shown(hd, game));
    }

    @Test public void resetGoesBackToAutomatic() throws Exception {
        ProgrammePictures.choose(app, hd, game, 0, "https://img.invalid/mine.jpg", PicChoice.GUIDE, PicChoice.THIS_AIRING);
        assertEquals("https://img.invalid/mine.jpg", first(shown(uhd, game)));
        assertTrue(ProgrammePictures.reset(app, uhd, game, 0));
        assertFalse(ProgrammePictures.chosen(app, hd, game, 0));
        assertEquals(auto, shown(hd, game));
        assertEquals(auto, shown(uhd, game));
        assertFalse(ProgrammePictures.reset(app, uhd, game, 0));
    }

    @Test public void aChangedPreferenceLetsGoOfWhatWasFound() throws Exception {
        assertEquals(auto, shown(hd, game));
        PicChoice.Prefs p = PicChoice.Prefs.of(PicChoice.GUIDE_FIRST, "");
        ProgrammePictures.prefsChanged(app, p);
        assertEquals(p, PicturePrefs.prefs(app));
        assertEquals(p, SkyGuide.finder(app).prefs());
        // Nothing found before is shown now: looked for again in the new order.
        assertNull(ProgrammePictures.peek(hd, game, 0));
        ProgrammePictures.prefsChanged(app, PicChoice.Prefs.DEFAULT);
    }
}
