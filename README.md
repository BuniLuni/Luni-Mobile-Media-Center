# Luni VR (Quest 3S media app)

Live TV (M3U/HLS), your own video/music files, favorites and continue-watching, in a wide VR-friendly UI.

## Get the APK
1. Create a GitHub repo, push this folder to `main`.
2. Actions tab > "Build Quest APK" > download the `LuniVR-apk` artifact.

## Install on Quest 3S
1. Turn on Developer Mode (Meta Horizon phone app > Devices > Developer mode).
2. Sideload with SideQuest, or: `adb install app-debug.apk`
3. In the headset: App Library > filter "Unknown Sources" > Luni VR.

## Tabs
- **Home**: clock + greeting, weather (default Pueblo, change in Settings), NPR headlines, shelves.
- **Live TV**: search, categories, favorites, Record button in the player (HLS and raw streams).
- **YouTube**: built-in browser for YouTube and YouTube Music.
- **Library**: recordings, direct-link downloads, and files you add from the headset.
- Recordings are saved as .ts in the app's Recordings folder (unencrypted streams only).
