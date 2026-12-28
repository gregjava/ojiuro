package ojiuro.mobile;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.SoundPool;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import ojiuro.UserPrefs;

/**
 * The game's sounds, in app/src/main/res/raw. SoundPool plays the short effects.
 * victory.mp3 is over SoundPool's size limit (it would be cut off), so MediaPlayer plays it.
 */
final class Sounds {
    private static final Map<String, Integer> loaded = new HashMap<>();
    private static final Set<Integer> ready = new HashSet<>();
    private static int waiting;          // asked for before it had finished loading
    private static SoundPool pool;
    private static Context app;
    private static MediaPlayer fanfare;

    private Sounds() {}

    static void load(Context context) {
        app = context.getApplicationContext();
        pool = new SoundPool.Builder().setMaxStreams(16)
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .build();
        pool.setOnLoadCompleteListener((p, id, status) -> {
            if (status != 0) return;
            ready.add(id);
            if (id == waiting) {
                waiting = 0;
                p.play(id, volume() / 100f, volume() / 100f, 1, 0, 1f);
            }
        });
        for (String name : new String[] {"pickup", "drop", "capture", "error", "roundend"}) {
            int sound = raw(name);
            if (sound != 0) loaded.put(name, pool.load(app, sound, 1));
        }
    }

    /** Finds res/raw/name by its name, so this file does not depend on the project's R class. */
    private static int raw(String name) {
        return app.getResources().getIdentifier(name, "raw", app.getPackageName());
    }

    /** 0 to 100; starts at 80, like the desktop slider. */
    static int volume() {
        try {
            return Math.max(0, Math.min(100, Integer.parseInt(UserPrefs.get("mobile.volume", "80"))));
        } catch (NumberFormatException e) {
            return 80;
        }
    }

    static void setVolume(int percent) {
        UserPrefs.set("mobile.volume", String.valueOf(percent));
    }

    /** Lets the player hear a level while choosing it. */
    static void sample(int percent) {
        Integer id = loaded.get("drop");
        if (id != null) pool.play(id, percent / 100f, percent / 100f, 1, 0, 1f);
    }

    static void play(String name) {
        if (app == null || !UserPrefs.getBoolean("sound", true)) return;
        if ("victory".equals(name)) {
            playVictory();
            return;
        }
        Integer id = loaded.get(name);
        if (id == null) return;
        if (ready.contains(id)) pool.play(id, volume() / 100f, volume() / 100f, 1, 0, 1f);
        else waiting = id;
    }

    private static void playVictory() {
        stop();
        int music = raw("victory");
        if (music == 0) return;
        fanfare = MediaPlayer.create(app, music);
        if (fanfare == null) return;
        float level = volume() / 100f * (Commentary.voiceOn() ? 0.3f : 1f);   // leave room for the voice
        fanfare.setVolume(level, level);
        fanfare.setOnCompletionListener(p -> stop());
        fanfare.start();
    }

    /** Cuts off the victory music. */
    static void stop() {
        if (fanfare != null) fanfare.release();
        fanfare = null;
    }
}
