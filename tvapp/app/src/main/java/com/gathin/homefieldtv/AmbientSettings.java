package com.gathin.homefieldtv;

import com.gathin.homefieldtv.engine.Exec;
import com.gathin.homefieldtv.engine.IdleClock;
import com.gathin.homefieldtv.engine.Weather;
import com.gathin.homefieldtv.prefs.AmbientPrefs;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings › Appearance › Ambient mode:
 *
 * <pre>
 *   Ambient mode   Off (as it comes), or after 5, 10, 15 or 30 minutes with the remote resting and nothing playing
 *   Weather        City: typed on the keyboard, the places Open-Meteo knows by that name to choose from; Remove the city
 * </pre>
 *
 * Only the city's name (to find it) and its latitude and longitude (for its weather) ever go to Open-Meteo.
 */
final class AmbientSettings implements SettingsScreen.Pages {
    static final String PAGE = "appearance.ambient", MINUTES = PAGE + ".minutes", PLACES = PAGE + ".places";
    static final String CITY = "ambient.city";

    private final SettingsScreen s;
    private final TvActivity tv;
    /** The places found for the name typed last (Places' page). */
    private static volatile List<Weather.Place> found = new ArrayList<>();

    private AmbientSettings(SettingsScreen s, TvActivity tv) {
        this.s = s;
        this.tv = tv;
    }

    static AmbientSettings of(SettingsScreen s, TvActivity tv) {
        return new AmbientSettings(s, tv);
    }

    static boolean ownsPage(String page) {
        return page.equals(PAGE) || page.startsWith(PAGE + ".");
    }

    static boolean ownsField(String field) {
        return CITY.equals(field);
    }

    /** Pure: the choice's words ("Off", "After 10 minutes"). */
    static String words(int minutes) {
        return minutes <= 0 ? "Off" : "After " + AmbientPrefs.MINUTE_NAMES[IdleClock.index(minutes)];
    }

    /** The line on Appearance that opens it. */
    static RowList.Row row(TvActivity tv) {
        int m = AmbientPrefs.minutes(tv);
        return RowList.Row.item("page:" + PAGE, "Ambient mode", m <= 0 ? "Off"
                : words(m) + (AmbientPrefs.hasCity(tv) ? "  ·  " + AmbientPrefs.cityName(tv) : ""));
    }

    @Override public boolean owns(String page) {
        return ownsPage(page);
    }

    @Override public String title(String page) {
        switch (page) {
            case MINUTES: return "Ambient mode";
            case PLACES: return "Choose your city";
            default: return "Ambient mode";
        }
    }

    @Override public List<RowList.Row> rows(String page) {
        List<RowList.Row> out = new ArrayList<>();
        switch (page) {
            case MINUTES: {
                int m = AmbientPrefs.minutes(tv);
                for (int i = 0; i < IdleClock.MINUTES.length; i++) {
                    out.add(RowList.Row.radio("min:" + i, i == 0 ? "Off" : "After " + AmbientPrefs.MINUTE_NAMES[i],
                            IdleClock.MINUTES[i] == m));
                }
                out.add(RowList.Row.note("Never while a channel, a film or a trailer plays."));
                break;
            }
            case PLACES: {
                List<Weather.Place> f = found;
                for (int i = 0; i < f.size(); i++) out.add(RowList.Row.item("place:" + i, f.get(i).name, f.get(i).line()));
                break;
            }
            default: {
                out.add(RowList.Row.item("page:" + MINUTES, "Ambient mode", words(AmbientPrefs.minutes(tv))));
                out.add(RowList.Row.header("Weather"));
                out.add(RowList.Row.item("ambient:city", "City", AmbientPrefs.hasCity(tv) ? AmbientPrefs.city(tv)
                        : "None  ·  OK to type a city or town"));
                if (AmbientPrefs.hasCity(tv)) out.add(RowList.Row.item("ambient:nocity", "Remove the city", "No weather on the ambient screen"));
                out.add(RowList.Row.note("A large clock and the date, the weather and drawn landscapes that slowly change, after "
                        + "the remote has rested that long. Never while anything plays; any button brings you back. The "
                        + "weather comes from Open-Meteo: only the city's name and position are sent."));
                break;
            }
        }
        return out;
    }

    @Override public void chosen(String page, RowList.Row row) {
        String tag = row.tag instanceof String ? (String) row.tag : "";
        if (tag.startsWith("page:")) {
            s.open(tag.substring(5));
            return;
        }
        if (tag.startsWith("min:")) {
            int i = Integer.parseInt(tag.substring(4));
            AmbientPrefs.setMinutes(tv, IdleClock.MINUTES[Math.max(0, Math.min(i, IdleClock.MINUTES.length - 1))]);
            if (tv.ambient() != null) tv.ambient().settingsChanged();
            s.up();
            s.refresh();
            return;
        }
        if (tag.startsWith("place:")) {
            int i = Integer.parseInt(tag.substring(6));
            List<Weather.Place> f = found;
            if (i < 0 || i >= f.size()) return;
            Weather.Place p = f.get(i);
            AmbientPrefs.setCity(tv, p.line(), p.lat, p.lon);
            s.up();
            s.refresh();
            s.toast("The weather is for " + p.name);
            return;
        }
        switch (tag) {
            case "ambient:city":
                s.type(CITY, "Your city or town", AmbientPrefs.cityName(tv), false);
                break;
            case "ambient:nocity":
                AmbientPrefs.clearCity(tv);
                s.refresh();
                break;
            default:
                break;
        }
    }

    @Override public SettingsScreen.Picker picker(String key) {
        return null;
    }

    @Override public void picked(String key, int index) {}

    @Override public String value(String field) {
        return CITY.equals(field) ? AmbientPrefs.cityName(tv) : "";
    }

    /** A city typed: the places by that name looked for off the main thread, then a page of them to choose from. */
    @Override public void typed(String field, String text) {
        String name = text == null ? "" : text.trim();
        if (!CITY.equals(field) || name.isEmpty()) return;
        Exec.io(() -> {
            List<Weather.Place> got;
            String trouble = null;
            try {
                got = Weather.places(name);
            } catch (IOException | RuntimeException e) {
                got = new ArrayList<>();
                trouble = "Open-Meteo couldn't be reached. Try again in a while.";
            }
            List<Weather.Place> places = got;
            String said = trouble != null ? trouble : places.isEmpty() ? "No place called " + name + " was found" : null;
            Exec.main(() -> {
                if (said != null) {
                    s.toast(said);
                    return;
                }
                found = places;
                if (tv.isTop(s)) s.open(PLACES);
            });
        });
    }
}
