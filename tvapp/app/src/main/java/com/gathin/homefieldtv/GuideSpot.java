package com.gathin.homefieldtv;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Where the TV guide was left: its playlist, the list on screen (a group, Favourites, All channels…) and the channel the
 * remote was on, with the channel that was in the picture then. The next guide opens there again (the family: "if I'm on
 * another section and then go back to the tv guide section, it should be on the last channel I was on with the same
 * category I'm on in the same playlist"), unless another channel was put on since (in the player, from Home or Search):
 * then on that channel, in the list the guide was left on while it is in it, else in its own group. Kept on the TV
 * (GuideScreen.PREFS), so the guide opens there after the app was closed too.
 */
final class GuideSpot {
    /** The playlist's id ("" with one playlist in use), the list's tag, the keys of the row's channel and the one playing. */
    final String playlist, shown, channel, playing;

    GuideSpot(String playlist, String shown, String channel, String playing) {
        this.playlist = playlist == null ? "" : playlist;
        this.shown = shown == null ? "" : shown;
        this.channel = channel == null ? "" : channel;
        this.playing = playing == null ? "" : playing;
    }

    /** Pure: whether the picture still has the channel it had as the guide was left (the guide then opens as it was). */
    boolean untouched(String playingNow) {
        return playing.equals(playingNow == null ? "" : playingNow);
    }

    /** Pure: whether it was left in this playlist (its id; null: one playlist in use). */
    boolean inPlaylist(String id) {
        return playlist.equals(id == null ? "" : id);
    }

    static final String PLAYLIST_KEY = "spot_playlist", SHOWN_KEY = "spot_shown", CHANNEL_KEY = "spot_channel", PLAYING_KEY = "spot_playing";

    /** The spot kept on the TV, null for none yet. */
    static GuideSpot kept(Context c) {
        SharedPreferences p = c.getSharedPreferences(GuideScreen.PREFS, Context.MODE_PRIVATE);
        String shown = p.getString(SHOWN_KEY, ""), channel = p.getString(CHANNEL_KEY, "");
        if (shown.isEmpty() || channel.isEmpty()) return null;
        return new GuideSpot(p.getString(PLAYLIST_KEY, ""), shown, channel, p.getString(PLAYING_KEY, ""));
    }

    static void keep(Context c, GuideSpot s) {
        c.getSharedPreferences(GuideScreen.PREFS, Context.MODE_PRIVATE).edit().putString(PLAYLIST_KEY, s.playlist)
                .putString(SHOWN_KEY, s.shown).putString(CHANNEL_KEY, s.channel).putString(PLAYING_KEY, s.playing).apply();
    }

    /** Forgotten: the next guide opens on the channel playing, as it did (a test's own channels gone). */
    static void forget(Context c) {
        c.getSharedPreferences(GuideScreen.PREFS, Context.MODE_PRIVATE).edit().remove(PLAYLIST_KEY).remove(SHOWN_KEY)
                .remove(CHANNEL_KEY).remove(PLAYING_KEY).apply();
    }
}
