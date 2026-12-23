package com.gathin.tvhomephone.home;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.gathin.broadcast.ComingUp;
import com.gathin.broadcast.ComingUpCollages;
import com.gathin.broadcast.ComingUpShelf;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.MainActivity;
import com.gathin.tvhomephone.R;
import com.gathin.tvhomephone.SyncStore;
import com.gathin.tvhomephone.live.Library;
import com.gathin.tvhomephone.live.LiveLinks;
import com.gathin.tvhomephone.live.PlayerActivity;
import com.gathin.tvhomephone.live.Watched;
import com.gathin.tvhomephone.sports.Clubs;
import com.gathin.tvhomephone.sports.ComingUpPhone;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.GameActivity;
import com.gathin.tvhomephone.sports.SportsFragment;
import com.gathin.tvhomephone.sports.TodayGames;
import com.gathin.tvhomephone.watch.Lists;
import com.gathin.tvhomephone.watch.Title;
import com.gathin.tvhomephone.watch.TitleActivity;
import com.gathin.tvhomephone.watch.WatchFragment;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Home style Cover (CoverHomeScreen lays it out, Cover chooses), fed from what the other Home reads, nothing new fetched:
 * the tall picture's films and series from the picks made from the family's own playlists (Feed, the spotlight's own), the
 * next game on the family's channels from Coming up (ComingUpShelf as kept, then Sports' parts) with the poster Sports
 * makes of it (ComingUpCollages); the tiles from the playlists' channels and guide (LiveNow), this phone's and the TVs'
 * part-way films and episodes (Resume) and My list (Lists); and Matchday from today's games of the starred clubs
 * (TodayGames: the scoreboard reads the alerts use, at their pace while a game has the picture, every few minutes
 * otherwise, and only while Home shows). Each shows what it had last time at once and is read again off the main thread.
 */
public class CoverHomeFragment extends Fragment implements CoverHomeScreen.Host {
    private CoverHomeScreen screen;
    private boolean visible;
    private int picksGen, listGen, liveGen, comingGen, gamesGen, posterGen, resumeGen;
    private final ZoneId zone = ZoneId.systemDefault();

    /** What was read last, kept while the app lives so Home comes up at once. */
    private static List<Pick> picksKept, listKept;
    private static List<LiveNow> liveKept;
    private static List<ComingUp.Panel> comingKept;
    private static Resume.Card resumeKept;
    private static List<Game> gamesKept = new ArrayList<>();
    private static final Map<String, Long> ENDED = new HashMap<>();
    private static final Set<String> WAS_LIVE = new HashSet<>();
    private static final Map<String, String> CHANNELS = new HashMap<>();
    private long gamesAt;
    private boolean readingGames;
    private String posterFor = "";

