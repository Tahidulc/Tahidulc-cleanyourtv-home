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
    @Test public void diagonalBadgesAndLocalizedFixtureBlock() {
        ComingUp.Panel p=new ComingUp.Panel();
        p.key="fixture:six";
        p.start=1800000000000L;
        p.home="A"; p.away="B";
        p.homeCrest="home"; p.awayCrest="away"; p.compLogo="league";
        Bitmap square=Bitmap.createBitmap(50,50,Bitmap.Config.ARGB_8888);
        square.eraseColor(0xff00ff00);
        for(int phase=0;phase<3;phase++) {
            p.half=phase==1; p.over=phase==2;
            p.channel="First feed";
            Bitmap a=MatchdayPosterCard.card(RuntimeEnvironment.getApplication(),p,
                    "DIAGONAL_SIX_SLICE",1000f/ComingUpArt.W,0,false,(url,w,h)->square);
            assertEquals(0xff00ff00,a.getPixel(110,114));
            assertEquals(0xff00ff00,a.getPixel(913,81));
            assertEquals(0xff00ff00,a.getPixel(879,1150));
            p.channel="Second feed";
            Bitmap b=MatchdayPosterCard.card(RuntimeEnvironment.getApplication(),p,
                    "DIAGONAL_SIX_SLICE",1000f/ComingUpArt.W,0,false,(url,w,h)->square);
            assertEquals(p.over,a.sameAs(b));
            for(int y=0;y<1198;y+=7) for(int x=0;x<1000;x+=7)
                assertEquals(a.getPixel(x,y),b.getPixel(x,y));
            a.recycle(); b.recycle();
        }
        square.recycle();
        assertEquals(1.25f,PosterTheme.EDITORIAL_CHESTERFIELD.height(),0);
    }
    @Test public void referenceAnchorsAndInlineLogo() {
        Application app=RuntimeEnvironment.getApplication();
        ComingUp.Panel p=new ComingUp.Panel();
        p.key="fixture:preview";
        p.comp="Test League";
        p.home="North";
        p.away="South";
        p.start=1800000000000L;
        p.homeCrest="a";
        p.awayCrest="b";
        p.channelLogo="feed";
        p.channel="Sport HD";
        Bitmap crest=Bitmap.createBitmap(60,60,Bitmap.Config.ARGB_8888);
        Bitmap logo=Bitmap.createBitmap(160,40,Bitmap.Config.ARGB_8888);
        crest.eraseColor(0xff00ff00);
        logo.eraseColor(0xffff00ff);
        ComingUpArt.Pics pics=(url,w,h)->url.equals("feed")?logo:crest;
        for(PosterTheme theme:new PosterTheme[]{PosterTheme.EDITORIAL_CHESTERFIELD,
                PosterTheme.SPLIT_GRUNGE_PROFILE}) {
            boolean sofa=theme==PosterTheme.EDITORIAL_CHESTERFIELD;
            for(int phase=0;phase<3;phase++) {
                p.half=phase==1;
                p.over=phase==2;
                Bitmap b=MatchdayPosterCard.card(app,p,theme.name(),1000f/ComingUpArt.W,0,false,pics);
                if(sofa && phase==0) {
                    assertEquals(0xff00ff00,b.getPixel(283,295));
                    assertEquals(0xff00ff00,b.getPixel(717,295));
                }
                int count=0;
                for(int y=0;y<b.getHeight();y+=3) for(int x=0;x<b.getWidth();x+=3) {
                    if(b.getPixel(x,y)!=0xffff00ff) continue;
                    count++;
                    assertTrue(sofa ? y>515 && y<565 : y>1170 && y<1220);
                    assertTrue(x>350 && x<830);
                }
                assertEquals(!p.over,count>0);
                b.recycle();
            }
        }
        logo.eraseColor(0);
        new android.graphics.Canvas(logo).drawRect(0,10,160,30,new android.graphics.Paint());
        assertEquals(android.graphics.Color.WHITE,MatchdayPosterCard.contrastTint(logo,android.graphics.Color.WHITE));
        assertEquals(0,MatchdayPosterCard.contrastTint(logo,android.graphics.Color.BLACK));
        crest.recycle();
        logo.recycle();
    }

    @Test public void moviesOnlyRequestMissingAssets() {
        FixturePosters.Inputs in=new FixturePosters.Inputs();
        in.gameId="art-test";
        in.match.homeId="101";
        in.match.awayId="102";
        in.espnLeague="soccer/test";
        for(boolean available:new boolean[]{false,true}) {
            for(PosterTheme style:PosterTheme.values()) {
                in.look=style.name();
                java.util.List<String> calls=new java.util.ArrayList<>();
                FixturePosters.World world=(FixturePosters.World)java.lang.reflect.Proxy.newProxyInstance(
                        FixturePosters.World.class.getClassLoader(),new Class<?>[]{FixturePosters.World.class},
                        (obj,method,args)->{
                            calls.add(method.getName());
                            if(method.getName().equals("hasPlate")) return available;
                            return null;
                        });
                FixturePosters.build(in,world);
                boolean fallback=!available && style!=PosterTheme.EDITORIAL_CHESTERFIELD;
                assertEquals(style.name(),fallback?2:0,java.util.Collections.frequency(calls,"json"));
                assertEquals(style.name(),fallback && (style==PosterTheme.STADIUM_RIVALRY ||
                        style==PosterTheme.SPLIT_PANEL_CHIAROSCURO),calls.contains("stadium"));
            }
        }
    }

    @Test public void localMatchPhotosWorkWithoutAnArtworkHost() throws Exception {
        Application ctx=RuntimeEnvironment.getApplication();
        File file=File.createTempFile("fixture",".png",ctx.getCacheDir());
        Bitmap source=Bitmap.createBitmap(380,1096,Bitmap.Config.ARGB_8888);
        source.eraseColor(0xffaaaaaa);
        try(FileOutputStream out=new FileOutputStream(file)) {
            assertTrue(source.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        source.recycle();
        ComingUp.Panel p=new ComingUp.Panel();
        p.key="club-fixture";
        p.sport=ComingUp.FOOTBALL;
        p.homeTeam="123";
        p.compSlug="test";
        p.homeKit=0xffbe0011;
        ComingUpPhotos.Found match=new ComingUpPhotos.Found(file.getPath(),"","starter",
                ComingUpPhotos.MATCH,168,190,74,380,1096,true,System.currentTimeMillis());
        try {
            for(float pad:new float[]{0f,ComingUpArt.RING}) {
                p.homePhoto=match;
                ComingUpPhotos.warm(java.util.Collections.singletonList(p),1,1f,pad);
                assertNotNull(ComingUpPhotos.peek(match,false,1f,pad));
                for(PosterTheme t:PosterTheme.values()) {
                    p.homePhoto=null;
                    Bitmap blank=MatchdayPosterCard.card(ctx,p,t.name(),1,pad,false,null);
                    p.homePhoto=match;
                    Bitmap loaded=MatchdayPosterCard.card(ctx,p,t.name(),1,pad,false,null);
                    assertEquals(t.name(),t==PosterTheme.EDITORIAL_CHESTERFIELD,blank.sameAs(loaded));
                    if(t==PosterTheme.SPLIT_GRUNGE_PROFILE) {
                        int c=loaded.getPixel((int)pad+85,(int)pad+95);
                        assertTrue(android.graphics.Color.red(c)>android.graphics.Color.blue(c)+70);
                    }
                    blank.recycle();
                    loaded.recycle();
                }
            }
        } finally {
            ComingUpPhotos.forgetHalves();
            file.delete();
        }
    }

    @Test public void lightingStopsOffscreenAndRestartsOnlyOnNewPhases() {
        Bitmap frame = Bitmap.createBitmap(200,300,Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(frame);
        for (PosterTheme theme : PosterTheme.values()) {
            MatchdayMotion cue = new MatchdayMotion();
            ComingUp.Panel p = new ComingUp.Panel();
            p.key = "fixture";
            String style = theme.name();
            assertFalse(cue.draw(canvas,p,style,0,250,0,200,300));
            assertTrue(cue.draw(canvas,p,style,2000,0,0,200,300));
            assertTrue(cue.draw(canvas,p,style,2700,0,0,200,300));
            assertFalse(cue.draw(canvas,p,style,3500,0,0,200,300));
            p.half = true;
            assertTrue(cue.draw(canvas,p,style,4000,0,0,200,300));
            p.scoreA = 1;
            assertFalse(cue.draw(canvas,p,style,6000,0,0,200,300));
            p.over = true;
            assertTrue(cue.draw(canvas,p,style,7000,0,0,200,300));
            assertFalse(cue.draw(canvas,p,style,9000,0,0,200,300));
        }
        frame.recycle();
    }

    @Test public void changingChannelCannotReplayTheSameReveal() {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = "switch-test";
        in.look = PosterTheme.SPLIT_GRUNGE_PROFILE.name();
        FixturePosters.World offline = (FixturePosters.World) java.lang.reflect.Proxy.newProxyInstance(
                FixturePosters.World.class.getClassLoader(),new Class<?>[]{FixturePosters.World.class},
                (obj,method,args) -> null);
        FixturePosters.Run runner = new FixturePosters.Run(offline,
                (m,w,h) -> FixturePoster.prepare(RuntimeEnvironment.getApplication(),m,w,h),
                Runnable::run,Runnable::run);
        runner.tick(in,true,true,1000,false,false,0,0,1280,720,100);
        FixturePoster card=runner.take(in.gameId,FixturePosters.PRE,1280,720);
        assertNotNull(card);
        card.recycle();
        in.channel="Changed";
        runner.tick(in,true,true,1000,false,false,0,0,1280,720,200);
        assertNull(runner.take(in.gameId,FixturePosters.PRE,1280,720));
        runner.tick(in,true,false,0,true,false,1,45,1280,720,300);
        card=runner.take(in.gameId,FixturePosters.HT,1280,720);
        assertNotNull(card);
        card.recycle();
        runner.gone();
    }

    @Test public void fullTimeDoesNotStartAnotherPosterJob() {
        FixturePosters.Inputs in = new FixturePosters.Inputs();
        in.gameId = "finished";
        in.look = PosterTheme.SPLIT_GRUNGE_PROFILE.name();
        in.match.homeName = "Home";
        in.match.awayName = "Away";
        FixturePosters.World offline = (FixturePosters.World) java.lang.reflect.Proxy.newProxyInstance(
                FixturePosters.World.class.getClassLoader(),new Class<?>[]{FixturePosters.World.class},
                (obj,method,args) -> null);
        FixturePosters.Run runner = new FixturePosters.Run(offline,
                (m,w,h) -> FixturePoster.prepare(RuntimeEnvironment.getApplication(),m,w,h),
                Runnable::run,Runnable::run);
        runner.tick(in,true,false,0,false,true,2,90,1280,720,100);
        FixturePoster card = runner.take(in.gameId,FixturePosters.FT,1280,720);
        assertNotNull(card);
        card.setMoment(RuntimeEnvironment.getApplication(),FixturePosters.FT,2,1);
        card.recycle();
        runner.tick(in,true,false,0,false,true,2,90,1280,720,1100);
        assertEquals(1,runner.builds);
        assertNull(runner.model());
        runner.gone();
    }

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
                boolean badgeHidden = p.over || (theme == PosterTheme.STADIUM_RIVALRY && phase.equals("pre"));
                assertEquals(theme.name()+" "+phase, badgeHidden, card.sameAs(unbound));
                if (theme == PosterTheme.STADIUM_RIVALRY && (p.half || p.over)) {
                    p.scoreA++;
                    Bitmap corrected = render(p,theme);
                    p.scoreA--;
                    assertFalse(unbound.sameAs(corrected));
                    // The phase row must stay unchanged when the score between the clubs changes.
                    for (int y=148; y<=164; y++) for (int x=120; x<360; x++)
                        assertEquals(unbound.getPixel(x,y),corrected.getPixel(x,y));
                    corrected.recycle();
                }
                unbound.recycle();
                previous = card;
            }
            previous.recycle();
        }
    }

    @Test public void stadiumRivalryReferenceGeometry() throws Exception {
        ComingUp.Panel p = new ComingUp.Panel();
        p.key = "preview:reference";
        p.comp = "Premier League";
        p.fullHome = "Manchester United";
        p.fullAway = "Manchester City";
        p.homeKit = 0xffdf1225;
        p.awayKit = 0xff6cabdd;
        p.start = java.time.Instant.parse("2026-12-05T13:30:00Z").toEpochMilli();
        p.homeCrest = "home";
        p.awayCrest = "away";
        p.compLogo = "league";
        Bitmap marker = Bitmap.createBitmap(106,106,Bitmap.Config.ARGB_8888);
        android.graphics.Paint pen = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        pen.setStyle(android.graphics.Paint.Style.STROKE);
        pen.setStrokeWidth(6);
        new android.graphics.Canvas(marker).drawCircle(53,53,49,pen);
        android.provider.Settings.System.putString(RuntimeEnvironment.getApplication().getContentResolver(),
                android.provider.Settings.System.TIME_12_24, "24");
        Bitmap poster = MatchdayPosterCard.card(RuntimeEnvironment.getApplication(),p,
                PosterTheme.STADIUM_RIVALRY.name(),883f/ComingUpArt.W,0,false,(url,w,h)->marker);
        assertEquals(883,poster.getWidth());
        assertEquals(1152,poster.getHeight());
        for (int[] anchor : new int[][]{{447,438,49},{447,649,49}}) {
            assertTrue(android.graphics.Color.red(poster.getPixel(anchor[0]+anchor[2],anchor[1]))>200);
        }
        // The centre now draws the bundled lion. Check its silhouette at both anchors.
        assertInk(poster,428,517,466,567);
        assertInk(poster,420,88,457,135);
        File dir = new File("build/matchday-previews");
        assertTrue(dir.isDirectory() || dir.mkdirs());
        try (FileOutputStream out = new FileOutputStream(new File(dir,"stadium-layout-probe.png"))) {
            assertTrue(poster.compress(Bitmap.CompressFormat.PNG,100,out));
        }
        assertInk(poster,275,98,405,122);
        assertInk(poster,50,195,410,220);
        assertInk(poster,515,195,820,220);
        assertInk(poster,200,282,445,296);
        assertInk(poster,530,282,670,296);
        marker.recycle();
        poster.recycle();
    }

    private static void assertInk(Bitmap b,int l,int t,int r,int bottom) {
        int count=0;
        for(int y=t;y<bottom;y++) for(int x=l;x<r;x++) {
            int pixel=b.getPixel(x,y);
            if(Math.max(android.graphics.Color.red(pixel),android.graphics.Color.blue(pixel))>175) count++;
        }
        assertTrue("Missing text at "+l+","+t,count>100);
    }

    private static Bitmap render(ComingUp.Panel p, PosterTheme theme) {
        return MatchdayPosterCard.card(RuntimeEnvironment.getApplication(),p,theme.name(),
                480f/ComingUpArt.W,0,false,null);
    }
}
