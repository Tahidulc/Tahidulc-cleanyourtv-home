package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.common.util.UriUtil;
import androidx.media3.datasource.DataSpec;
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist;
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser;

import com.gathin.homefieldtv.breaks.LookAhead;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The look-ahead's segments on the player's clock: a live playlist's segments put where its window starts on the
 * player's clock, each by the key its load has as the tee sees it (its address, and where in it for a byte range), the
 * same segment at the same moment as the window slides on; and the match a channel showed, kept for its next start.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
@OptIn(markerClass = UnstableApi.class)
public class AheadWatchTest {
    private static final String BASE = "http://provider.invalid:8080/live/hls/1234/index.m3u8";
    private Context app;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    @After public void after() {
        app.getSharedPreferences("scoreboard", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static HlsMediaPlaylist playlist(String text) throws IOException {
        return (HlsMediaPlaylist) new HlsPlaylistParser().parse(Uri.parse(BASE),
                new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /** The key the tee gives a segment's load: the player's request for it, as HLS makes it. */
    private static String loaded(HlsMediaPlaylist mp, HlsMediaPlaylist.Segment s) {
        DataSpec spec = new DataSpec.Builder().setUri(UriUtil.resolveToUri(mp.baseUri, s.url))
                .setPosition(s.byteRangeOffset).setLength(s.byteRangeLength).build();
        return LookAhead.key(spec.uri.toString(), spec.position, spec.length);
    }

    @Test public void aPlaylistsSegmentsOnThePlayersClock() throws IOException {
        HlsMediaPlaylist mp = playlist("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:1200\n"
                + "#EXTINF:6.000,\nseg-1200.ts\n#EXTINF:6.000,\nseg-1201.ts\n#EXTINF:5.960,\n../other/seg-1202.ts\n"
                + "#EXTINF:6.000,\nhttp://cdn.invalid/abs/seg-1203.ts?s=1\n");
        LookAhead.Segments s = new LookAhead.Segments();
        // the window starts 7 200 s into the player's period
        AheadWatch.map(s, mp, 7_200_000L);
        assertEquals(4, s.size());
        assertEquals(7_200_000L, s.at("http://provider.invalid:8080/live/hls/1234/seg-1200.ts"));
        assertEquals(7_206_000L, s.at("http://provider.invalid:8080/live/hls/1234/seg-1201.ts"));
        assertEquals(7_212_000L, s.at("http://provider.invalid:8080/live/hls/other/seg-1202.ts"));
        assertEquals(5_960, s.length("http://provider.invalid:8080/live/hls/other/seg-1202.ts"));
        assertEquals(7_217_960L, s.at("http://cdn.invalid/abs/seg-1203.ts?s=1"));
        // each found by its load's key
        for (HlsMediaPlaylist.Segment g : mp.segments) assertNotEquals(Long.MIN_VALUE, s.at(loaded(mp, g)));

        // the window slid on by a segment: the same segments at the same moments, the new one after them
        HlsMediaPlaylist next = playlist("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:1201\n"
                + "#EXTINF:6.000,\nseg-1201.ts\n#EXTINF:5.960,\n../other/seg-1202.ts\n"
                + "#EXTINF:6.000,\nhttp://cdn.invalid/abs/seg-1203.ts?s=1\n#EXTINF:6.000,\nseg-1204.ts\n");
        AheadWatch.map(s, next, 7_206_000L);
        assertEquals(5, s.size());
        assertEquals(7_206_000L, s.at("http://provider.invalid:8080/live/hls/1234/seg-1201.ts"));
        assertEquals(7_217_960L, s.at("http://cdn.invalid/abs/seg-1203.ts?s=1"));
        assertEquals(7_223_960L, s.at("http://provider.invalid:8080/live/hls/1234/seg-1204.ts"));
    }

    @Test public void byteRangesOfOneFileAreSegmentsOfTheirOwn() throws IOException {
        HlsMediaPlaylist mp = playlist("#EXTM3U\n#EXT-X-VERSION:4\n#EXT-X-TARGETDURATION:6\n#EXT-X-MEDIA-SEQUENCE:10\n"
                + "#EXTINF:6.0,\n#EXT-X-BYTERANGE:376000@0\nall.ts\n#EXTINF:6.0,\n#EXT-X-BYTERANGE:400000\nall.ts\n");
        LookAhead.Segments s = new LookAhead.Segments();
        AheadWatch.map(s, mp, 60_000L);
        String all = "http://provider.invalid:8080/live/hls/1234/all.ts";
        assertEquals(60_000L, s.at(all + "#0"));
        assertEquals(66_000L, s.at(all + "#376000"));
        assertEquals(Long.MIN_VALUE, s.at(all));
        for (HlsMediaPlaylist.Segment g : mp.segments) assertNotEquals(Long.MIN_VALUE, s.at(loaded(mp, g)));
    }

    @Test public void aChannelsMatchIsKeptForItsNextStart() {
        long kick = System.currentTimeMillis() + 3_600_000L;
        assertEquals(0, BoardPrefs.aheadGame(app, "k:1"));
        BoardPrefs.setAheadGame(app, "k:1", kick);
        assertEquals(kick, BoardPrefs.aheadGame(app, "k:1"));
        // those over two days old are let go as another is kept
        BoardPrefs.setAheadGame(app, "k:old", System.currentTimeMillis() - 3 * 86_400_000L);
        BoardPrefs.setAheadGame(app, "k:2", kick);
        assertEquals(0, BoardPrefs.aheadGame(app, "k:old"));
        assertEquals(kick, BoardPrefs.aheadGame(app, "k:1"));
        assertEquals(kick, BoardPrefs.aheadGame(app, "k:2"));
        // no channel, nothing kept
        BoardPrefs.setAheadGame(app, "", kick);
        assertEquals(0, BoardPrefs.aheadGame(app, ""));
        assertEquals(0, BoardPrefs.aheadGame(app, null));
    }
}
