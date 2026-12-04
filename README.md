# Podhaven

A native Android podcast app (Kotlin, Jetpack Compose, Media3, Room, WorkManager). Dark "carbon" theme by default.

## Features
- **Find shows:** Apple Podcasts search and top charts (no account), or paste any RSS link (Patreon/private feeds work).
- **Offline mode:** turns on by itself in aeroplane mode or when the connection drops (also a manual switch). Library, queue and downloads keep working; undownloaded episodes are greyed out.
- **Downloads:** per-episode download with resume, favourite (★) shows auto-download new episodes.
- **Smart storage:** delete played downloads, keep latest N per show (per-show override), storage cap (oldest played go first), auto-downloads on Wi-Fi only.
- **Resume safety:** position saved every 5 s and on pause; marked played at 95%.
- **Player:** mini player + full player, big play/pause, drag-to-seek, custom skip back/forward, per-show speed, skip silence, volume boost, sleep timer (minutes or end of episode, with fade-out).
- **Queue:** Play next / Add to queue, drag to reorder, swipe to remove, auto-continue.
- **System:** lock screen and notification controls, Bluetooth/headset buttons (resumes last episode), Android Auto browsing, home-screen widget.
- **OPML:** import from your old app, export as backup.

## Build
`./build-apk.sh` (Linux, Java 17+, needs dl.google.com). Output: `Podhaven.apk`.
The script creates a self-signed key `podhaven.jks` + `keystore.properties`; keep both, as updates must use the same key.

## Code map
- `data/` Room DB, Apple directory (`PodcastDirectory` interface, ready for Podcast Index), RSS + OPML parsing, settings.
- `playback/` `PlaybackService` (MediaLibraryService: notification, Auto, resume, sleep, boost), `PlayerConnection` (UI controller).
- `download/` WorkManager download + refresh workers, storage rules.
- `offline/` connectivity + aeroplane mode monitor.
- `ui/` Compose screens and components; `widget/` home-screen widget.

## Status (2026-12-03)
Source complete but **not yet compiled**: the first cloud workspace couldn't reach dl.google.com. Expect a round of small compile fixes on the first build. Spots most likely to need a tweak: Media3 `CommandButton`/`setCustomLayout` (deprecated APIs), Room join queries into `EpisodeWithPodcast`, Reorderable `draggableHandle` scope, and library versions in `gradle/libs.versions.toml`.

## Signing key (important)
The key used for Podhaven.apk is kept in `podhaven/signing/` (podhaven.jks + keystore.properties).
Copy both into this folder before running `./build-apk.sh`, otherwise a new key is made and
Android will refuse to install the update over the existing app (you'd have to uninstall and lose data).

## Releasing an update (self-update)
1. Bump versionCode/versionName in app/build.gradle.kts and build with the saved key.
2. In github.com/splinteredapex/podhaven-releases (public), replace Podhaven.apk and bump update.json
   (versionCode, versionName, notes). The app checks raw.githubusercontent.com/.../main/update.json daily.
