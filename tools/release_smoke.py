#!/usr/bin/env python3
"""Smoke test of the R8 release APK on a running emulator.

Serves a generated audiobook over HTTP, WebDAV, FTP and FTPS, adds each source
through the UI and checks that playback really advances.
Usage: release_smoke.py <apk>. Requires adb, openssl, pyftpdlib and pyOpenSSL.
"""
import functools
import http.server
import math
import re
import struct
import subprocess
import sys
import tempfile
import threading
import time
import urllib.parse
import wave
import xml.etree.ElementTree as ET
from pathlib import Path

from pyftpdlib.authorizers import DummyAuthorizer
from pyftpdlib.handlers import FTPHandler, TLS_FTPHandler
from pyftpdlib.ioloop import IOLoop
from pyftpdlib.servers import FTPServer

PKG = "pl.biesforge.ook"
HOST = "10.0.2.2"  # the emulator's alias for the host loopback interface
OUT = Path("smoke-results")


def adb(*args, check=True):
    return subprocess.run(["adb", *args], check=check, capture_output=True, timeout=120).stdout


def shell(cmd, check=True):
    return adb("shell", cmd, check=check).decode(errors="replace")


# --- test servers ---

def make_book(root):
    book = root / "Test Book"
    book.mkdir()
    for n in (1, 2):
        with wave.open(str(book / f"0{n}.wav"), "wb") as w:
            w.setnchannels(1)
            w.setsampwidth(2)
            w.setframerate(8000)
            w.writeframes(b"".join(
                struct.pack("<h", int(3000 * math.sin(i * 0.3))) for i in range(8000 * 120)))


class WebHandler(http.server.SimpleHTTPRequestHandler):
    def do_PROPFIND(self):
        self.rfile.read(int(self.headers.get("Content-Length", 0)))
        folder = Path(self.translate_path(self.path))
        if not folder.is_dir():
            return self.send_error(404)
        items = [(self.path, folder)]
        items += [(self.path + urllib.parse.quote(p.name) + ("/" if p.is_dir() else ""), p)
                  for p in folder.iterdir()]
        body = '<?xml version="1.0"?><d:multistatus xmlns:d="DAV:">'
        for href, p in items:
            prop = ("<d:resourcetype><d:collection/></d:resourcetype>" if p.is_dir() else
                    f"<d:resourcetype/><d:getcontentlength>{p.stat().st_size}</d:getcontentlength>")
            body += (f"<d:response><d:href>{href}</d:href><d:propstat><d:prop>{prop}</d:prop>"
                     "<d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>")
        data = (body + "</d:multistatus>").encode()
        self.send_response(207)
        self.send_header("Content-Type", "application/xml; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def start_servers(root, tmp):
    web = http.server.ThreadingHTTPServer(
        ("127.0.0.1", 8000), functools.partial(WebHandler, directory=str(root)))
    threading.Thread(target=web.serve_forever, daemon=True).start()

    cert = tmp / "cert.pem"
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "2",
                    "-subj", f"/CN={HOST}", "-keyout", str(cert), "-out", str(tmp / "crt")],
                   check=True, capture_output=True)
    cert.write_text(cert.read_text() + (tmp / "crt").read_text())
    for port, base in ((2121, FTPHandler), (2122, TLS_FTPHandler)):
        auth = DummyAuthorizer()
        auth.add_anonymous(str(root))
        attrs = {"authorizer": auth, "masquerade_address": HOST}
        if base is TLS_FTPHandler:
            attrs["certfile"] = str(cert)
        server = FTPServer(("127.0.0.1", port), type(f"Handler{port}", (base,), attrs), ioloop=IOLoop())
        threading.Thread(target=server.serve_forever, daemon=True).start()


# --- UI helpers ---

