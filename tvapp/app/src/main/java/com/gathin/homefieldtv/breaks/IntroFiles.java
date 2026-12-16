package com.gathin.homefieldtv.breaks;

import java.io.File;
import java.util.Locale;

/**
 * Pure: which of a competition's intro videos plays (BreakIntros). They are the family's own, pushed to the app's
 * folder on the TV (getExternalFilesDir("intros")), never part of the app: key.mp4 (3840x2160) and, if wanted,
 * key-1080.mp4. The 4K one only where the TV's AVC decoder plays 3840x2160 at 30 frames a second; else the 1080 one;
 * neither, nothing plays. Names are matched whatever their case (PL.MP4 is pl.mp4).
 */
public final class IntroFiles {
    private IntroFiles() {}

    /** The 4K video's name after its key, and the 1080 one's. */
    public static final String UHD = ".mp4", HD = "-1080.mp4";

    /** The file chosen and why, in words for the log. */
    public static final class Choice {
        public final File file;
        public final String words;

        Choice(File file, String words) {
            this.file = file;
            this.words = words;
        }
    }

    /** The video to play for key in dir: 4K where uhdOk (the decoder plays it), else 1080; file null for none. */
    public static Choice pick(File dir, String key, boolean uhdOk) {
        if (dir == null) return new Choice(null, "no intros folder");
        return pick(dir.listFiles(), key, uhdOk);
    }

    /** As above, from the folder's files as listed (null: no folder). */
    public static Choice pick(File[] all, String key, boolean uhdOk) {
        if (key == null || key.isEmpty()) return new Choice(null, "no competition with an intro");
        if (all == null) return new Choice(null, "no intros folder");
        File uhd = find(all, key + UHD), hd = find(all, key + HD);
        if (uhd != null && uhdOk) return new Choice(uhd, key + UHD + " (the decoder plays 4K at 30 fps)");
        if (hd != null) {
            return new Choice(hd, key + HD + (uhd == null ? "" : " (this TV's decoder can't play the 4K one at 30 fps)"));
        }
        if (uhd != null) return new Choice(null, "only " + key + UHD + ", which this TV's decoder can't play at 30 fps, and no " + key + HD);
        return new Choice(null, "no " + key + UHD + " or " + key + HD);
    }

    /** Whether dir holds any competition's intro at all (4K or 1080). */
    public static boolean any(File dir) {
        return dir != null && any(dir.listFiles());
    }

    /** As above, from the folder's files as listed (null: no folder). */
    public static boolean any(File[] all) {
        if (all == null) return false;
        for (String k : IntroKeys.KEYS) if (find(all, k + UHD) != null || find(all, k + HD) != null) return true;
        return false;
    }

    /** The file named name in all (whatever its case), when it can be played: there, a file, not empty. */
    public static File find(File[] all, String name) {
        if (all == null) return null;
        String want = name.toLowerCase(Locale.ROOT);
        for (File f : all) {
            if (f != null && f.getName().toLowerCase(Locale.ROOT).equals(want) && f.isFile() && f.length() > 0) return f;
        }
        return null;
    }
}
