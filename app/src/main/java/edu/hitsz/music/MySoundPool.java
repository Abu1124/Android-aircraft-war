package edu.hitsz.music;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.util.Log;
import java.util.HashSet;
import java.util.Set;
import edu.hitsz.aircraftwar2026.R;

/** Short effects are preloaded once, then played only after successful decoding. */
public final class MySoundPool {
    private SoundPool pool;
    private final Set<Integer> ready = new HashSet<>();
    private final Set<Integer> streams = new HashSet<>();
    private final int hit, supply, bomb, over;
    private int successfulPlays;

    public MySoundPool(Context context) {
        pool = new SoundPool.Builder().setMaxStreams(8)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build();
        pool.setOnLoadCompleteListener((sp, sampleId, status) -> {
            if (pool != sp) return;
            if (status == 0) ready.add(sampleId);
            else Log.e("AircraftWarAudio", "SoundPool load failed: " + sampleId);
        });
        Context app = context.getApplicationContext();
        hit = pool.load(app, R.raw.bullet_hit, 1);
        supply = pool.load(app, R.raw.get_supply, 1);
        bomb = pool.load(app, R.raw.bomb_explosion, 1);
        over = pool.load(app, R.raw.game_over, 1);
    }

    public void play(int event) {
        int sample;
        switch (event) {
            case GameAudio.HIT: sample = hit; break;
            case GameAudio.SUPPLY: sample = supply; break;
            case GameAudio.BOMB: sample = bomb; break;
            case GameAudio.OVER: sample = over; break;
            default: return;
        }
        // Do not replay stale hits later if loading has not completed yet.
        if (pool == null || !ready.contains(sample)) return;
        int stream = pool.play(sample, 1f, 1f, event == GameAudio.OVER ? 2 : 1, 0, 1f);
        if (stream != 0) {
            successfulPlays++;
            // Bound bookkeeping even during long games; SoundPool itself limits active voices.
            if (streams.size() >= 64) stopAll();
            streams.add(stream);
        }
    }

    public void stopAll() {
        if (pool != null) for (int stream : streams) pool.stop(stream);
        streams.clear();
    }
    public boolean isReady() { return ready.size() == 4; }
    public int getSuccessfulPlays() { return successfulPlays; }
    public void release() {
        if (pool != null) {
            stopAll();
            pool.setOnLoadCompleteListener(null);
            pool.release();
            pool = null;
        }
        ready.clear();
    }
}
