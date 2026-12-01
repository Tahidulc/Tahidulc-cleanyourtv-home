package com.gathin.homefieldtv.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Where the intro, recap and credits are: a file's own chapters read from tiny made-up Matroska and MP4 files (with a few
 * small reads, the chapters past the first read found by the SeekHead), the databases' answers (made up, nothing
 * fetched), the choice between them with what makes no sense for the length left out and the guess for the credits, and
 * what is learned from the family's jumps and Next presses.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class SkipSourcesTest {
    private Context app;
    private SkipDb.Http httpWas;
    private final List<String> asked = new ArrayList<>();

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        httpWas = SkipDb.http;
        SkipLearn.forget(app);
    }

    @After public void tearDown() {
        SkipDb.http = httpWas;
        SkipLearn.forget(app);
    }

    // ---- made-up files ------------------------------------------------------------------------------------------------

    /** An EBML element: its id's bytes as written, an 8-byte size, its data. */
    static byte[] el(int id, byte[]... data) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int n = id > 0xFFFFFF ? 4 : id > 0xFFFF ? 3 : id > 0xFF ? 2 : 1;
        for (int i = n - 1; i >= 0; i--) o.write(id >> (i * 8) & 0xFF);
        int size = 0;
        for (byte[] d : data) size += d.length;
        o.write(0x01);
        for (int i = 6; i >= 0; i--) o.write((int) ((long) size >> (i * 8)) & 0xFF);
        for (byte[] d : data) o.write(d, 0, d.length);
        return o.toByteArray();
    }

    static byte[] uint(int id, long v) {
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (v >> ((7 - i) * 8));
        return el(id, b);
    }

    static byte[] str(int id, String s) {
        return el(id, s.getBytes(StandardCharsets.UTF_8));
    }

    static byte[] dbl(int id, double v) {
        long bits = Double.doubleToLongBits(v);
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (bits >> ((7 - i) * 8));
        return el(id, b);
    }

    static byte[] cat(byte[]... parts) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] p : parts) o.write(p, 0, p.length);
        return o.toByteArray();
    }

    static byte[] atom(long startMs, long endMs, String name) {
        List<byte[]> parts = new ArrayList<>();
        parts.add(uint(0x73C4, name.hashCode() & 0xFFFFFFFFL));
        parts.add(uint(Chapters.TIME_START, startMs * 1_000_000L));
        if (endMs >= 0) parts.add(uint(Chapters.TIME_END, endMs * 1_000_000L));
        parts.add(el(Chapters.DISPLAY, str(Chapters.STRING, name), str(0x437C, "eng")));
        return el(Chapters.ATOM, parts.toArray(new byte[0][]));
    }

    /** A Matroska file: its header, a Segment with its SeekHead, Info, Tracks, a Cluster of filler and its Chapters. */
    static byte[] mkv(boolean chaptersAfterCluster, int filler, byte[] chapters) {
        byte[] info = el(Chapters.INFO, uint(Chapters.TIMECODE_SCALE, 1_000_000L), dbl(Chapters.DURATION, 2_700_000.0));
        byte[] tracks = el(0x1654AE6B, el(0xAE, uint(0xD7, 1)));
        byte[] cluster = el(Chapters.CLUSTER, uint(0xE7, 0), el(0xA3, new byte[filler]));
        // The SeekHead's positions are relative to the Segment's data; its own size is fixed (two seeks of 8-byte uints).
        byte[] probe = seekHead(0, 0);
        long infoAt = probe.length, tracksAt = infoAt + info.length;
        long chaptersAt = chaptersAfterCluster ? tracksAt + tracks.length + cluster.length : tracksAt + tracks.length;
        byte[] seek = seekHead(infoAt, chaptersAt);
        byte[] body = chaptersAfterCluster ? cat(seek, info, tracks, cluster, chapters) : cat(seek, info, tracks, chapters, cluster);
        byte[] ebml = el(Chapters.EBML, str(0x4282, "matroska"));
        return cat(ebml, el(Chapters.SEGMENT, body));
    }

    static byte[] seekHead(long infoAt, long chaptersAt) {
        return el(Chapters.SEEK_HEAD,
                el(Chapters.SEEK, el(Chapters.SEEK_ID, new byte[]{0x15, 0x49, (byte) 0xA9, 0x66}), uint(Chapters.SEEK_POSITION, infoAt)),
                el(Chapters.SEEK, el(Chapters.SEEK_ID, new byte[]{0x10, 0x43, (byte) 0xA7, 0x70}), uint(Chapters.SEEK_POSITION, chaptersAt)));
    }

    /** Bytes from memory, each read counted. */
    static final class Mem implements Chapters.Bytes {
        final byte[] file;
        final List<long[]> reads = new ArrayList<>();

        Mem(byte[] file) {
            this.file = file;
        }

        @Override public byte[] read(long offset, int length) {
            reads.add(new long[]{offset, length});
            int from = (int) Math.min(offset, file.length), to = (int) Math.min(file.length, offset + length);
            return Arrays.copyOfRange(file, from, to);
        }
    }

    static byte[] box(String type, byte[]... data) {
        int size = 8;
        for (byte[] d : data) size += d.length;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(size >> 24 & 0xFF);
        o.write(size >> 16 & 0xFF);
        o.write(size >> 8 & 0xFF);
        o.write(size & 0xFF);
        byte[] t = type.getBytes(StandardCharsets.ISO_8859_1);
        o.write(t, 0, 4);
        for (byte[] d : data) o.write(d, 0, d.length);
        return o.toByteArray();
    }

    static byte[] u32(long... vs) {
        byte[] b = new byte[vs.length * 4];
        for (int i = 0; i < vs.length; i++) for (int k = 0; k < 4; k++) b[i * 4 + k] = (byte) (vs[i] >> ((3 - k) * 8));
        return b;
    }

    static byte[] u64(long v) {
        byte[] b = new byte[8];
        for (int i = 0; i < 8; i++) b[i] = (byte) (v >> ((7 - i) * 8));
        return b;
    }

    static byte[] mvhd(long scale, long duration) {
        return box("mvhd", u32(0, 0, 0, scale, duration), new byte[80]);
    }

    static byte[] chpl(long[] startsMs, String[] names) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(1);
        o.write(0);
        o.write(0);
        o.write(0);
        byte[] reserved = u32(0);
        o.write(reserved, 0, 4);
        o.write(startsMs.length);
        for (int i = 0; i < startsMs.length; i++) {
            byte[] t = u64(startsMs[i] * 10_000L);
            o.write(t, 0, 8);
            byte[] n = names[i].getBytes(StandardCharsets.UTF_8);
            o.write(n.length);
            o.write(n, 0, n.length);
        }
        return box("chpl", o.toByteArray());
    }

    static byte[] text(String s) {
        byte[] t = s.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[t.length + 2];
        out[0] = (byte) (t.length >> 8);
        out[1] = (byte) t.length;
        System.arraycopy(t, 0, out, 2, t.length);
        return out;
    }

    /** For the player's tests: a tiny Matroska episode of 45 minutes with an Intro (65 s to 125 s) and End Credits. */
    public static byte[] mkvForOthers() {
        return mkv(false, 100, el(Chapters.CHAPTERS, el(Chapters.EDITION, uint(Chapters.EDITION_DEFAULT, 1),
                atom(0, -1, "Cold Open"), atom(65_000, -1, "Intro"), atom(125_000, -1, "Part One"), atom(2_610_000, -1, "End Credits"))));
    }

    // ---- chapters ------------------------------------------------------------------------------------------------------

    @Test public void theChaptersNames() {
        assertEquals(Chapters.INTRO, Chapters.kind("Intro"));
        assertEquals(Chapters.INTRO, Chapters.kind("Opening Credits"));
        assertEquals(Chapters.INTRO, Chapters.kind("OP"));
        assertEquals(Chapters.INTRO, Chapters.kind("OP1"));
        assertEquals(Chapters.INTRO, Chapters.kind("Opening"));
        assertEquals(Chapters.RECAP, Chapters.kind("Recap"));
        assertEquals(Chapters.RECAP, Chapters.kind("Previously on The Quiet Coast"));
        assertEquals(Chapters.CREDITS, Chapters.kind("Credits"));
        assertEquals(Chapters.CREDITS, Chapters.kind("End Credits"));
        assertEquals(Chapters.CREDITS, Chapters.kind("Outro"));
        assertEquals(Chapters.CREDITS, Chapters.kind("ED"));
        assertEquals(Chapters.CREDITS, Chapters.kind("Ending"));
        assertEquals(Chapters.NONE, Chapters.kind("Chapter 3"));
        assertEquals(Chapters.NONE, Chapters.kind("The Lighthouse"));
        assertEquals(Chapters.NONE, Chapters.kind("Edge of the Map"));
        assertEquals(Chapters.NONE, Chapters.kind(""));
    }

    @Test public void matroskasChaptersInTheFirstRead() throws Exception {
        byte[] chapters = el(Chapters.CHAPTERS, el(Chapters.EDITION, uint(Chapters.EDITION_DEFAULT, 1),
                atom(0, 65_000, "Recap"), atom(65_000, -1, "Intro"), atom(125_000, -1, "Chapter 3"), atom(2_600_000, -1, "End Credits")));
        Mem m = new Mem(mkv(false, 1000, chapters));
        List<Chapters.Chapter> cs = Chapters.read(m);
        assertEquals(cs.toString(), 4, cs.size());
        assertEquals("Recap", cs.get(0).name);
        assertEquals(0, cs.get(0).startMs);
        assertEquals(65_000, cs.get(0).endMs);
        assertEquals("Intro", cs.get(1).name);
        assertEquals("no end: where the next starts", 125_000, cs.get(1).endMs);
        assertEquals("the last: at the file's end (Info's Duration)", 2_700_000, cs.get(3).endMs);
        assertEquals("one read for all of it", 1, m.reads.size());
        SkipDb.Found f = SkipTimes.fromChapters(cs, 2_700_000);
        assertEquals(65_000, f.intro.start);
        assertEquals(125_000, f.intro.end);
        assertEquals(0, f.recap.start);
        assertEquals(2_600_000, f.credits.start);
        assertEquals(SkipTimes.CHAPTERS, f.intro.from);
    }

    @Test public void matroskasChaptersAfterItsClustersByTheSeekHead() throws Exception {
        byte[] chapters = el(Chapters.CHAPTERS, el(Chapters.EDITION, uint(Chapters.EDITION_HIDDEN, 1), atom(0, -1, "Hidden edition")),
                el(Chapters.EDITION, uint(Chapters.EDITION_DEFAULT, 1), atom(0, -1, "Opening"), atom(90_000, -1, "Part One"),
                        atom(2_550_000, -1, "Credits")));
        Mem m = new Mem(mkv(true, 200_000, chapters));
        List<Chapters.Chapter> cs = Chapters.read(m);
        assertEquals(cs.toString(), 3, cs.size());
        assertEquals("Opening", cs.get(0).name);
        assertEquals(90_000, cs.get(0).endMs);
        assertEquals("Credits", cs.get(2).name);
        assertTrue("a few small reads, not the file: " + m.reads.size(), m.reads.size() <= 3);
        for (long[] r : m.reads) assertTrue("small reads", r[1] <= Chapters.HEAD);
        // A file with no chapters, and one that is neither.
        assertTrue(Chapters.read(new Mem(mkv(false, 10, el(Chapters.CHAPTERS)))).isEmpty());
        assertTrue(Chapters.read(new Mem("not a film at all".getBytes(StandardCharsets.UTF_8))).isEmpty());
    }

    @Test public void mp4sNeroChapters() throws Exception {
        byte[] moov = box("moov", mvhd(1000, 2_640_000), box("udta",
                chpl(new long[]{0, 42_000, 102_000, 2_580_000}, new String[]{"Previously", "Intro", "Act One", "End Credits"})));
        byte[] file = cat(box("ftyp", "isom".getBytes(StandardCharsets.ISO_8859_1), u32(0x200)), moov, box("mdat", new byte[500]));
        List<Chapters.Chapter> cs = Chapters.read(new Mem(file));
        assertEquals(cs.toString(), 4, cs.size());
        assertEquals("Previously", cs.get(0).name);
        assertEquals(42_000, cs.get(1).startMs);
        assertEquals(102_000, cs.get(1).endMs);
        assertEquals(2_640_000, cs.get(3).endMs);
        SkipDb.Found f = SkipTimes.fromChapters(cs, 2_640_000);
        assertEquals(0, f.recap.start);
        assertEquals(42_000, f.intro.start);
        assertEquals(2_580_000, f.credits.start);
    }

    @Test public void aQuickTimeChapterTrackAfterTheMdat() throws Exception {
        // The text track's samples (their 16-bit lengths, then the words) sit at the mdat's start.
        byte[] s1 = text("Opening"), s2 = text("Story"), s3 = text("Closing Credits");
        byte[] mdatData = cat(s1, s2, s3, new byte[300]);
        byte[] ftyp = box("ftyp", "M4V ".getBytes(StandardCharsets.ISO_8859_1), u32(0));
        long mdatAt = ftyp.length, samplesAt = mdatAt + 8;
        byte[] video = box("trak", box("tkhd", u32(0, 0, 0, 1), new byte[72]), box("tref", box("chap", u32(2))));
        byte[] stbl = box("stbl", box("stts", u32(0, 3, 1, 50_000, 1, 2_480_000, 1, 110_000)), box("stsz", u32(0, 0, 3, s1.length, s2.length, s3.length)),
                box("stsc", u32(0, 1, 1, 3, 1)), box("stco", u32(0, 1, samplesAt)));
        byte[] chapterTrack = box("trak", box("tkhd", u32(0, 0, 0, 2), new byte[72]),
                box("mdia", box("mdhd", u32(0, 0, 0, 1000, 2_640_000), new byte[4]), box("hdlr", u32(0, 0), "text".getBytes(StandardCharsets.ISO_8859_1)),
                        box("minf", stbl)));
        byte[] moov = box("moov", mvhd(1000, 2_640_000), video, chapterTrack);
        byte[] file = cat(ftyp, box("mdat", mdatData), moov);
        Mem m = new Mem(file);
        List<Chapters.Chapter> cs = Chapters.read(m);
        assertEquals(cs.toString(), 3, cs.size());
        assertEquals("Opening", cs.get(0).name);
        assertEquals(0, cs.get(0).startMs);
        assertEquals(50_000, cs.get(1).startMs);
        assertEquals("Closing Credits", cs.get(2).name);
        assertEquals(2_530_000, cs.get(2).startMs);
        SkipDb.Found f = SkipTimes.fromChapters(cs, 2_640_000);
        assertEquals(0, f.intro.start);
        assertEquals(50_000, f.intro.end);
        assertEquals(2_530_000, f.credits.start);
    }

    // ---- the databases (made-up answers) ------------------------------------------------------------------------------

    @Test public void introDbsAnswer() {
        SkipDb.Found f = SkipDb.parseIntroDb("{\"imdb_id\":\"tt0000001\",\"media_type\":\"tv\",\"season\":1,\"episode\":2,"
                + "\"intro\":{\"start_sec\":61.5,\"end_sec\":118,\"start_ms\":61500,\"end_ms\":118000,\"confidence\":0.9},"
                + "\"recap\":null,\"outro\":{\"start_ms\":2580000,\"end_ms\":2640000},\"no_intro\":false}");
        assertEquals(61_500, f.intro.start);
        assertEquals(118_000, f.intro.end);
        assertNull(f.recap);
        assertEquals(2_580_000, f.credits.start);
        assertEquals("IntroDB", f.intro.from);
        assertFalse(SkipDb.parseIntroDb("{\"intro\":null,\"recap\":null,\"outro\":null}").any());
        assertFalse(SkipDb.parseIntroDb("not json").any());
    }

    @Test public void theIntroDbsAnswer() {
        SkipDb.Found f = SkipDb.parseTheIntroDb("{\"tvdb_id\":1,\"type\":\"tv\",\"season\":1,\"episode\":2,"
                + "\"intro\":[{\"start_ms\":null,\"end_ms\":44000}],\"recap\":[{\"start_ms\":0,\"end_ms\":0}],"
                + "\"credits\":[{\"start_ms\":530000,\"end_ms\":579000},{\"start_ms\":2575000,\"end_ms\":null}]}");
        assertEquals("a null start: from the beginning", 0, f.intro.start);
        assertEquals(44_000, f.intro.end);
        assertNull("a recap with no length is none", f.recap);
        assertEquals("a short credits mid-episode passed over", 2_575_000, f.credits.start);
        assertEquals("a null end: to the end", -1, f.credits.end);
        assertEquals("TheIntroDB", f.credits.from);
    }

    @Test public void aniSkipsAnswerByArmsMapping() {
        String arm = "[{\"myanimelist\":1001,\"media\":\"TV\",\"themoviedb\":900,\"themoviedb-season\":1},"
                + "{\"myanimelist\":1002,\"media\":\"OVA\",\"themoviedb\":900,\"themoviedb-season\":0},"
                + "{\"myanimelist\":1003,\"media\":\"TV\",\"themoviedb\":900,\"themoviedb-season\":2}]";
        assertEquals(1001, SkipDb.parseArm(arm, 1));
        assertEquals(1003, SkipDb.parseArm(arm, 2));
        assertEquals("not anime: no mapping", 0, SkipDb.parseArm("[]", 1));
        SkipDb.Found f = SkipDb.parseAniSkip("{\"found\":true,\"results\":[{\"interval\":{\"startTime\":3.2,\"endTime\":93.2},\"skipType\":\"op\"},"
                + "{\"interval\":{\"startTime\":1417.1,\"endTime\":1507.1},\"skipType\":\"ed\"}],\"statusCode\":200}");
        assertEquals(3_200, f.intro.start);
        assertEquals(93_200, f.intro.end);
        assertEquals(1_417_100, f.credits.start);
        assertNull(f.recap);
        assertFalse(SkipDb.parseAniSkip("{\"found\":false,\"results\":[]}").any());
    }

    @Test public void askedOnceAndKept() {
        SkipDb.http = url -> {
            asked.add(url);
            if (url.contains("introdb.app")) return "{\"intro\":{\"start_ms\":61500,\"end_ms\":118000},\"outro\":null}";
            if (url.contains("theintrodb.org")) return "{\"credits\":[{\"start_ms\":2575000,\"end_ms\":null}]}";
            if (url.contains("arm.haglund.dev")) return "[]";
            return null;
        };
        SkipDb.Found f = SkipDb.find(app, "tt0000001", 900, true, 1, 2);
        assertEquals(61_500, f.intro.start);
        assertEquals("IntroDB", f.intro.from);
        assertEquals("TheIntroDB's for what IntroDB left out", 2_575_000, f.credits.start);
        assertEquals(asked.toString(), 2, asked.size());
        assertTrue(asked.get(0), asked.get(0).startsWith("https://api.introdb.app/segments?imdb_id=tt0000001&season=1&episode=2"));
        assertTrue(asked.get(1), asked.get(1).startsWith("https://api.theintrodb.org/v4/media?tmdb_id=900&season=1&episode=2"));
        // Asked again: from this TV, nothing fetched.
        asked.clear();
        SkipDb.Found again = SkipDb.find(app, "tt0000001", 900, true, 1, 2);
        assertEquals(61_500, again.intro.start);
        assertTrue(asked.toString(), asked.isEmpty());
        // A film: no season or episode asked.
        SkipDb.find(app, "tt0000002", 901, false, 0, 0);
        assertTrue(asked.get(0), asked.get(0).endsWith("imdb_id=tt0000002&is_movie=true"));
        assertTrue(asked.get(1), asked.get(1).endsWith("tmdb_id=901"));
    }

    // ---- the choice ---------------------------------------------------------------------------------------------------

    @Test public void theFirstThatMakesSenseForTheLength() {
        long ep = 45 * 60_000L, film = 125 * 60_000L;
        SkipDb.Found chapters = new SkipDb.Found(), db = new SkipDb.Found();
        chapters.intro = new SkipDb.Range(65_000, 125_000, SkipTimes.CHAPTERS);
        db.intro = new SkipDb.Range(60_000, 120_000, "IntroDB");
        db.credits = new SkipDb.Range(ep - 90_000, -1, "TheIntroDB");
        SkipTimes.Times t = SkipTimes.choose(chapters, db, null, -1, true, ep);
        assertEquals("the chapters first", SkipTimes.CHAPTERS, t.intro.from);
        assertEquals("the database's credits", ep - 90_000, t.credits.start);
        assertEquals("to the end", ep, t.credits.end);
        // What makes no sense is left out: an intro at the film's end, credits mid-episode, a long recap.
        SkipDb.Found odd = new SkipDb.Found();
        odd.intro = new SkipDb.Range(film - 10 * 60_000L, film - 9 * 60_000L, "IntroDB");
        odd.recap = new SkipDb.Range(0, 9 * 60_000L, "TheIntroDB");
        odd.credits = new SkipDb.Range(530_000, 579_000, "TheIntroDB");
        SkipTimes.Times o = SkipTimes.choose(null, odd, null, -1, true, ep);
        assertNull(o.intro);
        assertNull(o.recap);
        assertEquals("credits mid-episode: the guess instead", SkipTimes.GUESS, o.credits.from);
        assertNull(SkipTimes.plausible(SkipTimes.INTRO, odd.intro, film, false));
        assertNull("no length yet: credits wait", SkipTimes.plausible(SkipTimes.CREDITS, db.credits, 0, true));
        // The guess: an episode's last fortieth (25 s to a minute); a long film's last 4 to 8 minutes; a short one none.
        assertEquals(ep - 60_000, SkipTimes.guessCredits(true, ep));
        assertEquals(22 * 60_000L - 33_000, SkipTimes.guessCredits(true, 22 * 60_000L));
        assertEquals(film - 5 * 60_000L, SkipTimes.guessCredits(false, film));
        assertEquals(200 * 60_000L - 8 * 60_000L, SkipTimes.guessCredits(false, 200 * 60_000L));
        assertEquals(-1, SkipTimes.guessCredits(false, 60 * 60_000L));
        assertNull("a short film: no button at all", SkipTimes.choose(null, null, null, -1, false, 60 * 60_000L).credits);
        // Learned, after the files and databases.
        SkipTimes.Times l = SkipTimes.choose(null, null, new long[]{70_000, 130_000}, 80_000, true, ep);
        assertEquals(SkipTimes.LEARNED, l.intro.from);
        assertEquals(ep - 80_000, l.credits.start);
        // A recap and an intro over each other: the one that comes first.
        SkipDb.Found both = new SkipDb.Found();
        both.recap = new SkipDb.Range(0, 70_000, "IntroDB");
        both.intro = new SkipDb.Range(60_000, 120_000, "IntroDB");
        SkipTimes.Times b = SkipTimes.choose(null, both, null, -1, true, ep);
        assertNotNull(b.recap);
        assertNull(b.intro);
    }

    // ---- learned from the family --------------------------------------------------------------------------------------

    @Test public void theSeasonsIntroFromTwoEpisodesJumps() {
        assertTrue(SkipLearn.intro(62_000, 122_000));
        assertFalse("too short a jump", SkipLearn.intro(62_000, 80_000));
        assertFalse("too long", SkipLearn.intro(62_000, 62_000 + 151_000));
        assertFalse("too late in", SkipLearn.intro(13 * 60_000L, 13 * 60_000L + 60_000));
        assertFalse("backwards", SkipLearn.intro(122_000, 62_000));
        // One episode isn't enough; the same episode twice isn't either.
        SkipLearn.jumped(app, "p0|s|201", 1, "e1", 61_000, 121_000);
        SkipLearn.jumped(app, "p0|s|201", 1, "e1", 63_000, 123_000);
        assertNull(SkipLearn.intro(app, "p0|s|201", 1));
        // Another episode, at about the same spot: the season's intro.
        SkipLearn.jumped(app, "p0|s|201", 1, "e2", 65_000, 119_000);
        long[] in = SkipLearn.intro(app, "p0|s|201", 1);
        assertNotNull(in);
        assertEquals(64_000, in[0]);
        assertEquals(121_000, in[1]);
        assertNull("another season knows nothing yet", SkipLearn.intro(app, "p0|s|201", 2));
        // Far apart: not the same intro.
        SkipLearn.jumped(app, "p0|s|202", 1, "a1", 60_000, 120_000);
        SkipLearn.jumped(app, "p0|s|202", 1, "a2", 300_000, 360_000);
        assertNull(SkipLearn.intro(app, "p0|s|202", 1));
    }

    @Test public void theSeriesCreditsFromWhereNextIsPressed() {
        long dur = 45 * 60_000L;
        assertTrue(SkipLearn.credits(dur - 70_000, dur));
        assertFalse("not in its first half", SkipLearn.credits(10 * 60_000L, dur));
        assertFalse("not too early before the end", SkipLearn.credits(dur - 11 * 60_000L, dur));
        assertEquals(-1, SkipLearn.creditsBeforeEnd(app, "p0|s|201"));
        SkipLearn.endPressed(app, "p0|s|201", dur - 70_000, dur);
        SkipLearn.endPressed(app, "p0|s|201", dur - 90_000, dur);
        SkipLearn.endPressed(app, "p0|s|201", dur - 80_000, dur);
        assertEquals("the middle of the presses", 80_000, SkipLearn.creditsBeforeEnd(app, "p0|s|201"));
        SkipLearn.endPressed(app, "p0|s|201", 5 * 60_000L, dur);
        assertEquals("a press early on tells nothing", 80_000, SkipLearn.creditsBeforeEnd(app, "p0|s|201"));
    }
}
