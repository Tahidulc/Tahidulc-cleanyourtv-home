package com.gathin.homefieldtv;

import static org.junit.Assert.assertTrue;

import com.gathin.broadcast.OkKey;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

/**
 * Every hint that names the remote's OK key shows the key, not the word: no TV string resource says "Press OK" or
 * "OK to", and no words with the key in them are drawn straight with Canvas.drawText (they go through OkKey.text).
 */
public class OkKeyHintsTest {
    private static File dir(String path) {
        File f = new File(path);
        return f.exists() ? f : new File("app/" + path);
    }

    private static void walk(File d, List<File> out) {
        File[] fs = d.listFiles();
        if (fs == null) return;
        for (File f : fs) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".java") || f.getName().endsWith(".xml")) out.add(f);
        }
    }

    @Test
    public void noHintDrawsTheWordOk() throws Exception {
        List<File> files = new ArrayList<>();
        walk(dir("src/main/java"), files);
        walk(dir("src/main/res/values"), files);
        assertTrue("found no sources", files.size() > 50);
        Pattern raw = Pattern.compile("\\.drawText\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");
        Pattern res = Pattern.compile(">([^<]*)<");
        List<String> bad = new ArrayList<>();
        for (File f : files) {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = (f.getName().endsWith(".xml") ? res : raw).matcher(s);
            while (m.find()) {
                String words = m.group(1);
                if (words.equals("OK")) continue; // a key chip's own letters, drawn inside the key
                if (OkKey.keysIn(words).length > 0 || words.contains("Press OK") || words.contains("OK to ")) {
                    bad.add(f.getName() + ": " + words);
                }
            }
        }
        assertTrue("drawn with the word, not the key: " + bad, bad.isEmpty());
    }
}
