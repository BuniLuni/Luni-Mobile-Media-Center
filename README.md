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

## Dashboard, shorts, themes
- **HOME dashboard** with customizable widgets (✎ EDIT to turn on/off and reorder): weather (default Pueblo, CO),
  news of the day, reminders, recordings, quick launch, favorite channels, scratchpad, clock and recommended videos.
- **Weather** from Open-Meteo (no key). Change the city, use GPS, or switch °F/°C in SETTINGS.
- **NEWS** tab: Top, Local (follows your weather city), U.S., World, Business, Tech, Science, Health, Sports,
  Entertainment, BBC, NPR, The Verge, Ars Technica, Hacker News, plus search.
- **Reminders**: timed daily notifications (two late-night nudges by default) and a late-night banner on the dashboard.
- **SHORTS**: full-screen vertical feed, swipe up/down, tap to pause. No likes or comments. ↓ saves a clip.
- **Players** now scale to the screen and have a fullscreen button; rotating the phone goes fullscreen too.
- **Themes** in SETTINGS: Terminal, Amber, Cyber, Ocean, Rose, OLED, Paper (light).

## More media + styles
- **Interface style** in SETTINGS: TERMINAL (monospace, sharp) or MODERN (rounded, clean font, bottom nav bar). 10 color themes.
- **PODCASTS**: search the iTunes directory, browse episodes, play or download them.
- **RADIO**: thousands of live stations by genre or name (radio-browser.info). Play, save or record.
- **SAVED**: watch/listen later, recently played, and open any audio/video file from the phone.
- **Player extras**: save, playback speed, sleep timer (15/30/60 min), fullscreen.

## Radio player + home screen widgets
- **RADIO** has its own player: now-playing card with the current song (when the station sends it), animated
  equalizer, pause/stop, record, save and sleep timer. It plays in the background with lock-screen controls and
  a mini player bar on every tab.
- **Home screen widgets** (long-press home screen -> Widgets -> Luni): Weather (greeting + forecast),
  Radio controller, and Quick launch. They follow your color theme.
- **More dashboard widgets** (turn on with EDIT): Radio, Sun & Moon, Time progress, To-do list, Water tracker.

## Limits
- Encrypted (AES-128 / DRM) and fMP4-segment HLS streams can't be recorded yet.
- YouTube extraction uses NewPipeExtractor; when YouTube changes things, bump the version in `app/build.gradle.kts`.
- Recordings are capped at 4 hours (Android limits long background data services).

Build: push to `main`; the GitHub Actions workflow builds the APK.

## YouTube music in the radio player + custom app icon
- **MUSIC** results now play in the same background audio player as the radio (lock-screen controls, mini bar on every
  tab, sleep timer, seek bar, ⏪10 / 10⏩, ↓ AUDIO, save). Any YouTube video also has a **🎧 AUDIO ONLY** button in the
  video player that hands it over to that audio player.
- **SETTINGS → APP ICON**: pick any image and it's added to your home screen as an icon that opens the app (Android
  can't change the real launcher icon of an installed app). Pick again to update it, RESET to go back to the default.
