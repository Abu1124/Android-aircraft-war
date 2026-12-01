package edu.hitsz.cloud;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.net.ApiClient;
import edu.hitsz.net.ApiException;
import edu.hitsz.net.CloudScore;
import edu.hitsz.net.ServerConfig;
import edu.hitsz.net.Session;

/** Read-only online leaderboard. Browsing needs no login; only uploading does. */
public final class CloudRankActivity extends Activity {
    private static final String[] LEVELS = {"level1", "level2", "level3"};
    private static final int PAGE_SIZE = 50;

    private CloudRankAdapter adapter;
    private TextView status, empty, serverLabel, accountLabel;
    private int difficulty, queryVersion;
    private boolean visible;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_cloud_rank);
        getWindow().getDecorView().post(() -> {
            android.view.WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        });
        difficulty = state == null ? 0 : state.getInt("difficulty");
        if (difficulty < 0 || difficulty > 2) difficulty = 0;
        serverLabel = findViewById(R.id.cloud_server);
        accountLabel = findViewById(R.id.cloud_account);
        status = findViewById(R.id.cloud_status);
        empty = findViewById(R.id.cloud_empty);
        ListView list = findViewById(R.id.cloud_list);
        adapter = new CloudRankAdapter(this);
        list.setEmptyView(empty);
        list.setAdapter(adapter);
        Spinner filter = findViewById(R.id.cloud_difficulty);
        filter.setSelection(difficulty);
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (difficulty != position) {
                    difficulty = position;
                    if (visible) load();
                }
            }

            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        findViewById(R.id.cloud_back).setOnClickListener(v -> finish());
        findViewById(R.id.cloud_refresh).setOnClickListener(v -> load());
    }

    @Override protected void onResume() {
        super.onResume();
        visible = true;
        refreshLabels();
        load();
    }

    @Override protected void onPause() {
        visible = false;
        queryVersion++;
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("difficulty", difficulty);
        super.onSaveInstanceState(state);
    }

    private void refreshLabels() {
        serverLabel.setText(getString(R.string.cloud_server, ServerConfig.getBaseUrl(this)));
        accountLabel.setText(Session.isLoggedIn(this)
                ? getString(R.string.cloud_account, Session.getNickname(this))
                : getString(R.string.cloud_account_guest));
    }

    private boolean alive() {
        return !isFinishing() && !isDestroyed();
    }

    private void load() {
        final int version = ++queryVersion;
        status.setText(R.string.rank_loading);
        empty.setText(R.string.rank_loading);
        adapter.submitList(Collections.emptyList());
        String path = "/scores?level=" + LEVELS[difficulty] + "&page=1&pageSize=" + PAGE_SIZE;
        ApiClient.get().get(this, path, new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject data) {
                if (!alive() || !visible || version != queryVersion) return;
                List<CloudScore> rows = new ArrayList<>();
                JSONArray list = data.optJSONArray("list");
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) {
                        JSONObject row = list.optJSONObject(i);
                        if (row != null) rows.add(CloudScore.from(row));
                    }
                }
                adapter.submitList(rows);
                empty.setText(R.string.rank_empty);
                status.setText(getString(R.string.cloud_rank_count, rows.size()));
            }

            @Override public void onError(ApiException error) {
                if (!alive() || !visible || version != queryVersion) return;
                status.setText(error.getMessage());
                empty.setText(R.string.cloud_load_error_empty);
            }
        });
    }
}
