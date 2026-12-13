package com.gathin.tvhomephone.live;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import com.gathin.broadcast.PreFacts;
import com.gathin.broadcast.PreKick;
import com.gathin.tvhomephone.sports.Espn;
import com.gathin.tvhomephone.sports.Game;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Collections;
import java.util.List;

/** The phone's board before kick-off, as the TV's: the countdown as the picture goes, its choice, and its facts from a read. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PreKickBoardTest {
    private static final long KO = 1_800_000_000_000L;
    private Context c;

    @Before public void setUp() {
        c = RuntimeEnvironment.getApplication();
        c.getSharedPreferences("score_overlay", Context.MODE_PRIVATE).edit().clear().commit();
    }

    private static Game game() {
        Game g = new Game();
        g.id = "9001";
        g.home = "RIV";
        g.away = "HAR";
        g.homeName = "Riverside";
        g.awayName = "Harbourside";
        g.homeId = "101";
        g.awayId = "202";
        g.kickoff = KO;
        g.state = Game.PRE;
        return g;
    }

    private static OverlayBug.Look look() {
        OverlayBug.Look l = new OverlayBug.Look();
        l.home = "RIV";
        l.away = "HAR";
        l.score = "v";
        l.clock = "20:00";
        return l;
    }

    @Test public void theCountdownAsThePictureGoes() {
        PreKickBoard pk = new PreKickBoard(c);
        Game g = game();
        OverlayBug.Look l = pk.dress(g, look(), PreKick.FACTS, KO - 754_000L, KO - 754_000L, false);
        assertEquals("12:34", l.clock);
        assertTrue(l.preOn);
        assertEquals(PreKick.IN, l.pre);
        // the picture 30 s behind: 30 s more on it
        assertEquals("13:04", pk.dress(g, look(), PreKick.FACTS, KO - 754_000L, KO - 784_000L, false).clock);
        // the match on the picture at nought: KICK-OFF, its score blank, then the board
        pk.dress(g, look(), PreKick.FACTS, KO, KO, false);
        Game on = game();
        on.state = Game.LIVE;
        OverlayBug.Look live = look();
        live.score = "0–0";
        live.live = true;
        l = pk.dress(on, live, PreKick.FACTS, KO + 1_000L, KO + 1_000L, true);
        assertEquals(PreKick.KICK, l.clock);
        assertEquals("v", l.score);
        assertFalse(l.live);
        OverlayBug.Look after = look();
        after.score = "0–0";
        after.clock = "00:06";
        assertSame(after, pk.dress(on, after, PreKick.FACTS, KO + PreKick.PULSE_MS + 2_000L, KO + PreKick.PULSE_MS + 2_000L, true));
        assertFalse(after.preOn);
    }

    @Test public void theChoiceKeptAndSynced() {
        assertEquals(PreKick.FACTS, PreKickBoard.mode(c));
        PreKickBoard.setMode(c, PreKick.TIME);
        assertEquals(PreKick.TIME, PreKickBoard.mode(c));
        OverlayBug.Look l = look();
        assertSame(l, new PreKickBoard(c).dress(game(), l, PreKick.TIME, KO - 60_000L, KO - 60_000L, false));
        assertFalse(l.preOn);
    }

    @Test public void factsFromARead() {
        Game g = game();
        Espn.Summary s = new Espn.Summary();
        s.chances = new double[]{0.46, 0.27, 0.27};
        s.referee = "J. Marlow";
        s.table.add(new String[]{"101", "Riverside", "3", "31", "15"});
        s.table.add(new String[]{"202", "Harbourside", "11", "22", "15"});
        PreFacts.Input in = PreKickBoard.input(g, s, null, Collections.singleton("202"), KO - 600_000L);
        assertEquals(2, in.mine);
        assertEquals(46, in.win[0]);
        List<PreFacts.Fact> f = PreFacts.build(in);
        assertEquals("mine", f.get(0).key);
        assertEquals("Harbourside are 11th on 22 points", f.get(0).text);
        boolean win = false;
        for (PreFacts.Fact x : f) win |= x.text.equals("Win chance: RIV 46% · Draw 27% · HAR 27%");
        assertTrue(win);
        // the line-ups not in: no tab's words, the wait for them instead
        assertFalse(in.lineups);
    }
}
