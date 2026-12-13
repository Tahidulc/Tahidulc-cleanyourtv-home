package com.gathin.broadcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A player's photo for a card or a substitution: his id's pictures first, then a name lookup, then none; each player kept for days, a miss an hour. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlayerFacesTest {
    /** The network, made up: which addresses answer 200, and what the name search says; every ask noted. */
    private static final class FakeNet implements PlayerFaces.Http {
        final List<String> asked = new ArrayList<>();
        final List<String> ok = new ArrayList<>();
        String search = "{\"player\":null}";

        @Override public String get(String url) throws IOException {
            asked.add(url);
            return search;
        }

        @Override public int status(String url) throws IOException {
            asked.add(url);
            return ok.contains(url) ? 200 : 404;
        }
    }

    private static final class Mem implements PlayerFaces.Store {
        final Map<String, String> m = new HashMap<>();

        @Override public String get(String key) {
            return m.get(key);
        }

        @Override public void put(String key, String value) {
            m.put(key, value);
        }
    }

    /** TheSportsDB's answer for a search, in its real shape (made-up players). */
    private static final String SEARCH = "{\"player\":["
            + "{\"strPlayer\":\"Rowan Hale\",\"strTeam\":\"Riverside\",\"strSport\":\"Soccer\",\"strCutout\":\"https://r2.thesportsdb.com/images/media/player/cutout/aaa.png\",\"strThumb\":null},"
            + "{\"strPlayer\":\"Rowan Hale\",\"strTeam\":\"Whitebrook FC\",\"strSport\":\"Soccer\",\"strCutout\":\"https://r2.thesportsdb.com/images/media/player/cutout/bbb.png\",\"strThumb\":null},"
            + "{\"strPlayer\":\"Rowan Hale\",\"strTeam\":\"Whitebrook\",\"strSport\":\"Basketball\",\"strCutout\":\"https://x/ccc.png\"}]}";

    @Test
    public void aCardWithOnlyANameGetsAPhotoFromTheNameLookup() {
        FakeNet net = new FakeNet();
        net.search = SEARCH;
        String url = PlayerFaces.resolve(net, new Mem(), 1_000L, "Rowan Hale", "Whitebrook", null, null);
        // the same club's own cut-out (not the namesake at another club, not the basketballer), at the small size
        assertEquals("https://r2.thesportsdb.com/images/media/player/cutout/bbb.png/small", url);
        // no id: nothing asked by id, one search
        assertEquals(1, net.asked.size());
        assertTrue(net.asked.get(0).startsWith("https://www.thesportsdb.com/api/v1/json/123/searchplayers.php?p=Rowan"));
    }

    @Test
    public void theOrderIsIdsPicturesThenTheNameLookupThenNone() {
        // ESPN's id answers: it is the photo, nothing else asked
        FakeNet net = new FakeNet();
        net.ok.add(PlayerFaces.espnUrl("301744"));
        net.search = SEARCH;
        assertEquals(PlayerFaces.espnUrl("301744"), PlayerFaces.resolve(net, new Mem(), 1_000L, "Rowan Hale", "Whitebrook", "301744", "55"));
        assertEquals(1, net.asked.size());
        // ESPN's 404: FotMob's by id
        net = new FakeNet();
        net.ok.add(PlayerFaces.fotmobUrl("55"));
        net.search = SEARCH;
        assertEquals(PlayerFaces.fotmobUrl("55"), PlayerFaces.resolve(net, new Mem(), 1_000L, "Rowan Hale", "Whitebrook", "301744", "55"));
        assertEquals(PlayerFaces.espnUrl("301744"), net.asked.get(0));
        assertEquals(PlayerFaces.fotmobUrl("55"), net.asked.get(1));
        assertEquals(2, net.asked.size());
        // both 404: the name lookup
        net = new FakeNet();
        net.search = SEARCH;
        String found = PlayerFaces.resolve(net, new Mem(), 1_000L, "Rowan Hale", "Whitebrook", "301744", "55");
        assertTrue(found, found.endsWith("bbb.png/small"));
        assertEquals(3, net.asked.size());
        assertTrue(net.asked.get(2).contains("searchplayers.php"));
        // nothing anywhere: none (the board shows his initials)
        net = new FakeNet();
        assertEquals("", PlayerFaces.resolve(net, new Mem(), 1_000L, "Nobody Known", "Whitebrook", "9", "8"));
        assertEquals("", PlayerFaces.resolve(new FakeNet(), new Mem(), 1_000L, "", "", null, null));
    }

    @Test
    public void eachPlayerIsLookedUpOnceAndKeptForDaysAMissForAnHourAtMost() {
        FakeNet net = new FakeNet();
        net.search = SEARCH;
        Mem keep = new Mem();
        String url = PlayerFaces.resolve(net, keep, 1_000L, "Rowan Hale", "Whitebrook", null, null);
        int asked = net.asked.size();
        // days later, still kept: the same answer with nothing asked
        assertEquals(url, PlayerFaces.resolve(net, keep, 1_000L + 6L * 24 * 3_600_000L, "Rowan Hale", "Whitebrook", null, null));
        assertEquals(asked, net.asked.size());
        // after its week: asked again
        PlayerFaces.resolve(net, keep, 1_000L + 8L * 24 * 3_600_000L, "Rowan Hale", "Whitebrook", null, null);
        assertTrue(net.asked.size() > asked);
        // a miss is kept an hour at most, not a week: a photo added since is found soon
        FakeNet none = new FakeNet();
        Mem keepNone = new Mem();
        assertEquals("", PlayerFaces.resolve(none, keepNone, 1_000L, "Nobody Known", "Whitebrook", null, null));
        int n = none.asked.size();
        PlayerFaces.resolve(none, keepNone, 1_000L + 30 * 60_000L, "Nobody Known", "Whitebrook", null, null);
        assertEquals(n, none.asked.size());
        PlayerFaces.resolve(none, keepNone, 1_000L + 61 * 60_000L, "Nobody Known", "Whitebrook", null, null);
        assertTrue(none.asked.size() > n);
    }

    @Test
    public void theAddressesAreTheFeedsOwn() {
        assertEquals("https://a.espncdn.com/i/headshots/soccer/players/full/301744.png", PlayerFaces.espnUrl("301744"));
        assertEquals("https://images.fotmob.com/image_resources/playerimages/55.png", PlayerFaces.fotmobUrl("55"));
        assertEquals(null, PlayerFaces.espnUrl(""));
        assertEquals(null, PlayerFaces.fotmobUrl(null));
        assertEquals(2, PlayerFaces.byId("1", "2").size());
        assertEquals(0, PlayerFaces.byId("", null).size());
    }
}