def screenshot(name):
    (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p"))


def nodes():
    for _ in range(5):
        shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml", check=False)
        xml = shell("cat /sdcard/ui.xml", check=False)
        if "<hierarchy" in xml:
            return list(ET.fromstring(xml[xml.index("<"):]).iter("node"))
        time.sleep(1)
    raise RuntimeError("uiautomator dump failed")


def bounds(node):
    return tuple(map(int, re.findall(r"\d+", node.get("bounds"))))


def find(label, timeout=30):
    end = time.time() + timeout
    while True:
        for n in nodes():
            if label in (n.get("text"), n.get("content-desc")):
                return n
        if time.time() > end:
            raise RuntimeError(f"not on screen: {label!r}")
        time.sleep(1)


def tap(label):
    x1, y1, x2, y2 = bounds(find(label))
    shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(1)


def tap_book(title, timeout=30):
    """Taps a book in the folder list, never the same title in the mini player."""
    end = time.time() + timeout
    while True:
        screen = nodes()
        controls = [bounds(n) for n in screen if n.get("content-desc") == "Play/pause"]
        for n in screen:
            if n.get("text") != title:
                continue
            x1, y1, x2, y2 = bounds(n)
            if any(y1 < bottom and y2 > top for _, top, _, bottom in controls):
                continue  # on the mini player row: the folder list is still loading
            shell(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
            time.sleep(1)
            return
        if time.time() > end:
            raise RuntimeError(f"not in the folder list: {title!r}")
        time.sleep(1)


def height(label):
    _, y1, _, y2 = bounds(find(label))
    return y2 - y1


def keyboard_shown():
    return "mInputShown=true" in shell("dumpsys input_method")


def playback():
    """Returns (is playing, position in ms) of the app's media session."""
    dump = shell("dumpsys media_session")
    for block in re.split(r"\n(?=\s*\S+ pl\.biesforge|\s*package=)", dump):
        if f"package={PKG}" in block:
            m = re.search(r"state=PlaybackState \{state=(\w+)(?:\((\d)\))?, position=(\d+)", block)
            if m:
                return m[1] in ("3", "PLAYING"), int(m[3])
    return False, 0


def wait_playing(minimum=1500, timeout=40):
    end = time.time() + timeout
    while time.time() < end:
        playing, position = playback()
        if playing and position >= minimum:
            return position
        time.sleep(1)
    raise RuntimeError(f"playback did not advance: {playback()}")


def launch():
    shell(f"am start -W -n {PKG}/.ui.MainActivity")
    time.sleep(3)


def check_alive():
    if not shell(f"pidof {PKG}", check=False).strip():
        raise RuntimeError("app process died")


# --- scenario ---

def enter_text(label, value):
    """Types into the focused field; a slow emulator can garble keys while the keyboard opens."""
    for _ in range(10):
        if keyboard_shown():
            break
        time.sleep(1)
    for attempt in range(3):
        time.sleep(1 + attempt)
        shell(f"input text '{value}'")
        time.sleep(1)
        typed = [n.get("text") for n in nodes() if n.get("focused") == "true"]
        if value in typed:
            return
        print(f"  {label}: expected {value!r}, got {typed}, retrying")
        shell("input keyevent KEYCODE_MOVE_END " + "KEYCODE_DEL " * 60)
    raise RuntimeError(f"{label}: text was not entered")


def add_source(name, chip, url):
    tap("Add source")
    if height("Local folder") > 1.5 * height("FTP"):
        raise RuntimeError("source type label wraps")
    tap(chip)
    for label, value in (("Name", name), ("Address", url)):
        tap(label)
        enter_text(label, value)
    print("  keyboard shown:", keyboard_shown())
    screenshot(f"{name}-form")
    if keyboard_shown():
        shell("input keyevent 4")
        time.sleep(1)
    tap("Save")


def check_book_landscape():
    """All files must be reachable by scrolling on a low screen."""
    shell("settings put system user_rotation 1")
    time.sleep(3)
    screenshot("book-landscape")
    shell("input swipe 1200 800 1200 300 500")
    time.sleep(1)
    screenshot("book-landscape-scrolled")
    if height("02.wav") < 30:
        raise RuntimeError("file list is not reachable in landscape")
    shell("input swipe 1200 400 1200 1000 500")
    shell("settings put system user_rotation 0")
    time.sleep(3)


def play_source(name):
    tap(name)
    tap_book("Test Book")
    find("01.wav")
    screenshot(f"{name}-book")
    if name == "web":
        check_book_landscape()
    tap("Play from beginning")
    position = wait_playing()
    print(f"  {name}: playing, position {position} ms")
    # A paused player has no running animation, so uiautomator can read the screen.
    shell("cmd media_session dispatch pause")
    time.sleep(2)
    screenshot(f"{name}-player")
    find("Chapter 1 of 2")
    for _ in range(3):  # player -> book -> root -> home
        tap("Back")
    find("Add source")
    check_alive()


def main():
    OUT.mkdir(exist_ok=True)
    tmp = Path(tempfile.mkdtemp())
    root = tmp / "books"
    root.mkdir()
    make_book(root)
    start_servers(root, tmp)

    adb("uninstall", PKG, check=False)  # start without data from an earlier run
    adb("install", sys.argv[1])
    shell("settings put system accelerometer_rotation 0; settings put system user_rotation 0")
    shell(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    shell("settings put secure show_ime_with_hard_keyboard 1")
    adb("logcat", "-c")
    try:
        launch()
        screenshot("home-empty")
        for name, chip, url in (
            ("web", "HTTP(S)", f"http://{HOST}:8000/"),
            ("dav", "WebDAV", f"dav://{HOST}:8000/"),
            ("ftp", "FTP", f"ftp://{HOST}:2121/"),
            ("ftps", "FTPS", f"ftps://{HOST}:2122/"),
        ):
            print(name)
            add_source(name, chip, url)
            play_source(name)

        print("restart: saved sources and progress")
        shell(f"am force-stop {PKG}")
        launch()
        find("Recently played")
        find("ftps")
        screenshot("home-restarted")

        print("background playback")
        tap("Test Book")
        wait_playing()
        shell("input keyevent 3")
        before = wait_playing()
        time.sleep(5)
        playing, after = playback()
        # dumpsys reports the position of the last state update, so only the state is reliable here.
        if not playing:
            raise RuntimeError(f"stopped in background ({before} -> {after})")
        shell("cmd media_session dispatch pause")

        print("landscape")
        launch()
        shell("settings put system user_rotation 1")
        time.sleep(3)
        screenshot("landscape")
        for label in ("Play/pause", "Next chapter", "Sleep timer", "1. 01"):
            find(label, timeout=5)
        tap("Play/pause")
        wait_playing(minimum=0, timeout=10)
        shell("cmd media_session dispatch pause")
        check_alive()
        print("OK")
    except Exception:
        screenshot("failure")
        (OUT / "media_session.txt").write_text(shell("dumpsys media_session", check=False))
        raise
    finally:
        log = adb("logcat", "-d", check=False).decode(errors="replace")
        (OUT / "logcat.txt").write_text(log)
        crash = [l for l in log.splitlines() if " E AndroidRuntime" in l]
        print("\n".join(crash[-40:]))


if __name__ == "__main__":
    main()
