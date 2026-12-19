#!/bin/sh
# Keeps echod running. The sandbox entrypoint calls this in a loop, so after a pause/resume
# (which stops every process but keeps files) the daemon comes back on its own.
HOME_DIR=/opt/echoflow
[ -f "$HOME_DIR/.setup-v1" ] || exit 0
if ! pgrep -f "[p]ython3 $HOME_DIR/echod.py" >/dev/null 2>&1; then
  nohup python3 "$HOME_DIR/echod.py" >>"$HOME_DIR/echod.log" 2>&1 &
  sleep 0.5
fi
