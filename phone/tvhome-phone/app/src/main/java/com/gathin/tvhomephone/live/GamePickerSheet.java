package com.gathin.tvhomephone.live;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.widget.NestedScrollView;

import com.bumptech.glide.Glide;
import com.gathin.tvhomephone.App;
import com.gathin.tvhomephone.sports.Game;
import com.gathin.tvhomephone.sports.OnAir;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Choose a game: a sheet from the foot with every game today (GamePick.rows), whatever the channel shows: the search
 * box for a team's name, Automatic (the channel's own game), "On this channel" when the channel's game was found, then
 * each competition with its games, crests and the score or kick-off. A tap pins the board to that game
 * (ScoreOverlay.hand); it stays on every channel until another is picked, the board is switched off, or a few minutes
 * after full time (ScoreOverlay's pin watch).
 */
final class GamePickerSheet {
    private GamePickerSheet() {}

    /** The sheet over the player: today's games read off the main thread, then the list. */
    static BottomSheetDialog open(Context c, ScoreOverlay o) {
        BottomSheetDialog[] d = new BottomSheetDialog[1];
        Game own = o.channelGame();
        String pinned = o.handOn() ? ScoreBoard.handGame(c) : "";
        List<Game> games = new ArrayList<>();
        Panel p = new Panel(c, games, own, pinned, row -> {
            if (d[0] != null) d[0].dismiss();
            // One from a competition not read all day: followed from now, so the board reads it as any other game.
            if (row.kind == GamePick.GAME && row.game != null) com.gathin.tvhomephone.sports.Espn.follow(row.game.slug);
            if (row.kind == GamePick.GAME) o.hand(row.game, false);
            else o.hand(null, false);
        });
        d[0] = Sheets.open(c, p.view, true);
        App.io.execute(() -> {
            List<Game> got = new ArrayList<>();
            try {
                // Every game of the day, in every competition the scores have: those read all day first, then the rest.
                got.addAll(OnAir.today(60_000L));
                got.addAll(OnAir.world(new ArrayList<>(got), 3 * 60_000L));
            } catch (RuntimeException ignored) {
                // the list says there are none
            }
            App.main.post(() -> {
                if (d[0] == null || !d[0].isShowing()) return;
                p.show(got);
            });
        });
        return d[0];
    }

    /** The sheet's content: its title, the search box and the rows; tests draw it without the sheet. */
    static final class Panel {
        final LinearLayout view;
        private final Context c;
        private final LinearLayout rows;
        private final Game own;
        private final String pinned;
        private final Consumer<GamePick.Row> picked;
        private List<Game> games;
        private String query = "";
        private boolean read;

        Panel(Context c, List<Game> games, Game own, String pinned, Consumer<GamePick.Row> picked) {
            this.c = c;
            this.games = games;
            this.own = own;
            this.pinned = pinned == null ? "" : pinned;
            this.picked = picked;
            view = new LinearLayout(c);
            view.setOrientation(LinearLayout.VERTICAL);
            view.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 8));
            view.addView(Ui.text(c, "Choose a game", 20, Ui.TEXT, true));
            TextView sub = Ui.text(c, "Every game today, on any channel. The one you pick stays up until full time.", 13, Ui.DIM, false);
            sub.setPadding(0, Ui.dp(c, 2), 0, Ui.dp(c, 8));
            view.addView(sub);
            EditText q = new EditText(c);
            q.setSingleLine(true);
            q.setTextColor(Ui.TEXT);
            q.setHint("Search for a team");
            q.setHintTextColor(Ui.DIM);
            q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            q.setInputType(InputType.TYPE_CLASS_TEXT);
            q.setBackground(Ui.round(c, Ui.GLASS, 12));
            q.setPadding(Ui.dp(c, 14), Ui.dp(c, 10), Ui.dp(c, 14), Ui.dp(c, 10));
            q.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {}

                @Override public void onTextChanged(CharSequence s, int a, int b, int n) {}

                @Override public void afterTextChanged(Editable s) {
                    search(s.toString());
                }
            });
            view.addView(q, new LinearLayout.LayoutParams(-1, -2));
            rows = new LinearLayout(c);
            rows.setOrientation(LinearLayout.VERTICAL);
            NestedScrollView scroll = new NestedScrollView(c);
            scroll.addView(rows, new FrameLayout.LayoutParams(-1, -2));
            view.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
            fill();
        }

        /** Today's games read: the list filled. */
        void show(List<Game> all) {
            games = all == null ? new ArrayList<>() : all;
            read = true;
            fill();
        }

        void search(String q) {
            query = q == null ? "" : q;
            fill();
        }

        /** The rows as GamePick works them out (tests read them). */
        List<GamePick.Row> current() {
            return GamePick.rows(games, own, query);
        }

        private void fill() {
            rows.removeAllViews();
            boolean nonePinned = pinned.isEmpty() || ScoreBoard.NO_GAME.equals(pinned);
            for (GamePick.Row r : current()) {
                switch (r.kind) {
                    case GamePick.SEARCH:
                        break;
                    case GamePick.AUTO:
                        rows.addView(line("Automatic", "The channel's own game, when one is found", nonePinned, r));
                        break;
                    case GamePick.CHANNEL:
                        rows.addView(header("On this channel", null));
                        break;
                    case GamePick.HEADER:
                        rows.addView(header(r.title, leagueLogo(r.slug)));
                        break;
                    case GamePick.GAME:
                        rows.addView(game(r));
                        break;
                    default:
                        TextView none = Ui.text(c, read ? r.title : "Reading today's games…", 14, Ui.DIM, false);
                        none.setPadding(Ui.dp(c, 4), Ui.dp(c, 16), 0, Ui.dp(c, 16));
                        rows.addView(none);
                }
            }
        }

        private String leagueLogo(String slug) {
            if (games != null) for (Game g : games) if (slug != null && slug.equals(g.slug) && g.leagueLogo != null && !g.leagueLogo.isEmpty()) return g.leagueLogo;
            return null;
        }

        private View line(String title, String where, boolean chosen, GamePick.Row r) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
            row.setBackground(Ui.touch(c, chosen, 0, 12));
            row.addView(Ui.text(c, title + (chosen ? "  ✓" : ""), 15, Ui.TEXT, true));
            row.addView(Ui.text(c, where, 12, Ui.DIM, false));
            row.setOnClickListener(v -> picked.accept(r));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = Ui.dp(c, 8);
            row.setLayoutParams(lp);
            return row;
        }

        private View header(String title, String logo) {
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(c, 4), Ui.dp(c, 16), 0, Ui.dp(c, 4));
            if (logo != null) {
                ImageView i = new ImageView(c);
                i.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Glide.with(c).load(logo).into(i);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20));
                lp.rightMargin = Ui.dp(c, 8);
                row.addView(i, lp);
            }
            TextView t = Ui.text(c, title == null ? "" : title.toUpperCase(java.util.Locale.UK), 12, Ui.SOFT, true);
            t.setLetterSpacing(0.06f);
            row.addView(t);
            return row;
        }

        private View game(GamePick.Row r) {
            Game g = r.game;
            boolean chosen = g.id != null && g.id.equals(pinned);
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
            row.setBackground(Ui.touch(c, chosen, 0, 12));
            TextView home = name(g.homeName != null ? g.homeName : g.home, Gravity.END);
            row.addView(home, new LinearLayout.LayoutParams(0, -2, 1f));
            row.addView(crest(g.homeLogo, g.home, g.homeColor));
            TextView mid = Ui.text(c, GamePick.middle(g, ZoneId.systemDefault()), 15, Ui.TEXT, true);
            mid.setGravity(Gravity.CENTER);
            row.addView(mid, new LinearLayout.LayoutParams(Ui.dp(c, 62), -2));
            row.addView(crest(g.awayLogo, g.away, g.awayColor));
            TextView away = name(g.awayName != null ? g.awayName : g.away, Gravity.START);
            row.addView(away, new LinearLayout.LayoutParams(0, -2, 1f));
            boolean live = g.state == Game.LIVE;
            TextView st = Ui.text(c, (live ? "● " : "") + GamePick.status(g) + (chosen ? "  ✓" : ""), 12, live ? Ui.RED : Ui.DIM, true);
            st.setGravity(Gravity.END);
            row.addView(st, new LinearLayout.LayoutParams(Ui.dp(c, 64), -2));
            row.setContentDescription(GamePick.label(g) + ", " + GamePick.status(g));
            row.setOnClickListener(v -> picked.accept(r));
            return row;
        }

        private TextView name(String s, int gravity) {
            TextView t = Ui.text(c, s == null ? "" : s, 14, Ui.TEXT, false);
            // (setSingleLine scrolls the text sideways: set at the end, it was drawn out of its box)
            t.setMaxLines(1);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setGravity(gravity);
            return t;
        }

        /** A club's crest; none, its letters on its colour. */
        private View crest(String url, String abbr, String colour) {
            FrameLayout box = new FrameLayout(c);
            int ground;
            try {
                ground = colour == null || colour.isEmpty() ? Ui.GLASS : Color.parseColor("#" + colour);
            } catch (IllegalArgumentException e) {
                ground = Ui.GLASS;
            }
            if (url == null || url.isEmpty()) {
                GradientDrawable disc = new GradientDrawable();
                disc.setShape(GradientDrawable.OVAL);
                disc.setColor(ground);
                box.setBackground(disc);
                TextView t = Ui.text(c, abbr == null ? "" : abbr, 9, ink(ground), true);
                t.setGravity(Gravity.CENTER);
                box.addView(t, new FrameLayout.LayoutParams(-1, -1));
            } else {
                ImageView i = new ImageView(c);
                i.setScaleType(ImageView.ScaleType.FIT_CENTER);
                Glide.with(c).load(url).into(i);
                box.addView(i, new FrameLayout.LayoutParams(-1, -1));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 26), Ui.dp(c, 26));
            lp.leftMargin = Ui.dp(c, 6);
            lp.rightMargin = Ui.dp(c, 6);
            box.setLayoutParams(lp);
            return box;
        }

        private static int ink(int ground) {
            double l = 0.299 * Color.red(ground) + 0.587 * Color.green(ground) + 0.114 * Color.blue(ground);
            return Color.alpha(ground) < 0x80 || l < 150 ? Color.WHITE : 0xFF111111;
        }
    }
}
