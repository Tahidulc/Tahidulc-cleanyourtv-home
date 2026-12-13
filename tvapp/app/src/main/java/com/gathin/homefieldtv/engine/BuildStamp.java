package com.gathin.homefieldtv.engine;

import android.content.Context;

/**
 * The version of what the binary disk copies keep (ChannelCopy, CatalogCopy, CatalogCache, TitleStore, RowIndex): what
 * they hold is worked out from the providers' names by the app's rules (a channel's guide category, a film's name
 * without its tags), so a copy made under other rules is not used: the next start makes it again from the text.
 *
 * <p>A constant, not the install time: an app update that leaves those rules alone keeps every copy (a big playlist's
 * film store takes minutes to make on a weak box). <b>Bump DATA</b> whenever a change makes what is parsed or worked out
 * from the playlists differ (names, categories, years, what a title keeps); a change to a file's own layout bumps that
 * file's MAGIC/VERSION instead. Copies written by builds that stamped the install time (a large number) simply don't
 * match once and are made again.
 */
final class BuildStamp {
    private BuildStamp() {}

    /** Bump when the parsing or derivation rules change (see above). Never the install time; kept small and positive. */
    static final long DATA = 1;

    /** The stamp for the copies made now (c: kept so the callers read as before; the stamp no longer depends on it). */
    static long of(Context c) {
        return DATA;
    }
}
