# LootStream for Roku (Local LAN Hosting Only)

BrightScript + SceneGraph channel for Roku TV and Roku streaming players that connects strictly to **local LootStream PC Hosts** (`windows-host/` or `linux-host/`) over your home Wi-Fi or Ethernet network.

> **Local Hosting Only:** By design, the Roku app only connects to private local LAN addresses (`192.168.x.x`, `10.x.x.x`, `172.16–31.x.x`, `localhost`, or `.local` hostnames). Remote WAN URLs and Tailscale (`100.x.y.z` / `.ts.net`) are blocked.

## Features

- **Automatic LAN Discovery:** Broadcasts `LOOTSTREAM_DISCOVER` over UDP port `8766` (broadcast, subnet broadcast, and multicast `239.255.87.66`) to find running Windows and Linux LootStream Hosts on your home network.
- **Easy Local Pairing:** Pair with a single click on open LAN hosts, enter a **6-Digit Easy Connect** code, or enter your host pairing PIN.
- **Full Local Media Hub:** Browse **Continue Watching**, **Live TV**, **Movies**, **TV Shows & Episodes**, **Videos**, **Music & Audio**, and **Favorites**, plus search by title, series, channel, genre, director, or cast.
- **Live TV & DVR from Windows / Linux Host:** Stream IPTV/M3U8 playlists, HDHomeRun network tuners, USB-to-Coax antenna channels, and completed DVR recordings hosted by your local Windows or Linux LootStream Host, complete with Now/Next EPG guide details, channel favorites, and **UP / DOWN** channel surfing during playback.
- **Direct Streaming & Subtitles:** Plays video streams directly via Roku's native `Video` player with resume support and `.srt` subtitles served from `/api/items/{id}/subtitles?format=srt`, plus a dedicated Now Playing UI for music (`Audio` node).
- **Live Progress & Profile Sync:** Automatically syncs playback timestamps, watch status (`IN_PROGRESS` / `WATCHED`), favorites, and host profile content-rating filters back to your PC host.

## Sideloading onto Your Roku

1. Enable **Developer Settings** on your Roku device:
   - Using your Roku remote, press: **Home ×3, Up ×2, Right, Left, Right, Left, Right**.
   - Enable the installer and set a developer password, then note your Roku's local IP address (e.g. `192.168.1.120`).
2. Download **`LootStream-Roku.zip`** from **GitHub Actions** (`LootStream-Roku-ZIP` artifact) or **GitHub Releases**, or package it locally:
   ```bash
   chmod +x roku-app/build-roku-zip.sh
   ./roku-app/build-roku-zip.sh
   ```
3. Open `http://<roku-ip>` in your browser, log in with username `rokudev` and your developer password, and upload **`roku-app/LootStream-Roku.zip`**.
4. Make sure your **LootStream Windows or Linux Host** is running on the same Wi-Fi/LAN with TCP `8765` and UDP `8766` allowed through your firewall.
