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

## Status
v1.4.0 (versionCode 6). Builds cleanly as a signed release APK.

## Signing key (important)
The key and its passwords are **not in this repo** (gitignored). They live in the Podcast-Hub project files at `podhaven/signing/` (`podhaven.jks` + `keystore.properties`).

How the build finds it: `app/build.gradle.kts` reads `keystore.properties` from the repo root; its `storeFile=podhaven.jks` points at the key in the same folder. So copy both files into the repo root before running `./build-apk.sh`.

If they're missing, `build-apk.sh` generates a new key. Android will then refuse to install that APK over the existing app (you'd have to uninstall and lose data), so always use the saved key. Bump `versionCode` in `app/build.gradle.kts` for each update.
