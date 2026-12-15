package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The line-ups' photos in the TV launcher's order (LineupSources, the same code in all three apps), without a network:
 * the Premier League's own photo this season when it loads, else TheSportsDB's cut-out (as kept), else the league's last
 * season's; the picture else ESPN's headshot; the flag from TheSportsDB's nationality; every player of both line-ups,
 * home and away in turn, put on him as a whole cut-out. Made-up players and clubs; the pictures a stand-in.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LineupSourcesOrderTest {
    private Context c;
    private final Set<String> loads = new HashSet<>();
    private final List<String> asked = Collections.synchronizedList(new ArrayList<>());
    private final Bitmap pic = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888);
    /** A stand-in for each app's own picture cache: only the addresses in loads have a picture. */
    private final LineupSources.Loader load = (ctx, url, px) -> {
        asked.add(url);
        return loads.contains(url) ? pic : null;
    };

    private static final String PL = "https://resources.premierleague.com/premierleague25/photos/players/110x140/";
    private static final String OLD = "https://resources.premierleague.com/premierleague/photos/players/250x250/p";

    @Before public void setUp() throws Exception {
        c = RuntimeEnvironment.getApplication();
        // the league's list as read today (kept as its file), and TheSportsDB's answers as kept
        try (FileOutputStream o = new FileOutputStream(new File(c.getCacheDir(), "premier_league_players.tsv"))) {
            o.write(("2001\tWhitebrook\tTomas\tOkoro\tOkoro\n2002\tWhitebrook\tAde\tLindqvist\tLindqvist\n").getBytes("UTF-8"));
        }
        c.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE).edit()
                .putString("Ade Lindqvist", "https://sdb/lindqvist.png/medium\tSweden")
                .putString("Kai Nakamura", "https://sdb/nakamura.png/medium\tJapan")
                .putString("Remy Ferreira", "\t")
                .putString("Eli Brennan", "\tIreland")
                .commit();
    }

    @After public void tearDown() {
        new File(c.getCacheDir(), "premier_league_players.tsv").delete();
        c.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE).edit().clear().commit();
        c.getSharedPreferences("espn_nations", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @Test public void theLeaguesOwnFirstThenTheCutOutThenLastSeasons() {
        // his league photo loads: it, and nothing else asked
        loads.add(PL + "2001.png");
        LineupSources.Cutout a = LineupSources.find(c, "Tomas Okoro", "Whitebrook", 0, load);
        assertEquals(PL + "2001.png", a.url);
        // his league photo does not load (just signed): TheSportsDB's cut-out, with his nationality
        LineupSources.Cutout b = LineupSources.find(c, "Ade Lindqvist", "Whitebrook", 0, load);
        assertEquals("https://sdb/lindqvist.png/medium", b.url);
        assertEquals("Sweden", b.nation);
        // not a league player: the cut-out
        assertEquals("https://sdb/nakamura.png/medium", LineupSources.find(c, "Kai Nakamura", "Riverside", 0, load).url);
        // no cut-out and none this season, last season's photo when it loads
        loads.add(OLD + "2002.png");
        c.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE).edit().putString("Ade Lindqvist", "\t").commit();
        assertEquals(OLD + "2002.png", LineupSources.find(c, "Ade Lindqvist", "Whitebrook", 0, load).url);
        // none anywhere
        assertEquals("", LineupSources.find(c, "Remy Ferreira", "Riverside", 0, load).url);
    }

    @Test public void thePictureElseEspnsHeadshotAndTheFlag() {
        LineupSources.Cutout cut = LineupSources.find(c, "Kai Nakamura", "Riverside", 0, load);
        loads.add("https://espn/kai.png");
        // the cut-out does not load: ESPN's headshot
        assertSame(pic, LineupSources.picture(c, cut, "https://espn/kai.png", load));
        assertTrue(asked.indexOf("https://sdb/nakamura.png/medium") < asked.indexOf("https://espn/kai.png"));
        loads.add("https://sdb/nakamura.png/medium");
        asked.clear();
        assertSame(pic, LineupSources.picture(c, cut, "https://espn/kai.png", load));
        assertEquals(Collections.singletonList("https://sdb/nakamura.png/medium"), asked);
        // the flag of his nationality
        loads.add("https://flagcdn.com/w80/jp.png");
        assertSame(pic, LineupSources.flag(c, cut, "eng.1", null, load));
        assertNull(LineupSources.flag(c, LineupSources.find(c, "Remy Ferreira", "Riverside", 0, load), "eng.1", null, load));
    }

    @Test public void everyPlayerOfBothLineUpsGetsHisAsAWholeCutOut() {
        LineupsBar.Data d = LineupsBarTest.data();
        d.home.name = "Whitebrook";
        // made-up names the keeps above know
        d.home.lines.get(0).get(0).fullName = "Tomas Okoro";
        d.away.lines.get(0).get(0).fullName = "Kai Nakamura";
        loads.add(PL + "2001.png");
        loads.add("https://sdb/nakamura.png/medium");
        loads.add("https://flagcdn.com/w80/jp.png");
        List<LineupSources.Job> jobs = LineupSources.jobs(d, "eng.1");
        assertEquals(22, jobs.size());
        assertEquals("Whitebrook", jobs.get(0).club);
        assertEquals("Tomas Okoro", jobs.get(0).fullName);
        // the rest kept as having none (no network here): no cut-out, no nationality at ESPN
        android.content.SharedPreferences.Editor cut = c.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE).edit();
        android.content.SharedPreferences.Editor nat = c.getSharedPreferences("espn_nations", Context.MODE_PRIVATE).edit();
        android.content.SharedPreferences kept = c.getSharedPreferences("player_cutouts4", Context.MODE_PRIVATE);
        for (LineupSources.Job j : jobs) {
            if (kept.getString(j.fullName, null) == null) cut.putString(j.fullName, "\t");
            if (j.athleteId != null && !j.athleteId.isEmpty()) nat.putString(j.athleteId, "\t");
        }
        cut.commit();
        nat.commit();
        LineupSources.fill(c, jobs, load);
        LineupsBar.Player home = d.home.lines.get(0).get(0), away = d.away.lines.get(0).get(0);
        assertSame(pic, home.photo);
        assertTrue(home.cutout);
        assertSame(pic, away.photo);
        assertSame(pic, away.flag);
        // drawn as the launcher's: a whole cut-out, not a tile, with his flag
        LineupsCard.Data card = LineupsCard.from(d, null, 0L);
        LineupsCard.Player p = card.away.players.get(0);
        assertSame(pic, p.photoNow());
        assertSame(pic, p.flag);
        assertTrue(!p.tile);
    }
}
