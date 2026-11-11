package dev.fitnav.bridge;

/** Readiness excludes screen-capture consent, which Android asks for on each start. */
final class NavigationReadiness {
    private NavigationReadiness() {}

    static boolean canStart(boolean navigation, boolean notificationAccess,
                            boolean notifications, boolean bluetooth) {
        // Optional touch lock never blocks screen sharing, even if its access was declined.
        return navigation && notificationAccess && notifications && bluetooth;
    }
}
