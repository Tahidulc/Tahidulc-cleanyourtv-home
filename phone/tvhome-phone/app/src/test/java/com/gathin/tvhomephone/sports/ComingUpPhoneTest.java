package com.gathin.tvhomephone.sports;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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
        RuntimeEnvironment.getApplication().getSharedPreferences("score_overlay", Context.MODE_PRIVATE).edit().clear().commit();
        com.gathin.broadcast.ComingUpPhotos.setOn(false);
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

    @Test public void liveUpdateKeepsThePreviouslyMappedChannel() {
        long now = 100000000L;
        Game pre = game("7",now+HOUR,Game.PRE);
        Game live = game("7",now-MIN,Game.LIVE);
        List<ComingUp.Panel> out = new java.util.ArrayList<>();
        ComingUpPhone.football(out, Arrays.asList(new Object[]{pre,"Northgate Sports 1"},
                new Object[]{live,""}),MINE,now);
        assertEquals(1,out.size());
        assertTrue(out.get(0).live);
        assertEquals("Northgate Sports 1",out.get(0).channel);
    }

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

    /**
     * A family's playlist (theirs), what Sky's guide says of the game (onSky: the British channels it has it on; known:
     * read for the day), the Northgate channels British (the competition's), and the playlist's own look (showing).
     */
    private static ComingUpPhone.Mine mine(List<String> theirs, List<String> onSky, boolean known, String[] showing) {
        return new ComingUpPhone.Mine() {
            @Override public boolean has(String channel) {
                return theirs.contains(channel);
            }

            @Override public String logo(String channel) {
                return "Faraway Sports".equals(channel) ? "http://logos.example/far.png" : "";
            }

            @Override public List<String> ukOn(Game g) {
                return onSky;
            }

            @Override public boolean ukKnown(Game g) {
                return known;
            }

            @Override public List<String> rights(Game g) {
                return Arrays.asList("Northgate Sports 1", "Northgate Sports 2");
            }

            @Override public boolean british(String channel) {
                return channel != null && channel.startsWith("Northgate");
            }

            @Override public String[] showing(Game g) {
                return showing;
            }
        };
    }

    @Test public void aBritishChannelFirstElseOneAbroadThatShowsIt() {
        long now = System.currentTimeMillis();
        Game g = game("40", now + 3 * HOUR, Game.PRE);
        g.broadcasts.add("Faraway Sports");
        List<String> theirs = Arrays.asList("Northgate Sports 1", "Northgate Sports 2", "Faraway Sports");
        List<String> none = Collections.emptyList();
        assertEquals("on Sky's guide on one of theirs: that one, though Sports found another and ESPN has it abroad",
                "Northgate Sports 2", ComingUpPhone.channel(g, "Northgate Sports 1",
                        mine(theirs, Collections.singletonList("Northgate Sports 2"), true, null), false)[0]);
        assertEquals("Sky's guide read, the game on none of its channels: the British one Sports found doesn't show it, "
                + "the channel abroad does", "Faraway Sports", ComingUpPhone.channel(g, "Northgate Sports 1", mine(theirs, none, true, null), false)[0]);
        assertEquals("Sky's guide not read: the British one Sports found, as before", "Northgate Sports 2",
                ComingUpPhone.channel(g, "Northgate Sports 2", mine(theirs, none, false, null), false)[0]);
        assertEquals("or the competition's British broadcaster the family has", "Northgate Sports 1",
                ComingUpPhone.channel(g, null, mine(theirs, none, false, null), false)[0]);
        assertEquals("abroad: the one Sports found when ESPN's isn't theirs", "Kestrel Channel",
                ComingUpPhone.channel(game("41", now + HOUR, Game.PRE), "Kestrel Channel",
                        mine(Collections.singletonList("Kestrel Channel"), none, true, null), false)[0]);
        // None of its broadcasters is the family's: the family's channel that shows it (named for it, or in its guide),
        // only when looked for; nothing when none does.
        Game h = game("42", now + 2 * HOUR, Game.PRE);
        String[] event = {"Kestrel Events 3", "http://logos.example/k3.png"};
        List<String> events = Collections.singletonList("Kestrel Events 3");
        assertNull(ComingUpPhone.channel(h, null, mine(events, none, true, event), false));
        assertArrayEquals(event, ComingUpPhone.channel(h, null, mine(events, none, true, event), true));
        assertNull(ComingUpPhone.channel(h, null, mine(none, none, true, null), true));
    }

    @Test public void aGameOnlyAbroadComesUpOnTheChannelThatShowsIt() {
        long now = System.currentTimeMillis();
        Game abroad = game("50", now + 2 * HOUR, Game.PRE), named = game("51", now + 3 * HOUR, Game.PRE), gone = game("52", now - 3 * HOUR, Game.POST);
        abroad.broadcasts.add("Faraway Sports");
        Map<String, List<Game>> today = new LinkedHashMap<>();
        today.put("eng.1", Arrays.asList(abroad, named, gone));
        Map<String, Object> kept = new HashMap<>();
        // Sports found no British channel for either
        kept.put("football", new Object[]{today, new HashMap<String, String>(), Collections.emptySet(), true, null, null});
        String[] event = {"Kestrel Events 3", "http://logos.example/k3.png"};
        List<ComingUp.Panel> got = ComingUpPhone.from(kept, mine(Arrays.asList("Faraway Sports", "Kestrel Events 3"),
                Collections.emptyList(), true, event), now);
        assertEquals(2, got.size());
        assertEquals("Faraway Sports", got.get(0).channel);
        assertEquals("the playlist's logo for it", "http://logos.example/far.png", got.get(0).channelLogo);
        assertEquals("Kestrel Events 3", got.get(1).channel);
        assertEquals("http://logos.example/k3.png", got.get(1).channelLogo);
    }

    @Test public void aFootballPanelKnowsItsClubsForThePostersPhotos() {
        Game g = game("60", System.currentTimeMillis() + HOUR, Game.PRE);
        g.homeId = "359";
        g.awayId = "360";
        ComingUp.Panel p = ComingUpPhone.game(g, "Northgate Sports 1");
        assertEquals("eng.1", p.compSlug);
        assertEquals("359", p.homeTeam);
        assertEquals("360", p.awayTeam);
    }

    @Test public void aGrandPrixPosterHasTheTopTwoDrivers() {
        F1.Weekend w = new F1.Weekend();
        w.name = "Harbour Grand Prix";
        w.race = System.currentTimeMillis() + 26 * HOUR;
        ComingUp.Panel p = ComingUpPhone.f1(w, "Harbour Motors", System.currentTimeMillis());
        ComingUpPhone.drivers(p, Arrays.asList(driver("Alex Carter", "Carter", "mclaren"), driver("Sam Moreno", "Moreno", "red_bull")));
        assertEquals("Alex Carter", p.homeWho);
        assertEquals("Sam Moreno", p.awayWho);
        assertEquals(F1.colour("red_bull"), p.awayKit);
        assertTrue(p.awayCrest.contains("w_400"));
        assertTrue(p.homeOwn.get(0).endsWith("right.webp"));
        assertTrue("still the race's own panel in the compact look", p.solo());
    }

    @Test public void theLookIsTheCollageUntilAnotherIsChosen() {
        Context c = RuntimeEnvironment.getApplication();
        assertEquals(ComingUp.COLLAGE, ComingUpPhone.look(c));
        ComingUpPhone.setLook(c, ComingUp.COMPACT);
        assertEquals(ComingUp.COMPACT, ComingUpPhone.look(c));
        assertFalse("its photos looked for only with the posters", com.gathin.broadcast.ComingUpPhotos.isOn());
        ComingUpPhone.setLook(c, ComingUp.POSTER);
        assertEquals(ComingUp.POSTER, ComingUpPhone.look(c));
        assertTrue(com.gathin.broadcast.ComingUpPhotos.isOn());
    }

    private static F1.Standing driver(String name, String family, String team) {
        F1.Standing st = new F1.Standing();
        st.name = name;
        st.family = family;
        st.given = name.substring(0, name.indexOf(' '));
        st.teamId = team;
        st.season = 2026;
        return st;
    }
}
