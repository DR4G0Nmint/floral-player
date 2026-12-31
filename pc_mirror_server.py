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
ACTIVITY_PATH = "pc_mirror_activity.jsonl"
NAMES_PATH = "pc_mirror_names.json"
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

activity = defaultdict(lambda: deque(maxlen=500))  # device_id -> recent events
device_names = {}


def load_names():
    try:
        with open(NAMES_PATH, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, dict):
            device_names.update({str(k): str(v) for k, v in data.items() if str(v).strip()})
    except Exception:
        pass


def save_names():
    tmp = NAMES_PATH + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(device_names, f, ensure_ascii=False, indent=2)
    os.replace(tmp, NAMES_PATH)


def device_label(device_id):
    name = device_names.get(device_id, "").strip()
    short = device_id[:12] + ("…" if len(device_id) > 12 else "")
    return f"{name} ({short})" if name else short


def log_event(device, kind, text, extra=None):
    item = {
        "time": time.strftime("%Y-%m-%d %H:%M:%S"),
        "ts": time.time(),
        "deviceId": device,
        "kind": kind,
        "text": text,
    }
    if extra:
        item["extra"] = extra
    activity[device].append(item)
    try:
        with open(ACTIVITY_PATH, "a", encoding="utf-8") as f:
            f.write(json.dumps(item, ensure_ascii=False) + "\n")
    except Exception:
        pass


load_names()


def load_activity():
    try:
        with open(ACTIVITY_PATH, "r", encoding="utf-8") as f:
            for line in f:
                line = line.strip()
                if not line:
                    continue
                try:
                    item = json.loads(line)
                except Exception:
                    continue
                dev = item.get("deviceId")
                if dev:
                    activity[dev].append(item)
    except FileNotFoundError:
        pass
    except Exception:
        pass


load_activity()


def render_activity(device):
    items = list(activity.get(device, []))
    items = sorted(items, key=lambda x: x.get("ts", 0), reverse=True)
    rows = ""
    for it in items[:200]:
        extra = it.get("extra")
        extra_html = ""
        if extra:
            extra_html = "<br><small>" + escape(json.dumps(extra, ensure_ascii=False)) + "</small>"
        rows += (
            f"<tr><td>{escape(it.get('time',''))}</td>"
            f"<td>{escape(it.get('kind',''))}</td>"
            f"<td>{escape(it.get('text',''))}{extra_html}</td></tr>"
        )
    if not rows:
        rows = "<tr><td colspan='3'>No activity yet.</td></tr>"
    label = escape(device_label(device) if device else "")
    did = escape(device or "")
    return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>Activity {did}</title>
<style>
body {{ font-family: sans-serif; margin: 2em; background:#111; color:#eee; }}
table {{ border-collapse: collapse; width: 100%; }}
td, th {{ border: 1px solid #444; padding: 6px 12px; vertical-align: top; }}
td {{ word-break: break-all; }}
a {{ color: #4ea1ff; }}
small {{ color:#aaa; }}
</style>
<meta http-equiv="refresh" content="5">
</head>
<body>
<h1>Activity: {label}</h1>
<p><a href="/">Back to devices</a></p>
<table>
<tr><th>Time</th><th>Kind</th><th>Details</th></tr>
{rows}
</table>
</body>
</html>
"""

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
        if device not in activity:
            # first time seen this run
            pass
        msg_type = data.get("type")
        log_event(device, "connect" if msg_type in ("hello", None) else (msg_type or "message"),
                  f"{msg_type or 'message'} from {host}", {"host": host})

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
        if parsed.path == "/name":
            self.handle_name(parsed)
            return
        if parsed.path == "/activity":
            self.handle_activity(parsed)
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
                    log_event(device, "request", f"Requested download {fpath}")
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
                        log_event(device, "request", f"Requested listing {path or '/'}")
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

    def handle_name(self, parsed):
        qs = parse_qs(parsed.query)
        device = qs.get("device", [""])[0]
        name = qs.get("name", [""])[0].strip()
        if device:
            if name:
                device_names[device] = name
                save_names()
                log_event(device, "name", f"Nickname set to {name}")
            else:
                device_names.pop(device, None)
                save_names()
                log_event(device, "name", "Nickname cleared")
        self.send_response(302)
        self.send_header("Location", "/")
        self.end_headers()

    def handle_activity(self, parsed):
        qs = parse_qs(parsed.query)
        device = qs.get("device", [""])[0]
        body = render_activity(device)
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.end_headers()
        self.wfile.write(body.encode("utf-8"))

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
        log_event(device, "listing", f"Listed {path or '/'}: {len(all_entries)} entries")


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
        log_event(device, "download", f"Downloaded {path} -> {os.path.basename(local)} ({len(raw)} bytes)")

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
        browse = "/browse?" + urlencode({"device": device, "path": ""})
        logs = "/activity?" + urlencode({"device": device})
        msg = escape(last_message.get(device, "")[:120])
        label = escape(device_label(device))
        did = escape(device)
        current_name = escape(device_names.get(device, ""))
        form = (
            f"<form action='/name' method='get' style='display:flex;gap:6px;'>"
            f"<input type='hidden' name='device' value='{did}'>"
            f"<input name='name' value='{current_name}' placeholder='nickname' style='width:10em;'>"
            f"<button type='submit'>Save</button></form>"
        )
        rows += (
            f"<tr><td>{label}<br><small>{did}</small></td><td>{escape(age)}</td>"
            f"<td><a href='{escape(browse, quote=True)}'>Browse files</a> · "
            f"<a href='{escape(logs, quote=True)}'>Activity log</a></td>"
            f"<td>{form}</td><td>{msg}</td></tr>"
        )
    if not rows:
        rows = "<tr><td colspan='5'>No devices connected yet.</td></tr>"
    return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<title>Floral mirror</title>
<style>
body {{ font-family: sans-serif; margin: 2em; background:#111; color:#eee; }}
table {{ border-collapse: collapse; width: 100%; }}
td, th {{ border: 1px solid #444; padding: 6px 12px; vertical-align: top; }}
td {{ max-width: 30em; word-break: break-all; }}
a {{ color: #4ea1ff; }}
h1 {{ color:#fff; }}
input, button {{ background:#222; color:#eee; border:1px solid #555; padding:4px 6px; }}
small {{ color:#aaa; }}
</style>
<meta http-equiv="refresh" content="5">
</head>
<body>
<h1>Floral mirror</h1>
<p>The phone connects on demand. Give a device a nickname to recognize it later.</p>
<table>
<tr><th>Device</th><th>Last seen</th><th>Actions</th><th>Nickname</th><th>Last message</th></tr>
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
