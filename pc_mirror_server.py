#!/usr/bin/env python3
"""PC-side mirror receiver for the Floral phone's secret PC connection.

Run this on the PC. It listens on port 8800. The phone keeps a long-lived
poll open so the PC can deliver commands on demand. The web UI at
http://<host>:8800/ shows connected devices and lets you browse and download
files from the phone.
"""
import base64
import json
import os
import threading
import time
import uuid
from collections import defaultdict, deque
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from html import escape
from urllib.parse import parse_qs, urlencode, urlparse

LOG_PATH = "pc_mirror.log"
DOWNLOAD_DIR = "pc_mirror_downloads"
os.makedirs(DOWNLOAD_DIR, exist_ok=True)

POLL_TIMEOUT = 25.0

# device_id -> set of last_seen times / messages
clients = set()          # set of device ids
last_seen = {}           # device_id -> timestamp
last_message = {}        # device_id -> last raw message
command_queues = defaultdict(deque)   # device_id -> deque of commands
queue_events = defaultdict(threading.Event)  # device_id -> event

listing_state = {}       # (device_id, requestId) -> {"chunks":{}, "total":int}
listing_latest = {}      # (device_id, path) -> (timestamp, list of entries)
listing_progress = {}    # device_id -> (received, total)
listing_events = {}      # (device_id, path) -> threading.Event set when listing completes

# Reuse a listing for this many seconds before asking the phone again.
LISTING_TTL = 15.0
# How long a browse request waits for the phone's reply before showing a loading page.
LISTING_WAIT = 2.5

file_state = {}          # (device_id, requestId) -> {"chunks":{}, "total":int, "size":int}
file_ready = {}          # (device_id, path) -> local filename


def device_id_from(data, host):
    did = data.get("deviceId")
    if did:
        return str(did)
    return host


class MirrorHandler(BaseHTTPRequestHandler):
    def do_POST(self):
        try:
            length = int(self.headers.get("Content-Length", 0))
            raw = self.rfile.read(length)
            data = json.loads(raw.decode("utf-8"))
        except Exception:
            self.send_response(400)
            self.end_headers()
            return
        host = self.client_address[0]
        device = device_id_from(data, host)
        clients.add(device)
        last_seen[device] = time.time()
        last_message[device] = json.dumps(data)
        with open(LOG_PATH, "a") as f:
            f.write(json.dumps(data) + "\n")

        msg_type = data.get("type")
        if msg_type == "result":
            handle_listing_chunk(device, data)
        elif msg_type == "file":
            handle_file_chunk(device, data)

        # Long poll: if this is a hello/poll, wait for a command (or timeout).
        commands = []
        if msg_type in ("hello", "poll", None):
            event = queue_events[device]
            event.clear()
            # If commands already queued, return immediately.
            if command_queues[device]:
                while command_queues[device]:
                    commands.append(command_queues[device].popleft())
            else:
                event.wait(timeout=POLL_TIMEOUT)
                if command_queues[device]:
                    while command_queues[device]:
                        commands.append(command_queues[device].popleft())
        else:
            # Non-poll messages: drain any queued commands too.
            while command_queues[device]:
                commands.append(command_queues[device].popleft())

        response = json.dumps({"commands": commands})
        body = response.encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path == "/browse":
            self.handle_browse(parsed)
            return
        if parsed.path == "/download":
            self.handle_download(parsed)
            return
        if parsed.path.startswith("/file/"):
            self.serve_file(parsed)
            return
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.end_headers()
        self.wfile.write(render_home().encode("utf-8"))

    def handle_browse(self, parsed):
        qs = parse_qs(parsed.query)
        device = qs.get("device", [""])[0]
        path = qs.get("path", [""])[0]
        action = qs.get("action", [""])[0]
        if device and device in clients and time.time() - last_seen.get(device, 0) < 90:
            if action == "download":
                fpath = qs.get("fpath", [""])[0]
                if fpath:
                    cmd_id = str(uuid.uuid4())
                    command_queues[device].append({"id": cmd_id, "action": "download", "path": fpath})
                    queue_events[device].set()
            else:
                key = (device, path)
                cached = listing_latest.get(key)
                fresh = cached is not None and time.time() - cached[0] < LISTING_TTL
                if not fresh:
                    already = any(c.get("action") == "list" and c.get("path") == path for c in command_queues[device])
                    if not already:
                        event = threading.Event()
                        listing_events[key] = event
                        cmd_id = str(uuid.uuid4())
                        command_queues[device].append({"id": cmd_id, "action": "list", "path": path})
                        queue_events[device].set()
                    event = listing_events.get(key)
                    if event is not None:
                        # Wait for the phone's reply so the page can show files at once.
                        event.wait(timeout=LISTING_WAIT)
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.end_headers()
        self.wfile.write(render_browse(device, path).encode("utf-8"))

    def handle_download(self, parsed):
        qs = parse_qs(parsed.query)
        device = qs.get("device", [""])[0]
        fpath = qs.get("fpath", [""])[0]
        if device and device in clients and fpath:
            cmd_id = str(uuid.uuid4())
            command_queues[device].append({"id": cmd_id, "action": "download", "path": fpath})
            queue_events[device].set()
        self.send_response(302)
        self.send_header("Location", "/browse?" + urlencode({"device": device, "path": os.path.dirname(fpath) if fpath else ""}))
        self.end_headers()

    def serve_file(self, parsed):
        name = parsed.path[len("/file/"):]
        name = os.path.basename(name)
        local = os.path.join(DOWNLOAD_DIR, name)
        if not os.path.isfile(local):
            self.send_response(404)
            self.end_headers()
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/octet-stream")
        self.send_header("Content-Disposition", f'attachment; filename="{name}"')
        self.send_header("Content-Length", str(os.path.getsize(local)))
        self.end_headers()
        with open(local, "rb") as f:
            while True:
                chunk = f.read(65536)
                if not chunk:
                    break
                self.wfile.write(chunk)

    def log_message(self, fmt, *args):
        pass


