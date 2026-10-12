package dev.fitnav.bridge;

import java.util.HashSet;
import java.util.Set;

/** Only live navigation notifications in this listener session can enable Start. */
final class MapsNavigationState {
    private final Set<String> routes = new HashSet<>();
    private boolean connected;

    synchronized void connect() { routes.clear(); connected = true; }
    synchronized void disconnect() { routes.clear(); connected = false; }
    synchronized void update(String key, String app, String category) {
        if (!"com.google.android.apps.maps".equals(app)) return;
        if ("navigation".equals(category)) routes.add(key);
        else routes.remove(key);
    }
    synchronized void remove(String key) { routes.remove(key); }
    synchronized boolean active() { return connected && !routes.isEmpty(); }
}
