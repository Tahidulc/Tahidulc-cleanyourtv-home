package com.gathin.homefieldtv.breaks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Which of a competition's intro videos plays: the 4K one where the decoder plays it, else the 1080 one, else none. */
public class IntroFilesTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File put(String name) throws IOException {
        File f = new File(tmp.getRoot(), name);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(new byte[]{0, 0, 0, 24, 'f', 't', 'y', 'p'});
        }
        return f;
    }

    @Test public void fourKWhereTheDecoderPlaysIt() throws IOException {
        File uhd = put("pl.mp4");
        File hd = put("pl-1080.mp4");
        assertEquals(uhd, IntroFiles.pick(tmp.getRoot(), "pl", true).file);
        assertEquals(hd, IntroFiles.pick(tmp.getRoot(), "pl", false).file);
        assertTrue(IntroFiles.pick(tmp.getRoot(), "pl", false).words.contains("can't play the 4K one"));
    }

    @Test public void the1080OneAloneWhateverTheDecoder() throws IOException {
        File hd = put("ucl-1080.mp4");
        assertEquals(hd, IntroFiles.pick(tmp.getRoot(), "ucl", true).file);
        assertEquals(hd, IntroFiles.pick(tmp.getRoot(), "ucl", false).file);
    }

    @Test public void fourKAloneTheDecoderCantPlay() throws IOException {
        put("uel.mp4");
        IntroFiles.Choice c = IntroFiles.pick(tmp.getRoot(), "uel", false);
        assertNull(c.file);
        assertTrue(c.words.contains("uel-1080.mp4"));
    }

    @Test public void noneForTheCompetition() throws IOException {
        put("pl.mp4");
        assertNull(IntroFiles.pick(tmp.getRoot(), "seriea", true).file);
        assertNull(IntroFiles.pick(tmp.getRoot(), null, true).file);
        assertNull(IntroFiles.pick((File) null, "pl", true).file);
        assertNull(IntroFiles.pick(new File(tmp.getRoot(), "not-there"), "pl", true).file);
    }

    @Test public void namesWhateverTheirCaseButNotEmptyFiles() throws IOException {
        File f = put("LaLiga.MP4");
        assertEquals(f, IntroFiles.pick(tmp.getRoot(), "laliga", true).file);
        // a file still being pushed (nothing in it yet) isn't played
        assertTrue(new File(tmp.getRoot(), "facup.mp4").createNewFile());
        assertNull(IntroFiles.pick(tmp.getRoot(), "facup", true).file);
        // nor a folder by the name
        assertTrue(new File(tmp.getRoot(), "uecl.mp4").mkdir());
        assertNull(IntroFiles.pick(tmp.getRoot(), "uecl", true).file);
    }

    @Test public void anyIntroInTheFolder() throws IOException {
        assertFalse(IntroFiles.any(tmp.getRoot()));
        assertFalse(IntroFiles.any((File) null));
        put("notes.txt");
        put("holiday.mp4");
        assertFalse(IntroFiles.any(tmp.getRoot()));
        put("bundesliga-1080.mp4");
        assertTrue(IntroFiles.any(tmp.getRoot()));
        assertTrue(IntroFiles.any(tmp.getRoot().listFiles()));
    }
}