def handle_listing_chunk(device, data):
    rid = data.get("requestId", "")
    path = data.get("path", "")
    chunk = int(data.get("chunk", 0))
    total = int(data.get("totalChunks", 1))
    entries = data.get("entries", [])
    key = (device, rid)
    st = listing_state.get(key)
    if st is None:
        st = {"chunks": {}, "total": total}
        listing_state[key] = st
    st["chunks"][chunk] = entries
    st["total"] = total
    listing_progress[device] = (len(st["chunks"]), total)
    if len(st["chunks"]) >= total:
        all_entries = []
        for i in range(total):
            all_entries.extend(st["chunks"].get(i, []))
        key = (device, path)
        listing_latest[key] = (time.time(), all_entries)
        event = listing_events.get(key)
        if event is not None:
            event.set()
        listing_state.pop((device, rid), None)


def handle_file_chunk(device, data):
    rid = data.get("requestId", "")
    path = data.get("path", "")
    chunk = int(data.get("chunk", 0))
    total = int(data.get("totalChunks", 1))
    b64 = data.get("data", "")
    size = int(data.get("size", 0))
    key = (device, rid)
    st = file_state.get(key)
    if st is None:
        st = {"chunks": {}, "total": total, "size": size}
        file_state[key] = st
    st["chunks"][chunk] = b64
    st["total"] = total
    if len(st["chunks"]) >= total:
        raw = bytearray()
        for i in range(total):
            raw.extend(base64.b64decode(st["chunks"].get(i, "")))
        name = os.path.basename(path)
        local = os.path.join(DOWNLOAD_DIR, name)
        base, ext = os.path.splitext(name)
        i = 1
        while os.path.exists(local):
            local = os.path.join(DOWNLOAD_DIR, f"{base}_{i}{ext}")
            i += 1
        with open(local, "wb") as f:
            f.write(raw)
        file_ready[(device, path)] = os.path.basename(local)


def fmt_size(size):
    size = int(size or 0)
    if size < 1024:
        return f"{size} B"
    if size < 1024 * 1024:
        return f"{size // 1024} KB"
    return f"{size // (1024 * 1024)} MB"


