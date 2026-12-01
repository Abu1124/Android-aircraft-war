package edu.hitsz.application;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
import android.util.Log;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.util.UUID;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.music.GameAudio;
import edu.hitsz.rank.RankIntents;
import edu.hitsz.rank.RankSubmitActivity;

/** Owns page navigation, main-thread messages, and lifecycle-bound audio. */
public class GameActivity extends Activity implements BaseGame.Events {
    public static final String EXTRA_DIFFICULTY = "difficulty";
    public static final String EXTRA_AUDIO_ENABLED = "audio_enabled";
    public static final int EASY = 0, NORMAL = 1, HARD = 2;
    private static final int MSG_AUDIO = 1, MSG_GAME_OVER = 2;
    private final GameHandler handler = new GameHandler(this);
    private BaseGame game;
    private GameAudio audio;
    private int difficulty, finalScore;
    private boolean visible, resultPending;
    private AlertDialog resultDialog;
    private String resultSubmissionId;
    private long resultTime;

    private static final class GameHandler extends Handler {
        private final WeakReference<GameActivity> owner;
        GameHandler(GameActivity activity) {
            super(Looper.getMainLooper());
            owner = new WeakReference<>(activity);
        }
        @Override public void handleMessage(Message message) {
            GameActivity activity = owner.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            if (message.what == MSG_AUDIO) activity.audio.handleEvent(message.arg1);
            else if (message.what == MSG_GAME_OVER) {
                activity.finalScore = message.arg1;
                activity.resultSubmissionId = UUID.randomUUID().toString();
                activity.resultTime = System.currentTimeMillis();
                activity.resultPending = true;
                activity.showResultIfVisible();
            }
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_game);
        difficulty = getIntent().getIntExtra(EXTRA_DIFFICULTY, EASY);
        if (difficulty < EASY || difficulty > HARD) difficulty = EASY;
        boolean enabled = state == null ? getIntent().getBooleanExtra(EXTRA_AUDIO_ENABLED, true)
                : state.getBoolean("audio", true);
        resultPending = state != null && state.getBoolean("result", false);
        finalScore = state == null ? 0 : state.getInt("score", 0);
        resultSubmissionId = state == null ? null : state.getString("rankSubmissionId");
        resultTime = state == null ? 0 : state.getLong("rankTime", 0);
        audio = new GameAudio(getApplicationContext(), enabled);
        if (resultPending) audio.handleEvent(GameAudio.OVER);
        switch (difficulty) {
            case NORMAL: game = new NormalGame(this); break;
            case HARD: game = new HardGame(this); break;
            default: game = new EasyGame(this);
        }
        game.setEvents(this);
        ((FrameLayout) findViewById(R.id.game_container)).addView(game);
        ((TextView) findViewById(R.id.difficulty_label)).setText(difficultyLabel(difficulty));
        Switch audioSwitch = findViewById(R.id.game_audio);
        audioSwitch.setChecked(enabled);
        audioSwitch.setOnCheckedChangeListener((button, checked) -> audio.setEnabled(checked));
        findViewById(R.id.back_button).setOnClickListener(v -> finish());
    }
    public static int difficultyLabel(int difficulty) {
        return difficulty == HARD ? R.string.hard : difficulty == NORMAL ? R.string.normal : R.string.easy;
    }
    @Override public void onAudioEvent(int event) {
        handler.obtainMessage(MSG_AUDIO, event, 0).sendToTarget();
    }
    @Override public void onGameOver(int score) {
        handler.obtainMessage(MSG_GAME_OVER, score, 0).sendToTarget();
    }
    private void showResultIfVisible() {
        if (!visible || !resultPending || resultDialog != null || isFinishing()) return;
        game.pauseGame();
        Log.d("AircraftWar", "game-over UI on main=" + (Looper.myLooper() == Looper.getMainLooper()));
        resultDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.game_over)
                .setMessage(getString(R.string.result_score, finalScore))
                .setCancelable(false)
                .setPositiveButton(R.string.play_again, (dialog, which) -> {
                    resultPending = false;
                    resultDialog = null;
                    game.requestRestart();
                    game.resumeGame();
                })
                .setNeutralButton(R.string.save_score, (dialog, which) -> {
                    if (resultSubmissionId == null) resultSubmissionId = UUID.randomUUID().toString();
                    if (resultTime <= 0) resultTime = System.currentTimeMillis();
                    Intent intent = new Intent(this, RankSubmitActivity.class);
                    intent.putExtra(RankIntents.DIFFICULTY, difficulty);
                    intent.putExtra(RankIntents.SCORE, finalScore);
                    intent.putExtra(RankIntents.TIME, resultTime);
                    intent.putExtra(RankIntents.SUBMISSION_ID, resultSubmissionId);
                    startActivity(intent);
                })
                .setNegativeButton(R.string.back_menu, (dialog, which) -> finish()).create();
        resultDialog.setOnDismissListener(dialog -> resultDialog = null);
        resultDialog.show();
    }
    @Override protected void onResume() {
        super.onResume();
        visible = true;
        audio.resume();
        if (resultPending) showResultIfVisible();
        else game.resumeGame();
    }
    @Override protected void onPause() {
        visible = false;
        game.pauseGame();
        audio.pause();
        super.onPause();
    }
    @Override protected void onStop() { audio.suspend(); super.onStop(); }
    @Override protected void onDestroy() {
        game.pauseGame();
        game.setEvents(null);
        handler.removeCallbacksAndMessages(null);
        if (resultDialog != null) { resultDialog.dismiss(); resultDialog = null; }
        audio.release();
        super.onDestroy();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("audio", audio.isEnabled());
        state.putBoolean("result", resultPending);
        state.putInt("score", finalScore);
        state.putString("rankSubmissionId", resultSubmissionId);
        state.putLong("rankTime", resultTime);
        super.onSaveInstanceState(state);
    }
    public BaseGame getGame() { return game; }
    public GameAudio getAudio() { return audio; }
    public boolean hasResultDialog() { return resultDialog != null && resultDialog.isShowing(); }
}
