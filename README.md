# LootStream

Personal media streaming hub for Android, Linux, Windows hosts.

## Features

- **LootStream Linux Desktop App (`linux-host/`)**: Standalone native Linux desktop application (GTK3 + WebKit2GTK / native Tkinter fallback) where you can browse and play **Movies**, **TV Shows**, and **Music**, view QR / 6-digit Easy Login, and stream the same library and watch progress to Android over LAN — without opening browser tabs.
- **LootStream Windows Desktop App (`windows-host/`)**: Standalone native WinForms + embedded Windows Media Player desktop application (`LootStreamHost-Setup.exe`) with Home & QR Login dashboard, Movies/TV/Music card grids, Search, embedded Theater Player (with fullscreen, seek bar, volume, and progress sync), Persistent Music bar, Folder Picker, optional pairing PIN, and HTTP `206 Partial Content` range seeking.
- **LootStream for Roku (`roku-app/`)**: Native Roku BrightScript + SceneGraph channel (`LootStream-Roku.zip`) built strictly for **local LAN hosting** — auto-discovers PC hosts via UDP `:8766`, supports 6-digit Easy Connect / PIN pairing, streams movies/shows/music with `.srt` subtitles, and syncs progress back to your host.
- **Easy Wi-Fi Login**: Scan the QR code from Android's camera or enter the 6-digit code over the same Wi-Fi (UDP `:8766` auto-discovery + `/24` LAN fallback).
- **Local Media Import**: Zero-permission Android Photo Picker & Storage Access Framework (`SAF`) support for local videos and audio files.
- **Direct Stream URLs**: Play HLS (`.m3u8`), MPEG-DASH (`.mpd`), MP4, MKV, FLAC, and MP3 streams via Jetpack Media3 (ExoPlayer).
- **Cyber-Neon Material 3 UI**: 5-tab layout (Home, Library, Up Next, Vault, Settings), 23 accent themes, 6 background palettes, custom `.ttf`/`.otf` font support, and JSON backup/restore.
