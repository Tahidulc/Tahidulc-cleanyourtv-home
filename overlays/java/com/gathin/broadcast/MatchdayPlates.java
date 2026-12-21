package com.gathin.broadcast;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/** Optional, reviewed artwork packages in the app's external files/matchday. No network or IO on bind. */
public final class MatchdayPlates {
    private MatchdayPlates() {}
    private static final java.util.concurrent.Executor IO = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "matchday-art");
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        return thread;
    });
    private static final java.util.concurrent.Executor downloads = Executors.newSingleThreadExecutor(job -> {
        Thread thread = new Thread(job, "matchday-feed");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<String, Set<Runnable>> pending = new HashMap<>();
    private static final LruCache<String, Plate> memory = new LruCache<String, Plate>((int)Math.min(24576L, Math.max(4096L, Runtime.getRuntime().maxMemory()/12288L))) {
        @Override protected int sizeOf(String key, Plate p) {
            return 8 + kb(p.base) + kb(p.mark);
        }
    };
    private static int kb(Bitmap b) { return b == null ? 0 : b.getByteCount()/1024; }

    /** Drop cache references only. An active poster may still own a reference. */
    public static void trim() {
        memory.evictAll();
        ComingUpShelf.trimPictures();
        ComingUpPhotos.forgetHalves();
        ComingUpCollages.forget();
    }

    static final class Plate {
        Bitmap base, mark;
        int home, away;
        String sponsors = "", city = "", round = "", title = "", venue = "", left = "", right = "";
        long until = System.currentTimeMillis() + 60000L;
    }

    static String id(ComingUp.Panel p) {
        String key = p.key == null ? "" : p.key;
        String id = p.fixtureId == null || p.fixtureId.isEmpty() ? key.substring(key.lastIndexOf(':') + 1) : p.fixtureId;
        return p.sport + "_" + id;
    }

    static PosterTheme theme(String look, ComingUp.Panel p) {
        return PosterTheme.resolve(look, p.compSlug == null || p.compSlug.isEmpty() ? p.comp : p.compSlug);
    }

    static String key(ComingUp.Panel p, PosterTheme theme) {
        return theme + "_" + id(p) + "_" + p.start + "_" + p.homeKit + "_" + p.awayKit
                + (ComingUp.FOOTBALL.equals(p.sport) ? FixtureKitResolver.reported(p.fixtureId) : "");
    }

    static Plate peek(ComingUp.Panel p, PosterTheme t) {
        Plate plate = memory.get(key(p,t));
        return plate != null && plate.until > System.currentTimeMillis() ? plate : null;
    }

    public static void prefetch(Context context, String look, List<ComingUp.Panel> panels, Runnable changed) {
        if (!PosterTheme.active(look) || panels == null || panels.isEmpty()) return;
        Context app = context.getApplicationContext();
        for (ComingUp.Panel p : panels) {
            PosterTheme t = theme(look,p);
            if (peek(p,t) != null) continue;
            String k = key(p,t);
            synchronized (pending) {
                Set<Runnable> waiting = pending.get(k);
                if (waiting != null) { waiting.add(changed); continue; }
                waiting = new HashSet<>();
                waiting.add(changed);
                pending.put(k,waiting);
            }
            IO.execute(() -> {
                Plate result = local(app,p,t,true);
                if (result.base == null) {
                    try {
                        File root=app.getExternalFilesDir(null);
                        java.net.URL source=root==null ? null : MatchdayFeed.source(new File(root,"matchday"));
                        if(source!=null) {
                            downloads.execute(() -> {
                                Plate remote = new Plate();
                                try {
                                    MatchdayFeed.refresh(MatchdayFeed.cache(app),t+"_"+id(p),p.start,
                                            name -> MatchdayFeed.open(new java.net.URL(source,name)));
                                    remote=local(app,p,t,true);
                                } catch(Exception ignored) {
                                    // Keep the native fallback, retry on the next refresh.
                                } finally { complete(k,remote); }
                            });
                            return;
                        }
                    } catch(Exception ignored) { /* optional feed unavailable */ }
                }
                complete(k,result);
            });
        }
    }

    private static void complete(String k,Plate result) {
        Set<Runnable> callbacks;
        synchronized (pending) {
            callbacks=pending.remove(k);
            Plate old=memory.get(k);
            if(result.base!=null || old==null || old.until<=System.currentTimeMillis()) memory.put(k,result);
        }
        if(result.base!=null && callbacks!=null) {
            Handler main=new Handler(Looper.getMainLooper());
            for(Runnable callback:callbacks) if(callback!=null) main.post(callback);
        }
    }

    private static Bitmap decode(File f, int width) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || Math.max(o.outWidth,o.outHeight) > 8192) return null;
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth,o.outHeight) / o.inSampleSize > width*1.55f) o.inSampleSize *= 2;
        return BitmapFactory.decodeFile(f.getPath(),o);
    }

    /** The player can open directly, without the row ever being bound. */
    static Plate forVideo(Context app, ComingUp.Panel p, PosterTheme t) {
        Plate available=read(app,p,t);
        if(available.base!=null || peek(p,t)!=null) return available;
        try {
            File root=app.getExternalFilesDir(null);
            if(root==null) return available;
            java.net.URL source=MatchdayFeed.source(new File(root,"matchday"));
            if(source==null) return available;
            MatchdayFeed.refresh(MatchdayFeed.cache(app),t+"_"+id(p),p.start,
                    name -> MatchdayFeed.open(new java.net.URL(source,name)));
            return read(app,p,t);
        } catch(Exception ignored) { return available; }
    }

    /** Worker thread only. The descriptor points at a versioned, immutable season/theme/event/kit pair. */
    static Plate read(Context app, ComingUp.Panel p, PosterTheme theme) {
        Plate hit=peek(p,theme);
        if(hit!=null && hit.base!=null && hit.base.getWidth()>=800) return hit;
        Plate full=local(app,p,theme,false);
        if(full.base!=null) {
            if(hit==null || hit.base==null) memory.put(key(p,theme),full);
            return full;
        }
        return hit==null ? full : hit;
    }

    private static Plate local(Context app, ComingUp.Panel p, PosterTheme theme,boolean rail) {
        try {
            if (!id(p).matches("[a-zA-Z0-9_-]+")) return new Plate();
            File root=app.getExternalFilesDir(null);
            if(root!=null) {
                Plate installed=load(new File(root,"matchday"),p,theme,rail,false);
                if(installed.base!=null) return installed;
            }
            return load(MatchdayFeed.cache(app),p,theme,rail,true);
        } catch(RuntimeException ignored) { return new Plate(); }
    }

    private static Plate load(File dir,ComingUp.Panel p,PosterTheme theme,boolean rail,boolean remote) {
        try {
            File file = new File(dir,theme + "_" + id(p) + ".json");
            if (!file.isFile() || file.length() > 16384) return new Plate();
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (FileInputStream input = new FileInputStream(file)) {
                byte[] buf = new byte[2048];
                for (int n; (n = input.read(buf)) > 0;) bytes.write(buf,0,n);
            }
            JSONObject j = new JSONObject(bytes.toString("UTF-8"));
            Plate a = new Plate();
            long now = System.currentTimeMillis();
            if (j.getLong("start") != p.start || j.getLong("expires") <= now) return new Plate();
            String stem = j.getString("season")+"_"+theme+"_"+id(p)+"_"+j.getString("homeKit")+"_"+j.getString("awayKit");
            if (!stem.matches("[a-zA-Z0-9_-]+")) return new Plate();
            a.home = Worn.hex(j.getString("home"));
            a.away = Worn.hex(j.getString("away"));
            if (a.home == 0 || a.away == 0) return new Plate();
            Worn.Kit[] reported = ComingUp.FOOTBALL.equals(p.sport) ? Worn.get(p.fixtureId) : null;
            if (reported != null && reported.length >= 2) {
                if (reported[0] != null && reported[0].body != 0 && reported[0].body != a.home) return new Plate();
                if (reported[1] != null && reported[1].body != 0 && reported[1].body != a.away) return new Plate();
            }
            a.city = j.optString("city");
            a.venue = j.optString("venue");
            a.title = j.optString("title");
            a.round = j.optString("round");
            a.sponsors = j.optString("sponsorLine");
            a.left = j.optString("left");
            a.right = j.optString("right");
            a.until = Math.min(j.getLong("expires"), now + 900000L);
            String baseName=remote ? j.getString("plateSha256") : stem;
            String markName=remote ? j.optString("markSha256") : stem+".mark";
            if(remote && (!baseName.matches("[0-9a-f]{64}") || !markName.matches("([0-9a-f]{64})?"))) return new Plate();
            File mark = new File(dir,markName+".png");
            File base = new File(dir,baseName+".png");
            // Worker thread only. Do not display swapped, truncated or partially copied art.
            if ((remote || j.has("plateSha256")) &&
                    !MatchdayFeed.valid(base,j.getString("plateSha256"),16<<20)) return new Plate();
            if (j.optBoolean("hasMark",true) && (remote || j.has("markSha256")) &&
                    !MatchdayFeed.valid(mark,j.getString("markSha256"),2<<20)) return new Plate();
            if (j.optBoolean("hasMark", true) && mark.isFile()) a.mark = decode(mark,rail?144:320);
            // Fit the whole eight-card rail within the device budget. Video reads the full plate separately.
            int limit=(int)Math.sqrt(memory.maxSize()*1024d/(4*ComingUp.MAX)*.70);
            a.base = decode(base,rail ? (int)(limit/1.55f) : 1024);
            if (a.base != null && Math.abs(a.base.getHeight() - a.base.getWidth()*theme.height()) < 2) {

                return a;
            }
        } catch (Exception | OutOfMemoryError ignored) {
            // A partially copied pack never displaces the live fixture.
        }
        return new Plate();
    }
}
