package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;

import com.gathin.broadcast.PopLooks;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/**
 * The pop-up looks in the phone's scoreboard menu: the Kick-off pop-up choice offers the strap, the classic, the fifteen
 * looks and off, by the same ids and words as Homefield TV's (PopLooks); a pick is kept and played on the looks page.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PopLooksMenuTest {
    private static SharedPreferences intro() {
        return RuntimeEnvironment.getApplication().getSharedPreferences("classic_intro", Context.MODE_PRIVATE);
    }

    @After public void clear() {
        intro().edit().clear().commit();
    }

    @Test public void everyLookIsInTheMenuWithItsWords() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        Set<String> words = new HashSet<>();
        for (String s : PopLooks.styles()) {
            String w = BoardMenus.popupWords(c, s);
            assertTrue(s, w != null && !w.isEmpty());
            assertTrue(s + ": " + w, words.add(w));
            if (PopLooks.isLook(s)) assertEquals(PopLooks.words(s), w);
        }
        assertEquals(18, words.size());
        // the menu offers them all, in PopLooks' order (Homefield TV's BoardPrefs.POPUPS is the same list)
        File f = new File("src/main/java/com/gathin/tvhomephone/live/BoardMenus.java");
        String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(src.contains("String[] popStyles = com.gathin.broadcast.PopLooks.styles(), popWords = new String[popStyles.length];"));
        assertTrue(src.contains("m.choice(p, \"Kick-off pop-up\", \"At each kick-off, after goals and for the second half\", popStyles, popWords,"));
    }

    @Test public void aPickIsKeptAndPlayedOnTheLooksPage() throws Exception {
        Context c = RuntimeEnvironment.getApplication();
        // what the phone had stays until one is picked
        intro().edit().putString("popup_style", "classic").putBoolean("popup_follows_board", true).commit();
        assertEquals("classic", PlayerIntro.popupStyle(c));
        PlayerIntro.setPopupStyle(c, "look_blocks");
        assertEquals("look_blocks", PlayerIntro.popupStyle(c));
        assertEquals("look_blocks", intro().getString(PopLooks.KEY_PICK, null));
        intro().edit().putString(PopLooks.KEY_PICK, "look_unknown").commit();
        assertEquals("look_blocks", PlayerIntro.popupStyle(c));
        assertTrue(PlayerIntro.popupOn(c));
        // the moments' pop-up made on the looks page for a look, its goal ticking from the side that scored
        File f = new File("src/main/java/com/gathin/tvhomephone/live/PlayerIntro.java");
        String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        assertTrue(src.contains("String page = strap ? \"strap\" : looks ? com.gathin.broadcast.PopLooks.PAGE : \"kickoff\";"));
        assertTrue(src.contains("int side = \"restart\".equals(kind) && g.id != null && g.id.equals(restartGame) ? restartSide : 0;"));
        assertFalse(PopLooks.isLook("classic"));
    }
}
