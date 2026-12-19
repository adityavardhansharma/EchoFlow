#!/bin/sh
# One-time setup of an EchoFlow bot computer (Ubuntu 24.04 sandbox, root).
# Idempotent: re-running after a finished setup only refreshes echod and restarts it.
# The app uploads echod.py, start.sh and this file to /opt/echoflow first, then runs it.
set -eu
HOME_DIR=/opt/echoflow
MARK=$HOME_DIR/.setup-v1
mkdir -p "$HOME_DIR/profiles" /root/Downloads /root/workspace

if [ ! -f "$MARK" ]; then
  export DEBIAN_FRONTEND=noninteractive
  apt-get update -qq
  apt-get install -y -qq --no-install-recommends \
    python3 xvfb x11-utils xdotool imagemagick openbox dbus-x11 \
    fonts-dejavu-core fonts-liberation fonts-noto-color-emoji fonts-noto-cjk \
    ca-certificates wget curl git unzip jq procps >/dev/null
  wget -q https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb -O /tmp/chrome.deb
  apt-get install -y -qq /tmp/chrome.deb >/dev/null
  rm -f /tmp/chrome.deb
  apt-get clean
  touch "$MARK"
fi

# The browser runs as an unprivileged user (see echod.py); its downloads land where the shell works.
id -u echo >/dev/null 2>&1 || useradd -m -s /bin/sh echo
mkdir -p /home/echo/Downloads
chown -R echo:echo "$HOME_DIR/profiles" /home/echo
[ -e /root/workspace/Downloads ] || ln -s /home/echo/Downloads /root/workspace/Downloads
chmod 600 "$HOME_DIR/token" 2>/dev/null || true
# Keep Chrome's own sandbox when the container allows it; otherwise fall back (still unprivileged).
if runuser -u echo -- timeout 30 google-chrome --headless=new --disable-gpu --dump-dom about:blank >/dev/null 2>&1; then
  rm -f "$HOME_DIR/chrome-no-sandbox"
else
  touch "$HOME_DIR/chrome-no-sandbox"
fi
# Desktops started by an older version ran the browser as root on displays it can't reach as the
# browser user; close them all so echod restarts each one the new way on first use.
pkill -f "[o]pt/google/chrome" 2>/dev/null || true
pkill -x openbox 2>/dev/null || true
pkill -x Xvfb 2>/dev/null || true

chmod +x "$HOME_DIR/start.sh"
pkill -f "[p]ython3 $HOME_DIR/echod.py" 2>/dev/null || true
"$HOME_DIR/start.sh"
echo "echoflow-setup-ok"
