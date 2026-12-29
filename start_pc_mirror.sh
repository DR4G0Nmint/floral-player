#!/bin/bash
cd "$(dirname "$0")"
python3 pc_mirror_server.py &
sleep 1
npx localtunnel --port 8800 --subdomain floral-pc-mirror-unique123
