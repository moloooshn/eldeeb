# الديب (ElDeeb)

A fast Android download manager: one link in, many connections at once.

Built by Mohamed Saad. Licence: GPL-3.0 (see `LICENSE`).

Application id: `com.mohamedsaad.eldeeb`. Label: الديب.

## What it is

- **Kotlin + Jetpack Compose**, Material 3, Arabic first, right to left, dark.
- **minSdk 29, arm64-v8a** (the phone it is built for), target SDK 35.
- **Download engine: aria2c**, driven over its local JSON-RPC interface. One file is
  fetched in parallel segments; torrents and mirrors use the same engine.
- **Entry points:** share a link from Chrome (`ACTION_SEND`, `text/plain`) or paste it
  in the app. There is no in-app browser in this version.

## Speed settings, and what they really do

| Setting | Reaches aria2 as |
| --- | --- |
| Connections per file (1–64) | `split` |
| Connections per server (1–16) | `max-connection-per-server` |
| Global speed cap + on/off | `max-overall-download-limit` (`0` = off) |
| Per-download cap + on/off | `max-download-limit` (`0` = off) |
| Max Wi-Fi speed | caps → `0`, `split` → 64, `max-connection-per-server` → 16 |
| Wi-Fi only | `pauseAll` / `unpauseAll` on network change |

The honest ceiling: aria2 never opens more than **16 connections to a single server**
(`max-connection-per-server`, maximum 16). A `split` above 16 still divides the file into
more pieces, which only helps when the same file is mirrored on several servers or when a
torrent has many peers. The UI states this next to the slider, and a single-server download
says it once on its card instead of silently ignoring the number.

## Build

Everything builds headless on a GitHub Actions runner; no PC is involved.

- `aria2c` (arm64) is fetched from the pinned `devgianlu/aria2-android` release `v1.37.0`,
  its SHA-256 is checked, it is stripped, and it is packaged as
  `lib/arm64-v8a/libaria2c.so` so Android extracts it into `nativeLibraryDir` as an
  executable.
- The release keystore is decoded from repository secrets at build time. No keystore and no
  password is ever committed.
- `:app:testReleaseUnitTest` includes `Aria2EngineIntegrationTest`, which starts a real
  `aria2c`, sends the app's own option maps, and downloads a 16 MB file from a local
  range-capable HTTP server. It asserts the cap arrived as an aria2 option, that aria2
  reported more than one connection, that the server saw concurrent range requests, and
  that the bytes match.

## Not done yet

- yt-dlp (video from pages) and its in-app updater — next stage.
- Torrents UI (engine support is configured, no add-magnet screen yet).
- Per-site connection rules exist in the settings model and in the option mapping, but
  there is no screen for them.
- R8 shrinking is off in the release build for now.
