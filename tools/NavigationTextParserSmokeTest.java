package dev.fitnav.bridge;

import java.util.Collections;

/** Run with tools/check-parser.sh; deliberately has no Android or test-library dependency. */
public final class NavigationTextParserSmokeTest {
    public static void main(String[] args) {
        expect(
                NavigationTextParser.parse("200 m", "Turn left onto Market Road", null, null,
                        Collections.emptyList()),
                "200 m", "Turn left onto Market Road", "turn left onto market road");
        expect(
                NavigationTextParser.parse("In 0.5 mi", "Keep right at the fork", null, null,
                        Collections.emptyList()),
                "In 0.5 mi", "Keep right at the fork", "keep right at the fork");
        expect(
                NavigationTextParser.parse("Continue straight", "3 km", null, null,
                        Collections.emptyList()),
                "3 km", "Continue straight", "continue straight");
        expect(
                NavigationTextParser.parse("1.1 km · Turn left onto Lake Road",
                        "7 km remaining", null, "Arrive 12:25 pm", Collections.emptyList()),
                "1.1 km", "Turn left onto Lake Road", "turn left onto lake road");
        expect(
                NavigationTextParser.parse("In 300 m keep right", null, null, null,
                        Collections.emptyList()),
                "In 300 m", "keep right", "keep right");
        expect(
                NavigationTextParser.parse("1.1 km", null, null, "Arrive 12:25 pm",
                        Collections.emptyList()),
                "1.1 km", "Follow the map for directions", "");
        NavigationTextParser.Presentation near = NavigationTextParser.parse(
                "120 m · Turn left onto Lake Road", "4 km", null, null, Collections.emptyList());
        int meters = NavigationTextParser.cornerDistanceMeters(near);
        if (meters != 120
                || MapUpdateRate.intervalMillis(5, true, true, meters, 1000, 2000) != 1000
                || MapUpdateRate.intervalMillis(5, false, true, meters, 1000, 2000) != 5000
                || MapUpdateRate.intervalMillis(3, true, true, meters, 1000, 60_000) != 3000
                || MapUpdateRate.intervalMillis(5, true, false, meters, 1000, 2000) != 5000
                || MapUpdateRate.meters("In 400 ft") != 122
                || MapUpdateRate.meters("0,1 km") != 100
                || NavigationTextParser.cornerDistanceMeters(
                    NavigationTextParser.parse("100 m", "Continue straight", null, null,
                            Collections.emptyList())) != -1) {
            throw new AssertionError("Unexpected next-turn distance or map update interval");
        }
        System.out.println("NavigationTextParser smoke tests passed");
    }

    private static void expect(NavigationTextParser.Presentation actual,
                               String title, String text, String maneuverKey) {
        if (!title.equals(actual.title) || !text.equals(actual.text)
                || !maneuverKey.equals(actual.maneuverKey)) {
            throw new AssertionError("Expected [" + title + ", " + text + ", " + maneuverKey
                    + "] but got [" + actual.title + ", " + actual.text + ", "
                    + actual.maneuverKey + "]");
        }
    }
}

