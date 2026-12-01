package edu.hitsz.music;

import android.content.Context;
import edu.hitsz.aircraftwar2026.R;

/** Audio facade independent of Activities and game objects. Called on the main thread. */
public final class GameAudio {
    public static final int NORMAL = 1, BOSS = 2, HIT = 3, SUPPLY = 4, BOMB = 5, OVER = 6;
    private final Context context;
    private final MyMediaPlayer music;
    private MySoundPool sounds;
    private int desiredTrack = R.raw.bgm;
    private boolean enabled, active, released;

    public GameAudio(Context context, boolean enabled) {
        this.context = context.getApplicationContext();
        this.enabled = enabled;
        music = new MyMediaPlayer(this.context);
    }

    public void resume() {
        if (released) return;
        active = true;
        if (sounds == null) sounds = new MySoundPool(context);
        syncMusic();
    }
    public void pause() {
        active = false;
        music.setAllowed(false);
        if (sounds != null) sounds.stopAll();
    }
    public void suspend() {
        pause();
        music.release();
        if (sounds != null) { sounds.release(); sounds = null; }
    }
    public void release() { suspend(); released = true; }

    public void setEnabled(boolean value) {
        enabled = value;
        if (!value && sounds != null) sounds.stopAll();
        syncMusic();
    }
    public void handleEvent(int event) {
        if (released) return;
        if (event == NORMAL || event == BOSS) {
            desiredTrack = event == BOSS ? R.raw.bgm_boss : R.raw.bgm;
            syncMusic();
        } else {
            if (event == OVER) { desiredTrack = 0; music.release(); }
            if (active && enabled && sounds != null) sounds.play(event);
        }
    }
    private void syncMusic() {
        if (released) return;
        if (active && enabled) {
            music.select(desiredTrack);
            music.setAllowed(true);
        } else music.setAllowed(false);
    }
    public boolean isEnabled() { return enabled; }
    public boolean isMusicPlaying() { return music.isPlaying(); }
    public int getDesiredTrack() { return desiredTrack; }
    public boolean areEffectsReady() { return sounds != null && sounds.isReady(); }
    public int getEffectPlayCount() { return sounds == null ? 0 : sounds.getSuccessfulPlays(); }
    public boolean isReleased() { return released; }
}
