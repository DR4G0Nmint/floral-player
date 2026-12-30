#!/bin/bash
cd "$(dirname "$0")"
if ! (exec 3<>/dev/tcp/127.0.0.1/8800) 2>/dev/null; then
  python3 pc_mirror_server.py &
  sleep 1
else
  echo "Mirror server already running on port 8800."
fi

LOG="${TMPDIR:-/tmp}/floral_mirror_tunnel.log"
: > "$LOG"
npx localtunnel --port 8800 --subdomain floral-pc-mirror-unique123 > >(tee -a "$LOG") 2>&1 &
LT_PID=$!

URL=""
for _ in $(seq 1 60); do
  URL=$(grep -aoE 'https://[A-Za-z0-9.-]+\.loca\.lt' "$LOG" | tail -1)
  [ -n "$URL" ] && break
  sleep 0.5
done
if [ -n "$URL" ]; then
  python3 publish_mirror_url.py "$URL" || echo "Warning: could not publish the mirror URL."
else
  echo "Warning: no tunnel URL detected."
fi
wait "$LT_PID"