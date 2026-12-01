package edu.hitsz.rank;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.util.Collections;
import java.util.List;
import edu.hitsz.aircraftwar2026.R;

public final class RankActivity extends Activity {
    private RankAdapter adapter;
    private RankRepository repository;
    private TextView status, empty;
    private int difficulty, queryVersion;
    private boolean visible;
    private long deletingId;
    private AlertDialog deleteDialog;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_rank);
        getWindow().getDecorView().post(() -> {
            android.view.WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        });
        difficulty = state == null ? getIntent().getIntExtra(RankIntents.DIFFICULTY, 0) : state.getInt("difficulty");
        if (difficulty < 0 || difficulty > 2) difficulty = 0;
        repository = RankRepository.get(this);
        adapter = new RankAdapter(this, this::confirmDelete);
        ListView list = findViewById(R.id.rank_list);
        empty = findViewById(R.id.rank_empty); status = findViewById(R.id.rank_status);
        list.setEmptyView(empty); list.setAdapter(adapter);
        ((TextView) findViewById(R.id.rank_backend)).setText(RankDaoFactory.isPersistent()
                ? getString(R.string.backend_persistent, RankDaoFactory.backendName())
                : getString(R.string.backend_memory));
        Spinner filter = findViewById(R.id.rank_difficulty); filter.setSelection(difficulty);
        filter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (difficulty != position) { difficulty = position; if (visible) load(); }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) { }
        });
        findViewById(R.id.rank_back).setOnClickListener(v -> finish());
        findViewById(R.id.rank_refresh).setOnClickListener(v -> load());
        findViewById(R.id.rank_add).setOnClickListener(v -> {
            Intent intent = new Intent(this, RankSubmitActivity.class);
            intent.putExtra(RankIntents.DIFFICULTY, difficulty); startActivity(intent);
        });
    }
    @Override protected void onResume() { super.onResume(); visible = true; load(); }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        int selected = intent.getIntExtra(RankIntents.DIFFICULTY, difficulty);
        if (selected >= 0 && selected <= 2) difficulty = selected;
        ((Spinner)findViewById(R.id.rank_difficulty)).setSelection(difficulty);
        if (visible) load();
    }
    @Override protected void onPause() { visible = false; queryVersion++; super.onPause(); }
    private boolean alive() { return !isFinishing() && !isDestroyed(); }
    private void load() {
        int version = ++queryVersion;
        status.setText(R.string.rank_loading); empty.setText(R.string.rank_loading);
        adapter.submitList(Collections.emptyList());
        repository.listByDifficulty(difficulty, new RankRepository.Callback<List<RankRecord>>() {
            @Override public void onSuccess(List<RankRecord> records) {
                if (!alive() || !visible || version != queryVersion) return;
                adapter.submitList(records); empty.setText(R.string.rank_empty);
                status.setText(getString(R.string.rank_count, records.size()));
            }
            @Override public void onError(RuntimeException error) {
                if (!alive() || !visible || version != queryVersion) return;
                status.setText(R.string.rank_load_error); empty.setText(R.string.rank_load_error);
            }
        });
    }
    private void confirmDelete(RankRecord record) {
        if (deletingId != 0 || deleteDialog != null) return;
        deleteDialog = new AlertDialog.Builder(this).setTitle(R.string.delete_record)
                .setMessage(getString(R.string.delete_confirm, record.getName(), record.getScore()))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete_record, (dialog, which) -> delete(record.getId())).create();
        deleteDialog.setOnDismissListener(dialog -> deleteDialog = null);
        deleteDialog.show();
    }
    private void delete(long id) {
        deletingId = id; adapter.setBusyId(id);
        repository.deleteById(id, new RankRepository.Callback<Boolean>() {
            @Override public void onSuccess(Boolean removed) {
                if (!alive()) return;
                deletingId = 0; adapter.setBusyId(0);
                if (visible) {
                    Toast.makeText(RankActivity.this, removed ? R.string.delete_ok : R.string.delete_missing, Toast.LENGTH_SHORT).show();
                    load();
                }
            }
            @Override public void onError(RuntimeException error) {
                if (!alive()) return;
                deletingId = 0; adapter.setBusyId(0);
                if (visible) Toast.makeText(RankActivity.this, R.string.delete_error, Toast.LENGTH_LONG).show();
            }
        });
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("difficulty", difficulty); super.onSaveInstanceState(state);
    }
    @Override protected void onDestroy() {
        if (deleteDialog != null) deleteDialog.dismiss();
        super.onDestroy();
    }
}
