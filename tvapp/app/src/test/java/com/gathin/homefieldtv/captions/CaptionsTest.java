package com.gathin.homefieldtv.captions;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The automatic subtitles' pure parts: the sound made 16 kHz mono, the words kept readable, the model unpacked safely. */
public class CaptionsTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void stereoAt48kBecomesMonoAt16kInTenthsOfASecond() {
        Pcm.Resampler r = new Pcm.Resampler();
        r.configure(48_000, 2, false);
        List<short[]> out = new ArrayList<>();
        ByteBuffer b = ByteBuffer.allocate(48_000 * 2 * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < 48_000; i++) {
            short v = (short) Math.round(10_000 * Math.sin(2 * Math.PI * 440 * i / 48_000.0));
            b.putShort(v).putShort(v);
        }
        b.flip();
        r.feed(b, (pcm, n) -> out.add(pcm));
        assertEquals(10, out.size());
        int peak = 0;
        for (short[] chunk : out) {
            assertEquals(Pcm.CHUNK, chunk.length);
            for (short s : chunk) peak = Math.max(peak, Math.abs(s));
        }
        // A 440 Hz tone comes through at nearly its loudness (the averaging barely touches it).
        assertTrue("peak " + peak, peak > 9_000 && peak <= 10_000);
    }

    @Test public void surroundSoundIsHeardMostlyFromTheCentre() {
        Pcm.Resampler r = new Pcm.Resampler();
        r.configure(16_000, 6, true);
        short[][] got = new short[1][];
        ByteBuffer b = ByteBuffer.allocate(Pcm.CHUNK * 6 * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < Pcm.CHUNK; i++) {
            // left, right, centre (the voices), LFE, back left, back right
            b.putFloat(0f).putFloat(0f).putFloat(0.5f).putFloat(1f).putFloat(1f).putFloat(1f);
        }
        b.flip();
        r.feed(b, (pcm, n) -> got[0] = pcm);
        assertEquals(Math.round(0.25f * 32767), got[0][10]);
        assertEquals(0, b.remaining());
        byte[] le = Pcm.bytes(new short[]{0x1234, -2}, 2);
        assertEquals(0x34, le[0] & 0xFF);
        assertEquals(0x12, le[1] & 0xFF);
        assertEquals(0xFE, le[2] & 0xFF);
        assertEquals(0xFF, le[3] & 0xFF);
    }

    @Test public void theWordsAreMadeReadable() {
        assertEquals("And I think he's through on goal.", CaptionText.finish("and i think   he's through on goal"));
        assertEquals("What time is it?", CaptionText.finish("what time is it"));
        assertEquals("Yes", CaptionText.finish("yes"));
        assertEquals("Already marked, so left.", CaptionText.finish("already marked, so left."));
        assertEquals("See you on Monday evening everyone.", CaptionText.finish("see you on monday evening everyone"));
        assertEquals("It's cold out, isn't it?", CaptionText.finish("it's cold out, isn't it"));
        assertEquals("He scores. And I'm sure of it now.", CaptionText.finish("he scores. and i'm sure of it now"));
        assertEquals("", CaptionText.finish("   "));
        assertFalse(CaptionText.worthShowing("the"));
        assertFalse(CaptionText.worthShowing(" huh "));
        assertTrue(CaptionText.worthShowing("the goal"));
    }

    @Test public void voskTimesAreReadFromItsWordList() {
        String json = "{\"result\":[{\"conf\":0.9,\"end\":1.2,\"start\":0.8,\"word\":\"hello\"},"
                + "{\"conf\":0.7,\"end\":2.1,\"start\":1.5,\"word\":\"there\"}],\"text\":\"hello there\"}";
        double[] w = VoskEngine.timing(json);
        assertEquals(0.8, w[0], 1e-9);
        assertEquals(2.1, w[1], 1e-9);
        assertEquals(0.8, w[2], 1e-9);
        assertEquals(null, VoskEngine.timing("{\"text\":\"\"}"));
        assertEquals(null, VoskEngine.timing("nonsense"));
        assertEquals("hello there", VoskEngine.field("{\"text\" : \"hello there\"}", "text"));
        assertEquals("", VoskEngine.field("{\"partial\" : \"\"}", "partial"));
        assertEquals("", VoskEngine.field("nonsense", "text"));
    }

    @Test public void quietTalkIsLiftedAndRumbleCut() {
        AudioClean c = new AudioClean(null);
        short[] s = new short[Pcm.CHUNK];
        for (int round = 0; round < 40; round++) {
            for (int i = 0; i < s.length; i++) {
                // A voice at about 400 (quiet) over a 30 Hz rumble far louder.
                s[i] = (short) Math.round(560 * Math.sin(2 * Math.PI * 300 * i / 16_000.0)
                        + 6_000 * Math.sin(2 * Math.PI * 30 * (i + round * s.length) / 16_000.0));
            }
            c.process(s, s.length);
        }
        double sum = 0;
        for (short v : s) sum += (double) v * v;
        double rms = Math.sqrt(sum / s.length);
        assertTrue("rms " + rms, rms > 1_200 && rms < 6_000);
        assertTrue(c.gain() > 1.5f && c.gain() <= AudioClean.MAX_GAIN);
        // Silence is not lifted.
        AudioClean q = new AudioClean(null);
        short[] hiss = new short[Pcm.CHUNK];
        for (int i = 0; i < hiss.length; i++) hiss[i] = (short) (i % 2 == 0 ? 20 : -20);
        for (int k = 0; k < 20; k++) q.process(hiss, hiss.length);
        assertEquals(1f, q.gain(), 0.01f);
    }

    @Test public void theModelUnpacksIntoItsFolderOnly() throws IOException {
        File into = tmp.newFolder("model");
        byte[] ok = zip("m/am/final.mdl", "m/conf/mfcc.conf");
        VoskModel.unzip(new ByteArrayInputStream(ok), into);
        assertTrue(VoskModel.valid(new File(into, "m")));
        assertFalse(VoskModel.valid(into));
        File other = tmp.newFolder("other");
        try {
            VoskModel.unzip(new ByteArrayInputStream(zip("../escape.txt")), other);
            fail("an entry outside the folder was written");
        } catch (IOException expected) {
            assertFalse(new File(other.getParentFile(), "escape.txt").exists());
        }
    }

    private static byte[] zip(String... names) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            for (String n : names) {
                z.putNextEntry(new ZipEntry(n));
                z.write(("x " + n).getBytes(StandardCharsets.UTF_8));
                z.closeEntry();
            }
        }
        return b.toByteArray();
    }

    // ---- numbers, sentence ends, the offline model's word times ----------------------------------------------------

    private static String figures(String said) {
        return String.join(" ", CaptionText.figures(said.split(" ")).words);
    }

    @Test public void numbersSpeltOutAreWrittenInFigures() {
        assertEquals("25 people", figures("twenty five people"));
        assertEquals("in 1999", figures("in nineteen ninety nine"));
        assertEquals("by 2026", figures("by twenty twenty six"));
        assertEquals("180 runs", figures("a hundred and eighty runs"));
        assertEquals("5,000 fans", figures("five thousand fans"));
        assertEquals("50% of them", figures("fifty percent of them"));
        assertEquals("3.5 million", figures("three point five million"));
        assertEquals("the 21st of June", figures("the twenty first of June"));
        // One to nine on their own read better as words, and words that only look like numbers stay.
        assertEquals("two goals in three games", figures("two goals in three games"));
        assertEquals("one of them won", figures("one of them won"));
        assertEquals("no one came", figures("no one came"));
        // Each figure knows which of the words it was made from, so it keeps their times.
        CaptionText.Figures f = CaptionText.figures("there were twenty five thousand of them".split(" "));
        assertEquals("there were 25,000 of them", String.join(" ", f.words));
        assertEquals(2, f.from[2]);
        assertEquals(4, f.to[2]);
        assertEquals(5, f.from[3]);
        assertEquals(6, f.to[4]);
        assertEquals("st", CaptionText.suffix(21));
        assertEquals("th", CaptionText.suffix(12));
        assertEquals("nd", CaptionText.suffix(2));
        assertEquals("rd", CaptionText.suffix(103));
    }

    @Test public void aSentencesEndIsMarkedByWhatItSays() {
        assertEquals("?", CaptionText.ending("what time is it".split(" ")));
        assertEquals("?", CaptionText.ending("it was good wasn't it".split(" ")));
        assertEquals(".", CaptionText.ending("we will be back after the break".split(" ")));
        // A fragment gets no mark; one that has a mark keeps its own.
        assertEquals("", CaptionText.ending("and then".split(" ")));
        assertEquals("", CaptionText.ending("we will be back after the break!".split(" ")));
        assertEquals("", CaptionText.ending(new String[0]));
        assertTrue(CaptionText.named("monday"));
        assertTrue(CaptionText.named("London,"));
        assertFalse(CaptionText.named("morning"));
    }

    @Test public void theOfflineModelsWordTimesAreReadAndDoubtedWhenTheyCannotBeRight() {
        String partial = "{\"partial\": \"good evening\", \"partial_result\": [{\"word\": \"good\", \"start\": 12.0,"
                + " \"end\": 12.3, \"conf\": 0.9}, {\"word\": \"evening\", \"start\": 12.36, \"end\": 12.9, \"conf\": 0.7}]}";
        // The model counts from when it was made; the sound given to it is counted from 2 s later.
        VoskEngine.Words w = VoskEngine.words(partial, "partial_result", "partial", -2_000, 11_000);
        assertEquals("good evening", w.text);
        assertEquals(10_000, w.starts[0]);
        assertEquals(10_300, w.ends[0]);
        assertEquals(10_360, w.starts[1]);
        assertEquals(0.8, w.conf, 0.001);
        // A finished line has its words under another name.
        String line = "{\"result\": [{\"word\": \"hello\", \"start\": 1.0, \"end\": 1.4, \"conf\": 1.0}], \"text\": \"hello\"}";
        w = VoskEngine.words(line, "result", "text", 0, 1_500);
        assertEquals("hello", w.text);
        assertEquals(1_000, w.starts[0]);
        // Words said "after" the sound it has heard, or not one time for every word: the words stand without times.
        w = VoskEngine.words(partial, "partial_result", "partial", 0, 5_000);
        assertEquals("good evening", w.text);
        assertTrue(w.starts == null && w.ends == null);
        w = VoskEngine.words("{\"partial\": \"good evening all\", \"partial_result\": [{\"word\": \"good\", \"start\": 1.0,"
                + " \"end\": 1.2}]}", "partial_result", "partial", 0, 2_000);
        assertEquals("good evening all", w.text);
        assertTrue(w.starts == null);
        // An older model with no word list, and an answer that isn't one at all.
        w = VoskEngine.words("{\"partial\": \"good\"}", "partial_result", "partial", 0, 2_000);
        assertEquals("good", w.text);
        assertTrue(w.starts == null);
        w = VoskEngine.words("not json", "partial_result", "partial", 0, 2_000);
        assertEquals("", w.text);
        assertTrue(w.starts == null);
    }
}
