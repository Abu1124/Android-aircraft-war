package edu.hitsz.application;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Switch;
import edu.hitsz.aircraftwar2026.R;

/** XML menu launches the selected scene using Intent extras. */
public class MainActivity extends Activity {
    private Switch audioSwitch;
    private boolean launching;
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        audioSwitch = findViewById(R.id.menu_audio);
        audioSwitch.setChecked(state == null || state.getBoolean("audio", true));
        findViewById(R.id.easy_button).setOnClickListener(v -> openGame(GameActivity.EASY));
        findViewById(R.id.normal_button).setOnClickListener(v -> openGame(GameActivity.NORMAL));
        findViewById(R.id.hard_button).setOnClickListener(v -> openGame(GameActivity.HARD));
    }
    private void openGame(int difficulty) {
        if (launching) return;
        launching = true;
        Intent intent = new Intent(this, GameActivity.class);
        intent.putExtra(GameActivity.EXTRA_DIFFICULTY, difficulty);
        intent.putExtra(GameActivity.EXTRA_AUDIO_ENABLED, audioSwitch.isChecked());
        startActivity(intent);
    }
    @Override protected void onResume() { super.onResume(); launching = false; }
    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("audio", audioSwitch.isChecked());
        super.onSaveInstanceState(state);
    }
}
