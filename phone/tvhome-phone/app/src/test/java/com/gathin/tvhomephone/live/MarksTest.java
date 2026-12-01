package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

/** The picture's and sound's marks: worded boxes, and the logos of the formats that have them. */
public class MarksTest {
    @Before @After public void lines() {
        QualityLabels.hdNames = false;
        QualityLabels.uhdNames = false;
    }

    private static String words(List<Marks.Mark> marks) {
        StringBuilder b = new StringBuilder();
        for (Marks.Mark m : marks) b.append(b.length() == 0 ? "" : " ").append(m);
        return b.toString();
    }

    @Test public void thePictureIsWordedAsTheTvsDo() {
        assertEquals("4K UHD", Marks.picture("4K", true));
        assertEquals("1080p HD", Marks.picture("1080p", true));
        assertEquals("720p HD", Marks.picture("720p", false));
        assertEquals("SD", Marks.picture("SD", false));
        // Not read yet: HD when the player says so, else nothing.
        assertEquals("HD", Marks.picture("", true));
        assertEquals("", Marks.picture(null, false));
    }

    @Test public void thePicturesQualityIsItsLines() {
        // As it comes: the lines, as the TVs show them.
        assertEquals("2160p", Marks.pictureMark("4K", true).toString());
        assertEquals("1080p", Marks.pictureMark("1080p", true).toString());
        assertEquals("720p", Marks.pictureMark("720p", true).toString());
        assertEquals("576p", Marks.pictureMark("SD", false).toString());
        assertEquals("HD not known more closely: 720p", "720p", Marks.pictureMark("", true).toString());
        assertNull(Marks.pictureMark("", false));
        assertEquals("8K", Marks.pictureMark("8K", true).toString());
        // What a channel declares, and other heights as they are.
        assertEquals("1080p", QualityLabels.lines("FHD", false, false, false));
        assertEquals("720p", QualityLabels.lines("HD", false, false, false));
        assertEquals("576p", QualityLabels.lines("SD", false, false, false));
        assertEquals("1080i", QualityLabels.lines("1080i", false, false, false));
        assertEquals("800p", QualityLabels.lines("800p", false, false, false));
        assertEquals("2160p", QualityLabels.lines("UHD", false, false, false));
        // Each choice flips its own kind back to names, the other kind left as lines.
        assertNull(QualityLabels.lines("1080p", true, true, false));
        assertEquals("2160p", QualityLabels.lines("4K", true, true, false));
        assertNull(QualityLabels.lines("4K", true, false, true));
        assertEquals("720p", QualityLabels.lines("720p", true, false, true));
    }

    @Test public void thePicturesQualityIsItsIcon() {
        QualityLabels.hdNames = true;
        QualityLabels.uhdNames = true;
        assertEquals("[4K Ultra HD]", Marks.pictureMark("4K", true).toString());
        assertEquals("[HD 1080p]", Marks.pictureMark("1080p", true).toString());
        assertEquals("[HD 720p]", Marks.pictureMark("720p", true).toString());
        assertEquals("[Standard definition]", Marks.pictureMark("SD", false).toString());
        assertEquals("[HD]", Marks.pictureMark("", true).toString());
        assertNull(Marks.pictureMark("", false));
        // Anything else the stream might say, in words.
        assertEquals("8K", Marks.pictureMark("8K", true).toString());
    }

    @Test public void hdrFormatsWithLogosShowThem() {
        assertEquals("[Dolby Vision]", Marks.hdr("Dolby Vision").toString());
        assertEquals("[HDR10]", Marks.hdr("HDR10").toString());
        assertEquals("[HDR10 plus]", Marks.hdr("HDR10+").toString());
        assertEquals("[HDR HLG]", Marks.hdr("HLG").toString());
        assertNull(Marks.hdr(""));
        assertNull(Marks.hdr(null));
    }

    @Test public void dolbySoundIsItsLogoThenItsChannels() {
        assertEquals("[Dolby Atmos]", words(Marks.sound("Dolby Atmos")));
        assertEquals("[Dolby Digital 5.1] 5.1", words(Marks.sound("Dolby Digital 5.1")));
        assertEquals("[Dolby Digital+ 7.1] 7.1", words(Marks.sound("Dolby Digital+ 7.1")));
        assertEquals("[Dolby Digital Stereo] Stereo", words(Marks.sound("Dolby Digital Stereo")));
        assertEquals("[Dolby TrueHD]", words(Marks.sound("Dolby TrueHD")));
        // Everything else in words.
        assertEquals("AAC Stereo", words(Marks.sound("AAC Stereo")));
        assertEquals("DTS 5.1", words(Marks.sound("DTS 5.1")));
        assertEquals("", words(Marks.sound("")));
    }

    @Test public void theLongLogosAreTheirMarkAndAWord() {
        assertEquals("VISION", Marks.word(com.gathin.tvhomephone.R.drawable.fmt_dolby_vision));
        assertEquals("ATMOS", Marks.word(com.gathin.tvhomephone.R.drawable.fmt_dolby_atmos));
        assertEquals("HDR10+", Marks.word(com.gathin.tvhomephone.R.drawable.fmt_hdr10plus));
        assertNull("Dolby's own logo is short enough", Marks.word(com.gathin.tvhomephone.R.drawable.fmt_dolby));
        // Every box the same: 26 tall, 68 wide.
        assertEquals(68, Marks.boxWidth(26));
    }

    @Test public void theChannelsAreReadOffTheEnd() {
        assertEquals("5.1", Marks.channels("Dolby Digital+ 5.1"));
        assertEquals("Mono", Marks.channels("Dolby Digital Mono"));
        assertEquals("10ch", Marks.channels("Dolby AC-4 10ch"));
        assertEquals("", Marks.channels("Dolby Atmos"));
        assertEquals("", Marks.channels(null));
    }

    @Test public void aStreamsMarksComeInTheTvsOrder() {
        List<Marks.Mark> lines = Marks.of("4K", true, "Dolby Vision", "Dolby Atmos", true);
        assertEquals("2160p [Dolby Vision] [Dolby Atmos] S", words(lines));
        assertEquals("1080p [Dolby Digital 5.1] 5.1", words(Marks.of("1080p", true, "", "Dolby Digital 5.1", false)));
        QualityLabels.hdNames = true;
        QualityLabels.uhdNames = true;
        List<Marks.Mark> m = Marks.of("4K", true, "Dolby Vision", "Dolby Atmos", true);
        assertEquals("[4K Ultra HD] [Dolby Vision] [Dolby Atmos] S", words(m));
        assertEquals("4K Ultra HD, Dolby Vision, Dolby Atmos, Subtitles", Marks.spoken(m));
        assertEquals("[HD 1080p] [Dolby Digital 5.1] 5.1", words(Marks.of("1080p", true, "", "Dolby Digital 5.1", false)));
        assertEquals("[HD]", words(Marks.of("", true, null, null, false)));
        assertEquals("", words(Marks.of("", false, "", "", false)));
    }
}
