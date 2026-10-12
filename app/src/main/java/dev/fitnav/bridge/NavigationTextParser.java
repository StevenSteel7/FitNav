package dev.fitnav.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Pure text logic kept separate so captured payloads can be replayed in tests. */
final class NavigationTextParser {
    private static final String DISTANCE =
            "(?:in\\s+)?(?:\\d+[\\d.,]*|½|¼|¾)\\s*(?:km|mi|ft|yd|yards?|meters?|metres?|m)";
    private static final Pattern DISTANCE_ONLY = Pattern.compile(
            "(?iu)^" + DISTANCE + "[.!]?$");
    private static final Pattern COMBINED = Pattern.compile(
            "(?iu)^(" + DISTANCE + ")\\s*[,·•:–—-]\\s*(\\S.*)$");
    private static final Pattern IN_DISTANCE = Pattern.compile(
            "(?iu)^(in\\s+" + DISTANCE + ")\\s+(\\S.*)$");
    private static final Pattern CORNER = Pattern.compile(
            "(?iu)^(?:turn|keep|take|merge|exit|bear|make|slight|at the roundabout)\\b");
    private static final Pattern MANEUVER = Pattern.compile(
            "(?iu)^(?:turn|keep|continue|head|take|merge|exit|stay|bear|make|at|arrive|slight)\\b");

    static Presentation parse(String title, String text, String bigText, String subText,
                              List<String> textLines) {
        List<String> candidates = new ArrayList<>();
        add(candidates, title);
        add(candidates, text);
        add(candidates, bigText);
        add(candidates, subText);
        if (textLines != null) {
            for (String line : textLines) add(candidates, line);
        }

        String distance = firstMatching(candidates, DISTANCE_ONLY);
        String combinedInstruction = null;
        for (String candidate : candidates) {
            java.util.regex.Matcher match = COMBINED.matcher(candidate);
            if (!match.matches()) match = IN_DISTANCE.matcher(candidate);
            if (match.matches()) {
                combinedInstruction = match.group(2).trim();
                if (MANEUVER.matcher(combinedInstruction).find()) {
                    distance = match.group(1).trim();
                    break;
                }
                if (distance == null) distance = match.group(1).trim();
            }
        }

        List<String> instructions = new ArrayList<>();
        add(instructions, combinedInstruction);
        add(instructions, text);
        add(instructions, bigText);
        add(instructions, title);
        if (textLines != null) for (String line : textLines) add(instructions, line);
        String instruction = null;
        for (String candidate : instructions) {
            if (MANEUVER.matcher(candidate).find()) {
                instruction = candidate;
                break;
            }
        }
        if (instruction == null) {
            for (String candidate : instructions) {
                if (!DISTANCE_ONLY.matcher(candidate).matches()
                        && !COMBINED.matcher(candidate).matches()
                        && !IN_DISTANCE.matcher(candidate).matches()) {
                    instruction = candidate;
                    break;
                }
            }
        }

        String displayTitle = distance != null ? distance
                : instruction != null ? instruction : "Google Maps";
        String displayText = instruction == null ? "Follow the map for directions"
                : distance == null ? secondary(candidates, instruction) : instruction;
        if (displayText == null || displayText.equalsIgnoreCase(displayTitle)) {
            displayText = "Google Maps navigation";
        }
        String maneuverKey = instruction == null ? "" : instruction.toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .replaceAll("[.!]+$", "")
                .trim();
        return new Presentation(displayTitle, displayText, maneuverKey, distance, instruction);
    }

    static int cornerDistanceMeters(Presentation presentation) {
        if (presentation.instruction == null || !CORNER.matcher(presentation.instruction).find()) {
            return -1;
        }
        return MapUpdateRate.meters(presentation.distance);
    }

    private static String firstMatching(List<String> values, Pattern pattern) {
        for (String value : values) {
            if (pattern.matcher(value).matches()) return value.trim();
        }
        return null;
    }

    private static String secondary(List<String> values, String primary) {
        for (String value : values) {
            if (!value.equalsIgnoreCase(primary) && !DISTANCE_ONLY.matcher(value).matches()) {
                return value;
            }
        }
        return null;
    }

    private static void add(List<String> values, String value) {
        String clean = clean(value);
        if (clean != null && !containsIgnoreCase(values, clean)) values.add(clean);
    }

    private static boolean containsIgnoreCase(List<String> values, String candidate) {
        for (String value : values) if (value.equalsIgnoreCase(candidate)) return true;
        return false;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String clean = value.replace('\n', ' ').replaceAll("\\s+", " ").trim();
        return clean.isEmpty() ? null : clean;
    }

    static final class Presentation {
        final String title;
        final String text;
        final String maneuverKey;

        final String distance;
        final String instruction;

        Presentation(String title, String text, String maneuverKey, String distance,
                     String instruction) {
            this.title = title;
            this.text = text;
            this.maneuverKey = maneuverKey;
            this.distance = distance;
            this.instruction = instruction;
        }
    }
}

