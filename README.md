# RallyRun — Android prototype

Map-first driving companion. Package `com.krabz.rallyrun`, Android 6/API 23+.

## Install
Open **Actions → Build Android APK → latest successful run → Artifacts** while
signed into GitHub. Download and extract `RallyRun-debug-…`, then install
`app-debug.apk` on Android. Grant installation permission only to a trusted file
manager and disable it afterward. No paid developer account is needed.

This is a DEBUG build, not a signed production release. Without the optional
`ANDROID_DEBUG_KEYSTORE_BASE64` Actions secret, each clean runner may generate a
different signing key; Android then refuses an in-place update. Do not uninstall
an older build without first accepting that its local data would be lost. Set a
consistent test signing key before relying on persistent data. Never commit a key.

## What works in this milestone
- Full-screen MapLibre map, pan/zoom and visible map attribution.
- Explicit address/place search using Android's Geocoder (device availability varies).
- Long-press destination; set a start by locating yourself or choosing map centre.
- One-shot road-route preview with distance and estimated travel time.
- Foreground GPS location with opt-in follow mode; stop tracking in the background.
- Metric/imperial display preference, locally saved trip notes, Android share sheet.

**Not yet implemented:** turn-by-turn navigation, corner callouts, rerouting,
offline regions, background tracking, accounts/private crews, cloud sync or track
timing. Route preview is not live navigation and must not be treated as such.
Set routes while parked. Map geometry is not evidence of a safe cornering speed.

## Network and privacy
Internet is currently required. Map style/tiles use OpenFreeMap
(`https://tiles.openfreemap.org/styles/liberty`, OpenStreetMap-derived data).
Explicit route requests send start/destination coordinates to the public OSRM
demo (`https://router.project-osrm.org`). These are development services, with
no availability or production-capacity guarantee. No automatic route polling,
tile prefetching or offline bulk downloads are performed. Search terms are
passed to the device's Android geocoding provider; that provider varies by device.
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
