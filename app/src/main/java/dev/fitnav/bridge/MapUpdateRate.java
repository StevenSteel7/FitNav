package dev.fitnav.bridge;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MapUpdateRate {
    static final String PREF_SECONDS = "map_update_seconds";
    static final String PREF_FAST_NEAR_TURN = "map_fast_near_turn";
    static final String PREF_TURN_METERS = "map_turn_meters";
    static final String PREF_TURN_UPDATED = "map_turn_updated";
    static final int DEFAULT_SECONDS = 3;
    private static final int NEAR_TURN_METERS = 150;
    private static final long TURN_FRESH_MS = 45_000;
    private static final Pattern DISTANCE = Pattern.compile(
            "(?iu)^(?:in\\s+)?(\\d+[\\d.,]*|[½¼¾])\\s*(km|mi|ft|yd|yards?|meters?|metres?|m)[.!]?$");

    private MapUpdateRate() {}

    static int normalSeconds(int preference) {
        return preference == 5 ? 5 : DEFAULT_SECONDS;
    }

    static long intervalMillis(int preference, boolean fastNearTurn, boolean routeActive,
                               int turnMeters, long updatedAt, long now) {
        if (fastNearTurn && routeActive && turnMeters >= 0 && turnMeters <= NEAR_TURN_METERS
                && updatedAt >= 0 && updatedAt <= now && now - updatedAt <= TURN_FRESH_MS) {
            return 1000;
        }
        return normalSeconds(preference) * 1000L;
    }

    static int meters(String distance) {
        if (distance == null) return -1;
        Matcher match = DISTANCE.matcher(distance.trim());
        if (!match.matches()) return -1;
        String amount = match.group(1);
        double number;
        switch (amount) {
            case "½": number = 0.5; break;
            case "¼": number = 0.25; break;
            case "¾": number = 0.75; break;
            default:
                try {
                    if (amount.matches("[1-9]\\d{0,2}(?:,\\d{3})+")) {
                        amount = amount.replace(",", "");
                    } else if (amount.contains(".") && amount.contains(",")) {
                        boolean decimalComma = amount.lastIndexOf(',') > amount.lastIndexOf('.');
                        amount = decimalComma ? amount.replace(".", "").replace(',', '.')
                                : amount.replace(",", "");
                    } else {
                        amount = amount.replace(',', '.');
                    }
                    number = Double.parseDouble(amount);
                } catch (NumberFormatException invalid) {
                    return -1;
                }
        }
        String unit = match.group(2).toLowerCase(Locale.ROOT);
        if (unit.equals("km")) number *= 1000;
        else if (unit.equals("mi")) number *= 1609.344;
        else if (unit.equals("ft")) number *= 0.3048;
        else if (unit.startsWith("y")) number *= 0.9144;
        if (!Double.isFinite(number) || number > Integer.MAX_VALUE) return -1;
        return (int) Math.round(number);
    }
}
