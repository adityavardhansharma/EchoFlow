#!/usr/bin/env python3
"""echod - the EchoFlow computer daemon.

Runs inside the bot's cloud computer (a Nirvana sandbox) and gives the app one small HTTP
surface for the desktop: frames for the live view, and input for both the bots and a person
taking over. Each bot works on its own X display (":1", ":2", ...) with its own Chrome profile,
so several bots can share one computer without fighting over the mouse.

Standard library only - the box has python3 and the X tools installed by setup.sh, nothing else.
Every request must carry the token written at setup, in the X-Echo-Token header or ?t=.
"""
import json
import os
import re
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOME = "/opt/echoflow"
PORT = int(os.environ.get("ECHOD_PORT", "8080"))
WIDTH, HEIGHT = 1280, 800
MAX_DISPLAY = 16
MAX_TYPE = 5000  # ~130s at 12ms a key, inside the app's 150s read timeout
# Chrome runs as this unprivileged user so a compromised page can't read the daemon token or
# other root-owned files. setup.sh creates it and records whether Chrome's sandbox works here.
BROWSER_USER = "echo"
NO_SANDBOX_FLAG = os.path.join(HOME, "chrome-no-sandbox")
_locks = {}
_locks_guard = threading.Lock()


def token():
    try:
        with open(os.path.join(HOME, "token")) as f:
            return f.read().strip()
    except OSError:
        return ""


def lock_for(display):
    with _locks_guard:
        return _locks.setdefault(display, threading.Lock())


def run(args, display=None, timeout=20, input_bytes=None):
    env = dict(os.environ)
    if display is not None:
        env["DISPLAY"] = ":%d" % display
    return subprocess.run(args, env=env, timeout=timeout, capture_output=True, input=input_bytes)


def alive(pattern):
    """True when a process's full command line matches the regex [pattern]."""
    return subprocess.run(["pgrep", "-f", "--", pattern], capture_output=True).returncode == 0


def spawn(args, display, log):
    env = dict(os.environ, DISPLAY=":%d" % display)
    with open(os.path.join(HOME, log), "ab") as out:
        subprocess.Popen(args, env=env, stdout=out, stderr=out, start_new_session=True)


def profile_dir(display):
    return os.path.join(HOME, "profiles", str(display))


def profile_pattern(display):
    # Anchored, so display 1 never matches the profiles of displays 10-16.
    return "user-data-dir=%s( |$)" % re.escape(profile_dir(display))


def wm_pattern(display):
    return "^openbox-:%d( |$)" % display


def browser_user_exists():
    return subprocess.run(["id", "-u", BROWSER_USER], capture_output=True).returncode == 0


def mark_clean_exit(profile):
    """A pause kills Chrome, which then offers to restore the crashed session on every start.
    Marking the last exit clean keeps that bubble off the bot's screen."""
    prefs = os.path.join(profile, "Default", "Preferences")
    try:
        with open(prefs) as f:
            text = f.read()
        text = text.replace('"exit_type":"Crashed"', '"exit_type":"Normal"').replace('"exited_cleanly":false', '"exited_cleanly":true')
        with open(prefs, "w") as f:
            f.write(text)
    except OSError:
        pass


def chrome_args(display, url=None):
    profile = profile_dir(display)
    os.makedirs(profile, exist_ok=True)
    args = ["google-chrome"]
    if browser_user_exists():
        subprocess.run(["chown", "-R", "%s:%s" % (BROWSER_USER, BROWSER_USER), profile], capture_output=True)
        args = ["runuser", "-u", BROWSER_USER, "--"] + args
    if os.path.exists(NO_SANDBOX_FLAG) or not browser_user_exists():
        args.append("--no-sandbox")
    args += [
        "--test-type", "--no-first-run", "--no-default-browser-check",
        "--disable-dev-shm-usage", "--disable-gpu", "--password-store=basic", "--disable-features=Translate",
        "--hide-crash-restore-bubble", "--disable-session-crashed-bubble",
        "--window-position=0,0", "--window-size=%d,%d" % (WIDTH, HEIGHT), "--start-maximized",
        "--user-data-dir=" + profile,
    ]
    if url:
        args.append(url)
    return args


def safe_url(raw):
    """Only web pages: no Chrome switches (a leading "-") and no file:, chrome: or javascript: URLs."""
    url = str(raw or "").strip()
    if not url:
        raise ValueError("url is required")
    if not re.match(r"^[a-zA-Z][a-zA-Z0-9+.-]*://", url):
        url = "https://" + url
    if not re.match(r"^https?://[^\s]+$", url, re.IGNORECASE):
        raise ValueError("only http and https pages can be opened")
    return url


