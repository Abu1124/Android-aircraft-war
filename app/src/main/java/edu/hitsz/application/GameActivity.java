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
import android.widget.Toast;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.music.GameAudio;
import edu.hitsz.net.BattleClient;
import edu.hitsz.net.OnlineUser;
import edu.hitsz.rank.RankIntents;
import edu.hitsz.rank.RankSubmitActivity;

/** Owns page navigation, main-thread messages, and lifecycle-bound audio. */
public class GameActivity extends Activity implements BaseGame.Events {
    public static final String EXTRA_DIFFICULTY = "difficulty";
    public static final String EXTRA_AUDIO_ENABLED = "audio_enabled";
    public static final String EXTRA_BATTLE_ID = "battle_id";
    public static final String EXTRA_OPPONENT = "opponent_nickname";
    public static final int EASY = 0, NORMAL = 1, HARD = 2;
    private static final int MSG_AUDIO = 1, MSG_GAME_OVER = 2, MSG_SCORE = 3;
    private final GameHandler handler = new GameHandler(this);
    private BaseGame game;
    private GameAudio audio;
    private int difficulty, finalScore;
    private boolean visible, resultPending;
    private AlertDialog resultDialog;
    private String resultSubmissionId;
    private long resultTime;
    private boolean battle, battleFinished, deadSent;
    private long battleId;
    private String opponentNickname;
    private TextView rivalScoreLabel;
    private int lastSentScore = -1;
    private int battleMyScore, battleRivalScore;
    private String battleResult, battleReason, battleConnectionError;

    private final BattleClient.Listener battleListener = new BattleClient.Listener() {
        @Override public void onOnlineList(List<OnlineUser> users) { }

        @Override public void onInvited(long id, long fromUserId, String fromNickname) { }

        @Override public void onStart(long id, long opponentUserId, String opponentName) { }

        @Override public void onRivalScore(long id, int score) {
            if (id == battleId && rivalScoreLabel != null) {
                rivalScoreLabel.setText(getString(R.string.battle_rival_score, opponentNickname, score));
            }
        }

        @Override public void onRivalDead(long id, int score) {
            if (id != battleId) return;
            Toast.makeText(GameActivity.this, R.string.battle_rival_dead, Toast.LENGTH_SHORT).show();
        }

        @Override public void onResult(long id, int myScore, int rivalScore, String result, String reason) {
            if (id == battleId) showBattleResult(myScore, rivalScore, result, reason);
        }

        @Override public void onInviteRejected(long id) { }

        @Override public void onError(int code, String message) {
            Toast.makeText(GameActivity.this, message, Toast.LENGTH_SHORT).show();
        }

        @Override public void onClosed(String reason) { endDisconnectedBattle(reason); }
    };

