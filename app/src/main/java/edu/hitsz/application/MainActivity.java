package edu.hitsz.application;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Switch;
import android.widget.TextView;
import edu.hitsz.account.LoginActivity;
import edu.hitsz.aircraftwar2026.R;
import edu.hitsz.battle.BattleLobbyActivity;
import edu.hitsz.cloud.CloudRankActivity;
import edu.hitsz.net.Session;
import edu.hitsz.rank.RankActivity;

/** XML menu launches the selected scene using Intent extras. */
public class MainActivity extends Activity {
    private Switch audioSwitch;
    private TextView accountStatus;
    private boolean launching;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        audioSwitch = findViewById(R.id.menu_audio);
        accountStatus = findViewById(R.id.account_status);
        audioSwitch.setChecked(state == null || state.getBoolean("audio", true));
        findViewById(R.id.easy_button).setOnClickListener(v -> openGame(GameActivity.EASY));
        findViewById(R.id.normal_button).setOnClickListener(v -> openGame(GameActivity.NORMAL));
        findViewById(R.id.hard_button).setOnClickListener(v -> openGame(GameActivity.HARD));
        findViewById(R.id.ranking_button).setOnClickListener(v -> {
            if (launching) return;
            launching = true;
            startActivity(new Intent(this, RankActivity.class));
        });
        findViewById(R.id.cloud_rank_button).setOnClickListener(v -> {
            if (launching) return;
            launching = true;
            startActivity(new Intent(this, CloudRankActivity.class));
        });
        findViewById(R.id.account_button).setOnClickListener(v -> {
            if (launching) return;
            launching = true;
            startActivity(new Intent(this, LoginActivity.class));
        });
        findViewById(R.id.battle_button).setOnClickListener(v -> {
            if (launching) return;
            launching = true;
            startActivity(new Intent(this, BattleLobbyActivity.class));
        });
    }
    private void openGame(int difficulty) {
        if (launching) return;
        launching = true;
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(GameActivity.EXTRA_DIFFICULTY, difficulty);
        intent.putExtra(GameActivity.EXTRA_AUDIO_ENABLED, audioSwitch.isChecked());
        startActivity(intent);
    }
    @Override protected void onResume() {
        super.onResume();
        launching = false;
        accountStatus.setText(Session.isLoggedIn(this)
                ? getString(R.string.account_status_logged, Session.getNickname(this))
                : getString(R.string.account_status_guest));
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("audio", audioSwitch.isChecked());
        super.onSaveInstanceState(state);
    }
}
