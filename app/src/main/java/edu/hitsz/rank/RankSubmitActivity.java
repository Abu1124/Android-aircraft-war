package edu.hitsz.rank;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.net.ApiClient;
import edu.hitsz.net.ApiException;
import edu.hitsz.net.Session;

/** Shared input page for an actual game score and optional manually entered demo records. */
public final class RankSubmitActivity extends Activity {
    private static final String[] LEVELS = {"level1", "level2", "level3"};
    private static final SimpleDateFormat GAME_TIME =
            new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);

    private EditText name, score;
    private TextView status;
    private Button save;
    private CheckBox cloudUpload;
    private int difficulty;
    private long time;
    private String submissionId;
    private boolean busy, visible, saved, cloudPending;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state); setContentView(R.layout.activity_rank_submit);
        getWindow().getDecorView().post(() -> {
            android.view.WindowInsetsController bars = getWindow().getInsetsController();
            if (bars != null) bars.setSystemBarsAppearance(
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                    android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                            | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        });
        difficulty = getIntent().getIntExtra(RankIntents.DIFFICULTY, 0);
        if (difficulty < 0 || difficulty > 2) difficulty = 0;
        time = state == null ? getIntent().getLongExtra(RankIntents.TIME, System.currentTimeMillis()) : state.getLong("time");
        submissionId = state == null ? getIntent().getStringExtra(RankIntents.SUBMISSION_ID) : state.getString("key");
        if (submissionId == null) submissionId = UUID.randomUUID().toString();
        name = findViewById(R.id.entry_name); score = findViewById(R.id.entry_score);
        status = findViewById(R.id.entry_status); save = findViewById(R.id.entry_save);
        cloudUpload = findViewById(R.id.entry_cloud);
        TextView cloudHint = findViewById(R.id.entry_cloud_hint);
        if (Session.isLoggedIn(this)) {
            cloudUpload.setChecked(true);
            cloudHint.setText(getString(R.string.cloud_upload_who, Session.getNickname(this)));
        } else {
            cloudUpload.setChecked(false);
            cloudUpload.setEnabled(false);
            cloudHint.setText(R.string.cloud_upload_login_first);
        }
        int[] labels = {R.string.easy, R.string.normal, R.string.hard};
        ((TextView)findViewById(R.id.entry_difficulty)).setText(getString(R.string.entry_mode, getString(labels[difficulty])));
        ((TextView)findViewById(R.id.entry_backend)).setText(RankDaoFactory.isPersistent()
                ? getString(R.string.backend_persistent, RankDaoFactory.backendName()) : getString(R.string.backend_memory));
        if (getIntent().hasExtra(RankIntents.SCORE)) {
            score.setText(String.valueOf(getIntent().getIntExtra(RankIntents.SCORE, 0)));
            score.setEnabled(false); // An actual game's score cannot be edited in the form.
        }
        save.setOnClickListener(v -> submit());
        findViewById(R.id.entry_back).setOnClickListener(v -> finish());
    }
    private void submit() {
        if (busy || saved) return;
        String playerName = name.getText().toString().trim();
        if (playerName.isEmpty() || playerName.codePointCount(0, playerName.length()) > 20
                || playerName.codePoints().anyMatch(Character::isISOControl)) {
            name.setError(getString(R.string.name_error)); return;
        }
        int points;
        try { points = Integer.parseInt(score.getText().toString().trim()); if (points < 0) throw new NumberFormatException(); }
        catch (NumberFormatException error) { score.setError(getString(R.string.score_error)); return; }
        final RankRecord record;
        try { record = new RankRecord(0, playerName, points, time, difficulty, submissionId); }
        catch (IllegalArgumentException error) { status.setText(R.string.entry_invalid); return; }
        busy = true; save.setEnabled(false); name.setEnabled(false); score.setEnabled(false); status.setText(R.string.entry_saving);
        RankRepository.get(this).insert(record, new RankRepository.Callback<Long>() {
            @Override public void onSuccess(Long id) {
                if (isFinishing() || isDestroyed()) return;
                busy = false; saved = true;
                cloudUpload.setEnabled(false);
                if (cloudUpload.isChecked() && Session.isLoggedIn(RankSubmitActivity.this)) {
                    status.setText(R.string.cloud_uploading);
                    uploadToCloud(points);
                } else if (visible) openRank();
            }
            @Override public void onError(RuntimeException error) {
                if (isFinishing() || isDestroyed()) return;
                busy = false; save.setEnabled(true); name.setEnabled(true);
                score.setEnabled(!getIntent().hasExtra(RankIntents.SCORE)); status.setText(R.string.entry_error);
            }
        });
    }
    private void uploadToCloud(int points) {
        cloudPending = true;
        JSONObject body = new JSONObject();
        try {
            body.put("userId", Session.getUserId(this));
            body.put("level", LEVELS[difficulty]);
            body.put("score", points);
            body.put("gameTime", GAME_TIME.format(new Date(time)));
        } catch (JSONException error) {
            cloudPending = false;
            if (visible) openRank();
            return;
        }
        ApiClient.get().post(this, "/scores", body, new ApiClient.Callback() {
            @Override public void onSuccess(JSONObject data) {
                cloudPending = false;
                if (isFinishing() || isDestroyed()) return;
                int rank = data.optInt("rank", 0);
                Toast.makeText(RankSubmitActivity.this,
                        rank > 0 ? getString(R.string.cloud_upload_ok, rank)
                                : getString(R.string.cloud_upload_ok_plain),
                        Toast.LENGTH_LONG).show();
                if (visible) openRank();
            }

            @Override public void onError(ApiException error) {
                cloudPending = false;
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(RankSubmitActivity.this,
                        getString(R.string.cloud_upload_fail, error.getMessage()),
                        Toast.LENGTH_LONG).show();
                if (visible) openRank();
            }
        });
    }
    private void openRank() {
        Intent intent = new Intent(this, RankActivity.class);
        intent.putExtra(RankIntents.DIFFICULTY, difficulty);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(intent); finish();
    }
    @Override protected void onResume() { super.onResume(); visible = true; if (saved && !cloudPending) openRank(); }
    @Override protected void onPause() { visible = false; super.onPause(); }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("time", time); state.putString("key", submissionId); super.onSaveInstanceState(state);
    }
}
