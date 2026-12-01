package edu.hitsz.cloud;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.net.CloudScore;

/** Presentation only: the server decides order and rank, rows are never deleted here. */
public final class CloudRankAdapter extends BaseAdapter {
    private final LayoutInflater inflater;
    private final List<CloudScore> rows = new ArrayList<>();

    public CloudRankAdapter(Context context) {
        inflater = LayoutInflater.from(context);
    }

    public void submitList(List<CloudScore> values) {
        rows.clear();
        rows.addAll(values);
        notifyDataSetChanged();
    }

    @Override public int getCount() { return rows.size(); }

    @Override public CloudScore getItem(int position) { return rows.get(position); }

    @Override public long getItemId(int position) { return position; }

    private static final class Holder {
        TextView position, nickname, time, score;

        Holder(View row) {
            position = row.findViewById(R.id.cloud_position);
            nickname = row.findViewById(R.id.cloud_nickname);
            time = row.findViewById(R.id.cloud_time);
            score = row.findViewById(R.id.cloud_points);
        }
    }

    @Override public View getView(int index, View convertView, ViewGroup parent) {
        Holder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_cloud_rank, parent, false);
            holder = new Holder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (Holder) convertView.getTag();
        }
        CloudScore item = getItem(index);
        int rank = item.getRank() > 0 ? item.getRank() : index + 1;
        holder.position.setText(String.valueOf(rank));
        holder.nickname.setText(item.getNickname());
        holder.time.setText(item.getDisplayTime());
        holder.score.setText(String.valueOf(item.getScore()));
        convertView.setBackgroundColor(index == 0 ? Color.rgb(255, 244, 204) : Color.WHITE);
        return convertView;
    }
}
