package com.gathin.homefieldtv.engine;

import android.content.Context;

import java.util.List;

/** Tests outside the engine: the library as a start finds it while its channels are still being read, then read. */
public final class LibraryLoading {
    private LibraryLoading() {}

    /** No channels in place yet, and a read under way (so no refresh starts one). */
    public static void begin(Context c) {
        Library.loadingForTests(Library.get(c));
    }

    /** The read done: MadeUpChannels' playlist in place, the screens told; its channels. */
    public static List<Channel> done(Context c) {
        Library.loadedForTests(Library.get(c));
        return MadeUpChannels.load(c);
    }
}