    private static final class GameHandler extends Handler {
        private final WeakReference<GameActivity> owner;
        GameHandler(GameActivity activity) {
            super(Looper.getMainLooper());
            owner = new WeakReference<>(activity);
        }
        @Override public void handleMessage(Message message) {
            GameActivity activity = owner.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            if (message.what == MSG_AUDIO) {
                if (!activity.battleFinished) activity.audio.handleEvent(message.arg1);
            }
            else if (message.what == MSG_SCORE) activity.onScoreUpdate(message.arg1);
            else if (message.what == MSG_GAME_OVER) {
                activity.finalScore = message.arg1;
                activity.resultSubmissionId = UUID.randomUUID().toString();
                activity.resultTime = System.currentTimeMillis();
                activity.resultPending = true;
                if (activity.battle) activity.onBattleGameOver();
                else activity.showResultIfVisible();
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
        battle = state == null ? getIntent().hasExtra(EXTRA_BATTLE_ID) : state.getBoolean("battle", false);
        battleId = state == null ? getIntent().getLongExtra(EXTRA_BATTLE_ID, 0L) : state.getLong("battleId", 0L);
        opponentNickname = state == null ? getIntent().getStringExtra(EXTRA_OPPONENT) : state.getString("opponent");
        battleFinished = state != null && state.getBoolean("battleFinished", false);
        deadSent = state != null && state.getBoolean("deadSent", false);
        if (state != null) {
            battleMyScore = state.getInt("battleMyScore");
            battleRivalScore = state.getInt("battleRivalScore");
            battleResult = state.getString("battleResult");
            battleReason = state.getString("battleReason");
            battleConnectionError = state.getString("battleConnectionError");
        }
        audio = new GameAudio(getApplicationContext(), enabled);
        if (resultPending || battleFinished) audio.handleEvent(GameAudio.OVER);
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
        if (battle) {
            rivalScoreLabel = findViewById(R.id.battle_score);
            rivalScoreLabel.setVisibility(android.view.View.VISIBLE);
            rivalScoreLabel.setText(getString(R.string.battle_rival_score, opponentNickname, 0));
            if (!battleFinished) BattleClient.get().setListener(battleListener);
        }
        findViewById(R.id.back_button).setOnClickListener(v -> {
            if (battle && !battleFinished) confirmQuitBattle();
            else finish();
        });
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
    @Override public void onScoreChanged(int score) {
        handler.obtainMessage(MSG_SCORE, score, 0).sendToTarget();
    }
    private void onScoreUpdate(int score) {
        if (!battle || battleFinished || score == lastSentScore) return;
        lastSentScore = score;
        BattleClient.get().score(battleId, score);
    }
    private void onBattleGameOver() {
        if (battleFinished) { showBattleOutcomeIfVisible(); return; }
        if (!deadSent) {
            deadSent = true;
            if (!BattleClient.get().dead(battleId, finalScore)) {
                endDisconnectedBattle("对战连接已中断，无法提交最终分数");
                return;
            }
        }
        game.pauseGame();
        if (!visible || resultDialog != null || isFinishing() || isDestroyed()) return;
        resultDialog = new AlertDialog.Builder(this)
                .setTitle(R.string.battle_waiting_title)
                .setMessage(getString(R.string.battle_waiting_message, opponentNickname))
                .setCancelable(false)
                .create();
        resultDialog.setOnDismissListener(dialog -> { if (resultDialog == dialog) resultDialog = null; });
        resultDialog.show();
    }
    private void showBattleResult(int myScore, int rivalScore, String result, String reason) {
        if (battleFinished || isFinishing() || isDestroyed()) return;
        battleMyScore = myScore;
        battleRivalScore = rivalScore;
        battleResult = result;
        battleReason = reason;
        finishBattle();
        showBattleOutcomeIfVisible();
    }
    private void endDisconnectedBattle(String reason) {
        if (!battle || battleFinished || isFinishing() || isDestroyed()) return;
        battleConnectionError = reason == null ? "连接中断" : reason;
        finishBattle();
        showBattleOutcomeIfVisible();
    }
    private void finishBattle() {
        battleFinished = true;
        resultPending = false;
        BattleClient.get().clearListener(battleListener);
        BattleClient.get().disconnect();
        game.pauseGame();
        audio.handleEvent(GameAudio.OVER);
        if (resultDialog != null) {
            resultDialog.dismiss();
            resultDialog = null;
        }
    }
    private void showBattleOutcomeIfVisible() {
        if (!visible || resultDialog != null || isFinishing() || isDestroyed()) return;
        boolean opponentLeft = "OPPONENT_LEFT".equals(battleReason);
        int title;
        if (battleConnectionError != null) title = R.string.battle_disconnected_title;
        else if ("WIN".equals(battleResult)) title = opponentLeft ? R.string.battle_win_left : R.string.battle_win;
        else if ("LOSE".equals(battleResult)) title = R.string.battle_lose;
        else title = R.string.battle_draw;
        String message = battleConnectionError != null
                ? getString(R.string.battle_disconnected_message, battleConnectionError)
                : opponentLeft ? getString(R.string.battle_result_left, battleMyScore, battleRivalScore)
                : getString(R.string.battle_result, battleMyScore, battleRivalScore);
        resultDialog = new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setCancelable(false)
                .setPositiveButton(R.string.back_menu, (dialog, which) -> {
                    resultDialog = null;
                    finish();
                })
                .create();
        resultDialog.setOnDismissListener(dialog -> { if (resultDialog == dialog) resultDialog = null; });
        resultDialog.show();
    }
    private void confirmQuitBattle() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.battle_quit_title)
                .setMessage(R.string.battle_quit_message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.battle_confirm_quit, (dialog, which) -> {
                    battleFinished = true;
                    BattleClient.get().disconnect();
                    finish();
                })
                .show();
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
        resultDialog.setOnDismissListener(dialog -> { if (resultDialog == dialog) resultDialog = null; });
        resultDialog.show();
    }
    @Override protected void onResume() {
        super.onResume();
        visible = true;
        audio.resume();
        if (battle && battleFinished) {
            game.pauseGame();
            showBattleOutcomeIfVisible();
        } else if (battle && !BattleClient.get().isConnected()) {
            endDisconnectedBattle("对战连接已中断，请重新进入大厅");
        } else if (resultPending) {
            if (battle) onBattleGameOver();
            else showResultIfVisible();
        } else game.resumeGame();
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
        if (battle) BattleClient.get().clearListener(battleListener);
        if (battle && !battleFinished) BattleClient.get().disconnect();
        audio.release();
        super.onDestroy();
    }
    @Override public void onBackPressed() {
        if (battle && !battleFinished) {
            confirmQuitBattle();
            return;
        }
        super.onBackPressed();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("audio", audio.isEnabled());
        state.putBoolean("result", resultPending);
        state.putInt("score", finalScore);
        state.putString("rankSubmissionId", resultSubmissionId);
        state.putLong("rankTime", resultTime);
        state.putBoolean("battle", battle);
        state.putLong("battleId", battleId);
        state.putString("opponent", opponentNickname);
        state.putBoolean("battleFinished", battleFinished);
        state.putBoolean("deadSent", deadSent);
        state.putInt("battleMyScore", battleMyScore);
        state.putInt("battleRivalScore", battleRivalScore);
        state.putString("battleResult", battleResult);
        state.putString("battleReason", battleReason);
        state.putString("battleConnectionError", battleConnectionError);
        super.onSaveInstanceState(state);
    }
    public BaseGame getGame() { return game; }
    public GameAudio getAudio() { return audio; }
    public boolean hasResultDialog() { return resultDialog != null && resultDialog.isShowing(); }
}
