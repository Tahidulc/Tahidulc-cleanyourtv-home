package com.gathin.broadcast;

import android.content.Context;
import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import javax.net.ssl.HttpsURLConnection;

/** Optional static HTTPS mirror of tools/matchday.py output. Worker threads only. */
final class MatchdayFeed {
    private MatchdayFeed() {}
    interface Fetch { InputStream open(String name) throws Exception; }

    static File cache(Context app) { return new File(app.getCacheDir(),"matchday-v1"); }

    static URL source(File dir) throws Exception {
        File config = new File(dir,"source.txt");
        if (!config.isFile() || config.length()>2048) return null;
        String value = new String(Files.readAllBytes(config.toPath()),"UTF-8").trim();
        URL url = new URL(value.endsWith("/") ? value : value+"/");
        if (!"https".equals(url.getProtocol()) || url.getHost().isEmpty() ||
                url.getUserInfo()!=null || url.getQuery()!=null || url.getRef()!=null) return null;
        return url;
    }

    static InputStream open(URL url) throws Exception {
        HttpsURLConnection conn = (HttpsURLConnection)url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(4000);
        conn.setReadTimeout(6000);
        conn.setUseCaches(false);
        try {
            if (conn.getResponseCode()!=200) throw new IOException("Missing artwork");
            return new FilterInputStream(conn.getInputStream()) {
                @Override public void close() throws IOException {
                    try { super.close(); } finally { conn.disconnect(); }
                }
            };
        } catch (IOException e) { conn.disconnect(); throw e; }
    }

    private static void copy(InputStream in,OutputStream out,int limit) throws IOException {
        byte[] buf = new byte[16384];
        for (int n; (n=in.read(buf))!=-1;) {
            if ((limit-=n)<0) throw new IOException("Artwork exceeds size limit");
            out.write(buf,0,n);
        }
    }

    static boolean valid(File file, String hash, int limit) {
        if (!file.isFile() || file.length() == 0 || file.length() > limit ||
                !hash.matches("[0-9a-f]{64}")) return false;
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] block = new byte[16384];
            for (int n; (n = in.read(block)) != -1;) {
                if ((limit -= n) < 0) return false;
                digest.update(block, 0, n);
            }
            return new java.math.BigInteger(1, digest.digest()).equals(new java.math.BigInteger(hash, 16));
        } catch (IOException | java.security.NoSuchAlgorithmException ignored) {
            return false;
        }
    }

    private static void asset(Fetch fetch,File dir,String name,String hash,int limit) throws Exception {
        if (!hash.matches("[0-9a-f]{64}")) throw new IOException("Invalid digest");
        File file = new File(dir,hash+".png");
        if (valid(file, hash, limit)) return;
        File tmp = File.createTempFile("asset-", ".tmp",dir);
        try {
            MessageDigest sha = MessageDigest.getInstance("SHA-256");
            try (InputStream in=fetch.open(name);
                 OutputStream out=new java.security.DigestOutputStream(new FileOutputStream(tmp),sha)) {
                copy(in,out,limit);
            }
            if (!new java.math.BigInteger(1,sha.digest()).equals(new java.math.BigInteger(hash,16)))
                throw new IOException("Artwork changed during download");
            Files.move(tmp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        } finally { tmp.delete(); }
    }

    static synchronized void refresh(File dir,String index,long start,Fetch fetch) throws Exception {
        if (!index.matches("[A-Za-z0-9_-]{1,200}")) throw new IOException("Invalid event");
        long now=System.currentTimeMillis();
        dir.mkdirs();
        File[] old=dir.listFiles();
        if (old!=null) for(File f:old) if(f.lastModified()<now-2*86400000L) f.delete();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        try(InputStream in=fetch.open(index+".json")) { copy(in,bytes,16384); }
        JSONObject j=new JSONObject(bytes.toString("UTF-8"));
        long expires=j.getLong("expires");
        if (j.getLong("start")!=start || expires<=now || expires>now+86400000L)
            throw new IOException("Wrong fixture or expired snapshot");
        String stem=j.getString("season")+"_"+index+"_"+j.getString("homeKit")+"_"+j.getString("awayKit");
        if (!stem.matches("[A-Za-z0-9_-]{1,240}")) throw new IOException("Invalid asset");
        asset(fetch,dir,stem+".png",j.getString("plateSha256"),16<<20);
        if(j.getBoolean("hasMark")) asset(fetch,dir,stem+".mark.png",j.getString("markSha256"),2<<20);
        File tmp=File.createTempFile("index-", ".tmp",dir);
        try {
            Files.write(tmp.toPath(),bytes.toByteArray());
            Files.move(tmp.toPath(),new File(dir,index+".json").toPath(),StandardCopyOption.ATOMIC_MOVE);
        } finally { tmp.delete(); }
    }
}
