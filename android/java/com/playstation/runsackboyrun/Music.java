package com.playstation.runsackboyrun;

import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import java.io.IOException;

/**
 * The one music track. It sounds only when it is loaded, the game wants it and the app is in front. Music of another
 * app stops for it, unless the player has turned the game's music off.
 */
final class Music {
    private static MediaPlayer player;
    private static boolean ready;
    private static boolean wanted;
    private static boolean background;
    private static float volume;

    private static final AudioAttributes GAME_MUSIC = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    private static final AudioFocusRequest FOCUS = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(GAME_MUSIC).setOnAudioFocusChangeListener(Music::focusChanged).build();
    private static boolean hasFocus;
    private static boolean focusLost; // a call, or another app that plays

    static synchronized boolean play(String name, boolean loop) {
        stop();
        RSBR app = RSBR.instance;
        int id = app.getResources().getIdentifier(name, "raw", app.getPackageName());
        if (id == 0) return false;
        MediaPlayer p = new MediaPlayer();
        try (AssetFileDescriptor f = app.getResources().openRawResourceFd(id)) {
            p.setAudioAttributes(GAME_MUSIC);
            p.setDataSource(f);
            p.setLooping(loop);
            p.setVolume(volume, volume);
            p.setOnPreparedListener(Music::prepared);
            p.prepareAsync();
        } catch (IOException | IllegalStateException e) {
            p.release();
            return false;
        }
        player = p;
        wanted = true;
        return true;
    }

    private static synchronized void prepared(MediaPlayer p) {
        if (p != player) return;
        ready = true;
        update();
    }

    private static synchronized void focusChanged(int change) {
        focusLost = change != AudioManager.AUDIOFOCUS_GAIN;
        update();
    }

    private static void update() {
        boolean audible = wanted && !background && volume > 0;
        if (audible != hasFocus) {
            AudioManager audio = RSBR.instance.getSystemService(AudioManager.class);
            if (!audible) audio.abandonAudioFocusRequest(FOCUS);
            // A refused request (during a call) leaves hasFocus false, so the next update asks again.
            hasFocus = audible && audio.requestAudioFocus(FOCUS) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            focusLost = audible && !hasFocus;
        }
        if (!ready) return;
        if (wanted && !background && !focusLost) player.start();
        else if (player.isPlaying()) player.pause();
    }

    static synchronized void stop() {
        if (player != null) player.release();
        player = null;
        ready = false;
    }

    static synchronized void want(boolean on) {
        wanted = on;
        update();
    }

    static synchronized void restart() {
        if (ready) player.seekTo(0);
        want(true);
    }

    static synchronized void setBackground(boolean on) {
        background = on;
        update();
    }

    static synchronized void setVolume(float v) {
        boolean switched = v > 0 != volume > 0;
        volume = v;
        if (player != null) player.setVolume(v, v);
        if (switched) update();
    }

    private Music() {
    }
}
