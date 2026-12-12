package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The channels either side of the one playing made ready ahead (ZapAhead): which ones (the way the last change went
 * first, never the one playing, never twice), how many may have their playlists fetched (the provider's connections),
 * when anything at all may happen (held while the app starts, while a stream starts, while the picture isn't playing,
 * once the remote has been left alone), the store's bounds (bytes, freshness, one use) and the live player's data
 * source reading it. Invented addresses.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ZapAheadTest {
    private static final Function<String, String> KEY = s -> s;

    @Before public void before() {
        Exec.inline = true;
        ZapAhead.reset();
        StartQuiet.reset();
        StreamGate.reset();
    }

    @After public void after() {
        ZapAhead.reset();
        StartQuiet.reset();
        StreamGate.reset();
        Exec.inline = false;
    }

    // ---- which channels ----------------------------------------------------------------------------------------------

    @Test public void theNextChannelFirstThenThePreviousOne() {
        assertEquals(Arrays.asList("5", "3"), ZapAhead.pick("4", "5", "3", 1, KEY));
        assertEquals("no way known yet: the next first", Arrays.asList("5", "3"), ZapAhead.pick("4", "5", "3", 0, KEY));
        assertEquals("the last change went back: the one before first", Arrays.asList("3", "5"), ZapAhead.pick("4", "5", "3", -1, KEY));
    }

    @Test public void neverTheOnePlayingNeverTwiceNeverNone() {
        // Two channels in the list: the one after and the one before are the same one.
        assertEquals(Collections.singletonList("2"), ZapAhead.pick("1", "2", "2", 1, KEY));
        // One channel: it steps onto itself.
        assertTrue(ZapAhead.pick("1", "1", "1", 1, KEY).isEmpty());
        // The ends of a list (nothing after it).
        assertEquals(Collections.singletonList("9"), ZapAhead.pick("10", null, "9", 1, KEY));
        assertTrue(ZapAhead.pick("1", null, null, 1, KEY).isEmpty());
    }

    @Test public void theNeighboursAreTheListsOwnOrderWrappingRound() {
        // As Library.step gives them: the list's order, round from its end to its start.
        List<String> order = Arrays.asList("a", "b", "c", "d");
        for (int i = 0; i < order.size(); i++) {
            String cur = order.get(i), next = order.get((i + 1) % order.size()), prev = order.get((i + order.size() - 1) % order.size());
            List<String> got = ZapAhead.pick(cur, next, prev, 1, KEY);
            assertEquals(Arrays.asList(next, prev), got);
        }
    }

    // ---- how many may be fetched ------------------------------------------------------------------------------------

    @Test public void playlistsOnlyWhereTheProviderAllowsAnotherConnection() {
        // An Xtream account of one connection: look-ups only, whatever.
        assertEquals(0, ZapAhead.playlistSlots(true, 1, 0, false));
        assertEquals(0, ZapAhead.playlistSlots(true, 0, 0, false));
        // Two: one beside the one playing; two with one in use elsewhere: none.
        assertEquals(1, ZapAhead.playlistSlots(true, 2, 0, true));
        assertEquals(0, ZapAhead.playlistSlots(true, 2, 1, true));
        // Plenty: both sides, never more.
        assertEquals(2, ZapAhead.playlistSlots(true, 5, 0, true));
        // A plain M3U (nothing said of connections): another server's streams yes, the same server's no.
        assertEquals(2, ZapAhead.playlistSlots(false, 0, 0, false));
        assertEquals(0, ZapAhead.playlistSlots(false, 0, 0, true));
    }

    @Test public void lookUpsOnlyForAStreamThatIsntHls() {
        ZapAhead.Target ts = new ZapAhead.Target("http://tv.invalid/live/a/b/1.ts", null, null, false, true);
        assertFalse("no playlists to fetch for MPEG-TS", ts.playlists);
        assertEquals(Fetch.AGENT, ts.agent);
        ZapAhead.Target hls = new ZapAhead.Target("https://tv.invalid/1.m3u8", "Box/1", "", true, true);
        assertTrue(hls.playlists);
        assertEquals("Box/1", hls.agent);
    }

    // ---- when -------------------------------------------------------------------------------------------------------

    @Test public void heldWhileTheAppStartsAStreamStartsOrThePictureIsntPlaying() {
        assertTrue(ZapAhead.may(true, false, false, true, 0));
        assertFalse("switched off", ZapAhead.may(false, false, false, true, 0));
        assertFalse("the app's start held (StartQuiet)", ZapAhead.may(true, true, false, true, 0));
        assertFalse("a stream starting (StreamGate)", ZapAhead.may(true, false, true, true, 0));
        assertFalse("buffering, a stall, a try again", ZapAhead.may(true, false, false, false, 0));
        assertTrue(ZapAhead.may(true, false, false, true, ZapAhead.ACTIVE_MS));
        assertFalse("the remote left alone a while", ZapAhead.may(true, false, false, true, ZapAhead.ACTIVE_MS + 1));
    }

    @Test public void theStartsHoldHoldsItThenItGoes() {
        ZapAhead.set(Collections.singletonList(new ZapAhead.Target("https://tv.invalid/1.m3u8", null, null, true, true)));
        ZapAhead.playing(true);
        // The app starting, its first stream on its way: nothing yet.
        StartQuiet.begin(StreamGate.now(), true);
        assertTrue(StartQuiet.holding());
        assertFalse(ZapAhead.ready());
        // Let go (its first frame played on): ready to go.
        StartQuiet.reset();
        assertTrue(ZapAhead.ready());
        // A stall pauses it again.
        ZapAhead.playing(false);
        assertFalse(ZapAhead.ready());
    }

    @Test public void oneLowPriorityThread() {
        assertEquals(Thread.MIN_PRIORITY, ZapAhead.THREAD_PRIORITY);
        assertEquals("homefield-ahead", ZapAhead.THREAD_NAME);
        // Kept small: a playlist every few seconds, and only playlists (a whole entry is a playlist's size, not a segment's).
        assertTrue(ZapAhead.REFRESH_MS >= 4_000L);
        assertTrue(AheadCache.MAX_ENTRY <= 128 * 1024 && AheadCache.MAX_BYTES <= 256 * 1024);
    }

    // ---- the store --------------------------------------------------------------------------------------------------

    @Test public void theStoreIsBoundedInBytesTheOldestGoingFirst() {
        AheadCache c = new AheadCache(1000, 400);
        assertFalse("larger than one entry may be", c.put("u0", null, new byte[401], 0, 1000));
        for (int i = 1; i <= 5; i++) assertTrue(c.put("u" + i, null, new byte[300], i, 1000));
        assertTrue("within its bytes: " + c.bytes(), c.bytes() <= 1000);
        assertEquals(3, c.size());
        assertFalse("the oldest let go", c.has("u1", 5));
        assertFalse(c.has("u2", 5));
        assertTrue(c.has("u5", 5));
        // The same address again replaces it (its bytes counted once).
        c.put("u5", null, new byte[100], 6, 1000);
        assertEquals(700, c.bytes());
    }

    @Test public void takenOnceAndOnlyWhileFresh() {
        AheadCache c = new AheadCache();
        byte[] body = "#EXTM3U".getBytes(StandardCharsets.UTF_8);
        c.put("https://a.invalid/x.m3u8", "https://b.invalid/x.m3u8", body, 1_000, 8_000);
        AheadCache.Entry e = c.take("https://a.invalid/x.m3u8", 2_000);
        assertArrayEquals(body, e.bytes);
        assertEquals("its address after redirects", "https://b.invalid/x.m3u8", e.finalUrl);
        assertNull("one use: the next ask goes to the network", c.take("https://a.invalid/x.m3u8", 2_000));
        assertEquals(1, c.hits());
        c.put("https://a.invalid/y.m3u8", null, body, 1_000, 8_000);
        assertNull("stale: a live playlist runs on", c.take("https://a.invalid/y.m3u8", 9_001));
        assertEquals(0, c.bytes());
        c.put("https://a.invalid/z.m3u8", null, body, 1_000, 8_000);
        c.prune(20_000);
        assertEquals(0, c.size());
    }

    // ---- HLS --------------------------------------------------------------------------------------------------------

    @Test public void theFirstVariantAsMedia3ResolvesIt() {
        String master = "#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=1280x720\nhd/index.m3u8?t=1\n"
                + "#EXT-X-STREAM-INF:BANDWIDTH=800000\nsd/index.m3u8\n";
        assertTrue(ZapAhead.isMaster(master));
        assertEquals("https://edge.invalid/live/7/hd/index.m3u8?t=1", ZapAhead.firstVariant(master, "https://edge.invalid/live/7/master.m3u8"));
        assertEquals("https://other.invalid/hd/index.m3u8?t=1", ZapAhead.firstVariant(master.replace("hd/index", "https://other.invalid/hd/index"),
                "https://edge.invalid/live/7/master.m3u8"));
        String media = "#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4.0,\nseg1.ts\n";
        assertFalse(ZapAhead.isMaster(media));
        assertNull(ZapAhead.firstVariant(media, "https://edge.invalid/x.m3u8"));
        assertEquals("a target duration and a half", 6_000L, ZapAhead.mediaTtl(media));
        assertEquals("never past MEDIA_TTL_MS", ZapAhead.MEDIA_TTL_MS, ZapAhead.mediaTtl(media.replace(":4\n", ":10\n")));
        assertEquals(ZapAhead.MEDIA_TTL_MS, ZapAhead.mediaTtl("#EXTM3U\n"));
    }

    @Test public void hosts() {
        assertEquals("tv.invalid", ZapAhead.host("http://tv.invalid:8080/live/a/b/1.ts"));
        assertEquals("tv.invalid", ZapAhead.host("https://user:pw@TV.invalid/x"));
        assertEquals("", ZapAhead.host("not an address"));
        assertEquals("", ZapAhead.host(null));
    }

    // ---- the player's data source -----------------------------------------------------------------------------------

    @Test public void thePlayerReadsWhatWasFetchedAheadOnce() throws Exception {
        String url = "https://tv.invalid/live/7.m3u8";
        byte[] body = "#EXTM3U\n#EXT-X-TARGETDURATION:4\n".getBytes(StandardCharsets.UTF_8);
        ZapAhead.CACHE.put(url, "https://edge.invalid/live/7.m3u8", body, StreamGate.now(), 8_000);
        Fake net = new Fake();
        Streams.Ahead a = new Streams.Ahead(net);
        assertEquals(body.length, a.open(new DataSpec(Uri.parse(url))));
        assertEquals("relative addresses resolve against where it ended", "https://edge.invalid/live/7.m3u8", a.getUri().toString());
        byte[] got = new byte[body.length + 10];
        int n = a.read(got, 0, got.length);
        assertEquals(body.length, n);
        assertEquals(C.RESULT_END_OF_INPUT, a.read(got, 0, got.length));
        a.close();
        assertEquals("nothing asked of the network", 0, net.opened);
        // Its refresh: the network.
        a.open(new DataSpec(Uri.parse(url)));
        assertEquals(1, net.opened);
        a.close();
        // A part of something (a segment's range) never comes from the store.
        ZapAhead.CACHE.put(url, null, body, StreamGate.now(), 8_000);
        a.open(new DataSpec.Builder().setUri(Uri.parse(url)).setPosition(100).build());
        assertEquals(2, net.opened);
        a.close();
    }

    /** The network as the data source sees it: counts what is opened. */
    private static final class Fake implements DataSource {
        int opened;

        @Override public void addTransferListener(@NonNull TransferListener l) {
        }

        @Override public long open(@NonNull DataSpec spec) {
            opened++;
            return 0;
        }

        @Override public int read(@NonNull byte[] buffer, int offset, int length) {
            return C.RESULT_END_OF_INPUT;
        }

        @Nullable @Override public Uri getUri() {
            return null;
        }

        @NonNull @Override public Map<String, List<String>> getResponseHeaders() {
            return Collections.emptyMap();
        }

        @Override public void close() {
        }
    }
}
