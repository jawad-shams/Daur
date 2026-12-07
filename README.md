# Daur

A precise outdoor running app for Android (built for the Tecno Spark 8 Pro, Android 11).

## Install

Every push to `main` builds the app on GitHub Actions. On your phone, open the
**Releases** page of this repo, download `Daur.apk` from **Daur (latest build)** and open it.
Allow "Install unknown apps" for your browser or Files app when Android asks. New builds
install over the old one and keep your runs.

## What it does

- Distance from GPS, cleaned up: weak fixes (worse than 25 m) are ignored, a Kalman filter
  removes zig-zag, standing still adds nothing, and impossible jumps are thrown away.
- When GPS is weak (under bridges, between tall buildings), distance comes from your steps ×
  your step length. Step length is learned from stretches with good GPS.
- Steps from the phone's step counter, with an accelerometer step detector as backup.
- Auto-pause at signals, live pace (last 15 s), average pace, cadence, km splits, voice updates.
- Full-screen map (OpenStreetMap via OpenFreeMap): online across Pakistan, plus downloads for
  offline use (country overview and full street detail for cities or the area around you).
- Keeps tracking with the screen off (foreground service). Full brightness, the power button
  only turns the screen off and the run shows over the lock screen.
- Survives HiOS closing the app: the run is saved every 10 s and picked up again.
- Backup: Android's automatic backup to your Google account, plus a backup file you can save
  to Google Drive and restore on a new phone. GPX export.

## Build

Kotlin, Jetpack Compose, MapLibre Android 11. `./gradlew assembleDebug` with JDK 17.

Map data © OpenStreetMap contributors. Tiles by OpenFreeMap, © OpenMapTiles.
Archivo typeface: SIL Open Font License (`app/src/main/assets/archivo-OFL.txt`).
