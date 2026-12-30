#!/bin/bash
cd "$(dirname "$0")"
if ! (exec 3<>/dev/tcp/127.0.0.1/8800) 2>/dev/null; then
  python3 pc_mirror_server.py &
  sleep 1
else
  echo "Mirror server already running on port 8800."
fi
npx localtunnel --port 8800 --subdomain floral-pc-mirror-unique123
