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
        assertEquals("never a player's photo", "", tennisPanel.homeCrest);
        assertTrue(got.get(3).solo());
        assertEquals("Harbour Grand Prix", got.get(3).title());
    }

    @Test public void everyPanelShowsTheCrestsNeverAPlayersPhoto() {
        long now = System.currentTimeMillis();
        // Football: each club's crest.
        Game g = game("9", now + HOUR, Game.PRE);
        g.homeLogo = "http://crests.example/harbour.png";
        g.awayLogo = "http://crests.example/riverside.png";
        ComingUp.Panel p = ComingUpPhone.game(g, "Northgate Sports 1");
        assertEquals("http://crests.example/harbour.png", p.homeCrest);
        assertEquals("http://crests.example/riverside.png", p.awayCrest);
        // A fight: no crests and no photos (its competition's logo, else its mark).
        SportBoard b = new SportBoard();
        b.id = "f1";
        b.a.name = "Rex Red";
        b.a.photoUrl = "https://a.espncdn.com/i/headshots/mma/players/full/31.png";
        b.b.name = "Bo Blue";
        ComingUp.Panel f = ComingUpPhone.board(ComingUp.FIGHT, "Fight Night", b, "Northgate Sports 2");
        assertEquals("", f.homeCrest);
        assertEquals("", f.awayCrest);
        // The NFL: each team's logo.
        MoreSports.Match m = new MoreSports.Match();
        m.id = "5";
        m.homeLogo = "https://a.espncdn.com/i/teamlogos/nfl/500/gul.png";
        m.awayLogo = "https://a.espncdn.com/i/teamlogos/nfl/500/owl.png";
        ComingUp.Panel n = ComingUpPhone.match("nfl", m);
        assertEquals(m.homeLogo, n.homeCrest);
        assertEquals(m.awayLogo, n.awayCrest);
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
