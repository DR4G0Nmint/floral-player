#!/usr/bin/env python3
"""Encrypt a mirror URL and publish it to GitHub as a config file.

The app downloads this file from raw.githubusercontent.com, decrypts it with
the shared key, and uses the URL to reach the PC mirror. Anyone reading the
repository only sees encrypted bytes.
"""

import base64
import hashlib
import hmac
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

REPO = "DR4G0Nmint/floral-player"
PATH = "app/src/main/assets/route_7c9e2f4a.bin"
KEY_B64 = "8I+eWKSIK22rfTPTqDXjxAMBwLJEMrnQqi+rDadQE4s="


def encrypt(url: str) -> str:
    from cryptography.hazmat.primitives.ciphers.aead import AESGCM

    key = base64.b64decode(KEY_B64)
    nonce = os.urandom(12)
    ct = AESGCM(key).encrypt(nonce, url.encode(), None)
    return base64.b64encode(nonce + ct).decode()


def github_token() -> str | None:
    try:
        out = subprocess.run(
            ["git", "credential", "fill"],
            input="protocol=https\nhost=github.com\n\n",
            text=True,
            capture_output=True,
            check=True,
        ).stdout
    except Exception:
        out = ""
    for line in out.splitlines():
        if line.startswith("password="):
            return line.split("=", 1)[1]
    return os.environ.get("GITHUB_TOKEN")


def api(url: str, token: str, method: str = "GET", body=None):
    data = json.dumps(body).encode() if body is not None else None
    req = urllib.request.Request(url, method=method, data=data)
    req.add_header("Authorization", "token " + token)
    req.add_header("User-Agent", "floral-mirror-publish")
    req.add_header("Accept", "application/vnd.github+json")
    if data is not None:
        req.add_header("Content-Type", "application/json")
    return urllib.request.urlopen(req, timeout=20)


def main() -> int:
    if len(sys.argv) < 2:
        print("usage: publish_mirror_url.py <https-url>", file=sys.stderr)
        return 2
    url = sys.argv[1].strip()
    if not url.startswith("https://") or ".loca.lt" not in url:
        print("not a loca.lt https URL", file=sys.stderr)
        return 2

    token = github_token()
    if not token:
        print("no GitHub token found", file=sys.stderr)
        return 1

    content = encrypt(url)
    api_url = "https://api.github.com/repos/{}/contents/{}".format(REPO, PATH)
    sha = None
    try:
        with api(api_url + "?ref=main", token) as r:
            info = json.load(r)
            sha = info.get("sha")
            if info.get("content"):
                existing = base64.b64decode(info["content"]).decode().strip()
                if existing == content.strip():
                    print("Route file already up to date.")
                    return 0
    except urllib.error.HTTPError as e:
        if e.code != 404:
            raise

    body = {
        "message": "Update mirror route",
        "content": base64.b64encode((content + "\n").encode()).decode(),
        "branch": "main",
    }
    if sha:
        body["sha"] = sha
    with api(api_url, token, "PUT", body) as r:
        json.load(r)
    print("Published mirror route to", PATH)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())