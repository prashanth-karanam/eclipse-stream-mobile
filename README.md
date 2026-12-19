# Eclipse Stream Mobile (Android)

Native Kotlin + Jetpack Compose Android app for **Eclipse Stream** (`prashanth-karanam/eclipse-stream`).

## Features
- **Standalone Mobile Streaming & Reading**: Queries TMDB (with dual-base fallback), AniList GraphQL, MangaDex, Atsumaru, and MangaPill directly on-device—no PC required.
- **Categories & India Regional Filter**: Discover, Movies, Series, Anime, Manga, Manhwa, Asian Drama, and India (with 10 regional languages).
- **Popup-Blocking Video Player**: In-app `WebView` with all 11 embed mirrors (`VidLink`, `VidFast`, `VidRock`, `Filmu`, `Catflix`, `Cinemaos`, `Mapple`, `Viduki`, `VidSrc ME`, `Official Trailer`), live source health probing, ad/popunder navigation blocking, and true landscape fullscreen playback.
- **Manga & Manhwa Reader**: Vertical webtoon scroll strip and horizontal single-page pager, Referer-aware image loading, chapter selector, and **offline chapter downloads** stored in app-private storage.
- **Library Tracker & Optional LAN Sync**: Watchlist statuses, progress steppers, 1–10 ratings, notes, daily streak stats, and optional two-way sync + leaderboard with your Windows `host.ps1` server over Wi-Fi.

## Build & Install

```powershell
cd eclipse-stream-mobile
.\gradlew.bat testDebugUnitTest assembleDebug
```

Debug APK output:
`app/build/outputs/apk/debug/app-debug.apk`

To install onto a USB-connected Android phone with USB Debugging enabled:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
