package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.Catalog;
import com.gathin.homefieldtv.engine.Channel;
import com.gathin.homefieldtv.engine.Library;
import com.gathin.homefieldtv.engine.Sources;

/**
 * A playlist switched on or off (Settings › Playlists › Show in Homefield, Sources.setShown): the channels' lists and
 * Movies, TV Shows and Home made again from what is kept on the TV, so it shows or goes at once everywhere (the guide,
 * the channel lists, Search, Recently watched, channel up and down, the launcher's cards); a channel of a hidden
 * playlist playing gives way to the first one shown (as Start on: Last channel does when the last one has gone).
 */
final class PlaylistsShown {
    private PlaylistsShown() {}

    static void apply(TvActivity tv) {
        Library lib = Library.get(tv);
        Channel playing = tv.live == null ? null : tv.live.channel();
        boolean gone = playing != null && !Sources.shown(tv, Library.playlistOf(playing.key));
        if (gone) {
            // Once the lists are made again: the channel watched last if it shows, else the first one.
            Runnable[] once = new Runnable[1];
            once[0] = () -> {
                lib.removeListener(once[0]);
                Channel next = tv.channelToPlay();
                if (next != null && tv.live.channel() != null && !Sources.shown(tv, Library.playlistOf(tv.live.channel().key))) {
                    tv.live.play(next);
                }
            };
            lib.addListener("PlaylistsShown", once[0]);
        }
        lib.playlistsShown(tv);
        Catalog.get(tv).playlistsShown();
    }
}
