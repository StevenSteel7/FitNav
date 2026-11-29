> Historical investigation note. Follow README.md and docs/installation.md for the current build and setup.

# Google Maps compact navigation/PIP investigation

Date: 2026-11-25 (Asia/Kolkata)

## Target

- Package: `com.google.android.apps.maps`
- Version: `26.47.00.1022347503` (`versionCode 1068892333`)
- Base APK SHA-256: `d3b1223f81554e69b8ebfdb9aea3a60f39069a40f5bb3654a1ee8142d59a4a07`
- APK structure: 4,478 entries, including ten DEX files

This is a clean-room interoperability investigation of the user's installed APK and observable Android outputs. It does not copy Google code, icons, map data, fonts, or branding into FitNav.

## Confirmed behavior

1. `MapsActivity` explicitly declares `android:supportsPictureInPicture="true"`.
2. Its activity implementation enters PIP from `onUserLeaveHint()` when navigation and runtime gates permit it.
3. The requested PIP aspect ratio is `3:4` (width:height).
4. PIP mode changes are forwarded into Maps' internal navigation UI state.
5. The compact instruction card is componentized into:
   - maneuver image;
   - distance line;
   - primary and secondary cue text;
   - optional next-step instruction;
   - optional lane guidance.
6. Long cue text allows two lines and uses end ellipsis.
7. The card's colors and individual corner radii are selected at runtime. Drawing is clipped to a computed rounded path.
8. The main map surface and popup/overlay containers are structurally separate.

## Observable runtime contract

During an active route, the standard ongoing Android navigation notification exposes enough public data for a companion:

- category: `navigation`;
- title: current cue, for example `Head southwest`;
- subtext: arrival estimate, for example `Arrive 12:44 pm`;
- action: `Exit navigation`;
- template: `android.app.Notification$ProgressStyle`;
- progress maximum and tracker icon metadata.

The notification does not expose the rendered Google map pane.

Maps also contains a separate protobuf Wear OS bridge over Google Play Services' Wearable Data Layer. It accepts `/navigation_data_request`, `/navigation_start_request`, and related request paths, then sends `/navigation_route`, `/navigation_guidance`, and `/navigation_stopped` payloads to connected wearable node IDs. This is Maps' private app-to-counterpart data channel; it transmits navigation state, not its rendered PIP surface.

## Clean-room FitNav contract

FitNav's no-capture mode reproduces the observable instruction-card composition, not Google's implementation or map pixels:

- Cue and ETA come from the standard navigation notification.
- The phone app displays the same maneuver/instruction/ETA card it sends to the band.
- Bluetooth writes are coalesced to at most one state update every three seconds.
- The maneuver arrow is inferred from cue text and rendered as FitNav geometry.
- A code-bridge flag prevents stale experimental mirror frames from being reused.
- The band layout uses a teal instruction footer with a darker maneuver tile; it does not claim to contain Google map pixels.

## Remaining unknowns

- The exact internal PIP map camera/zoom policy is controlled by private Maps state and may change by version or experiment.
- The current notification does not provide a stable structured maneuver enum; FitNav presently infers it from localized cue text.
- There is no supported cross-app API for embedding the rendered Maps PIP surface in FitNav. Doing that exactly would require screen capture, modifying/instrumenting Maps, or a Google-provided API; screen capture was explicitly rejected for this build.

## Craft Anything evidence

The investigation ledger records the APK inventory, manifest PIP declaration, activity PIP callbacks and 3:4 ratio, navigation layouts, turn-card rendering behavior, FitNav's clean-room boundary, and Maps' Wear OS data paths under findings `fnd_6` through `fnd_10`.
