package com.gathin.broadcast;

import org.junit.Test;
import static org.junit.Assert.*;

public class MatchdayTest {
    @Test public void delayedBuildCannotUnlockAnotherMatch() {
        java.util.ArrayDeque<Runnable> jobs = new java.util.ArrayDeque<>();
        FixturePosters.Run runner = new FixturePosters.Run(null,null,jobs::add,Runnable::run);
        FixturePosters.Inputs old = new FixturePosters.Inputs(), next = new FixturePosters.Inputs();
        old.gameId = "old";
        next.gameId = "next";
        runner.tick(old,true,true,1000,false,false,0,0,1280,720,100);
        runner.tick(next,true,true,1000,false,false,0,0,1280,720,200);
        jobs.remove().run();
        runner.tick(next,true,true,1000,false,false,0,0,1280,720,300);
        assertEquals(2,runner.builds);
        assertEquals(1,jobs.size());
        runner.gone();
    }

    @Test public void tennisAndFightUpdatesDoNotInheritStaleScores() {
        SportBoard board=new SportBoard();
        board.state="in";
        board.sport=SportBoard.TENNIS;
        board.set=2;
        board.a.games=new int[]{6,1};
        board.b.games=new int[]{4,2};
        ComingUp.Panel p=new ComingUp.Panel();
        p.sport=ComingUp.TENNIS;
        p.board(board);
        assertEquals(1,p.scoreA);
        assertEquals(0,p.scoreB);
        assertEquals("Set 2",p.status);
        board.state="post";
        p.board(board);
        assertEquals(-1,p.scoreA);
        board.b.games=new int[]{4};
        p.board(board);
        assertEquals(-1,p.scoreB);
        board.sport=SportBoard.UFC;
        p.sport=ComingUp.FIGHT;
        board.round=3;
        board.state="in";
        p.board(board);
        assertEquals("Round 3",p.status);
        assertEquals(-1,p.scoreA);
        board.resting=true;
        p.board(board);
        assertEquals("End of round 3",p.status);
    }

    @Test public void halftimeFromPaddedFeed() {
        ComingUp.Panel p = new ComingUp.Panel();
        p.status = " Half-Time ";
        p.teams("Arena","City","112233","aabbcc",""," 2 ", " 1");
        assertTrue(p.half);
        assertEquals(2,p.scoreA);
        assertEquals(1,p.scoreB);
        p.status="2nd";
        p.teams("Arena","City","112233","aabbcc","",null,"1");
        assertFalse(p.half);
        assertEquals(-1,p.scoreA);
        assertEquals(-1,p.scoreB);
    }
    @Test public void everyThemeRoundTripsOnBothMenus() {
        String current = ComingUp.COLLAGE;
        for (String key : ComingUp.LOOKS) {
            assertEquals(key,current);
            assertEquals(key,ComingUp.look(key));
            assertFalse(ComingUp.lookWords(key).isEmpty());
            current = ComingUp.stepLook(current,1);
        }
        assertEquals(ComingUp.COLLAGE,current);
        assertEquals(PosterTheme.resolve(PosterTheme.ROTATE,"Sample"),PosterTheme.resolve(PosterTheme.ROTATE," sample "));
        for (PosterTheme t : PosterTheme.values()) {
            assertEquals(t, PosterTheme.resolve(t.name(),""));
            assertEquals(t==PosterTheme.STADIUM_RIVALRY ? 1152f/883f : t==PosterTheme.MONOCHROME_FACEOFF ? 1.5f : 1.25f,t.height(),0f);
        }
    }

    @Test public void chooseFirstNonClashingStrip() {
        int home=0xffd00027, similar=0xffda291c, blue=0xff1441b5;
        assertTrue(FixtureKitResolver.clash(home,similar));
        assertEquals(blue,FixtureKitResolver.select(home,similar,blue,0));
        assertEquals(blue,FixtureKitResolver.select(home,similar,home,blue));
        assertEquals(blue,FixtureKitResolver.select(home,blue,similar,0));
    }

    @Test public void timingAndLiveMetadata() {
        String[] sports={"rugby","nba","f1","boxing","mma","tennis","nfl","golf","nhl","other"};
        String[] labels={"KICK OFF","TIP OFF","LIGHTS OUT","RINGWALKS","MAIN CARD","FIRST SERVE","KICKOFF","TEE OFF","PUCK DROP","LIVE START"};
        for(int i=0;i<sports.length;i++) assertEquals(labels[i],PosterTheme.start(sports[i],""));
        ComingUp.Panel p=new ComingUp.Panel();
        p.status="Halftime";
        p.teams("Arena","City","000001","000002","ffffff","45","48");
        assertTrue(p.half);
        assertEquals(45,p.scoreA);
        assertEquals(48,p.scoreB);
        assertEquals(0xffffffff,p.awayKit);
        assertEquals("City",p.city);
    }
}
