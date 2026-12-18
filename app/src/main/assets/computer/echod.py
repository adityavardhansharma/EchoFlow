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
import shlex
import subprocess
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs, urlparse

HOME = "/opt/echoflow"
PORT = int(os.environ.get("ECHOD_PORT", "8080"))
WIDTH, HEIGHT = 1280, 800
MAX_DISPLAY = 16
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
    return subprocess.run(["pgrep", "-f", pattern], capture_output=True).returncode == 0


def spawn(args, display, log):
    env = dict(os.environ, DISPLAY=":%d" % display)
    with open(os.path.join(HOME, log), "ab") as out:
        subprocess.Popen(args, env=env, stdout=out, stderr=out, start_new_session=True)


def chrome_args(display, url=None):
    profile = os.path.join(HOME, "profiles", str(display))
    os.makedirs(profile, exist_ok=True)
    args = [
        "google-chrome", "--no-sandbox", "--test-type", "--no-first-run", "--no-default-browser-check",
        "--disable-dev-shm-usage", "--disable-gpu", "--password-store=basic", "--disable-features=Translate",
        "--window-position=0,0", "--window-size=%d,%d" % (WIDTH, HEIGHT), "--start-maximized",
        "--user-data-dir=" + profile,
    ]
    if url:
        args.append(url)
    return args


def ensure_display(display):
    """Starts the display's X server, window manager and browser if any is missing. Idempotent."""
    if not 1 <= display <= MAX_DISPLAY:
        raise ValueError("display out of range")
    with lock_for(display):
        if not alive("Xvfb :%d " % display):
            spawn(["Xvfb", ":%d" % display, "-screen", "0", "%dx%dx24" % (WIDTH, HEIGHT), "-nolisten", "tcp"],
                  display, "xvfb-%d.log" % display)
            for _ in range(50):
                if run(["xdpyinfo"], display, timeout=5).returncode == 0:
                    break
                time.sleep(0.1)
            spawn(["openbox"], display, "openbox-%d.log" % display)
        profile = os.path.join(HOME, "profiles", str(display))
        if not alive("user-data-dir=" + profile):
            spawn(chrome_args(display, "about:blank"), display, "chrome-%d.log" % display)
            time.sleep(1.5)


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
        text = str(body.get("text", ""))[:4000]
        out = run(xdo + ["type", "--delay", "12", "--", text], display, timeout=120)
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
        url = str(body.get("url", "")).strip()
        if not url:
            raise ValueError("url is required")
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
    profile = os.path.join(HOME, "profiles", str(display))
    subprocess.run(["pkill", "-f", "user-data-dir=" + profile], capture_output=True)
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
            return self._send(200, {"ok": True, "version": 1})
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
                frame = screenshot(display, quality, scale)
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
