#!/usr/bin/env python3
"""Google Play Developer API for Cunner, from this Mac. The service account key is read from Key Vault through the
az CLI (the same account is a Release manager on the Play app). The vault and secret names come from api/.deploy.env
(VAULT and PLAY_KEY_SECRET), which is git-ignored. Nothing is written to disk.

  tools/play.py check                         open and discard an edit: proves access
  tools/play.py upload <bundle.aab> [notes]   upload the bundle, put it on the internal track, commit
  tools/play.py listing <listing.md>          set title, short and full description (en-ZA) from docs/play/listing.md
  tools/play.py images <kind> <files...>      upload icon | featureGraphic | phoneScreenshots (replaces existing)
  tools/play.py status                        tracks and their releases
"""
import base64
import json
import re
import subprocess
import sys
import time

import requests
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import padding

PACKAGE = "com.sequrin.cunner"
API = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
UPLOAD = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}"
LANG = "en-ZA"


def _deploy_env():
    import os
    env = {}
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "api", ".deploy.env")
    with open(path) as f:
        for line in f:
            if "=" in line and not line.startswith("#"):
                k, v = line.strip().split("=", 1)
                env[k] = v
    return env


_ENV = _deploy_env()
VAULT, SECRET = _ENV["VAULT"], _ENV.get("PLAY_KEY_SECRET", "play-integrity-key")


def _b64(b):
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def token():
    key = json.loads(subprocess.check_output(["az", "keyvault", "secret", "show", "--vault-name", VAULT, "--name", SECRET,
                                              "--query", "value", "-o", "tsv"]).decode())
    now = int(time.time())
    header = _b64(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
    claims = _b64(json.dumps({"iss": key["client_email"], "scope": "https://www.googleapis.com/auth/androidpublisher",
                              "aud": "https://oauth2.googleapis.com/token", "iat": now, "exp": now + 3600}).encode())
    private = serialization.load_pem_private_key(key["private_key"].encode(), password=None)
    sig = private.sign(f"{header}.{claims}".encode(), padding.PKCS1v15(), hashes.SHA256())
    r = requests.post("https://oauth2.googleapis.com/token", data={"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                                                    "assertion": f"{header}.{claims}.{_b64(sig)}"}, timeout=20)
    r.raise_for_status()
    return r.json()["access_token"]


class Play:
    def __init__(self):
        self.h = {"Authorization": f"Bearer {token()}"}

    def call(self, method, url, **kw):
        r = requests.request(method, url, headers={**self.h, **kw.pop("headers", {})}, timeout=120, **kw)
        if r.status_code >= 400:
            sys.exit(f"{method} {url}\n{r.status_code} {r.text[:800]}")
        return r.json() if r.text else {}

    def edit(self):
        return self.call("POST", f"{API}/edits")["id"]

    def commit(self, e):
        return self.call("POST", f"{API}/edits/{e}:commit")

    def check(self):
        e = self.edit()
        self.call("DELETE", f"{API}/edits/{e}")
        print("access ok: edit opened and discarded")

    def status(self):
        e = self.edit()
        for t in self.call("GET", f"{API}/edits/{e}/tracks").get("tracks", []):
            print(t["track"], json.dumps(t.get("releases", []), indent=1))
        self.call("DELETE", f"{API}/edits/{e}")

    def upload(self, path, notes=""):
        e = self.edit()
        with open(path, "rb") as f:
            b = self.call("POST", f"{UPLOAD}/edits/{e}/bundles?uploadType=media", data=f,
                          headers={"Content-Type": "application/octet-stream"})
        print("uploaded version code", b["versionCode"])
        release = {"versionCodes": [str(b["versionCode"])], "status": "completed"}
        if notes:
            release["releaseNotes"] = [{"language": LANG, "text": notes}]
        self.call("PUT", f"{API}/edits/{e}/tracks/internal", json={"track": "internal", "releases": [release]})
        print("internal track set;", self.commit(e))

    def listing(self, md):
        text = open(md).read()
        def field(name):
            m = re.search(r"## " + name + r".*?```\n(.*?)\n```", text, re.S)
            return m.group(1)
        body = {"language": LANG, "title": field("App name"), "shortDescription": field("Short description"),
                "fullDescription": field("Full description")}
        e = self.edit()
        self.call("PUT", f"{API}/edits/{e}/listings/{LANG}", json=body)
        print("listing set;", self.commit(e))

    def images(self, kind, files):
        e = self.edit()
        self.call("DELETE", f"{API}/edits/{e}/listings/{LANG}/{kind}")
        for p in files:
            with open(p, "rb") as f:
                r = self.call("POST", f"{UPLOAD}/edits/{e}/listings/{LANG}/{kind}?uploadType=media", data=f,
                              headers={"Content-Type": "image/png"})
            print(kind, p, r.get("image", {}).get("id"))
        print(self.commit(e))


if __name__ == "__main__":
    cmd, *args = sys.argv[1:] or ["check"]
    p = Play()
    if cmd == "check": p.check()
    elif cmd == "status": p.status()
    elif cmd == "upload": p.upload(args[0], args[1] if len(args) > 1 else "")
    elif cmd == "listing": p.listing(args[0])
    elif cmd == "images": p.images(args[0], args[1:])
    else: sys.exit(__doc__)
