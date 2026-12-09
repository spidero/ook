# Ook Audiobook player – odtwarzacz audiobooków z własnych serwerów (Android)

Prosty odtwarzacz audiobooków, który gra przy wyłączonym ekranie i czyta pliki z **twoich** źródeł:

| Typ | Przykład adresu | Logowanie |
|---|---|---|
| HTTP / HTTPS | `https://serwer.pl/audiobooki/` | brak, **Basic** (login + hasło) lub **Bearer** (sam token w polu hasła) |
| FTP | `ftp://192.168.1.10:21/audiobooki` | anonimowo lub login + hasło, tryb pasywny/aktywny |
| FTPS | `ftps://serwer.pl/audiobooki` | jak FTP, połączenie szyfrowane TLS (explicit, AUTH TLS) |

**Książka = katalog z plikami audio** (mp3, m4a, m4b, aac, ogg, opus, flac, wav…). Pliki są sortowane naturalnie (`2.mp3` przed `10.mp3`).

## Funkcje

- Odtwarzanie w tle przy zgaszonym ekranie (Media3 `MediaSessionService`, foreground service, wake lock CPU + Wi-Fi)
- Powiadomienie z przyciskami, sterowanie z ekranu blokady, słuchawek BT i Android Auto/zegarka (MediaSession)
- Przycisk „play” na słuchawkach wznawia ostatnią książkę, nawet gdy aplikacja była zamknięta
- **Cache na dysku** (LRU, domyślnie 4 GB, rozmiar w ustawieniach): to, co raz odsłuchane, drugi raz leci z telefonu
- **„Pobierz do cache”** – ściąga całą książkę, żeby słuchać offline (np. w samochodzie, w górach); ikonka ☁✓ przy plikach, które już są w cache
- Wznawianie offline – lista plików książki jest zapamiętana, więc bez sieci da się słuchać tego, co jest w cache
- Zapamiętywanie miejsca dla każdej książki osobno (rozdział + pozycja, zapis co 5 s)
- Przewijanie ±30 s, skok między rozdziałami, lista rozdziałów
- Prędkość 0.75×–2× (zapamiętywana)
- Wyłącznik czasowy (10–90 min z wyciszaniem albo „na końcu rozdziału”)
- Pauza po wyjęciu słuchawek, obsługa audio focus (połączenia, nawigacja)

## Budowanie

Wymagania: Android Studio (Ladybug lub nowsze) albo JDK 17 + Android SDK 35.

```bash
# w Android Studio: File → Open → katalog projektu, potem Run
# albo z konsoli (jeśli masz zainstalowany Gradle 8.11+):
gradle wrapper        # jednorazowo, wygeneruje ./gradlew
./gradlew assembleDebug
adb install app/build/outputs/apk/debug/app-debug.apk
```

Minimalny Android: 8.0 (API 26).

## Konfiguracja serwera HTTP

Katalog musi mieć włączony listing plików. Przykład dla nginx z hasłem:

```nginx
location /audiobooki/ {
    alias /srv/audiobooki/;
    autoindex on;
    auth_basic "Audiobooki";
    auth_basic_user_file /etc/nginx/htpasswd;
}
```

Działa też Apache (`Options +Indexes`), Caddy (`file_server browse`), lighttpd, `python3 -m http.server`.

## Jak to działa w środku

```
UI (Compose) ──MediaController──▶ PlaybackService (MediaSession + ExoPlayer)
                                        │
                                  CacheDataSource (SimpleCache, LRU)
                                        │ brak w cache
                                  SourceDataSource ── src://<id>/<ścieżka>
                                     ├─ HTTP(S): DefaultHttpDataSource + nagłówek Authorization
                                     └─ FTP/FTPS: FtpDataSource (commons-net, REST = przewijanie)
```

Pliki mają wewnętrzne adresy `src://<idŹródła>/<ścieżka>`, więc klucz cache nie zależy od hasła ani adresu serwera – po zmianie hasła cache dalej działa.

## Znane ograniczenia

- Hasła są trzymane w prywatnych ustawieniach aplikacji (bez szyfrowania; kopia zapasowa wyłączona).
- HTTP: tylko listing HTML (bez WebDAV `PROPFIND`), autoryzacja Basic/Bearer (bez Digest).
- Pobieranie do cache działa, dopóki aplikacja żyje – przy długim pobieraniu warto mieć ją otwartą albo coś odtwarzać.
- Rozmiar cache zmienia się po ponownym uruchomieniu aplikacji. Jeśli pobierzesz więcej niż limit, najstarsze fragmenty zostaną usunięte.
- Brak okładek (powiadomienie nie potrafi ich ściągnąć z serwera z hasłem).
