package ojiuro;

import java.io.*;
import java.util.Properties;

/** Tiny persistent key/value store for user preferences (palette, language, puzzle progress). */
public final class UserPrefs {
    private static final Properties PROPS = new Properties();
    private static boolean loaded = false;

    private UserPrefs() {}

    private static File file() { return StoragePaths.getFile("ojiuro_prefs.properties"); }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        File f = file();
        if (!f.exists()) return;
        try (InputStream in = new FileInputStream(f)) { PROPS.load(in); }
        catch (IOException e) { System.err.println("Could not read preferences: " + e.getMessage()); }
    }

    public static synchronized String get(String key, String def) {
        load();
        return PROPS.getProperty(key, def);
    }

    public static synchronized void set(String key, String value) {
        load();
        PROPS.setProperty(key, value);
        try (OutputStream out = new FileOutputStream(file())) { PROPS.store(out, "Ojiuro preferences"); }
        catch (IOException e) { System.err.println("Could not save preferences: " + e.getMessage()); }
    }

    public static boolean getBoolean(String key, boolean def) {
        return Boolean.parseBoolean(get(key, String.valueOf(def)));
    }

    public static void setBoolean(String key, boolean value) { set(key, String.valueOf(value)); }
}
