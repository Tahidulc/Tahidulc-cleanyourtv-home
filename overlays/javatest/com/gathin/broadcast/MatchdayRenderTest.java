package com.gathin.broadcast;

import android.app.Application;
import android.graphics.Bitmap;
import java.io.File;
import java.io.FileOutputStream;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class, manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MatchdayRenderTest {
    @Test public void nativeFallbackAcrossMatchStates() throws Exception {
        File dir = new File("build/matchday-previews");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        for (PosterTheme theme : PosterTheme.values()) {
            ComingUp.Panel p = new ComingUp.Panel();
            p.key = "fixture:123";
            p.comp = "National League";
            p.start = 1800000000000L;
            p.home = "North";
            p.away = "South";
            p.venue = "Central Arena";
            p.city = "Capital";
            p.homeKit = 0xffba1622;
            p.awayKit = 0xff1255ad;
            String key = MatchdayPlates.key(p, theme);
            Bitmap previous = null;
            for (String phase : new String[]{"pre","ht","ft"}) {
                p.half = phase.equals("ht");
                p.live = p.half;
                p.over = phase.equals("ft");
                p.scoreA = p.over ? 3 : p.half ? 1 : -1;
                p.scoreB = p.over ? 2 : p.half ? 1 : -1;
                assertEquals(key, MatchdayPlates.key(p, theme));
                p.channel = "Sport HD";
                Bitmap card = render(p, theme);
                assertEquals(Math.round(card.getWidth()*theme.height()), card.getHeight());
                if (previous != null) {
                    assertFalse(theme.name(), previous.sameAs(card));
                    previous.recycle();
                }
                try (FileOutputStream out = new FileOutputStream(new File(dir,theme.name()+"-"+phase+".png"))) {
                    assertTrue(card.compress(Bitmap.CompressFormat.PNG,100,out));
                }
                p.channel = "";
                Bitmap unbound = render(p, theme);
                assertEquals(theme.name()+" "+phase, p.over, card.sameAs(unbound));
                unbound.recycle();
                previous = card;
            }
            previous.recycle();
        }
    }

    private static Bitmap render(ComingUp.Panel p, PosterTheme theme) {
        return MatchdayPosterCard.card(RuntimeEnvironment.getApplication(),p,theme.name(),
                480f/ComingUpArt.W,0,false,null);
    }
}