def ensure_display(display):
    """Starts the display's X server, window manager and browser if any is missing. Idempotent;
    raises when a piece doesn't come up, so the caller sees why instead of a blank screen."""
    if not 1 <= display <= MAX_DISPLAY:
        raise ValueError("display out of range")
    with lock_for(display):
        if not alive("^Xvfb :%d " % display):
            # -ac: local clients (the unprivileged browser too) may connect; -nolisten tcp keeps it local.
            spawn(["Xvfb", ":%d" % display, "-screen", "0", "%dx%dx24" % (WIDTH, HEIGHT), "-nolisten", "tcp", "-ac"],
                  display, "xvfb-%d.log" % display)
            for _ in range(50):
                if run(["xdpyinfo"], display, timeout=5).returncode == 0:
                    break
                time.sleep(0.1)
            else:
                raise RuntimeError("the X display :%d did not start" % display)
        if not alive(wm_pattern(display)):
            # Renamed per display so a dead window manager is noticed and restarted on its own.
            spawn(["bash", "-c", 'exec -a "openbox-:%d" openbox' % display], display, "openbox-%d.log" % display)
        if not alive(profile_pattern(display)):
            mark_clean_exit(profile_dir(display))
            spawn(chrome_args(display, "about:blank"), display, "chrome-%d.log" % display)
            for _ in range(30):
                time.sleep(0.25)
                if alive(profile_pattern(display)):
                    break
            else:
                raise RuntimeError("Chrome did not start on display :%d (see /opt/echoflow/chrome-%d.log)" % (display, display))
            time.sleep(1.0)


def screenshot(display, quality, scale):
    ensure_display(display)
    args = ["import", "-window", "root", "-quality", str(quality)]
    if scale and scale < 1.0:
        args += ["-resize", "%d%%" % int(scale * 100)]
    result = run(args + ["jpg:-"], display, timeout=10)
    if result.returncode != 0:
        raise RuntimeError(result.stderr.decode(errors="replace")[:300])
    return result.stdout


def clamp(value, upper):
    return max(0, min(int(round(float(value))), upper - 1))


def act(display, body):
    """One input action. Coordinates are in screen pixels (WIDTH x HEIGHT)."""
    ensure_display(display)
    action = body.get("action", "")
    xdo = ["xdotool"]
    if action in ("click", "double_click", "right_click", "move"):
        x, y = clamp(body["x"], WIDTH), clamp(body["y"], HEIGHT)
        cmd = xdo + ["mousemove", "--sync", str(x), str(y)]
        if action == "click":
            cmd += ["click", str(int(body.get("button", 1)))]
        elif action == "double_click":
            cmd += ["click", "--repeat", "2", "--delay", "80", "1"]
        elif action == "right_click":
            cmd += ["click", "3"]
        out = run(cmd, display)
    elif action == "drag":
        x, y = clamp(body["x"], WIDTH), clamp(body["y"], HEIGHT)
        x2, y2 = clamp(body["x2"], WIDTH), clamp(body["y2"], HEIGHT)
        out = run(xdo + ["mousemove", "--sync", str(x), str(y), "mousedown", "1",
                         "mousemove", "--sync", str(x2), str(y2), "mouseup", "1"], display)
    elif action == "type":
        text = str(body.get("text", ""))
        if len(text) > MAX_TYPE:
            raise ValueError("text is longer than %d characters; type it in parts" % MAX_TYPE)
        out = run(xdo + ["type", "--delay", "12", "--", text], display, timeout=30 + len(text) * 0.02)
    elif action == "key":
        keys = str(body.get("keys", "")).replace(" ", "")
        if not keys:
            raise ValueError("keys is required")
        out = run(xdo + ["key", "--clearmodifiers"] + keys.split(","), display)
    elif action == "scroll":
        if "x" in body and "y" in body:
            run(xdo + ["mousemove", "--sync", str(clamp(body["x"], WIDTH)), str(clamp(body["y"], HEIGHT))], display)
        dy = int(body.get("dy", 5))
        button = "5" if dy > 0 else "4"
        out = run(xdo + ["click", "--repeat", str(min(abs(dy), 30) or 1), "--delay", "30", button], display)
    elif action == "open_url":
        url = safe_url(body.get("url"))
        # Chrome hands a second launch with the same profile to the running window as a new tab.
        spawn(chrome_args(display, url), display, "chrome-%d.log" % display)
        time.sleep(2.0)
        return {"ok": True}
    elif action == "wait":
        time.sleep(min(float(body.get("seconds", 1)), 10))
        return {"ok": True}
    else:
        raise ValueError("unknown action: " + action)
    if out.returncode != 0:
        raise RuntimeError(out.stderr.decode(errors="replace")[:300])
    return {"ok": True}


def step(display, body):
    """Runs a batch of actions, waits for the screen to settle, and returns what the bot needs
    to see next - one relay round trip per agent step instead of one per action."""
    results = []
    for action in body.get("actions", []):
        try:
            act(display, action)
            results.append({"ok": True})
        except Exception as e:  # noqa: BLE001 - reported to the bot, later actions still run
            results.append({"ok": False, "error": "%s: %s" % (type(e).__name__, e)})
            break
    time.sleep(max(0.0, min(float(body.get("settle", 0.8)), 5)))
    out = info(display)
    out["results"] = results
    if body.get("screenshot", True):
        import base64
        quality = max(20, min(int(body.get("q", 60)), 90))
        out["image"] = base64.b64encode(screenshot(display, quality, float(body.get("s", 1)))).decode()
    return out


