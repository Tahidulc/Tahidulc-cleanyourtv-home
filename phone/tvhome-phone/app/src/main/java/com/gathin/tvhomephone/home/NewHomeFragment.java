package com.gathin.tvhomephone.home;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.MainActivity;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.live.BreakingNews.Story;
import com.gathin.tvhomephone.live.Library;
import com.gathin.tvhomephone.live.PlayerActivity;
import com.gathin.tvhomephone.live.Watched;
import com.gathin.tvhomephone.sync.TvProfile;
import com.gathin.tvhomephone.sync.Tvs;
import com.gathin.tvhomephone.watch.Lists;
import com.gathin.tvhomephone.watch.Title;
import com.gathin.tvhomephone.watch.TitleActivity;
import com.gathin.tvhomephone.watch.WatchFragment;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The new Home (NewHomeScreen lays it out), fed from what the classic Home reads, nothing new fetched: the spotlight,
 * Recommended for you and New in your playlist from the picks made from the family's own playlists (Feed: TMDB's
 * pictures, scores and age ratings for the titles the playlists have); Continue watching from this phone's part-way
 * films and episodes and the TVs' (Resume, with each title's backdrop and genre read as the classic Home reads them);
 * Live now from the playlists' channels and their guide (Library: favourites first, then those watched lately);
 * My list (Lists); the BBC's headlines (Headlines); the profile followed (TvProfile) in the welcome. Each shows what it
 * had last time at once and is read again off the main thread.
 */
public class NewHomeFragment extends Fragment implements NewHomeScreen.Host {
    private NewHomeScreen screen;
    private boolean visible;
    private int picksGen, newsGen, listGen, liveGen;
    /** Each Continue watching title's backdrop and genre (by its card's key), kept while it is in Continue watching. */
    private static final Map<String, Pick> ARTS = new HashMap<>();
    private final Set<String> reading = new HashSet<>();
    private static List<Pick> listKept;
    private static List<LiveNow> liveKept;

