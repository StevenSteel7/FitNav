package dev.fitnav.bridge;

public final class NavigationReadinessSmokeTest {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        check(NavigationReadiness.canStart(true, true, true, true),
                "Complete setup should enable Start");
        check(!NavigationReadiness.canStart(false, true, true, true),
                "Permissions alone cannot start without Maps navigation");
        check(!NavigationReadiness.canStart(true, false, true, true),
                "Notification access is required");
        check(!NavigationReadiness.canStart(true, true, false, true),
                "Notification permission is required");
        check(!NavigationReadiness.canStart(true, true, true, false),
                "Nearby devices permission is required");

        MapsNavigationState state = new MapsNavigationState();
        state.update("cached", "com.google.android.apps.maps", "navigation");
        check(!state.active(), "A disconnected listener cannot enable Start");
        state.connect();
        check(!state.active(), "A new listener session must discard old routes");
        state.update("other", "another.app", "navigation");
        state.update("traffic", "com.google.android.apps.maps", "status");
        check(!state.active(), "Other apps and Maps traffic alerts are not navigation");
        state.update("route1", "com.google.android.apps.maps", "navigation");
        state.update("route2", "com.google.android.apps.maps", "navigation");
        check(state.active(), "A current Maps navigation notification should enable Start");
        state.remove("route1");
        check(state.active(), "Removing another Maps notification must preserve a live route");
        state.update("route2", "com.google.android.apps.maps", "status");
        check(!state.active(), "An ended route must disable Start even if its notification remains");
        state.update("route3", "com.google.android.apps.maps", "navigation");
        state.disconnect();
        check(!state.active(), "Disconnecting the listener must disable Start");
        state.connect();
        check(!state.active(), "Reconnecting needs a fresh active-notification snapshot");
        System.out.println("Navigation readiness and live Maps notification state passed");
    }
}
