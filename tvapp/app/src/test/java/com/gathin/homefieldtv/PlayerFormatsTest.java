package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import androidx.media3.common.C;
import androidx.media3.common.ColorInfo;
import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.MadeUpChannels;
import com.gathin.homefieldtv.engine.Resume;
import com.gathin.homefieldtv.engine.Source;
import com.gathin.homefieldtv.engine.Sources;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What really plays, from the tracks (TrackFormats, FormatWatch): the mapper's quality, HDR and sound (and what the TV
 * makes of them), the film player's chips and Info from made-up tracks, its tag at the top right as it starts and when the
 * sound track changes, and the live player's tag only over the plain full-screen picture. Made-up titles and channels.
 */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class PlayerFormatsTest {
    private static final String FILM = "p0|m|101";
    private Object catalogueWas;
    private ActivityController<TvActivity> live;
    private Context made;

    @After public void tearDown() throws Exception {
        if (catalogueWas != null) catalogue().set(null, catalogueWas);
        if (live != null) live.pause().stop().destroy();
        if (made != null) MadeUpChannels.unload(made);
        LiveTv.previewWidth = LiveTv.previewHeight = 0;
        Exec.inline = false;
    }

    // ---- made-up tracks ---------------------------------------------------------------------------------------------

    private static ColorInfo colour(int transfer) {
        return new ColorInfo.Builder().setColorSpace(C.COLOR_SPACE_BT2020).setColorRange(C.COLOR_RANGE_LIMITED)
                .setColorTransfer(transfer).setLumaBitdepth(10).setChromaBitdepth(10).build();
    }

    private static Format video(String mime, String codecs, int w, int h, int transfer) {
        Format.Builder b = new Format.Builder().setSampleMimeType(mime).setCodecs(codecs).setWidth(w).setHeight(h).setFrameRate(23.976f);
        if (transfer != Format.NO_VALUE) b.setColorInfo(colour(transfer));
        return b.build();
    }

    private static Format sound(String mime, String codecs, int channels, String language, String label) {
        return new Format.Builder().setSampleMimeType(mime).setCodecs(codecs).setChannelCount(channels).setLanguage(language)
                .setLabel(label).build();
    }

    /** A TV that shows every HDR kind, decodes Dolby Vision and passes encoded sound through to its amplifier. */
    private static TrackFormats.Tv everything() {
        TrackFormats.Tv tv = new TrackFormats.Tv();
        tv.screen = new int[]{TrackFormats.SCREEN_DV, TrackFormats.SCREEN_HDR10, TrackFormats.SCREEN_HLG, TrackFormats.SCREEN_HDR10_PLUS};
        tv.dvDecoder = true;
        tv.passthrough = true;
        tv.takesEncoded = true;
        return tv;
    }

    private static String hdr(Format v, TrackFormats.Tv tv, String says) {
        return TrackFormats.read(v, 0, 0, null, says, 0, 0, tv).hdr;
    }

    private static String audio(Format a, TrackFormats.Tv tv, String says) {
        return TrackFormats.read(null, 0, 0, a, says, 0, 0, tv).audio;
    }

    // ---- the mapper -------------------------------------------------------------------------------------------------

    @Test public void theQualityFromTheDecodedSize() {
        assertEquals("4K UHD", TrackFormats.quality(3840, 2160));
        assertEquals("a scope film by its width", "4K UHD", TrackFormats.quality(3840, 1608));
        assertEquals("1440p", TrackFormats.quality(2560, 1440));
        assertEquals("1080p", TrackFormats.quality(1920, 1080));
        assertEquals("1080p", TrackFormats.quality(1920, 800));
        assertEquals("a 4:3 one by its height", "1080p", TrackFormats.quality(1440, 1080));
        assertEquals("720p", TrackFormats.quality(1280, 720));
        assertEquals("720p", TrackFormats.quality(1280, 534));
        assertEquals("SD", TrackFormats.quality(720, 576));
        assertEquals("SD", TrackFormats.quality(640, 360));
        assertEquals("", TrackFormats.quality(0, 0));
        // The decoded size counts over the container's.
        Format f = video(MimeTypes.VIDEO_H264, "avc1.640028", 1280, 720, Format.NO_VALUE);
        assertEquals("1080p", TrackFormats.read(f, 1920, 1080, null, "", 0, 0, everything()).quality);
        assertEquals("720p", TrackFormats.read(f, 0, 0, null, "", 0, 0, everything()).quality);
    }

    @Test public void theHdr() {
        TrackFormats.Tv tv = everything();
        assertEquals("HDR10", hdr(video(MimeTypes.VIDEO_H265, "hvc1.2.4.L153", 3840, 2160, C.COLOR_TRANSFER_ST2084), tv, ""));
        assertEquals("HDR10+ when the copy says so", "HDR10+",
                hdr(video(MimeTypes.VIDEO_H265, "hvc1.2.4.L153", 3840, 2160, C.COLOR_TRANSFER_ST2084), tv, "Glass.Harbour.2160p.HDR10+.mkv"));
        assertEquals("HLG", hdr(video(MimeTypes.VIDEO_H265, "hvc1.2.4.L153", 3840, 2160, C.COLOR_TRANSFER_HLG), tv, ""));
        assertEquals("SDR", hdr(video(MimeTypes.VIDEO_H264, "avc1.640028", 1920, 1080, C.COLOR_TRANSFER_SDR), tv, ""));
        assertEquals("no colour said: SDR", "SDR", hdr(video(MimeTypes.VIDEO_H264, "avc1.640028", 1920, 1080, Format.NO_VALUE), tv, ""));
        // A name saying HDR changes nothing when the picture isn't (what plays counts).
        assertEquals("SDR", hdr(video(MimeTypes.VIDEO_H264, null, 1920, 1080, Format.NO_VALUE), tv, "Film.2160p.DV.HDR10.mkv"));
        // Dolby Vision by its mime, or by a codecs string alone.
        assertEquals("Dolby Vision", hdr(video(MimeTypes.VIDEO_DOLBY_VISION, "dvhe.08.06", 3840, 2160, C.COLOR_TRANSFER_ST2084), tv, ""));
        assertEquals("Dolby Vision", hdr(video(MimeTypes.VIDEO_H265, "dvh1.08.06", 3840, 2160, C.COLOR_TRANSFER_ST2084), tv, ""));
        assertEquals("Dolby Vision", hdr(video(MimeTypes.VIDEO_AV1, "dav1.10.06", 3840, 2160, Format.NO_VALUE), tv, ""));
        assertEquals(8, TrackFormats.dvProfile("dvhe.08.06"));
        assertEquals(5, TrackFormats.dvProfile("dvh1.05.06"));
        assertEquals(-1, TrackFormats.dvProfile("hvc1.2.4"));
    }

    @Test public void whatTheTvMakesOfThePicture() {
        Format dv8 = video(MimeTypes.VIDEO_DOLBY_VISION, "dvhe.08.06", 3840, 2160, C.COLOR_TRANSFER_ST2084);
        // No Dolby Vision decoder: its HDR10 base layer.
        TrackFormats.Tv noDv = everything();
        noDv.dvDecoder = false;
        assertEquals("Dolby Vision → HDR10", hdr(dv8, noDv, ""));
        // The decoder chosen tells, over what the TV has.
        TrackFormats.Tv chosen = everything();
        chosen.dvDecoding = 0;
        assertEquals("Dolby Vision → HDR10", hdr(dv8, chosen, ""));
        chosen.dvDecoding = 1;
        assertEquals("Dolby Vision", hdr(dv8, chosen, ""));
        // An HLG base (profile 8.4), and profile 5 with no base layer at all.
        assertEquals("Dolby Vision → HLG", hdr(video(MimeTypes.VIDEO_DOLBY_VISION, "dvhe.08.06", 3840, 2160, C.COLOR_TRANSFER_HLG), noDv, ""));
        assertEquals("Dolby Vision (not supported)", hdr(video(MimeTypes.VIDEO_DOLBY_VISION, "dvhe.05.06", 3840, 2160, Format.NO_VALUE), noDv, ""));
        // A screen without HDR: tone-mapped; one with HDR10 but not HDR10+.
        TrackFormats.Tv sdr = everything();
        sdr.screen = new int[0];
        assertEquals("HDR10 → SDR", hdr(video(MimeTypes.VIDEO_H265, null, 3840, 2160, C.COLOR_TRANSFER_ST2084), sdr, ""));
        TrackFormats.Tv hdr10 = everything();
        hdr10.screen = new int[]{TrackFormats.SCREEN_HDR10, TrackFormats.SCREEN_HLG};
        assertEquals("HDR10+ → HDR10", hdr(video(MimeTypes.VIDEO_H265, null, 3840, 2160, C.COLOR_TRANSFER_ST2084), hdr10, "HDR10+"));
        assertEquals("a DV decoder, the screen without DV", "Dolby Vision → HDR10", hdr(dv8, hdr10, ""));
        assertEquals("SDR is SDR anywhere", "SDR", hdr(video(MimeTypes.VIDEO_H264, null, 1920, 1080, Format.NO_VALUE), sdr, ""));
    }

    @Test public void theSound() {
        TrackFormats.Tv tv = everything();
        assertEquals("Dolby Atmos 5.1", audio(sound(MimeTypes.AUDIO_E_AC3_JOC, "ec+3", 6, "en", null), tv, ""));
        assertEquals("E-AC-3 JOC by its codecs", "Dolby Atmos 5.1", audio(sound(MimeTypes.AUDIO_E_AC3, "ec+3", 6, "en", null), tv, ""));
        assertEquals("JOC's objects: no channels", "Dolby Atmos", audio(sound(MimeTypes.AUDIO_E_AC3_JOC, null, 16, "en", null), tv, ""));
        assertEquals("TrueHD Atmos as its copy says", "Dolby Atmos 7.1",
                audio(sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), tv, "Glass.Harbour.2024.2160p.REMUX.TrueHD.Atmos.7.1.mkv"));
        assertEquals("or its label", "Dolby Atmos 7.1", audio(sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", "English Atmos"), tv, ""));
        assertEquals("Dolby TrueHD 7.1", audio(sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), tv, ""));
        // Atmos in the name, an AC-3 track chosen: what plays counts.
        assertEquals("Dolby Digital 5.1", audio(sound(MimeTypes.AUDIO_AC3, null, 6, "en", null), tv, "Film.TrueHD.Atmos.7.1.mkv"));
        assertEquals("DTS-HD MA 7.1", audio(sound(MimeTypes.AUDIO_DTS_HD, null, 8, "en", null), tv, ""));
        assertEquals("DTS-HD MA 5.1", audio(sound(MimeTypes.AUDIO_DTS, null, 6, "en", null), tv, "Film.1080p.BluRay.DTS-HD.MA.5.1.mkv"));
        assertEquals("DTS-HD MA 5.1", audio(sound(MimeTypes.AUDIO_DTS, "dtsl", 6, "en", null), tv, ""));
        assertEquals("DTS:X 7.1", audio(sound(MimeTypes.AUDIO_DTS_X, null, 8, "en", null), tv, ""));
        assertEquals("DTS 5.1", audio(sound(MimeTypes.AUDIO_DTS, null, 6, "en", null), tv, ""));
        assertEquals("Dolby Digital+ 5.1", audio(sound(MimeTypes.AUDIO_E_AC3, null, 6, "en", null), tv, ""));
        assertEquals("Dolby Digital 5.1", audio(sound(MimeTypes.AUDIO_AC3, null, 6, "en", null), tv, ""));
        assertEquals("AAC Stereo", audio(sound(MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, "en", null), tv, ""));
        assertEquals("MP2 Stereo", audio(sound(MimeTypes.AUDIO_MPEG_L2, null, 2, "en", null), tv, ""));
        assertEquals("Opus 5.1", audio(sound(MimeTypes.AUDIO_OPUS, null, 6, "en", null), tv, ""));
    }

    @Test public void whatTheTvMakesOfTheSound() {
        Format joc = sound(MimeTypes.AUDIO_E_AC3_JOC, "ec+3", 6, "en", null);
        // Passed through to the amplifier: as it is.
        TrackFormats.Tv tv = everything();
        assertEquals("Dolby Atmos 5.1", audio(joc, tv, ""));
        // Settings › Player › Passthrough off (or the way out can't take it): decoded on the TV.
        tv.takesEncoded = false;
        assertEquals("Atmos (decoded to 5.1)", audio(joc, tv, ""));
        // Mixed down to two speakers.
        tv.downmix = true;
        assertEquals("Atmos (decoded to stereo)", audio(joc, tv, ""));
        assertEquals("Dolby Digital+ 5.1 → Stereo", audio(sound(MimeTypes.AUDIO_E_AC3, null, 6, "en", null), tv, ""));
        assertEquals("AAC Stereo", audio(sound(MimeTypes.AUDIO_AAC, null, 2, "en", null), tv, ""));
        // The way out as the player set it up counts over what was expected: encoded is passed through.
        TrackFormats.Tv out = everything();
        out.takesEncoded = false;
        out.outEncoding = C.ENCODING_E_AC3_JOC;
        assertEquals("Dolby Atmos 5.1", audio(joc, out, ""));
        out.outEncoding = C.ENCODING_PCM_16BIT;
        out.outChannels = 6;
        assertEquals("Atmos (decoded to 5.1)", audio(joc, out, ""));
        out.outChannels = 2;
        assertEquals("Atmos (decoded to stereo)", audio(joc, out, ""));
        // FFmpeg decoding AC-3 to its 5.1: the source's format, its channels kept.
        out.outChannels = 6;
        assertEquals("Dolby Digital 5.1", audio(sound(MimeTypes.AUDIO_AC3, null, 6, "en", null), out, ""));
    }

    @Test public void allOfItAndInfosDetails() {
        Format v = new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).setCodecs("dvhe.08.06").setWidth(3840)
                .setHeight(1608).setFrameRate(23.976f).setColorInfo(colour(C.COLOR_TRANSFER_ST2084)).build();
        Format a = sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null);
        String name = "Glass.Harbour.2024.2160p.UHD.BluRay.REMUX.DV.HDR10.TrueHD.Atmos.7.1.mkv";
        TrackFormats.Shown s = TrackFormats.read(v, 0, 0, a, name, 40L << 30, 125 * 60_000L, everything());
        assertEquals(Arrays.asList("2160p", "Dolby Vision", "Dolby Atmos 7.1"), s.words());
        assertEquals("2160p  ·  Dolby Vision  ·  Dolby Atmos 7.1", s.line());
        assertEquals("HEVC 10-bit  ·  3840 × 1608  ·  23.976 fps  ·  ≈ 45.8 Mb/s", s.picture);
        assertEquals("Dolby Vision profile 8", s.colour);
        assertEquals("Dolby Atmos (TrueHD)  ·  7.1  ·  English", s.sound);
        assertEquals("Passed through to your amplifier or soundbar", s.soundOut);
        TrackFormats.Tv noDv = everything();
        noDv.dvDecoder = false;
        noDv.takesEncoded = false;
        TrackFormats.Shown base = TrackFormats.read(v, 0, 0, a, name, 0, 0, noDv);
        assertEquals("Dolby Vision profile 8 → HDR10 on this TV", base.colour);
        assertEquals("Atmos (decoded to 7.1)", base.audio);
        assertEquals("Decoded on the TV to 7.1", base.soundOut);
        assertEquals("HEVC 10-bit  ·  3840 × 1608  ·  23.976 fps", base.picture);
        // A track's own bitrate over the file's; frame rates as Info writes them.
        assertEquals("8.0 Mb/s", TrackFormats.bitrate(8_000_000, Format.NO_VALUE, 0, 0));
        assertEquals("25 fps", TrackFormats.fps(25f));
        assertEquals("59.94 fps", TrackFormats.fps(59.94f));
        assertEquals("", TrackFormats.fps(Format.NO_VALUE));
        // The chips' case.
        assertEquals("1080p", TrackFormats.chipCase("1080p"));
        assertEquals("4K UHD", TrackFormats.chipCase("4K UHD"));
        assertEquals("DOLBY ATMOS 7.1", TrackFormats.chipCase("Dolby Atmos 7.1"));
        assertEquals("DOLBY VISION → HDR10", TrackFormats.chipCase("Dolby Vision → HDR10"));
        assertFalse(TrackFormats.Shown.NONE.known());
    }

    @Test public void theLiveCardsBadgeRow() {
        // UHD · HDR10 · 50 FPS · 5.1 · AD · S · LIVE, from the stream's real values.
        Format uhd = video(MimeTypes.VIDEO_H265, "hvc1.2.4.L153", 3840, 2160, C.COLOR_TRANSFER_ST2084);
        Format dd = sound(MimeTypes.AUDIO_E_AC3, null, 6, "en", null);
        assertEquals("no LIVE box: the family's", Arrays.asList("2160p", "HDR10", "50 FPS", "DOLBY DIGITAL+", "5.1", "AD", "S"),
                TrackFormats.badges(uhd, 0, 0, dd, "", 50, true, true));
        assertEquals(Arrays.asList("720p", "DTS-HD MA", "7.1"),
                TrackFormats.badges(video(MimeTypes.VIDEO_H264, null, 1280, 720, Format.NO_VALUE), 0, 0, sound(MimeTypes.AUDIO_DTS_HD, null, 8, "en", null), "", 0, false, false));
        // An HD channel in SDR with stereo, behind live: no HDR badge, no LIVE; nothing known, nothing said.
        Format hd = video(MimeTypes.VIDEO_H264, "avc1.640028", 1280, 720, Format.NO_VALUE);
        assertEquals(Arrays.asList("720p", "25 FPS", "STEREO"),
                TrackFormats.badges(hd, 0, 0, sound(MimeTypes.AUDIO_AAC, null, 2, "en", null), "", 25, false, false));
        assertEquals(Arrays.asList("1080p", "DV", "ATMOS"), TrackFormats.badges(video(MimeTypes.VIDEO_DOLBY_VISION, "dvhe.08.06", 1920, 1080,
                C.COLOR_TRANSFER_ST2084), 0, 0, sound(MimeTypes.AUDIO_E_AC3_JOC, null, 6, "en", null), "", 0, false, false));
        assertTrue(TrackFormats.badges(null, 0, 0, null, "", 0, false, false).isEmpty());
        // Drawn as marks: the formats' logos where the app has them, the rest in outlined boxes, subtitles as a glyph.
        assertEquals("[logo:HDR10]", FormatMarks.pieces("HDR10").toString());
        assertEquals("[logo:HDR10+]", FormatMarks.pieces("HDR10+").toString());
        assertEquals("[logo:DOLBY VISION]", FormatMarks.pieces("DV").toString());
        assertEquals("[logo:DOLBY VISION, →, logo:HDR10]", FormatMarks.pieces("DOLBY VISION → HDR10").toString());
        assertEquals("[logo:DOLBY ATMOS, text:7.1]", FormatMarks.pieces("Dolby Atmos 7.1").toString());
        assertEquals("[logo:DOLBY ATMOS, →, text:5.1]", FormatMarks.pieces("Atmos (decoded to 5.1)").toString());
        assertEquals("one thing a box", "[logo:DOLBY, text:DD+, text:5.1]", FormatMarks.pieces("DOLBY DIGITAL+ 5.1").toString());
        assertEquals("[text:AAC, text:STEREO]", FormatMarks.pieces("AAC STEREO").toString());
        assertEquals("[text:4K UHD]", FormatMarks.pieces("4K UHD").toString());
        assertEquals("[logo:DOLBY]", FormatMarks.pieces("DOLBY").toString());
        assertEquals("[text:UHD]", FormatMarks.pieces("UHD").toString());
        assertEquals("[text:HLG]", FormatMarks.pieces("HLG").toString());
        assertEquals("[text:DTS-HD MA, text:7.1]", FormatMarks.pieces("DTS-HD MA 7.1").toString());
        assertEquals("[subs]", FormatMarks.pieces("S").toString());
        // Every box the same width, whatever it holds.
        FormatMarks.Style st = new FormatMarks.Style(30f, 0xFFFFFFFF, 0xB3FFFFFF);
        float box = FormatMarks.width(FormatMarks.pieces("HDR10").get(0), st);
        for (String w : new String[]{"UHD", "AD", "S", "DOLBY", "5.1", "DTS-HD MA", "Dolby Atmos"}) assertEquals(w, box, FormatMarks.width(FormatMarks.pieces(w).get(0), st), 0.01f);
        // An audio-described track by its role or its label.
        assertTrue(TrackFormats.describes(new Format.Builder().setRoleFlags(C.ROLE_FLAG_DESCRIBES_VIDEO).build()));
        assertTrue(TrackFormats.describes(sound(MimeTypes.AUDIO_AAC, null, 2, "en", "English (AD)")));
        assertTrue(TrackFormats.describes(sound(MimeTypes.AUDIO_AAC, null, 2, "en", "Audio Description")));
        assertFalse(TrackFormats.describes(sound(MimeTypes.AUDIO_AAC, null, 2, "en", "Broadcast")));
    }

    // ---- the film player ----------------------------------------------------------------------------------------------

    private static java.lang.reflect.Field catalogue() throws Exception {
        java.lang.reflect.Field f = Catalog.class.getDeclaredField("instance");
        f.setAccessible(true);
        return f;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static void wait(int ms) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));
    }

    private static void press(android.app.Activity a, int code) {
        long t = SystemClock.uptimeMillis();
        a.dispatchKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0));
        a.dispatchKeyEvent(new KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0));
        idle();
    }

    private VodActivity film() throws Exception {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        catalogueWas = catalogue().get(null);
        catalogue().set(null, null);
        Sources.clear(app);
        Sources.put(app, "p0", "Home", new Source(Source.XTREAM, null, null, "http://provider.example:8080", "made-up", "made-up"));
        long now = System.currentTimeMillis();
        List<String> rows = new ArrayList<>();
        rows.add("c\tm\t1\tFilms");
        rows.add("m\t101\tGlass Harbour (2024) 4K\t1\t\t7.8\t" + now + "\tmkv\t2024\t\t\t");
        Map<String, Catalog.Details> pages = new HashMap<>();
        pages.put(FILM, Catalog.previewDetails("A made-up story of a harbour.", "Drama", "Ada Lune, Bo Marsh", "Cy Reed", "2024-03-01",
                "", "7.8", "15", 125, null));
        Catalog.get(app).useForPreview(rows, pages);
        Resume.clear(app);
        VodActivity.previewDur = 125 * 60_000L;
        VodActivity.previewPos = 52 * 60_000L;
        VodActivity.previewPlaying = true;
        Intent i = new Intent(app, VodActivity.class).putExtra(VodActivity.TITLE, FILM).putExtra(VodActivity.EPISODE, "")
                .putExtra(VodActivity.START, 0L);
        VodActivity v = Robolectric.buildActivity(VodActivity.class, i).setup().get();
        idle();
        return v;
    }

    private static List<Catalog.Play> copies() {
        Catalog.Play torbox = Catalog.previewPlay("torbox:torrent:1:2", "");
        torbox.picture = Catalog.PICTURE_4K;
        torbox.hdr = "Dolby Vision";
        torbox.sound = "Dolby Atmos";
        torbox.name = "Glass.Harbour.2024.2160p.REMUX.DV.TrueHD.Atmos.7.1.mkv";
        Catalog.Play home = Catalog.previewPlay("http://a.example/1.mkv", "Home");
        home.picture = Catalog.PICTURE_1080;
        home.name = "Glass Harbour 1080p";
        return Arrays.asList(torbox, home);
    }

    private static void giveTv(VodActivity v) {
        TrackFormats.Tv tv = v.previewTv();
        TrackFormats.Tv all = everything();
        tv.screen = all.screen;
        tv.dvDecoder = true;
        tv.passthrough = true;
        tv.takesEncoded = true;
        tv.downmix = false;
    }

    private static Format dvFilm() {
        return new Format.Builder().setSampleMimeType(MimeTypes.VIDEO_DOLBY_VISION).setCodecs("dvhe.08.06").setWidth(3840)
                .setHeight(1608).setFrameRate(23.976f).setColorInfo(colour(C.COLOR_TRANSFER_ST2084)).build();
    }

    @Test public void theOverlaysChipsFromTheRealTracks() throws Exception {
        VodActivity v = film();
        giveTv(v);
        v.previewSources(copies(), 0, false);
        // Before the tracks are known: the name's marks, as before.
        assertEquals(Arrays.asList("2160p", "DOLBY VISION", "DOLBY ATMOS"), v.chips());
        v.previewTracks(dvFilm(), sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), 3840, 1608);
        assertEquals(Arrays.asList("2160p", "DOLBY VISION", "DOLBY ATMOS 7.1"), v.chips());
        assertTrue(v.overlayOn());
        // A copy whose name says nothing, its tracks say it all.
        v.previewSources(copies(), 1, false);
        v.previewTracks(video(MimeTypes.VIDEO_H265, "hvc1.2.4.L153", 3840, 2160, C.COLOR_TRANSFER_HLG),
                sound(MimeTypes.AUDIO_AC3, null, 6, "en", null), 3840, 2160);
        assertEquals(Arrays.asList("2160p", "HLG", "DOLBY DIGITAL 5.1"), v.chips());
        // Info's whole story (MORE) has what really plays at its side.
        press(v, KeyEvent.KEYCODE_INFO);
        assertEquals(VodTabs.INFO, v.tabs().shown());
        assertTrue(v.tabs().moreShown());
        press(v, KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals(VodTabs.I_MORE, v.tabs().infoItem());
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertTrue(v.tabs().about());
        String words = v.tabs().sideWords();
        assertTrue(words, words.contains("Playing now"));
        assertTrue(words, words.contains("HEVC 10-bit  ·  3840 × 2160  ·  23.976 fps"));
        assertTrue(words, words.contains("Dolby Digital  ·  5.1  ·  English  ·  Passed through to your amplifier or soundbar"));
    }

    @Test public void theTagAsItStartsAndWhenTheSoundChanges() throws Exception {
        VodActivity v = film();
        giveTv(v);
        v.previewSources(copies(), 0, false);
        v.previewTracks(dvFilm(), sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), 3840, 1608);
        FormatTag tag = v.formatTag();
        assertNotNull(tag);
        assertTrue(tag.showing());
        assertEquals(Arrays.asList("2160p", "Dolby Vision", "Dolby Atmos 7.1"), tag.words());
        // At the very top, the overlay up or not (the Glass overlay has nothing at the top).
        assertEquals(0f, tag.getTranslationY(), 0.5f);
        press(v, KeyEvent.KEYCODE_BACK);
        assertEquals(0f, tag.getTranslationY(), 0.5f);
        // The same tracks again (the player telling twice): no new tag; about five seconds, then gone.
        wait(4_000);
        v.previewTracks(dvFilm(), sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), 3840, 1608);
        assertTrue(tag.showing());
        wait(1_200);
        assertFalse(tag.showing());
        // The same sound told again once it has gone: no tag for it.
        v.previewTracks(dvFilm(), sound(MimeTypes.AUDIO_TRUEHD, null, 8, "en", null), 3840, 1608);
        assertFalse(tag.showing());
        // Another sound track chosen: the tag again, with its words.
        v.previewTracks(dvFilm(), sound(MimeTypes.AUDIO_AC3, null, 6, "fr", null), 3840, 1608);
        assertTrue(tag.showing());
        assertEquals(Arrays.asList("2160p", "Dolby Vision", "Dolby Digital 5.1"), tag.words());
        wait((int) FormatTag.SHOW_MS + 200);
        assertFalse(tag.showing());
        // Another source (chosen from the copies): the tag again once its tracks are known.
        press(v, KeyEvent.KEYCODE_DPAD_UP);
        press(v, KeyEvent.KEYCODE_DPAD_DOWN);
        press(v, KeyEvent.KEYCODE_DPAD_CENTER);
        assertEquals("Glass Harbour 1080p", v.source().name);
        assertFalse(tag.showing());
        v.previewTracks(video(MimeTypes.VIDEO_H264, "avc1.640028", 1920, 1080, Format.NO_VALUE),
                sound(MimeTypes.AUDIO_AAC, "mp4a.40.2", 2, "en", null), 1920, 1080);
        assertTrue(tag.showing());
        assertEquals(Arrays.asList("1080p", "SDR", "AAC Stereo"), tag.words());
    }

    // ---- the live player ---------------------------------------------------------------------------------------------

    @Test public void theLiveTagOnlyOverThePlainFullScreenPicture() {
        Exec.inline = true;
        Context app = RuntimeEnvironment.getApplication();
        made = app;
        List<Channel> ch = MadeUpChannels.load(app);
        LiveTv.previewWidth = 1920;
        LiveTv.previewHeight = 1080;
        live = Robolectric.buildActivity(TvActivity.class).setup();
        TvActivity a = live.get();
        idle();
        a.watch(ch.get(2));
        idle();
        LiveScreen screen = (LiveScreen) a.top();
        FormatTag tag = screen.formatTagView();
        // The channel's card at the foot has the chips from its tracks: no tag doubling them, nor after the card goes.
        assertEquals(Arrays.asList("1080p", "STEREO"), LiveScreen.chips(a.live));
        assertFalse(tag.showing());
        press(a, KeyEvent.KEYCODE_BACK);
        assertFalse(tag.showing());
        // A channel starting on the plain full-screen picture: the tag for about five seconds.
        a.live.play(ch.get(3));
        idle();
        assertTrue(tag.showing());
        assertEquals(Arrays.asList("1080p", "SDR", "Stereo"), tag.words());
        wait((int) FormatTag.SHOW_MS + 200);
        assertFalse(tag.showing());
        // Anything over the picture takes it away at once (the channel list).
        a.live.play(ch.get(4));
        idle();
        assertTrue(tag.showing());
        press(a, KeyEvent.KEYCODE_DPAD_LEFT);
        assertFalse(tag.showing());
        for (int i = 0; i < 3 && a.top() != screen; i++) press(a, KeyEvent.KEYCODE_BACK);
        // The picture in a window (not the whole screen): none.
        a.live.place(new Rect(0, 0, 640, 360));
        a.live.play(ch.get(5));
        idle();
        assertFalse(tag.showing());
    }
}