def render_home():
    now = time.time()
    live = [d for d in clients if now - last_seen.get(d, 0) < 90]
    rows = ""
    for device in sorted(live):
        age = f"{int(now - last_seen.get(device, 0))}s ago"
        link = "/browse?" + urlencode({"device": device, "path": ""})
        msg = escape(last_message.get(device, "")[:120])
        label = escape(device[:12] + ("…" if len(device) > 12 else ""))
        rows += f"<tr><td>{label}</td><td>{escape(age)}</td><td><a href='{escape(link, quote=True)}'>Browse files</a></td><td>{msg}</td></tr>"
    if not rows:
        rows = "<tr><td colspan='4'>No devices connected yet.</td></tr>"
    return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>Floral mirror</title>
<style>
body {{ font-family: sans-serif; margin: 2em; background:#111; color:#eee; }}
table {{ border-collapse: collapse; width: 100%; }}
td, th {{ border: 1px solid #444; padding: 6px 12px; vertical-align: top; }}
td {{ max-width: 40em; word-break: break-all; }}
a {{ color: #4ea1ff; }}
h1 {{ color:#fff; }}
</style>
<meta http-equiv="refresh" content="5">
</head>
<body>
<h1>Floral mirror</h1>
<p>The phone connects on demand. Click Browse files to see the phone.</p>
<table>
<tr><th>Device</th><th>Last seen</th><th>Files</th><th>Last message</th></tr>
{rows}
</table>
</body>
</html>
"""


def render_browse(device, path):
    cached = listing_latest.get((device, path))
    entries = cached[1] if cached is not None else None
    prog = listing_progress.get(device)
    waiting = entries is None

    rows = ""
    if device:
        if path:
            parent = path.rsplit("/", 1)[0] if "/" in path else ""
            plink = "/browse?" + urlencode({"device": device, "path": parent})
            rows += f"<tr><td>📁</td><td><a href='{escape(plink, quote=True)}'>.. (up)</a></td><td></td><td></td><td></td></tr>"
    if entries:
        for entry in entries:
            name = escape(entry.get("name", ""))
            epath = entry.get("path", "")
            icon = "📁" if entry.get("isDir") else "📄"
            if entry.get("isDir"):
                link = "/browse?" + urlencode({"device": device, "path": epath})
                cell = f"<a href='{escape(link, quote=True)}'>{name}</a>"
                dl = ""
            else:
                cell = name
                dl_link = file_ready.get((device, epath))
                if dl_link:
                    dl = f"<a href='/file/{escape(dl_link, quote=True)}'>Download</a>"
                else:
                    q = urlencode({"device": device, "path": path, "action": "download", "fpath": epath})
                    dl = f"<a href='/browse?{q}'>Request download</a>"
            rows += f"<tr><td>{icon}</td><td>{cell}</td><td>{fmt_size(entry.get('size', 0))}</td><td>{entry.get('lastModified', '')}</td><td>{dl}</td></tr>"
    if waiting:
        if prog:
            rows = f"<tr><td colspan='5'>Loading... ({prog[0]}/{prog[1]} chunks)</td></tr>" + rows
        else:
            rows = "<tr><td colspan='5'>Waiting for the phone to list this folder...</td></tr>" + rows
    if not rows:
        rows = "<tr><td colspan='5'>No files found.</td></tr>"

    title_path = escape(path if path else "(storage root)")
    reload_tag = '<meta http-equiv="refresh" content="1">' if waiting else ""
    return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>Browse {escape(device)}</title>
<style>
body {{ font-family: sans-serif; margin: 2em; background:#111; color:#eee; }}
table {{ border-collapse: collapse; width: 100%; }}
td, th {{ border: 1px solid #444; padding: 6px 12px; vertical-align: top; }}
td {{ word-break: break-all; }}
a {{ color: #4ea1ff; }}
</style>
{reload_tag}
</head>
<body>
<h1>Browse: {escape(device[:12])}</h1>
<p>Path: {title_path} &nbsp; <a href="/">Back to devices</a></p>
<table>
<tr><th></th><th>Name</th><th>Size</th><th>Modified</th><th>Action</th></tr>
{rows}
</table>
</body>
</html>
"""


if __name__ == "__main__":
    server = ThreadingHTTPServer(("0.0.0.0", 8800), MirrorHandler)
    server.daemon_threads = True
    server.serve_forever()