    /** The clock and Live now's progress, every 15 seconds while Home shows. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible || screen == null) return;
            screen.stamp();
            readLive();
            App.main.postDelayed(this, 15_000L);
        }
    };
    /** Something kept changed (My list here, or synced from a TV): My list and Continue watching read again. */
    private final Runnable listChanged = () -> App.main.post(() -> {
        favourites();
        resume();
    });
    /** The playlists' channels or guide read: Live now again. */
    private final Runnable libraryChanged = () -> App.main.post(this::readLive);

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context c = requireContext();
        screen = new NewHomeScreen(c, this);
        screen.swipe.setOnRefreshListener(() -> {
            // Pulled down: the playlists read again now too, in the background, then everything here.
            Library.get(c).refreshNow(null);
            picks(true);
            headlines(true);
            favourites();
            resume();
            readLive();
            App.main.postDelayed(() -> {
                if (screen != null) screen.swipe.setRefreshing(false);
            }, 1200);
        });
        // What it had last time, at once; then everything read again.
        screen.name(profileName(c));
        screen.feed(Feed.kept(c));
        screen.news(Headlines.kept(c));
        if (listKept != null) screen.favourites(listKept);
        if (liveKept != null) screen.live(liveKept);
        resume();
        if (Tvs.paired(c)) Tvs.watching(c, (w, e) -> {
            if (isAdded()) resume();
        });
        picks(false);
        headlines(false);
        comingUp();
        Library.get(c).ensure();
        return screen.view();
    }

    @Override public void onResume() {
        super.onResume();
        visible = true;
        Context c = requireContext();
        screen.name(profileName(c));
        resume();
        favourites();
        SyncStore.addListener(listChanged);
        Library.get(c).addListener(libraryChanged);
        App.main.post(tick);
    }

    @Override public void onPause() {
        visible = false;
        SyncStore.removeListener(listChanged);
        Library.get(requireContext()).removeListener(libraryChanged);
        App.main.removeCallbacks(tick);
        super.onPause();
    }

    /** The profile followed, by its name; "Home" for the TV's own when it has none of its own. */
    static String profileName(Context c) {
        try {
            String tag = TvProfile.tag(c), n = TvProfile.name(c);
            return tag.isEmpty() && (n == null || n.isEmpty() || "The TV's own".equals(n)) ? "Home" : n;
        } catch (RuntimeException e) {
            return "Home";
        }
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    private int comingGen;

    /**
     * Coming up on your channels: as kept last at once (ComingUpShelf, the games since finished left out), then read again
     * (Sports' parts when recent, else read now) and kept; all off the main thread.
     */
    private void comingUp() {
        if (screen == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        int my = ++comingGen;
        App.io.execute(() -> {
            List<com.gathin.broadcast.ComingUp.Panel> kept;
            try {
                com.gathin.broadcast.ComingUpShelf.read(app);
                kept = com.gathin.broadcast.ComingUpShelf.panels(app, System.currentTimeMillis());
                com.gathin.tvhomephone.sports.ComingUpPhone.photos(app, kept);
            } catch (RuntimeException e) {
                kept = new ArrayList<>();
            }
            List<com.gathin.broadcast.ComingUp.Panel> first = kept;
            if (!first.isEmpty()) App.main.post(() -> {
                if (my == comingGen && screen != null && isAdded()) screen.comingUp(first);
            });
            List<com.gathin.broadcast.ComingUp.Panel> got;
            try {
                got = com.gathin.tvhomephone.sports.SportsFragment.comingUp(app);
                if (got == null) return;
                com.gathin.broadcast.ComingUpShelf.keep(app, got);
                com.gathin.tvhomephone.sports.ComingUpPhone.photos(app, got);
            } catch (RuntimeException e) {
                return;
            }
            App.main.post(() -> {
                if (my == comingGen && screen != null && isAdded()) screen.comingUp(got);
            });
        });
    }

    /** Continue watching, at once; each title's backdrop and genre read after, one read each, kept while it stays. */
    private void resume() {
        if (screen == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        List<Resume.Card> cards = Resume.pick(Watched.list(app), Lists.resume(app), synced, 12);
        readSynced(app);
        Set<String> keys = new HashSet<>();
        for (Resume.Card k : cards) keys.add(k.key());
        ARTS.keySet().retainAll(keys);
        screen.resume(cards, ARTS);
        for (Resume.Card k : cards) {
            String key = k.key();
            if (k.tmdb <= 0 || ARTS.containsKey(key) || !reading.add(key)) continue;
            int tmdb = k.tmdb;
            boolean tv = k.tv;
            App.io.execute(() -> {
                Pick art = Feed.art(app, tmdb, tv);
                App.main.post(() -> {
                    reading.remove(key);
                    if (art == null) return;
                    ARTS.put(key, art);
                    if (isAdded() && screen != null) screen.art(key, art);
                });
            });
        }
    }

    /** The sync's resume items by key (Continue watching's "From TV"), as last read; the row made again when they changed. */
    private static volatile Map<String, JSONObject> synced = new HashMap<>();
    private static volatile String syncedSeen = "";
    private boolean readingSynced;

    private void readSynced(Context app) {
        if (readingSynced) return;
        readingSynced = true;
        App.io.execute(() -> {
            Map<String, JSONObject> got = new HashMap<>();
            StringBuilder seen = new StringBuilder();
            for (JSONObject it : SyncStore.items(app, "resume")) {
                got.put(it.optString("key"), it);
                seen.append(it.optString("key")).append(it.optString("from")).append(it.optLong("updated")).append(';');
            }
            App.main.post(() -> {
                readingSynced = false;
                boolean changed = !seen.toString().equals(syncedSeen);
                synced = got;
                syncedSeen = seen.toString();
                if (changed && isAdded() && screen != null) resume();
            });
        });
    }

    /** My list, read off the main thread (what it was last time shows until then). */
    private void favourites() {
        if (screen == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        int my = ++listGen;
        App.io.execute(() -> {
            List<Pick> list = new ArrayList<>();
            try {
                List<Title> mine = Lists.myList(app);
                Lists.decorate(app, mine);
                for (Title t : mine) {
                    Pick p = Pick.of(t);
                    if (p != null) list.add(p);
                }
            } catch (RuntimeException e) {
                return;
            }
            App.main.post(() -> {
                listKept = list;
                if (my != listGen || !isAdded() || screen == null) return;
                screen.favourites(list);
            });
        });
    }

    /** The films and TV picked from the playlists (made again when stale, or forced). */
    private void picks(boolean force) {
        Context app = requireContext().getApplicationContext();
        int my = ++picksGen;
        App.io.execute(() -> {
            Feed.Result r = Feed.load(app, force);
            App.main.post(() -> {
                if (my != picksGen || !isAdded() || screen == null) return;
                screen.feed(r == null ? new Feed.Result() : r);
            });
        });
    }

    private void headlines(boolean force) {
        Context app = requireContext().getApplicationContext();
        int my = ++newsGen;
        App.io.execute(() -> {
            Headlines.Read r = Headlines.load(app, force);
            App.main.post(() -> {
                if (my != newsGen || !isAdded() || screen == null) return;
                screen.news(r == null ? new Headlines.Read() : r);
            });
        });
    }

    /** Live now, from the playlists' channels and guide as read (nothing while they're being read the first time). */
    private void readLive() {
        if (screen == null || !isAdded()) return;
        Library lib = Library.get(requireContext());
        int my = ++liveGen;
        App.io.execute(() -> {
            List<LiveNow> l;
            try {
                l = LiveNow.read(lib, System.currentTimeMillis());
            } catch (RuntimeException e) {
                return;
            }
            App.main.post(() -> {
                if (my != liveGen || !isAdded() || screen == null) return;
                // Not read yet: what it had stays.
                if (l.isEmpty() && !lib.ready() && liveKept != null) return;
                liveKept = l;
                screen.live(l);
            });
        });
    }

    // ---- the page's taps --------------------------------------------------------------------------------------------

    @Override public void open(Pick p) {
        TitleActivity.open(requireContext(), p.title());
    }

    @Override public void resume(Resume.Card k) {
        Context c = requireContext();
        if (k.entry != null) {
            Intent i = Watched.play(c, k.entry);
            if (i != null) startActivity(i);
        } else if (k.tvTitle != null) {
            TitleActivity.open(c, k.tvTitle);
        }
    }

    @Override public void forget(Resume.Card k) {
        if (k.entry == null) return;
        Context c = requireContext();
        Watched.remove(c, k.entry);
        Toast.makeText(c, k.title + " taken off Continue watching", Toast.LENGTH_SHORT).show();
        resume();
    }

    /** The channel in Live TV's player, swiping through the favourites when it is one of them, as the guide does. */
    @Override public void tune(LiveNow l) {
        PlayerActivity.start(requireContext(), l.key, l.group);
    }

    @Override public void story(Story s) {
        if (s.link == null || !s.link.startsWith("https://")) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(s.link)));
        } catch (RuntimeException e) {
            Toast.makeText(requireContext(), "No browser to open it in", Toast.LENGTH_SHORT).show();
        }
    }

    @Override public void search() {
        WatchFragment.ask(HomeScreen.DISCOVER, true);
        tab(R.id.tab_watch);
    }

    @Override public void live() {
        tab(R.id.tab_live);
    }

    @Override public void sports() {
        tab(R.id.tab_sports);
    }

    @Override public void myList() {
        WatchFragment.askMyList();
        tab(R.id.tab_watch);
    }

    @Override public void settings() {
        tab(R.id.tab_settings);
    }

    private void tab(int id) {
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).open(id);
    }
}
