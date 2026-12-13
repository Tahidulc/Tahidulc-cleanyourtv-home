package com.gathin.sound;

import android.content.Context;
import android.util.Pair;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.TrackGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlaybackException;
import androidx.media3.exoplayer.RendererCapabilities;
import androidx.media3.exoplayer.source.TrackGroupArray;
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector;
import androidx.media3.exoplayer.trackselection.ExoTrackSelection;

import java.util.List;
import java.util.Locale;

/**
 * Media3's own track choice, with one thing more: where it picked a sound track labelled as having no commentary (a
 * clean feed, the ground's sound, the international feed) and the stream has another, the other is taken instead: the
 * wanted languages first, then the device's, the main track before the rest (SoundPath.score). A track the family chose
 * in the player's menu (an override) is kept as it is: Media3 puts overrides over this choice.
 */
@OptIn(markerClass = UnstableApi.class)
public class CommentarySelector extends DefaultTrackSelector {
    public CommentarySelector(Context c) {
        super(c);
    }

    public CommentarySelector(Context c, ExoTrackSelection.Factory factory) {
        super(c, factory);
    }

    @Nullable @Override protected Pair<ExoTrackSelection.Definition, Integer> selectAudioTrack(MappedTrackInfo info,
            int[][][] supports, int[] mixed, Parameters params) throws ExoPlaybackException {
        Pair<ExoTrackSelection.Definition, Integer> picked = super.selectAudioTrack(info, supports, mixed, params);
        if (picked == null || !avoided(picked.first)) return picked;
        List<String> wanted = params.preferredAudioLanguages;
        String device = Locale.getDefault().getLanguage();
        int bestScore = -1, bestRenderer = -1, bestTrack = -1;
        TrackGroup bestGroup = null;
        for (int r = 0; r < info.getRendererCount(); r++) {
            if (info.getRendererType(r) != C.TRACK_TYPE_AUDIO) continue;
            TrackGroupArray groups = info.getTrackGroups(r);
            for (int g = 0; g < groups.length; g++) {
                TrackGroup group = groups.get(g);
                for (int t = 0; t < group.length; t++) {
                    if (RendererCapabilities.getFormatSupport(supports[r][g][t]) != C.FORMAT_HANDLED) continue;
                    Format f = group.getFormat(t);
                    int s = SoundPath.score(f.language, f.label, f.roleFlags, f.selectionFlags, wanted, device);
                    if (s > bestScore) {
                        bestScore = s;
                        bestRenderer = r;
                        bestGroup = group;
                        bestTrack = t;
                    }
                }
            }
        }
        if (bestGroup == null || bestScore < 0) return picked;
        android.util.Log.i(SoundSink.TAG, "sound track: \"" + label(picked.first) + "\" has no commentary, \""
                + bestGroup.getFormat(bestTrack).label + "\" taken instead");
        return Pair.create(new ExoTrackSelection.Definition(bestGroup, bestTrack), bestRenderer);
    }

    private static boolean avoided(ExoTrackSelection.Definition d) {
        if (d == null || d.tracks.length == 0) return false;
        for (int t : d.tracks) if (!SoundPath.avoided(d.group.getFormat(t).label)) return false;
        return true;
    }

    private static String label(ExoTrackSelection.Definition d) {
        return d.tracks.length == 0 ? "" : String.valueOf(d.group.getFormat(d.tracks[0]).label);
    }
}
