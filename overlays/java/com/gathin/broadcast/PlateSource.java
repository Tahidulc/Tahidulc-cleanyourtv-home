package com.gathin.broadcast;

import android.graphics.Bitmap;

/** Where a look's artwork plate comes from (the poster worker's manifest, through PosterArt); null when there is none. */
public interface PlateSource {
    Bitmap plate(PosterTheme theme, String fixtureId, String competitionId, int w, int h);
}
