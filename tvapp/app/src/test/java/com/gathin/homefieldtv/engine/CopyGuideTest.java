package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;

import com.gathin.homefieldtv.prefs.Categories;
import com.gathin.homefieldtv.prefs.ChannelEdits;
import com.gathin.homefieldtv.sports.Game;
import com.gathin.homefieldtv.sports.Matching;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A later playlist's own copy of a channel ("p1:…", made one with an earlier playlist's) has the guide of the channel it
 * was made one with. Since each playlist keeps its own order (c0feb17), channel up and down step through the playing
 * channel's playlist, its copies included; the guide is kept by the merged channel's key only, so a copy had no
 * programmes and the board found no game on it. Every name made up but the clubs'.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class CopyGuideTest {
    private static final long KO = 1_796_760_000_000L;   // 8 Dec 2026 20:00 UTC
    private static final long NOW = KO + 30 * 60_000L;
    private Context app;

    @Before public void fresh() {
        app = Library.appOf(Library.get(RuntimeEnvironment.getApplication()));
        app.getSharedPreferences("channel_edits", Context.MODE_PRIVATE).edit().clear().commit();
        app.getSharedPreferences("live_groups", Context.MODE_PRIVATE).edit().clear().commit();
        ChannelEdits.forget();
        Categories.forget();
        Exec.inline = true;
    }

    @After public void after() {
        Library.get(app).clear();
        Sources.clear(app);
        fresh();
        Exec.inline = false;
    }

    private static Channel ch(String key, String name, String group, int num) {
        return new Channel(key, name, group, "", "http://provider.invalid/" + key + ".ts", "", null, null, num);
    }

    private static Game united() {
        Game g = new Game();
        g.id = "401915371";
        g.homeName = "Man Utd";
        g.homeFull = "Manchester United";
        g.awayName = "RB Leipzig";
        g.awayFull = "RB Leipzig";
        g.state = Game.LIVE;
        g.kickoff = KO;
        return g;
    }

    /** Riverside (p0) and Hilltop (p1), both with Lantern One; the guide, as refreshGuide keeps it, by Riverside's key. */
    private Library two() {
        Sources.clear(app);
        Sources.put(app, "p0", "Riverside", new Source(Source.M3U, "http://provider.invalid/r.m3u", null, null, null, null));
        Sources.put(app, "p1", "Hilltop", new Source(Source.XTREAM, null, null, "http://other.invalid:8080", "family", "test"));
        List<Channel> list = Arrays.asList(
                ch("r|Lantern One", "Lantern One", "River Main", 0),
                ch("r|Copper Drama", "Copper Drama", "River Main", 0),
                ch("p1:x:1", "Meadow Sport", "Hill Sport", 1),
                ch("p1:x:3", "Lantern One", "Hill Sport", 2),
                ch("p1:x:4", "Acorn Films", "Hill Films", 3));
        Map<String, Guide.Schedule> g = new HashMap<>();
        g.put("r|Lantern One", MadeUpGuide.described(new long[]{KO - 15 * 60_000L}, new long[]{KO + 125 * 60_000L},
                new String[]{"Live UCL: Man United v RB Leipzig"}, new String[]{""}));
        Library lib = Library.get(app);
        lib.useForPreview(list, g);
        return lib;
    }

    @Test public void aCopyHasTheGuideOfTheChannelItWasMadeOneWith() {
        Library lib = two();
        Library.Playlist hill = lib.playlist("p1");
        Channel copy = hill.all.get(1);
        assertEquals("p1:x:3", copy.key);
        assertEquals("r|Lantern One", lib.mergedInto("p1:x:3").key);
        assertSame(lib.schedule("r|Lantern One"), lib.schedule("p1:x:3"));
        assertNotNull(lib.schedule("p1:x:3"));
        // Hilltop's own channels, and Riverside's, are no copies: their guide as before (none here).
        assertNull(lib.mergedInto("p1:x:1"));
        assertNull(lib.mergedInto("r|Copper Drama"));
        assertNull(lib.schedule("p1:x:1"));
        assertNull(lib.schedule("r|Copper Drama"));
        assertNull(lib.schedule(null));
    }

    @Test public void theBoardFindsTheGameOnACopySteppedTo() {
        Library lib = two();
        List<Game> tonight = Collections.singletonList(united());
        // Channel up from Meadow Sport within Hilltop: its own copy of Lantern One, the game in the guide of Riverside's.
        Channel meadow = lib.playlist("p1").all.get(0);
        Channel copy = lib.step(meadow, 1);
        assertEquals("p1:x:3", copy.key);
        assertSame(tonight.get(0), Matching.gameOn(lib, copy, NOW, tonight));
        assertSame(tonight.get(0), Matching.gameOn(lib, lib.byKey("r|Lantern One"), NOW, tonight));
        assertNull(Matching.gameOn(lib, meadow, NOW, tonight));
    }
}
