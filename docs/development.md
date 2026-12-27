# Development and server setup

## Build

Requirements: Android Studio (Ladybug or newer), or JDK 17 and Android SDK 36. The included Gradle Wrapper downloads Gradle 8.11.1.

```bash
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Minimum Android version: 8.0 (API 26).

Release builds are shrunk and obfuscated with R8 (rules in `app/proguard-rules.pro`), so check changes in a release build too. CI installs the release APK on an emulator and runs `tools/release_smoke.py`, which adds HTTP, WebDAV, FTP and FTPS sources and plays a book from each.

## Add a source

| Source | Example | Authentication |
|---|---|---|
| HTTP / HTTPS | `https://example.com/audiobooks/` | None, Basic, or Bearer token in the password field |
| WebDAV | `davs://example.com/audiobooks/` | None, Basic, or Bearer token in the password field |
| Local folder | Select with Android's folder picker | Android's persisted folder permission |
| FTP | `ftp://192.168.1.10:21/audiobooks` | Anonymous or username and password |
| FTPS | `ftps://example.com/audiobooks` | FTP credentials over explicit TLS |

HTTP servers must expose a directory listing. For nginx:

```nginx
location /audiobooks/ {
    alias /srv/audiobooks/;
    autoindex on;
    auth_basic "Audiobooks";
    auth_basic_user_file /etc/nginx/htpasswd;
}
```

Apache (`Options +Indexes`), Caddy (`file_server browse`), lighttpd and `python3 -m http.server` can also provide listings.

### When you cannot change server configuration

If PHP is enabled and the server already serves `index.php` as a directory index, copy [this example](examples/index.php) into every audiobook directory. Enter the ordinary directory URL in Ook, for example `https://example.com/audiobooks/`. Each subdirectory needs the script too, unless the host already routes directory requests to a shared PHP script.

The example lists subdirectories and supported audio/cover files, sorts them naturally, skips hidden files and symbolic links, and escapes names for safe HTML output.

Release signing and Play Console setup are described in [Play release](release.md).

## Covers

Ook looks for `jpg`, `jpeg`, `png` and `webp` images in each book folder. It prefers names `cover`, `folder`, `front`, `okladka` and `okładka`, then natural filename order. If no folder image is available, embedded MP3/M4B artwork is used. Scaled covers have a separate cache from audio.

## Playback and cache

Playback uses Media3 and a foreground `MediaSessionService`. Network audio is cached on disk with an LRU limit of 4 GB by default; the limit is configurable in settings. “Download to cache” stores a whole book for offline listening. Local folders play directly through Android's Storage Access Framework and are not copied into the audio cache.

HTTP directory listings use Basic/Bearer authorization. WebDAV uses `PROPFIND` to list directories and HTTP(S) to play audio. FTP/FTPS uses REST for seeking.

## Known limitations

- Saved passwords are stored in private app preferences without encryption. Android backup is disabled.
- HTTP directory listings support Basic and Bearer authentication, not Digest.
- Long downloads run while the app is alive; keep it open or play audio in the background.
- Cache size changes take effect after restarting the app. Older chunks may be evicted when the cache limit is exceeded.
