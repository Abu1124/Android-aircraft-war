package edu.hitsz.rank;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.TextView;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import edu.hitsz.aircraftwar2026.R;

/** Presentation only. Deletion callback carries a stable record, never a row position. */
public final class RankAdapter extends BaseAdapter {
    public interface OnDelete { void request(RankRecord record); }
    private final LayoutInflater inflater;
    private final OnDelete onDelete;
    private final List<RankRecord> records = new ArrayList<>();
    private final DateFormat dateFormat = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT);
    private long busyId;
    public RankAdapter(Context context, OnDelete onDelete) {
        inflater = LayoutInflater.from(context); this.onDelete = onDelete;
    }
    public void submitList(List<RankRecord> values) {
        records.clear(); records.addAll(values); notifyDataSetChanged();
    }
    public void setBusyId(long id) { busyId = id; notifyDataSetChanged(); }
    @Override public int getCount() { return records.size(); }
    @Override public RankRecord getItem(int position) { return records.get(position); }
    @Override public long getItemId(int position) { return getItem(position).getId(); }
    @Override public boolean hasStableIds() { return true; }
    private static final class Holder {
        TextView rank, name, score, time; Button delete;
        Holder(View row) {
            rank = row.findViewById(R.id.rank_position); name = row.findViewById(R.id.rank_name);
            score = row.findViewById(R.id.rank_score); time = row.findViewById(R.id.rank_time);
            delete = row.findViewById(R.id.rank_delete);
        }
    }
    @Override public View getView(int position, View convertView, ViewGroup parent) {
        Holder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_rank, parent, false);
            holder = new Holder(convertView); convertView.setTag(holder);
        } else holder = (Holder) convertView.getTag();
        RankRecord record = getItem(position);
        holder.rank.setText(String.valueOf(position + 1));
        holder.name.setText(record.getName()); holder.score.setText(String.valueOf(record.getScore()));
        holder.time.setText(dateFormat.format(new Date(record.getTime())));
        // Every recycled row must reset both highlighted and ordinary styles.
        convertView.setBackgroundColor(position == 0 ? Color.rgb(255, 244, 204) : Color.WHITE);
        holder.delete.setEnabled(busyId == 0);
        holder.delete.setContentDescription(inflater.getContext().getString(R.string.delete_named, record.getName()));
        holder.delete.setOnClickListener(v -> onDelete.request(record));
        return convertView;
    }
}
