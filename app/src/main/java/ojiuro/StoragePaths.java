/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package ojiuro;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * Centralized location for all persistent data files.
 * Writes to %USERPROFILE%\.ojiuro\ so the app works from
 * C:\Program Files\ without permission errors.
 *
 * @author GregJava
 * @version 1.0.0
 */
public final class StoragePaths {
    
    private static final String APP_DIR_NAME = ".ojiuro";
    private static final File APP_DIR = initAppDir();
    
    private StoragePaths() {}
    
    private static File initAppDir() {
        File home = new File(System.getProperty("user.home"));
        File dir = new File(home, APP_DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            System.err.println("Could not create directory: " + dir.getAbsolutePath());
            // Fall back to the working directory
            return new File(".");
        }
        return dir;
    }
    
    public static File getAppDir() { return APP_DIR; }
    
    /** Full path for a file inside the app's user-data directory. */
    public static String forFile(String filename) {
        return new File(APP_DIR, filename).getAbsolutePath();
    }
    
    public static File getFile(String filename) {
        return new File(APP_DIR, filename);
    }
    
    /**
     * One-time migration: if old files exist in the current working directory
     * (i.e., alongside the JAR), copy them into the user-data directory so
     * existing saves and stats are preserved.
     */
    public static void migrateLegacyFiles() {
        String[] legacyFiles = {
            "ojiuro_stats.properties",
            "ojiuro_profile.dat",
            "ojiuro_autosave.dat",
            "isse_game_state.properties"
        };
        for (String name : legacyFiles) {
            File legacy = new File(name);
            if (!legacy.exists()) continue;
            
            File target = getFile(name);
            if (target.exists()) continue;  // Don't overwrite newer files
            
            try {
                Path src = legacy.toPath();
                Path dst = target.toPath();
                Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
                System.out.println("Migrated legacy file: " + name + " -> " + target.getAbsolutePath());
            } catch (IOException e) {
                System.err.println("Failed to migrate " + name + ": " + e.getMessage());
            }
        }
    }
}