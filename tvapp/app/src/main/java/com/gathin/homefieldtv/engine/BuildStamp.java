package com.gathin.homefieldtv.engine;

import android.content.Context;

/**
 * This build of the app, for the binary disk copies (ChannelCopy, CatalogCopy): what they keep is worked out from the
 * providers' names by this build's rules (a channel's guide category, a film's name without its tags), so a copy made
 * by another build is not used: the next start makes it again from the text. When the app was installed or updated.
 */
final class BuildStamp {
    private BuildStamp() {}

    private static volatile long stamp = -1;

    static long of(Context c) {
        long s = stamp;
        if (s >= 0) return s;
        try {
            s = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (Exception e) {
            s = 0;
        }
        stamp = Math.max(0, s);
        return stamp;
    }
}
