package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.util.List;

/**
 * The marks' boxes as the TVs draw them (the family: "make the boxes narrower and tighter"): every one the same size,
 * 26 tall and 68 wide (dp), the long logos as their mark and a word (Dolby's double D and VISION or ATMOS), the
 * picture's quality as its lines unless names are chosen, and those choices kept.
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class MarkBoxTest {
    @After public void lines() {
        QualityLabels.hdNames = false;
        QualityLabels.uhdNames = false;
    }

    private static View measured(View v) {
        v.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
        return v;
    }

    @Test public void everyBoxTheSameTightSize() {
        Context c = RuntimeEnvironment.getApplication();
        int box = Ui.dp(c, 26);
        List<Marks.Mark> marks = Marks.of("1080p", true, "Dolby Vision", "Dolby Atmos", true);
        marks.addAll(Marks.of("4K", true, "HDR10+", "AAC Stereo", false));
        for (Marks.Mark m : marks) {
            View v = measured(Marks.box(c, m, box, 11f));
            assertEquals(m.toString(), box, v.getMeasuredHeight());
            assertEquals(m.toString(), Marks.boxWidth(box), v.getMeasuredWidth());
            // Drawn without a fault.
            Bitmap b = Bitmap.createBitmap(v.getMeasuredWidth(), v.getMeasuredHeight(), Bitmap.Config.ARGB_8888);
            v.draw(new Canvas(b));
        }
        Marks.MarkBox vision = (Marks.MarkBox) Marks.box(c, Marks.hdr("Dolby Vision"), box, 11f);
        assertEquals("VISION", vision.drawnWord());
        Marks.MarkBox atmos = (Marks.MarkBox) Marks.box(c, Marks.sound("Dolby Atmos").get(0), box, 11f);
        assertEquals("ATMOS", atmos.drawnWord());
        Marks.MarkBox dolby = (Marks.MarkBox) Marks.box(c, Marks.sound("Dolby Digital 5.1").get(0), box, 11f);
        assertNull("Dolby's own logo whole", dolby.drawnWord());
        assertEquals("1080p", marks.get(0).words);
    }

    @Test public void theChoicesAreKept() {
        Context c = RuntimeEnvironment.getApplication();
        QualityLabels.setHdNames(c, true);
        QualityLabels.hdNames = false;
        QualityLabels.load(c);
        assertTrue(QualityLabels.hdNames);
        assertEquals("[HD 1080p]", Marks.pictureMark("1080p", true).toString());
        assertEquals("2160p", Marks.pictureMark("4K", true).toString());
        QualityLabels.setUhdNames(c, true);
        assertEquals("[4K Ultra HD]", Marks.pictureMark("4K", true).toString());
        QualityLabels.setHdNames(c, false);
        QualityLabels.setUhdNames(c, false);
        assertEquals("1080p", Marks.pictureMark("1080p", true).toString());
    }
}
