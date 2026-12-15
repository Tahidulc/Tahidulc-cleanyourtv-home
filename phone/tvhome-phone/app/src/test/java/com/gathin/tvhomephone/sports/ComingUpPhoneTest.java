package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.SportBoard;
import com.gathin.tvhomephone.SyncStore;

import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Coming up on the phone (ComingUpPhone): only what is on one of the family's channels (the playlist's), every sport
 * Sports reads, live first then the soonest; a tap's reminder is the synced one a game's page sets (the row and the
 * pop-up read the same). Made-up clubs, players and channels.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ComingUpPhoneTest {
    private static final long MIN = 60_000L, HOUR = 60 * MIN;

    @After public void clear() {
        RuntimeEnvironment.getApplication().getSharedPreferences("sync_store", Context.MODE_PRIVATE).edit().clear().commit();
    }

    /** The family's playlist: only these channels, one with a logo. */
    private static final ComingUpPhone.Mine MINE = new ComingUpPhone.Mine() {
        @Override public boolean has(String channel) {
            return Arrays.asList("Northgate Sports 1", "Northgate Sports 2", "Harbour Motors").contains(channel);
        }

        @Override public String logo(String channel) {
            return "Northgate Sports 1".equals(channel) ? "http://logos.example/ng1.png" : "";
        }
    };

    private static Game game(String id, long kickoff, int state) {
        Game g = new Game();
        g.id = id;
        g.slug = "eng.1";
        g.leagueName = "Premier League";
        g.homeName = "Harbour Town";
        g.awayName = "Riverside";
        g.kickoff = kickoff;
        g.state = state;
        return g;
    }

    @Test public void onlyOnTheFamilysChannelsEverySportLiveFirst() {
        long now = System.currentTimeMillis();
        Map<String, List<Game>> today = new LinkedHashMap<>();
        Game later = game("1", now + 4 * HOUR, Game.PRE), live = game("2", now - 20 * MIN, Game.LIVE), elsewhere = game("3", now + HOUR, Game.PRE),
                none = game("4", now + HOUR, Game.PRE);
        today.put("eng.1", Arrays.asList(later, live, elsewhere, none));
        Map<String, String> channels = new HashMap<>();
        channels.put("1", "Northgate Sports 1");
        channels.put("2", "Northgate Sports 2");
        channels.put("3", "Kestrel Channel");
        Map<String, Object> kept = new HashMap<>();
        kept.put("football", new Object[]{today, channels, Collections.emptySet(), true, null, null});
        Map<LocalDate, List<Object[]>> days = new LinkedHashMap<>();
        days.put(LocalDate.now().plusDays(2), Collections.singletonList(new Object[]{game("5", now + 48 * HOUR, Game.PRE), "Northgate Sports 2"}));
        kept.put("coming", new Object[]{days, Collections.emptySet()});
        F1.Weekend w = new F1.Weekend();
        w.name = "Harbour Grand Prix";
        w.race = now + 26 * HOUR;
        kept.put("f1", new Object[]{w, new ArrayList<>(), "Harbour Motors"});
        SportBoard b = new SportBoard();
        b.id = "t1";
        b.start = now + 2 * HOUR;
        b.a.name = "Ada Brook";
        b.b.name = "Cleo Marsh";
        b.a.photoUrl = "http://photos.example/brook.png";
        List<Object[]> tennis = new ArrayList<>();
        tennis.add(new Object[]{"WTA", Collections.singletonList(b), "Northgate Sports 1"});
        kept.put("tennis", tennis);

        List<ComingUp.Panel> got = ComingUpPhone.from(kept, MINE, now);
        List<String> keys = new ArrayList<>();
        for (ComingUp.Panel p : got) keys.add(p.key);
        assertEquals(Arrays.asList("game:2", "game:tennis:t1", "game:1", "game:f1:" + w.race / MIN, "game:5"), keys);
        ComingUp.Panel tennisPanel = got.get(1);
        assertEquals("http://logos.example/ng1.png", tennisPanel.channelLogo);
        assertEquals("http://photos.example/brook.png", tennisPanel.homePhoto);
        assertTrue(got.get(3).solo());
        assertEquals("Harbour Grand Prix", got.get(3).title());
    }

    @Test public void everyPanelSaysWhoseRealPhotoToLookFor() {
        long now = System.currentTimeMillis();
        // Football: no more kit silhouettes alone: each club's ESPN roster, its best-known player's photo.
        Game g = game("9", now + HOUR, Game.PRE);
        g.homeId = "901";
        g.awayId = "902";
        ComingUp.Panel p = ComingUpPhone.game(g, "Northgate Sports 1");
        assertEquals("soccer/eng.1", p.espnLeague);
        assertEquals("901", p.homeTeam);
        assertEquals("902", p.awayTeam);
        // A fight: each fighter's own photo, his ESPN id and name.
        SportBoard b = new SportBoard();
        b.id = "f1";
        b.a.name = "Rex Red";
        b.a.athleteId = "31";
        b.a.photoUrl = "https://a.espncdn.com/i/headshots/mma/players/full/31.png";
        b.b.name = "Bo Blue";
        b.b.athleteId = "32";
        ComingUp.Panel f = ComingUpPhone.board(ComingUp.FIGHT, "Fight Night", b, "Northgate Sports 2");
        assertEquals("Rex Red", f.homeWho);
        assertEquals("31", f.homeAthlete);
        assertEquals("32", f.awayAthlete);
        // The NFL: each team's roster by its code.
        MoreSports.Match m = new MoreSports.Match();
        m.id = "5";
        m.homeLogo = "https://a.espncdn.com/i/teamlogos/nfl/500/gul.png";
        m.awayLogo = "https://a.espncdn.com/i/teamlogos/nfl/500/owl.png";
        ComingUp.Panel n = ComingUpPhone.match("nfl", m);
        assertEquals("football/nfl", n.espnLeague);
        assertEquals("gul", n.homeTeam);
        assertEquals("owl", n.awayTeam);
        // A race: its two leading drivers.
        ComingUp.Panel race = new ComingUp.Panel();
        F1.Standing lead = new F1.Standing(), second = new F1.Standing();
        lead.name = "Lead Driver";
        lead.headshot = "https://a.espncdn.com/i/headshots/rpm/players/full/1.png";
        second.name = "Second Driver";
        ComingUpPhone.drivers(race, Arrays.asList(lead, second));
        assertEquals("Lead Driver", race.homeWho);
        assertEquals("Second Driver", race.awayWho);
        assertTrue(race.homeOwn.contains(lead.headshot));
    }

    @Test public void theRowAndThePopUpShareTheReminder() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        long now = System.currentTimeMillis();
        ComingUp.Panel inRow = ComingUpPhone.game(game("77", now + 3 * HOUR, Game.PRE), "Northgate Sports 1");
        ComingUp.Panel inPopUp = ComingUpPhone.game(game("77", now + 3 * HOUR, Game.PRE), "Northgate Sports 1");
        assertFalse(ComingUpPhone.isSet(c, inPopUp));
        assertTrue(ComingUpPhone.toggle(c, inRow));
        assertTrue(ComingUpPhone.isSet(c, inPopUp));
        // The same item a game's page sets (SYNC.md "reminder"): synced to the family's other devices.
        JSONObject r = SyncStore.get(c, "reminder", "game:77");
        assertEquals("game", r.optString("kind"));
        assertEquals("77", r.optString("id"));
        assertEquals("eng.1", r.optString("slug"));
        assertEquals("Northgate Sports 1", r.optString("channel"));
        assertEquals(inRow.start, r.optLong("at"));
        assertFalse(ComingUpPhone.toggle(c, inPopUp));
        assertFalse(ComingUpPhone.isSet(c, inRow));
    }
}