    /** The tiles' times and the date every 15 seconds while Home shows; the games again when they are due. */
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (!visible || screen == null) return;
            screen.stamp();
            readLive();
            matchday();
            long due = screen.match() != null ? TodayGames.LIVE_MS : TodayGames.IDLE_MS;
            if (System.currentTimeMillis() - gamesAt >= due) readGames();
            App.main.postDelayed(this, 15_000L);
        }
    };
    /** Something kept changed (My list here, or synced from a TV): My list, Continue watching and the buttons read again. */
    private final Runnable listChanged = () -> App.main.post(() -> {
        favourites();
        readResume();
        compose();
    });
    private final Runnable libraryChanged = () -> App.main.post(this::readLive);

    @Override public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup parent, Bundle state) {
        Context c = requireContext();
        screen = new CoverHomeScreen(c, this);
        screen.swipe.setOnRefreshListener(() -> {
            Library.get(c).refreshNow(null);
            picks(true);
            favourites();
            readResume();
            readLive();
            comingUp();
            readGames();
            App.main.postDelayed(() -> {
                if (screen != null) screen.swipe.setRefreshing(false);
            }, 1200);
        });
        // What it had last time, at once; then everything read again.
        if (picksKept == null) {
            try {
                picksKept = NewHomeScreen.spotlight(Feed.kept(c), Cover.MOST);
            } catch (RuntimeException e) {
                picksKept = new ArrayList<>();
            }
        }
        compose();
        matchday();
        picks(false);
        comingUp();
        Library.get(c).ensure();
        return screen.view();
    }

    @Override public void onDestroyView() {
        screen = null;
        super.onDestroyView();
    }

    @Override public void onResume() {
        super.onResume();
        visible = true;
        Context c = requireContext();
        screen.setShowing(true);
        favourites();
        readResume();
        SyncStore.addListener(listChanged);
        Library.get(c).addListener(libraryChanged);
        App.main.post(tick);
        readGames();
    }

    @Override public void onPause() {
        visible = false;
        if (screen != null) screen.setShowing(false);
        SyncStore.removeListener(listChanged);
        Library.get(requireContext()).removeListener(libraryChanged);
        App.main.removeCallbacks(tick);
        super.onPause();
    }

    // ---- what it shows ------------------------------------------------------------------------------------------------

    /** The picture's featured things and the tiles, from what is in hand (main thread: nothing read here but My list's keys). */
    private void compose() {
        if (screen == null || !isAdded()) return;
        Context c = requireContext();
        long now = System.currentTimeMillis();
        ComingUp.Panel lead = Cover.lead(comingKept, now);
        Cover.Feature game = lead == null ? null : Cover.game(lead, now, zone, ComingUpPhone.isSet(c, lead));
        List<Cover.Feature> picks = new ArrayList<>();
        if (picksKept != null) for (Pick p : picksKept) picks.add(Cover.title(p, listed(c, p)));
        screen.features(Cover.featured(game, picks));
        poster(lead);

        Game m = screen.match();
        // the tile's fixture: the next one that is not the picture's own, nor Matchday's
        String not = m != null ? "game:" + m.id : lead != null ? lead.key : null;
        screen.tiles(Cover.tiles(Cover.live(liveKept == null || liveKept.isEmpty() ? null : liveKept.get(0)), Cover.resume(resumeKept),
                Cover.coming(Cover.after(comingKept, not), now, zone), Cover.list(listKept)));
    }

    private static boolean listed(Context c, Pick p) {
        try {
            return SyncStore.get(c, "mylist", p.title().key()) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The leading game's own poster, made once off the main thread (Sports' poster of it; none: its crests stand in). */
    private void poster(ComingUp.Panel p) {
        String key = p == null ? "" : p.key;
        if (key.equals(posterFor) || screen == null) return;
        posterFor = key;
        if (p == null) return;
        Context app = requireContext().getApplicationContext();
        int w = getResources().getDisplayMetrics().widthPixels, my = ++posterGen;
        App.io.execute(() -> {
            Bitmap b;
            try {
                b = ComingUpCollages.poster(app, p, ComingUpPhone.look(app), w, zone);
            } catch (RuntimeException e) {
                b = null;
            }
            Bitmap made = b;
            App.main.post(() -> {
                if (my == posterGen && screen != null && isAdded() && made != null) screen.gamePicture(key, made);
            });
        });
    }

    /** The films and series picked from the playlists (the spotlight's; made again when stale, or forced). */
    private void picks(boolean force) {
        Context app = requireContext().getApplicationContext();
        int my = ++picksGen;
        App.io.execute(() -> {
            List<Pick> got;
            try {
                Feed.Result r = Feed.load(app, force);
                got = NewHomeScreen.spotlight(r == null ? new Feed.Result() : r, Cover.MOST);
            } catch (RuntimeException e) {
                return;
            }
            App.main.post(() -> {
                if (my != picksGen) return;
                if (!got.isEmpty() || picksKept == null) picksKept = got;
                compose();
            });
        });
    }

    /** The latest thing to carry on with (this phone's and the TVs'), read off the main thread. */
    private void readResume() {
        if (screen == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        int my = ++resumeGen;
        App.io.execute(() -> {
            Resume.Card card = null;
            try {
                List<Resume.Card> cards = Resume.pick(Watched.list(app), Lists.resume(app), 1);
                if (!cards.isEmpty()) card = cards.get(0);
            } catch (RuntimeException e) {
                return;
            }
            Resume.Card got = card;
            App.main.post(() -> {
                resumeKept = got;
                if (my == resumeGen) compose();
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
                if (my == listGen) compose();
            });
        });
    }

    /** Live now's first channel, from the playlists' channels and guide as read. */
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
                if (my != liveGen) return;
                // Not read yet: what it had stays.
                if (l.isEmpty() && !lib.ready() && liveKept != null) return;
                liveKept = l;
                compose();
            });
        });
    }

    /** Coming up on your channels: as kept last at once (the games since finished left out), then read again and kept. */
    private void comingUp() {
        if (screen == null || !isAdded()) return;
        Context app = requireContext().getApplicationContext();
        int my = ++comingGen;
        App.io.execute(() -> {
            List<ComingUp.Panel> kept;
            try {
                ComingUpShelf.read(app);
                kept = ComingUpShelf.panels(app, System.currentTimeMillis());
                ComingUpPhone.photos(app, kept);
            } catch (RuntimeException e) {
                kept = new ArrayList<>();
            }
            List<ComingUp.Panel> first = kept;
            if (!first.isEmpty()) App.main.post(() -> took(my, first));
            List<ComingUp.Panel> got;
            try {
                got = SportsFragment.comingUp(app);
                if (got == null) return;
                ComingUpShelf.keep(app, got);
                ComingUpPhone.photos(app, got);
            } catch (RuntimeException e) {
                return;
            }
            App.main.post(() -> took(my, got));
        });
    }

    private void took(int my, List<ComingUp.Panel> panels) {
        if (my != comingGen) return;
        comingKept = panels;
        if (screen == null || !isAdded()) return;
        screen.comingUp(panels);
        compose();
    }

    // ---- Matchday -----------------------------------------------------------------------------------------------------

    /** Today's games of the starred clubs' competitions, read again off the main thread; only while Home shows. */
    private void readGames() {
        if (!visible || readingGames || screen == null || !isAdded()) return;
        readingGames = true;
        Context app = requireContext().getApplicationContext();
        boolean live = screen.match() != null;
        int my = ++gamesGen;
        App.io.execute(() -> {
            List<Game> got;
            try {
                got = TodayGames.read(app, live ? TodayGames.LIVE_MS - 5_000L : 60_000L);
            } catch (RuntimeException e) {
                got = null;
            }
            List<Game> read = got;
            App.main.post(() -> {
                readingGames = false;
                gamesAt = System.currentTimeMillis();
                if (my != gamesGen || read == null) return;
                gamesKept = read;
                matchday();
            });
        });
    }

    /** Whether a game of the family's has the picture now, and the other games being played. */
    private void matchday() {
        if (screen == null || !isAdded()) return;
        Context c = requireContext();
        long now = System.currentTimeMillis();
        Cover.noteEnds(gamesKept, WAS_LIVE, ENDED, now);
        Game g;
        try {
            g = Cover.takeover(gamesKept, Clubs.starred(c), ENDED, now);
        } catch (RuntimeException e) {
            g = null;
        }
        boolean was = screen.match() != null;
        if (g == null) {
            if (was) {
                screen.match(null, "");
                screen.scores(null);
                compose();
            }
            return;
        }
        screen.match(g, channel(g));
        screen.scores(Cover.others(gamesKept, g.id, Cover.SCORES));
        if (!was) compose();
    }

    /**
     * The family's channel that has the game: as Coming up found it when its panels were read, else looked up once off
     * the main thread (TodayGames.channel), the card made again when it is known.
     */
    private String channel(Game g) {
        if (comingKept != null) {
            for (ComingUp.Panel p : comingKept) {
                if (("game:" + g.id).equals(p.key) && p.channel != null && !p.channel.isEmpty()) return p.channel;
            }
        }
        String had = CHANNELS.get(g.id);
        if (had != null) return had;
        CHANNELS.put(g.id, "");
        Context app = requireContext().getApplicationContext();
        App.io.execute(() -> {
            String name = TodayGames.channel(app, g);
            App.main.post(() -> {
                CHANNELS.put(g.id, name);
                if (!name.isEmpty()) matchday();
            });
        });
        return "";
    }

    // ---- the page's taps ----------------------------------------------------------------------------------------------

    @Override public void play(Pick p) {
        TitleActivity.play(requireContext(), p.title());
    }

    @Override public void open(Pick p) {
        TitleActivity.open(requireContext(), p.title());
    }

    @Override public boolean list(Pick p) {
        Context c = requireContext();
        Title t = p.title();
        boolean in = SyncStore.get(c, "mylist", t.key()) != null;
        if (in) SyncStore.delete(c, "mylist", t.key());
        else SyncStore.put(c, "mylist", t.key(), t.listData());
        Toast.makeText(c, in ? p.title + " taken off My list" : p.title + " added to My list", Toast.LENGTH_SHORT).show();
        return !in;
    }

    @Override public boolean remind(ComingUp.Panel p) {
        Context c = requireContext();
        ComingUpPhone.press(c, p);
        return ComingUpPhone.isSet(c, p);
    }

    @Override public void matchPage(ComingUp.Panel p) {
        if (p != null && p.tag instanceof Game) game((Game) p.tag);
        else sports();
    }

    @Override public void game(Game g) {
        startActivity(GameActivity.intent(requireContext(), g));
    }

    @Override public void watch(String channel) {
        Context c = requireContext();
        if (!LiveLinks.open(c, channel)) Toast.makeText(c, channel + " isn't in your channels", Toast.LENGTH_SHORT).show();
    }

    /** The channel in Live TV's player, swiping through the favourites when it is one of them, as the guide does. */
    @Override public void tune(LiveNow l) {
        PlayerActivity.start(requireContext(), l.key, l.group);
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

    @Override public void myList() {
        WatchFragment.askMyList();
        tab(R.id.tab_watch);
    }

    @Override public void sports() {
        tab(R.id.tab_sports);
    }

    private void tab(int id) {
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).open(id);
    }
}
