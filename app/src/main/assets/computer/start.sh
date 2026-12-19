#!/bin/sh
# Keeps echod running. The sandbox entrypoint calls this in a loop, so after a pause/resume
# (which stops every process but keeps files) the daemon comes back on its own.
HOME_DIR=/opt/echoflow
[ -f "$HOME_DIR/.setup-v1" ] || exit 0
if ! pgrep -f "[p]ython3 $HOME_DIR/echod.py" >/dev/null 2>&1; then
  # In its own session, so it outlives the command that started it (Docker ends a command's
  # whole process group when the command returns).
  if command -v setsid >/dev/null 2>&1; then
    setsid nohup python3 "$HOME_DIR/echod.py" >>"$HOME_DIR/echod.log" 2>&1 < /dev/null &
  else
    nohup python3 "$HOME_DIR/echod.py" >>"$HOME_DIR/echod.log" 2>&1 &
  fi
  sleep 0.5
fi
