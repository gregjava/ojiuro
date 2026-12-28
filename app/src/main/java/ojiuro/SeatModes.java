package ojiuro;

import java.util.Arrays;
import java.util.List;

/** The player modes on offer: one letter per seat, P for a person and A for the AI. */
public final class SeatModes {
    private SeatModes() {}

    /** Choosing "1 player" means one person against the AI: there is no solo game. */
    public static List<String> forCount(int players) {
        switch (players) {
            case 1:  return Arrays.asList("PA");
            case 3:  return Arrays.asList("PAA", "APA", "AAP", "PPA", "PAP", "APP", "PPP");
            case 4:  return Arrays.asList("PAAA", "APAA", "AAPA", "AAAP", "PPAA", "PAPA", "PAAP",
                                          "APPA", "APAP", "AAPP", "PPPA", "PPAP", "PAPP", "APPP",
                                          "PPPP");
            default: return Arrays.asList("PA", "AP", "PP");
        }
    }

    public static String label(String seats) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < seats.length(); i++) {
            if (i > 0) s.append(' ').append(I18n.t("mode.vs")).append(' ');
            s.append(seats.charAt(i) == 'A' ? I18n.t("mode.ai") : I18n.t("player.n", i + 1));
        }
        if (seats.indexOf('A') < 0) s.append(" (").append(I18n.t("mode.allHuman")).append(')');
        return s.toString();
    }
}