def info(display):
    ensure_display(display)
    title = run(["xdotool", "getactivewindow", "getwindowname"], display, timeout=5).stdout.decode(errors="replace").strip()
    loc = run(["xdotool", "getmouselocation", "--shell"], display, timeout=5).stdout.decode(errors="replace")
    pos = dict(line.split("=", 1) for line in loc.splitlines() if "=" in line)
    return {"display": display, "width": WIDTH, "height": HEIGHT, "window": title,
            "cursor": {"x": int(pos.get("X", 0)), "y": int(pos.get("Y", 0))}}


def reset(display):
    """Closes the display's browser so the next request starts it clean (profile and logins kept)."""
    subprocess.run(["pkill", "-f", "--", profile_pattern(display)], capture_output=True)
    time.sleep(0.5)
    ensure_display(display)
    return {"ok": True}


class Handler(BaseHTTPRequestHandler):
    server_version = "echod/1"
    # The Nirvana relay adds roughly a second to every request, so the live view uses one
    # long-lived MJPEG response (/stream) and the agent batches actions with a screenshot (/step).
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    def _authorized(self, query):
        expected = token()
        given = self.headers.get("X-Echo-Token") or query.get("t", [""])[0]
        return bool(expected) and given == expected

    def _send(self, code, payload, content_type="application/json"):
        data = payload if isinstance(payload, bytes) else json.dumps(payload).encode()
        self.send_response(code)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def _route(self, method):
        # The Nirvana endpoint serves the port under a signed path prefix; route on the tail.
        url = urlparse(self.path)
        query = parse_qs(url.query)
        path = "/" + url.path.rstrip("/").rsplit("/", 1)[-1]
        if path == "/health":
            return self._send(200, {"ok": True, "version": 2})
        if not self._authorized(query):
            return self._send(401, {"error": "unauthorized"})
        try:
            display = int(query.get("d", ["1"])[0])
            if method == "GET" and path == "/screen":
                quality = max(20, min(int(query.get("q", ["60"])[0]), 95))
                scale = float(query.get("s", ["1"])[0])
                return self._send(200, screenshot(display, quality, scale), "image/jpeg")
            if method == "GET" and path == "/stream":
                return self._stream(display, query)
            if method == "GET" and path == "/info":
                return self._send(200, info(display))
            if method == "POST" and path in ("/act", "/step", "/reset", "/ensure"):
                length = int(self.headers.get("Content-Length") or 0)
                body = json.loads(self.rfile.read(length) or b"{}") if length else {}
                display = int(body.get("d", display))
                if path == "/act":
                    return self._send(200, act(display, body))
                if path == "/step":
                    return self._send(200, step(display, body))
                if path == "/reset":
                    return self._send(200, reset(display))
                ensure_display(display)
                return self._send(200, {"ok": True})
            return self._send(404, {"error": "not found"})
        except (ValueError, KeyError) as e:
            return self._send(400, {"error": str(e)})
        except Exception as e:  # noqa: BLE001 - the app shows the message to the bot
            return self._send(500, {"error": "%s: %s" % (type(e).__name__, e)})

    def _stream(self, display, query):
        """Multipart MJPEG: one request, frames pushed as the screen changes (and a keep-alive
        frame every few seconds so idle connections are not reaped)."""
        fps = max(1, min(float(query.get("fps", ["4"])[0]), 10))
        quality = max(20, min(int(query.get("q", ["50"])[0]), 90))
        scale = float(query.get("s", ["0.75"])[0])
        seconds = max(5, min(int(query.get("max", ["300"])[0]), 900))
        ensure_display(display)
        self.close_connection = True
        self.send_response(200)
        self.send_header("Content-Type", "multipart/x-mixed-replace; boundary=echoframe")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Connection", "close")
        self.end_headers()
        last, last_sent, deadline = None, 0.0, time.time() + seconds
        try:
            while time.time() < deadline:
                started = time.time()
                try:
                    frame = screenshot(display, quality, scale)
                except Exception:  # noqa: BLE001 - headers are sent; end the stream cleanly, the app reconnects
                    break
                if frame != last or started - last_sent > 3:
                    self.wfile.write(b"--echoframe\r\nContent-Type: image/jpeg\r\nContent-Length: %d\r\n\r\n" % len(frame))
                    self.wfile.write(frame)
                    self.wfile.write(b"\r\n")
                    self.wfile.flush()
                    last, last_sent = frame, started
                time.sleep(max(0.0, 1.0 / fps - (time.time() - started)))
        except (BrokenPipeError, ConnectionResetError):
            pass

    def do_GET(self):
        self._route("GET")

    def do_POST(self):
        self._route("POST")


if __name__ == "__main__":
    os.makedirs(os.path.join(HOME, "profiles"), exist_ok=True)
    ThreadingHTTPServer(("0.0.0.0", PORT), Handler).serve_forever()
