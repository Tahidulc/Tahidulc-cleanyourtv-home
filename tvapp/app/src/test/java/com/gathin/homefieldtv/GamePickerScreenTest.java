package com.gathin.homefieldtv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.sports.Game;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;

import java.io.File;
import java.io.FileOutputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * Choose a game on the TV (GamePickerScreen): the list whatever the channel, OK pinning the board to the game picked,
 * Automatic letting it go; and its picture, for the preview (PREVIEW_OUT names a folder: picker-tv.png and
 * picker-tv-search.png). Clubs as ESPN gave them on 9 December 2026; no pictures read (each crest its colour's disc).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34, qualifiers = "w1920dp-h1080dp-land-mdpi")
public class GamePickerScreenTest {
    private org.robolectric.android.controller.ActivityController<TvActivity> ctl;
    private TvActivity tv;

    @After public void after() {
        if (tv != null) BoardPrefs.setHand(tv, false, null, null);
        if (ctl != null) ctl.pause().stop().destroy();
        Exec.inline = false;
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50));
        shadowOf(Looper.getMainLooper()).idle();
    }

    private static List<Game> tonight() {
        Game betis = GamePickTest.game("1", "uefa.champions", "Champions League", "Real Betis", "Como", Game.POST, GamePickTest.BETIS.kickoff);
        betis.homeScore = 2;
        betis.awayScore = 1;
        betis.detail = "FT";
        Game ars = GamePickTest.game("2", "uefa.champions", "Champions League", "Arsenal", "Real Madrid", Game.LIVE, GamePickTest.ARSENAL.kickoff);
        ars.homeScore = 1;
        ars.detail = "43'";
        ars.homeColor = "e20520";
        ars.awayColor = "ffffff";
        Game liv = GamePickTest.game("3", "uefa.champions", "Champions League", "Liverpool", "FC Porto", Game.LIVE, GamePickTest.LIVERPOOL.kickoff);
        liv.awayScore = 1;
        liv.detail = "42'";
        liv.homeColor = "c8102e";
        liv.awayColor = "1f4593";
        Game derby = GamePickTest.game("4", "eng.2", "Championship", "Derby", "Bristol City", Game.LIVE, GamePickTest.DERBY.kickoff);
        derby.halftime = true;
        derby.homeColor = "ffffff";
        derby.awayColor = "e21a23";
        Game late = GamePickTest.game("6", "eng.2", "Championship", "Watford", "Hull City", Game.PRE, GamePickTest.LATE.kickoff);
        late.homeColor = "fbee23";
        late.awayColor = "f18a01";
        Game rayo = GamePickTest.game("5", "esp.1", "LaLiga", "Rayo Vallecano", "Athletic Club", Game.POST, GamePickTest.RAYO.kickoff);
        rayo.detail = "FT";
        return Arrays.asList(betis, ars, liv, derby, late, rayo);
    }

    private GamePickerScreen open(boolean[] picked) {
        Exec.inline = true;
        ctl = Robolectric.buildActivity(TvActivity.class).setup();
        tv = ctl.get();
        idle();
        BoardPrefs.setHand(tv, false, null, null);
        GamePickerScreen s = new GamePickerScreen(tv, null, () -> picked[0] = true);
        tv.push(s);
        idle();
        return s;
    }

    @Test public void pickingAGamePinsTheBoardToIt() {
        boolean[] picked = {false};
        GamePickerScreen s = open(picked);
        List<Game> games = tonight();
        // Nothing on this channel: the games all the same, the remote on the first (live, the earliest kick-off).
        s.show(games, null);
        assertEquals(GamePick.GAME, s.current().kind);
        assertEquals("Derby", s.current().game.homeName);
        // Down over the competition's header: Watford, then Arsenal and Liverpool.
        for (int i = 0; i < 3; i++) s.key(KeyEvent.KEYCODE_DPAD_DOWN, null);
        assertEquals("Liverpool", s.current().game.homeName);
        s.ok();
        idle();
        assertTrue(picked[0]);
        assertTrue(BoardPrefs.handOn(tv));
        assertEquals("3", BoardPrefs.handGame(tv));
        assertEquals("Liverpool v FC Porto", BoardPrefs.handLabel(tv));
    }

    @Test public void automaticLetsThePinGo() {
        boolean[] picked = {false};
        GamePickerScreen s = open(picked);
        GamePickerScreen.pin(tv, tonight().get(1));
        s.show(tonight(), null);
        // Opened on the game pinned; up past Watford and Derby: Automatic.
        assertEquals("Arsenal", s.current().game.homeName);
        for (int i = 0; i < 3; i++) s.key(KeyEvent.KEYCODE_DPAD_UP, null);
        assertEquals(GamePick.AUTO, s.current().kind);
        s.ok();
        idle();
        assertFalse(BoardPrefs.handOn(tv));
        assertTrue(picked[0]);
    }

    @Test public void itsPicture() throws Exception {
        String out = System.getProperty("preview.out", "");
        boolean[] picked = {false};
        GamePickerScreen s = open(picked);
        List<Game> games = tonight();
        GamePickerScreen.pin(tv, games.get(3));
        s.show(games, games.get(1));
        s.key(KeyEvent.KEYCODE_DPAD_DOWN, null);
        save(s, out, "picker-tv.png");
        s.search("real");
        save(s, out, "picker-tv-search.png");
        assertEquals("Arsenal", s.current().game.homeName);
    }

    private void save(GamePickerScreen s, String out, String name) throws Exception {
        View v = s.view();
        v.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1920, 1080);
        Bitmap b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF20462A);
        v.draw(c);
        if (out.isEmpty()) return;
        File dir = new File(out);
        dir.mkdirs();
        try (FileOutputStream f = new FileOutputStream(new File(dir, name))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, f);
        }
    }
}
