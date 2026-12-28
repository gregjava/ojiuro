package ojiuro.mobile;

import android.app.Application;
import android.os.Build;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.util.Date;

import ojiuro.I18n;
import ojiuro.StoragePaths;
import ojiuro.UserPrefs;
import ojiuro.Version;

/** Runs before any screen: points the game's file storage at the app's private folder. */
public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        System.setProperty("user.home", getFilesDir().getAbsolutePath());   // before StoragePaths loads
        logCrashes();
        Sounds.load(this);
        I18n.setLanguage(UserPrefs.get("lang", "en"));
    }

    static java.io.File crashLog() {
        return StoragePaths.getFile("crash.log");
    }

    /** Keeps a note of a crash on this phone only; it goes nowhere unless the player sends it. */
    private void logCrashes() {
        final Thread.UncaughtExceptionHandler usual = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try (PrintWriter out = new PrintWriter(new FileWriter(crashLog(), crashLog().length() < 200_000))) {
                out.println("==== " + new Date() + " | Android " + Build.VERSION.RELEASE + " | " + Build.MODEL
                        + " | Ojiuro " + Version.APP);
                error.printStackTrace(out);
            } catch (Exception ignored) {
                // the log must never stop the system dealing with the crash
            }
            if (usual != null) usual.uncaughtException(thread, error);
        });
    }
}
