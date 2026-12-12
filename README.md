# RallyRun — Android prototype

Map-first driving companion. Source namespace `com.krabz.rallyrun`, Android 6/API 23+.
Version 0.3 installs as **RallyRun Preview**, app ID `com.krabz.rallyrun.preview`,
alongside the original prototype without removing it or its data.

## Install
Open **Actions → Build Android APK → latest successful run → Artifacts** while
signed into GitHub. Download and extract `RallyRun-debug-…`, then install
`app-debug.apk` on Android. Grant installation permission only to a trusted file
manager and disable it afterward. No paid developer account is needed.

This is a DEBUG build, not a production release. The repository's
`ANDROID_DEBUG_KEYSTORE_BASE64` Actions secret supplies a consistent test signing
identity for preview builds. Never commit or publish that key. If building a fork,
configure your own key; otherwise clean CI runners may sign incompatible updates.

## What works in this milestone
- Full-screen MapLibre map with charcoal floating panels, lime controls, purple
  routes, pan/zoom and visible map attribution.
- Explicit address/place search using Android's Geocoder (device availability varies).
- Requests location permission on first launch. Your current location is the
  default route start; no separate start-selection step is needed. Permission
  refusal is respected on later launches. Manual start is available in Settings.
- Search or long-press to choose a destination, then Preview route.
- One-shot road-route preview with distance and estimated travel time.
- Foreground GPS location with opt-in follow mode; stop tracking in the background.
- Metric/imperial display preference, locally saved trip notes, Android share sheet.
- Full-screen, scrollable settings, with separate sections instead of nested alerts.
- Dark/light/system appearance, recoloured night map, five accent and route colours,
  and three built-in UI font families. Preferences persist; appearance changes do
  not restart the activity or discard the currently loaded route. Map label fonts
  stay defined by the map style.
- Route replay after a successful preview: play/pause, seek, 1×/5×/20× virtual playback,
  moving simulated marker, and left/right geometry cues. Optional replay-only speech
  uses the device's installed TTS engine (availability/network use vary by engine).
  Replay closes when the app is backgrounded and does not create GPS trip recordings.

**Not yet implemented:** live turn-by-turn navigation, live corner callouts, rerouting,
offline regions, background tracking, accounts/private crews, cloud sync or track
timing. Route preview is not live navigation and must not be treated as such.
Set routes while parked. Map geometry is not evidence of a safe cornering speed.
Replay cues use heading changes over fixed-distance samples, not a road survey.
They can include junctions, miss bends or merge adjacent bends; they do not classify
safe speed, visibility, road width, traction, corner severity or traffic conditions.
Virtual replay speed is arbitrary, not suggested driving speed. This milestone
lets us inspect and test geometry before implementing any live guidance.

## Quick test checklist
1. Install over the previous **RallyRun Preview**, retaining its local preferences/notes.
2. Open Settings while the search keyboard is visible: keyboard should close.
3. Try light/dark/system, accent colour, route colour, and each font; return to map.
4. Preview a short route, open Settings, change appearance: route should remain.
5. Tap Replay route; play, pause, seek, and change playback multiplier, then close.
6. Optionally enable replay speech in Settings; availability depends on installed TTS.
7. Background during replay: playback/audio should stop. No live navigation is provided.

## Network and privacy
Internet is currently required. Map style/tiles use OpenFreeMap
(`https://tiles.openfreemap.org/styles/liberty`, OpenStreetMap-derived data).
Explicit route requests send start/destination coordinates to the public OSRM
demo (`https://router.project-osrm.org`). These are development services, with
no availability or production-capacity guarantee. No automatic route polling,
tile prefetching or offline bulk downloads are performed. Search terms are
passed to the device's Android geocoding provider; that provider varies by device.
Location tracking runs only while this screen is in the foreground, after
permission is granted. Approximate location is supported but may affect routing.
Location is kept in memory; only a trip note explicitly saved by the user is
stored locally. Sharing opens the system share sheet and requires user action.
No analytics, accounts, model API calls or embedded API credentials.

Before public release: review current provider terms/attribution, use an
appropriate production routing/search service or self-host, test older devices,
add instrumentation tests and validate guidance on closed-course/replay data.

## Build
Open this folder in Android Studio and use its bundled/configured JDK 17+ compatible
with Gradle 8.11.1. CI installs Gradle 8.11.1 explicitly. There is no checked-in
Gradle wrapper yet; use installed Gradle 8.11.1 or generate a wrapper using
`gradle wrapper --gradle-version 8.11.1`. Build with `gradle :app:assembleDebug`.
