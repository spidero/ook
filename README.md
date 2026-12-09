# Ook Audiobook Player

Ook is an Android audiobook player for files on your own servers or in a folder on your device. It keeps playing with the screen off and remembers your place in each book.

<p align="center"><img src="docs/artwork/ook-logo.png" width="160" alt="Ook app logo"></p>

## Sources

- HTTP/HTTPS and WebDAV
- FTP and explicit FTPS
- A folder selected on the device

A book is a directory of audio files. Ook supports common formats including MP3, M4A, M4B, AAC, OGG, OPUS, FLAC and WAV. Tracks are sorted naturally, so `2.mp3` comes before `10.mp3`.

## Features

- Background playback with notification, lock-screen and headset controls
- Audio cache for smooth repeat playback and offline listening
- Book progress, playback speed, chapter controls and sleep timer
- Cover art from folder images or embedded in MP3/M4B files
- HTTP Basic/Bearer authentication and FTP/FTPS credentials

## Screenshots

The library screenshots use fictional sample books and covers.

<img src="docs/screenshots/library-portrait.png" width="270" alt="Ook library on a phone">

<img src="docs/screenshots/library-landscape.png" width="640" alt="Ook library in landscape">

## Requirements

Android 8.0 (API 26) or newer. To build the app, open this project in Android Studio and run it. Command-line setup and server configuration are in [Development and server setup](docs/development.md).
