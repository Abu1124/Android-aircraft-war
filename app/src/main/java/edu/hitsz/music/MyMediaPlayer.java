package edu.hitsz.music;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.util.Log;
import java.io.IOException;

/** Owns exactly one BGM player. All methods run on the main looper. */
public final class MyMediaPlayer {
    private final Context context;
    private MediaPlayer player;
    private int resource;
    private boolean prepared;
    private boolean allowed;

    public MyMediaPlayer(Context context) {
        this.context = context.getApplicationContext();
    }

    public void select(int rawResource) {
        if (resource == rawResource && player != null) return;
        release(); // A Boss track and the normal track must never overlap.
        resource = rawResource;
        if (rawResource == 0) return;
        MediaPlayer next = new MediaPlayer();
        player = next;
        next.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
        next.setOnPreparedListener(mp -> {
            if (player != mp) return;
            prepared = true;
            mp.setLooping(true);
            if (allowed) mp.start();
        });
        next.setOnErrorListener((mp, what, extra) -> {
            Log.e("AircraftWarAudio", "BGM error " + what + "/" + extra);
            if (player == mp) release();
            return true;
        });
        try (AssetFileDescriptor descriptor = context.getResources().openRawResourceFd(rawResource)) {
            next.setDataSource(descriptor.getFileDescriptor(), descriptor.getStartOffset(), descriptor.getLength());
            next.prepareAsync();
        } catch (IOException | RuntimeException e) {
            Log.e("AircraftWarAudio", "Cannot prepare BGM", e);
            release();
        }
    }

    public void setAllowed(boolean value) {
        allowed = value;
        if (player == null || !prepared) return;
        if (value) player.start();
        else if (player.isPlaying()) player.pause();
    }

    public boolean isPlaying() { return player != null && prepared && player.isPlaying(); }
    public int getResource() { return resource; }

    public void release() {
        if (player != null) {
            player.setOnPreparedListener(null);
            player.setOnErrorListener(null);
            player.release();
            player = null;
        }
        prepared = false;
        resource = 0;
    }
}
