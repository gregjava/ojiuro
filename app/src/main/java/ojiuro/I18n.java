package ojiuro;

import java.util.Arrays;
import java.util.List;
import java.util.MissingResourceException;
import java.util.PropertyResourceBundle;
import java.util.ResourceBundle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Localisation helper. Loads messages.properties and fills {0}-style placeholders.
 */
public final class I18n {
    private static ResourceBundle bundle;
    private static ResourceBundle english;
    private static String currentLanguage = "en";

    // Make sure all supported languages are listed here so they appear in the UI dropdown
    private static final List<String> SUPPORTED_LANGS = Arrays.asList("en", "fr", "es", "ha", "ig", "yo", "esan");

    private I18n() {}

    static {
        loadBundle("en");
    }

    public static void setLanguage(String lang) {
        if (lang == null || !SUPPORTED_LANGS.contains(lang)) return;
        if (lang.equals(currentLanguage)) return;
        loadBundle(lang);
        currentLanguage = lang;
    }

    private static void loadBundle(String lang) {
        String baseName = "ojiuro.messages";
        String file = (lang.equals("en")) ? baseName : baseName + "_" + lang;

        try (java.io.InputStream in =
                 I18n.class.getResourceAsStream("/" + file.replace('.', '/') + ".properties")) {
            if (in == null) throw new java.io.FileNotFoundException(file + ".properties");
            bundle = new PropertyResourceBundle(
                new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
            if (lang.equals("en")) english = bundle;
        } catch (Exception e) {
            System.err.println("Could not load language bundle for: " + lang + " (" + e + ")");
            if (!lang.equals("en")) loadBundle("en");
        }
    }

    public static String t(String key, Object... args) {
        String pattern;
        try {
            pattern = bundle.getString(key);
            if (pattern == null || pattern.trim().isEmpty()) {
                System.err.println("EMPTY TRANSLATION for key: " + key + " in language: " + currentLanguage);
                return "!!!";
            }
        } catch (MissingResourceException e) {
            if (!currentLanguage.equals("en")) {
                System.err.println("MISSING KEY: " + key + " in language: " + currentLanguage);
                // Not ResourceBundle.getBundle: on a French computer that would fall back to French.
                if (english == null || !english.containsKey(key)) return "!" + key + "!";
                pattern = english.getString(key);
            } else {
                return "!" + key + "!";
            }
        }

        return fill(pattern, args);
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)\\}");

    /**
     * Fills {0}, {1}... and turns '' into '. MessageFormat is deliberately not used: a single
     * apostrophe (common in Esan, Igbo and Yoruba text) makes it print the placeholder literally.
     */
    static String fill(String pattern, Object... args) {
        String text = pattern.replace("''", "'");
        if (args == null || args.length == 0) return text;
        Matcher m = PLACEHOLDER.matcher(text);
        StringBuffer out = new StringBuffer();
        while (m.find()) {
            int i = Integer.parseInt(m.group(1));
            String value = i < args.length ? String.valueOf(args[i]) : m.group();
            m.appendReplacement(out, Matcher.quoteReplacement(value));
        }
        m.appendTail(out);
        return out.toString();
    }

    public static List<String> supportedLanguages() {
        return SUPPORTED_LANGS;
    }

    public static String currentLanguage() {
        return currentLanguage;
    }
}