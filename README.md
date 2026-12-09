# Ook Audiobook Player – Audiobooks from Your Own Servers (Android)

A simple audiobook player that plays with the screen off and reads files from **your** own sources:

| Type | Example URL | Authentication |
|---|---|---|
| HTTP / HTTPS | `https://example.com/audiobooks/` | none, **Basic** (username + password) or **Bearer** (token only in the password field) |
| WebDAV | `dav://` (HTTP) or `davs://` (HTTPS), e.g. `davs://example.com/audiobooks/` | none, **Basic** (username + password) or **Bearer** (token only in the password field) |
| Local folder | Selected with Android's folder picker | Android's persisted folder permission |
| FTP | `ftp://192.168.1.10:21/audiobooks` | anonymous or username + password, passive/active mode |
| FTPS | `ftps://example.com/audiobooks` | same as FTP, TLS-encrypted connection (explicit, AUTH TLS) |

**A book = a directory of audio files** (mp3, m4a, m4b, aac, ogg, opus, flac, wav, etc.). Files are sorted naturally (`2.mp3` before `10.mp3`).

Cover images (`jpg`, `jpeg`, `png`, or `webp`) are selected by filename (`cover`, `folder`, `front`, `okladka`/`okładka`), then by natural filename order. Embedded MP3/M4B artwork is used when the folder has no image. Scaled covers use a separate cache from audio.

## Features

- Background playback with the screen off (Media3 `MediaSessionService`, foreground service, CPU + Wi-Fi wake lock)
- Media notification with controls, plus lock screen, Bluetooth headset, and Android Auto/watch support (`MediaSession`)
- Pressing "play" on headphones resumes the last book, even if the app was closed
- **Disk cache** (LRU, 4 GB by default, configurable in settings): anything played once is served locally on subsequent plays
- **"Download to cache"** – downloads the entire book for offline listening (e.g. in a car or in the mountains); shows a cached icon next to files already in cache
- Offline resume – the book's file list is remembered, so cached tracks remain playable without network access
- Local SAF folders play directly from the selected device folder without copying audio into the cache
- Per-book progress tracking (chapter + position, saved every 5 s)
- Book covers from folder images or embedded MP3/M4B artwork, shown in browsing, recent books, player, notifications, and compatible media controllers
- ±30 s seek, chapter skipping, chapter list
- Playback speed 0.75x–2x (remembered)
- Sleep timer (10–90 min with fade-out, or "end of chapter")
- Auto-pause when headphones are unplugged, audio focus handling (calls, navigation)

## Building

Requirements: Android Studio (Ladybug or newer) or JDK 17 + Android SDK 35.

```bash
# in Android Studio: File -> Open -> project directory, then Run
# or from the command line (if you have Gradle 8.11+ installed):
gradle wrapper        # one-time setup, generates ./gradlew
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Minimum Android version: 8.0 (API 26).

## HTTP Server Configuration

Directory listing must be enabled. Example for nginx with password protection:

```nginx
location /audiobooks/ {
    alias /srv/audiobooks/;
    autoindex on;
    auth_basic "Audiobooks";
    auth_basic_user_file /etc/nginx/htpasswd;
}
```

Also works with Apache (`Options +Indexes`), Caddy (`file_server browse`), lighttpd, and `python3 -m http.server`.

## How It Works Under the Hood

```
UI (Compose) ──MediaController──▶ PlaybackService (MediaSession + ExoPlayer)
                                        │
                                  CacheDataSource (SimpleCache, LRU)
                                        │ cache miss
                                  SourceDataSource ── src://<id>/<path>
                                     ├─ HTTP(S): DefaultHttpDataSource + Authorization header
                                     ├─ WebDAV: PROPFIND listing, HTTP(S) playback
                                     ├─ Local SAF: ContentResolver + ContentDataSource (no audio cache)
                                     └─ FTP/FTPS: FtpDataSource (commons-net, REST = seeking)
```

Files use internal `src://<sourceId>/<path>` URIs, so the cache key does not depend on the password or server address – changing your password keeps the cache intact.

## Known Limitations

- Passwords are stored in private app preferences (unencrypted; Android backup is disabled).
- HTTP: HTML directory listings, Basic/Bearer authentication only (no Digest). WebDAV sources use `PROPFIND` for directory listings.
- Downloading to cache runs only while the app is alive – for long downloads, keep the app open or play something in the background.
- Cache size changes take effect after restarting the app. If you download more than the limit, the oldest chunks are evicted.
