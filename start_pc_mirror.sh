#!/bin/bash
cd "$(dirname "$0")"

# Make sure TMPDIR is never empty.
if [ -z "${TMPDIR:-}" ]; then
  TMPDIR="/tmp"
fi
export TMPDIR

# --- server (keep it alive) ---
start_server() {
  if (exec 3<>/dev/tcp/127.0.0.1/8800) 2>/dev/null; then
    return 0
  fi
  nohup python3 pc_mirror_server.py >> pc_mirror.out 2>&1 &
  SERVER_PID=$!
  sleep 1
  if (exec 3<>/dev/tcp/127.0.0.1/8800) 2>/dev/null; then
    echo "Mirror server started (pid $SERVER_PID)."
  else
    echo "Warning: mirror server did not start."
  fi
}

start_server

LOG="$TMPDIR/floral_mirror_tunnel.log"
: > "$LOG"

PUBLISH() {
  local url="$1"
  echo "your url is: $url"
  python3 publish_mirror_url.py "$url" || echo "Warning: could not publish the mirror URL."
}

# --- tunnel with auto-restart ---
LAST_URL=""
while true; do
  : > "$LOG"
  npx --yes localtunnel --port 8800 > >(tee -a "$LOG") 2>&1 &
  LT_PID=$!

  URL=""
  for _ in $(seq 1 60); do
    URL=$(grep -aoE 'https://[A-Za-z0-9.-]+\.loca\.lt' "$LOG" 2>/dev/null | tail -1)
    [ -n "$URL" ] && break
    if ! kill -0 "$LT_PID" 2>/dev/null; then
      break
    fi
    sleep 0.5
  done

  if [ -n "$URL" ]; then
    if [ "$URL" != "$LAST_URL" ]; then
      LAST_URL="$URL"
      PUBLISH "$URL"
    fi
  else
    echo "Warning: no tunnel URL detected."
  fi

  # Keep the tunnel running; if it exits, restart.
  wait "$LT_PID" 2>/dev/null
  echo "Tunnel exited; restarting in 3s..."
  # Make sure the server is still up.
  start_server
  sleep 3
done