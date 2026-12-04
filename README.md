# Luni Mobile Media Center

Native Android (Kotlin + Jetpack Compose) media app with a terminal look.

- **Search** across YouTube (no API key), Google News and RSS feeds; tap a result to open it.
- **REXA tab**: your pocket assistant, powered by Groq (free key from console.groq.com, stored only on the phone).
- **IPTV**: loads the iptv-org index (`https://iptv-org.github.io/iptv/index.m3u`) by default, with preset
  playlists (USA, English, News, Sports, Movies, ...), your own saved playlists, category chips, favorites (★)
  and a ● record button on every channel.
- **Universal DVR**
  - YouTube / YouTube Music results: ↓ VIDEO, ↓ AUDIO, ● REC (live streams are recorded automatically).
  - IPTV / any stream: ● RECORD (HLS, raw MPEG-TS and internet radio). Stop any time; it keeps what it got.
  - GRAB tab: paste any link (YouTube, .m3u8, radio, direct file) to play, save or record it.
  - LIBRARY tab: progress, stop, play in-app, share, delete, retry.
  - Runs in a foreground service with a notification (STOP ALL), so it keeps going with the screen off.
  - Files are saved to `Downloads/Luni` (Android 10+).
- **SETTINGS**: YouTube download quality (360p / 720p / BEST HD merged on-device), max recording length,
  Wi-Fi only, cache and favorites reset.

## Limits
- Encrypted (AES-128 / DRM) and fMP4-segment HLS streams can't be recorded yet.
- YouTube extraction uses NewPipeExtractor; when YouTube changes things, bump the version in `app/build.gradle.kts`.
- Recordings are capped at 4 hours (Android limits long background data services).

Build: push to `main`; the GitHub Actions workflow builds the APK.
