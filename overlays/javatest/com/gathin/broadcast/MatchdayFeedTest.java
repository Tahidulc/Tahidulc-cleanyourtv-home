package com.gathin.broadcast;

import android.app.Application;
import android.graphics.Bitmap;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34, application=Application.class, manifest=Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class MatchdayFeedTest {
    private final Application app=RuntimeEnvironment.getApplication();
    private final File dir=MatchdayFeed.cache(app);
    private final PosterTheme theme=PosterTheme.EDITORIAL_CHESTERFIELD;
    private final String key=theme+"_football_17";
    private int pictures;

    @After public void clean() { MatchdayPlates.trim(); }

    @Test public void fetchOnceThenReuseAcrossPhasesAndRejectChangedAssets() throws Exception {
        ComingUp.Panel p=new ComingUp.Panel();
        p.fixtureId="17"; p.start=1234;
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        Bitmap image=Bitmap.createBitmap(400,500,Bitmap.Config.ARGB_8888);
        image.eraseColor(0xffff1111);
        image.compress(Bitmap.CompressFormat.PNG,100,buf);
        byte[] png=buf.toByteArray();
        String hash=String.format("%064x",new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(png)));
        JSONObject j=new JSONObject().put("start",p.start).put("expires",System.currentTimeMillis()+300000)
                .put("home","#cc1111").put("away","#0055ee").put("season","2026")
                .put("homeKit","h").put("awayKit","a").put("plateSha256",hash).put("hasMark",false);
        MatchdayFeed.Fetch source=name -> {
            if(name.equals(key+".json")) return new ByteArrayInputStream(j.toString().getBytes("UTF-8"));
            assertEquals("2026_"+key+"_h_a.png",name);
            pictures++;
            return new ByteArrayInputStream(png);
        };
        MatchdayFeed.refresh(dir,key,p.start,source);
        MatchdayFeed.refresh(dir,key,p.start,source);
        assertEquals(1,pictures);
        assertNotNull(MatchdayPlates.read(app,p,theme).base);
        MatchdayPlates.trim();
        File cached=new File(dir,hash+".png");
        Files.write(cached.toPath(),new byte[]{1,2,3});
        assertNull(MatchdayPlates.read(app,p,theme).base);
        MatchdayFeed.refresh(dir,key,p.start,source);
        assertEquals(2,pictures);
        assertArrayEquals(png,Files.readAllBytes(cached.toPath()));
        assertNotNull(MatchdayPlates.read(app,p,theme).base);
        p.half=true; p.scoreA=1; p.scoreB=0;
        assertNotNull(MatchdayPlates.peek(p,theme));
        p.over=true;
        assertNotNull(MatchdayPlates.peek(p,theme));
        j.put("plateSha256",String.format("%064x",1));
        try { MatchdayFeed.refresh(dir,key,p.start,source); fail(); } catch(IOException expected) {}
        MatchdayPlates.trim();
        assertNotNull(MatchdayPlates.read(app,p,theme).base);
        try {
            Worn.note(p.fixtureId,new Worn.Kit[]{null,new Worn.Kit("third",0xff234500,0)});
            assertNull(MatchdayPlates.peek(p,theme));
            assertNull(MatchdayPlates.read(app,p,theme).base);
        } finally { Worn.forget(); }
        p.start++;
        assertNull(MatchdayPlates.read(app,p,theme).base);
        try { MatchdayFeed.refresh(dir,key,p.start,source); fail(); } catch(IOException expected) {}
        j.put("expires",1);
        try { MatchdayFeed.refresh(dir,key,1234,source); fail(); } catch(IOException expected) {}
    }

    @Test public void brandedRailReusesPhotoAndRefreshesOnlyTheOverlay() throws Exception {
        File pack=new File(app.getExternalFilesDir(null),"matchday");
        pack.mkdirs();
        for (PosterTheme t:PosterTheme.values()) {
            ComingUp.Panel panel=new ComingUp.Panel();
            panel.sport="nba"; panel.fixtureId="demo"; panel.key="nba:demo"; panel.start=1234;
            panel.home="West"; panel.away="East"; panel.comp="League"; panel.channel="Test feed";
            String index=t+"_nba_demo";
            JSONObject json=new JSONObject().put("start",panel.start).put("expires",System.currentTimeMillis()+120000)
                    .put("season","s").put("homeKit","a").put("awayKit","b")
                    .put("home","#cc0000").put("away","#0044ff");
            Files.write(new File(pack,index+".json").toPath(),json.toString().getBytes("UTF-8"));
            int w=240,h=Math.round(w*t.height());
            Bitmap photo=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            photo.eraseColor(0xff385888);
            try(FileOutputStream out=new FileOutputStream(new File(pack,"s_"+index+"_a_b.png"))) {
                photo.compress(Bitmap.CompressFormat.PNG,100,out);
            }
            Bitmap shared=MatchdayPlates.forVideo(app,panel,t).base;
            assertNotNull(shared);
            MatchdayMotion motion=new MatchdayMotion();
            Bitmap prev=null;
            for(int i=0;i<3;i++) {
                panel.live=i==1; panel.half=i==1; panel.over=i==2;
                panel.scoreA=i;panel.scoreB=1;
                Bitmap still=MatchdayPosterCard.card(app,panel,t.name(),(float)w/ComingUpArt.W,0,false,null);
                Bitmap frame=still.copy(Bitmap.Config.ARGB_8888,true);
                android.graphics.Canvas cv=new android.graphics.Canvas(frame);
                assertTrue(motion.draw(cv,panel,t.name(),2000L*i,0,0,w,h,app,still,null));
                assertTrue(motion.draw(cv,panel,t.name(),2000L*i+700,0,0,w,h,app,still,null));
                assertFalse(motion.draw(cv,panel,t.name(),2000L*i+1500,0,0,w,h,app,still,null));
                assertSame(shared,MatchdayPlates.peek(panel,t).base);
                if(prev!=null) assertFalse(t.toString(),prev.sameAs(frame));
                prev=frame;
            }
        }
    }

    @Test public void requiresOptInAndNoCleartextOrEmbeddedCredentials() throws Exception {
        File folder=Files.createTempDirectory(app.getCacheDir().toPath(),"source").toFile();
        assertNull(MatchdayFeed.source(folder));
        for(String url:new String[]{"http://example.org","https://name@example.org","https://example.org/?token=test"}) {
            Files.write(new File(folder,"source.txt").toPath(),url.getBytes("UTF-8"));
            assertNull(MatchdayFeed.source(folder));
        }
        Files.write(new File(folder,"source.txt").toPath(),"https://example.org/cards".getBytes("UTF-8"));
        assertEquals("https://example.org/cards/",MatchdayFeed.source(folder).toString());
    }
}
