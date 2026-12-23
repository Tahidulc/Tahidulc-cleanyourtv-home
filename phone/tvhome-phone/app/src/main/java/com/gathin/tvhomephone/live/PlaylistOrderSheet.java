package com.gathin.tvhomephone.live;

import android.content.Context;
import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.gathin.tvhomephone.R;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Settings' Change order: the playlists in a list, each dragged by its handle into the family's order (as the
 * favourites are, Sheets.favourites). Kept as the sheet closes, when it changed: the order the playlists are listed in
 * everywhere from then on, here and (at the next sync) on the family's other devices. Only how they are listed: nothing
 * is read again for it.
 */
final class PlaylistOrderSheet {
    private PlaylistOrderSheet() {}

    static BottomSheetDialog open(Context c, Library lib, Runnable after) {
        List<Sources.Entry> list = new ArrayList<>(Sources.list(c));
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 16), Ui.dp(c, 8));
        LinearLayout head = new LinearLayout(c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(c);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(Ui.text(c, c.getString(R.string.pl_order_title), 20, Ui.TEXT, true));
        titles.addView(Ui.text(c, c.getString(R.string.pl_order_hint), 13, Ui.DIM, false));
        head.addView(titles, new LinearLayout.LayoutParams(0, -2, 1f));
        MaterialButton done = new MaterialButton(c);
        done.setText(R.string.live_done);
        done.setAllCaps(false);
        done.setCornerRadius(Ui.dp(c, 24));
        done.setTextColor(Ui.G_INK);
        done.setBackgroundTintList(ColorStateList.valueOf(Ui.G_SELECT));
        head.addView(done, new LinearLayout.LayoutParams(-2, Ui.dp(c, 48)));
        root.addView(head);

        RecyclerView rv = new RecyclerView(c);
        rv.setLayoutManager(new LinearLayoutManager(c));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = Ui.dp(c, 12);
        root.addView(rv, rp);

        boolean[] changed = {false};
        ItemTouchHelper[] drag = new ItemTouchHelper[1];
        RecyclerView.Adapter<RecyclerView.ViewHolder> adapter = new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @Override public int getItemCount() { return list.size(); }

            @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                LinearLayout row = new LinearLayout(c);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackground(Ui.round(c, 0x14FFFFFF, 12));
                RecyclerView.LayoutParams rl = new RecyclerView.LayoutParams(-1, Ui.dp(c, 64));
                rl.bottomMargin = Ui.dp(c, 6);
                row.setLayoutParams(rl);
                ImageView handle = new ImageView(c);
                handle.setImageResource(R.drawable.live_ic_drag);
                handle.setImageTintList(ColorStateList.valueOf(Ui.SOFT));
                handle.setScaleType(ImageView.ScaleType.CENTER);
                handle.setContentDescription(c.getString(R.string.live_drag));
                row.addView(handle, new LinearLayout.LayoutParams(Ui.dp(c, 48), Ui.dp(c, 48)));
                LinearLayout words = new LinearLayout(c);
                words.setOrientation(LinearLayout.VERTICAL);
                words.setPadding(Ui.dp(c, 4), 0, Ui.dp(c, 12), 0);
                TextView name = Ui.text(c, "", 16, Ui.TEXT, true);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                TextView kind = Ui.text(c, "", 13, Ui.SOFT, false);
                kind.setSingleLine(true);
                kind.setEllipsize(TextUtils.TruncateAt.END);
                words.addView(name);
                words.addView(kind);
                row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
                RecyclerView.ViewHolder vh = new RecyclerView.ViewHolder(row) {};
                handle.setOnTouchListener((v, e) -> {
                    if (e.getActionMasked() == MotionEvent.ACTION_DOWN && drag[0] != null) drag[0].startDrag(vh);
                    return false;
                });
                row.setTag(new TextView[]{name, kind});
                return vh;
            }

            @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int position) {
                Sources.Entry e = list.get(position);
                TextView[] v = (TextView[]) h.itemView.getTag();
                v[0].setText(e.name);
                // (What kind it is and its server's name: never its login.)
                v[1].setText(e.source.describe());
            }
        };
        rv.setAdapter(adapter);
        drag[0] = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0) {
            @Override public boolean onMove(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder a, @NonNull RecyclerView.ViewHolder b) {
                int from = a.getBindingAdapterPosition(), to = b.getBindingAdapterPosition();
                if (from < 0 || to < 0) return false;
                Collections.swap(list, from, to);
                adapter.notifyItemMoved(from, to);
                changed[0] = true;
                return true;
            }

            @Override public void onSwiped(@NonNull RecyclerView.ViewHolder h, int dir) {}

            @Override public void onSelectedChanged(RecyclerView.ViewHolder h, int state) {
                super.onSelectedChanged(h, state);
                if (h != null && state == ItemTouchHelper.ACTION_STATE_DRAG) h.itemView.setBackground(Ui.round(c, 0x33FFFFFF, 12));
            }

            @Override public void clearView(@NonNull RecyclerView r, @NonNull RecyclerView.ViewHolder h) {
                super.clearView(r, h);
                h.itemView.setBackground(Ui.round(c, 0x14FFFFFF, 12));
            }
        });
        drag[0].attachToRecyclerView(rv);

        // Not draggable itself, so a drag in the list moves a playlist rather than the sheet.
        BottomSheetDialog sheet = Sheets.open(c, root, false);
        done.setOnClickListener(v -> sheet.dismiss());
        sheet.setOnDismissListener(x -> {
            if (!changed[0]) return;
            List<String> ids = new ArrayList<>();
            for (Sources.Entry e : list) ids.add(e.id);
            keep(c, lib, ids);
            if (after != null) after.run();
        });
        return sheet;
    }

    /** The order kept (every playlist's id, each once): listed so from now on; the screens that list them are told. */
    static boolean keep(Context c, Library lib, List<String> ids) {
        if (!Sources.reorder(c, ids)) return false;
        lib.listed();
        return true;
    }
}
