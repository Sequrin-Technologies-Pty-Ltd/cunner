"""Cunner's API, on the voice VM beside the bridge (127.0.0.1:8090, reached through the Cloudflare Tunnel as
https://api-cunner.sequrin.com). Four things, nothing else:

  POST /install           {integrity_token, nonce}        -> {install_token}   a per-install credential
  GET  /install/nonce                                     -> {nonce}           the nonce the install token asks for
  POST /trigger           {install_token, name, contacts:[{name, phone}], test?}
                          header X-Integrity-Token: a Play Integrity token bound to the SHA-256 of the body
                                                          -> {id, status}      phones the contacts, in order
  POST /calls/status, /calls/gather                       the voice provider's signed callbacks
  GET  /health                                            -> {ok}             the line is up; nothing else

The trigger carries the contacts: Cunner keeps no list of anyone's contacts. The call row lives only while the
calls run (calls.KEEP), and the install table holds a hashed token, dates and counters, never a name or a number.

Limits (per install): one trigger per TRIGGER_EVERY, TRIGGERS_PER_DAY a day, one test call a day. Globally: real
alerts are capped at GLOBAL_PER_DAY a day as a brake on abuse of the line, and test calls at TESTS_PER_HOUR an hour so
a busy day of tests can never crowd out an alert (over the hour the app is told to try later). Settings beyond
calls.py's and integrity.py's: DB_PATH, LISTEN_PORT, LOG_LEVEL, GLOBAL_PER_DAY, TESTS_PER_HOUR."""
import hashlib
import hmac
import json
import logging
import os
import re
import secrets
import threading
import time
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from . import calls
from .integrity import Refused, Verifier
from .store import Store

log = logging.getLogger("cunner-api")

TRIGGER_EVERY = timedelta(minutes=10)
TRIGGERS_PER_DAY = 5
TESTS_PER_DAY = 1
GLOBAL_PER_DAY = int(os.environ.get("GLOBAL_PER_DAY") or 500)   # real alerts a day, all installs together
TESTS_PER_HOUR = int(os.environ.get("TESTS_PER_HOUR") or 120)   # test calls an hour, all installs together
NONCE_TTL = timedelta(minutes=10)
MAX_BODY = 16 * 1024
PHONE = re.compile(r"^\+[1-9]\d{7,14}$")  # E.164


def now_utc():
    return datetime.now(timezone.utc)


def _iso(t):
    return t.astimezone(timezone.utc).isoformat()


def _day(t):
    return t.astimezone(timezone.utc).strftime("%Y-%m-%d")


def _hour(t):
    return t.astimezone(timezone.utc).strftime("%Y-%m-%dT%H")


def _hash(token):
    return hashlib.sha256(token.encode()).hexdigest()


def request_hash(body_bytes):
    """What the app binds its trigger integrity token to: SHA-256 of the exact JSON body, base64url. The app computes
    the same over the bytes it sends."""
    import base64
    return base64.urlsafe_b64encode(hashlib.sha256(body_bytes).digest()).rstrip(b"=").decode()


def clean_contacts(raw):
    out = []
    for c in raw or []:
        if not isinstance(c, dict):
            continue
        phone = re.sub(r"[\s()-]", "", str(c.get("phone") or ""))
        name = " ".join(str(c.get("name") or "").split())[:60]
        if PHONE.match(phone):
            out.append({"name": name or "a contact", "phone": phone})
    return out[:calls.MAX_CONTACTS]


class Api:
    """The handlers, free of HTTP so the tests call them directly. Each returns (status, body dict or str, type)."""

    def __init__(self, db, caller, verifier, clock=now_utc):
        self.db, self.caller, self.verifier, self.clock = db, caller, verifier, clock
        self.lock = threading.Lock()

    # ---- install ----

    def nonce(self):
        now = self.clock()
        n = secrets.token_urlsafe(24)
        self.db.put("nonces", "all", n, {"at": _iso(now)})
        return 200, {"nonce": n}

    def install(self, body):
        now = self.clock()
        nonce = str(body.get("nonce") or "")
        row = self.db.get("nonces", "all", nonce) if nonce else None
        if not row or now - datetime.fromisoformat(row["at"]) > NONCE_TTL:
            return 400, {"error": "nonce unknown or expired"}
        self.db.delete("nonces", "all", nonce)
        try:
            self.verifier.verify(body.get("integrity_token"), nonce=nonce, now_ms=int(now.timestamp() * 1000))
        except Refused as e:
            log.info("install refused: %s", e)
            return 403, {"error": "integrity check failed"}
        token = secrets.token_urlsafe(32)
        self.db.put("installs", "all", _hash(token), {"issued": _iso(now), "triggers": 0, "tests": 0,
                                                      "last_trigger": None, "day": None, "day_triggers": 0, "day_tests": 0})
        return 200, {"install_token": token}

    # ---- trigger ----

    def trigger(self, body, body_bytes, integrity_token=None):
        now = self.clock()
        h = _hash(str(body.get("install_token") or ""))
        inst = self.db.get("installs", "all", h)
        if not inst:
            return 401, {"error": "unknown install"}
        try:
            self.verifier.verify(integrity_token or body.get("integrity_token"), request_hash=request_hash(body_bytes),
                                 now_ms=int(now.timestamp() * 1000))
        except Refused as e:
            log.info("trigger refused: %s", e)
            return 403, {"error": "integrity check failed"}
        contacts = clean_contacts(body.get("contacts"))
        if not contacts:
            return 400, {"error": "no valid contacts"}
        test = bool(body.get("test"))
        with self.lock:
            if inst.get("day") != _day(now):
                inst.update(day=_day(now), day_triggers=0, day_tests=0)
            if test:
                if inst["day_tests"] >= TESTS_PER_DAY:
                    return 429, {"error": "test call limit reached for today"}
                contacts = contacts[:1]
            else:
                open_row = self.db.get("calls", "all", inst.get("last_id") or "") if inst.get("last_trigger") and \
                    now - datetime.fromisoformat(inst["last_trigger"]) < TRIGGER_EVERY else None
                if open_row and open_row.get("status") in ("calling", "waiting"):
                    # a double press while the calls are still going: the same chain, not a second one. A chain that
                    # has ended (exhausted, confirmed, failed) does not block a new signal.
                    return 200, {"id": inst["last_id"], "status": open_row["status"], "note": "already calling"}
                if inst["day_triggers"] >= TRIGGERS_PER_DAY:
                    return 429, {"error": "trigger limit reached for today"}
            if test:
                hour = self.db.get("counters", "all", "tests:" + _hour(now)) or {"tests": 0}
                if hour["tests"] >= TESTS_PER_HOUR:
                    log.info("hourly test cap reached")
                    return 429, {"error": "test calls are busy right now, try again later"}
                hour["tests"] += 1
                self.db.put("counters", "all", "tests:" + _hour(now), hour)
            else:
                day = self.db.get("counters", "all", _day(now)) or {"triggers": 0}
                if day["triggers"] >= GLOBAL_PER_DAY:
                    log.warning("global daily cap reached")
                    return 503, {"error": "the service is over its daily limit"}
                day["triggers"] += 1
                self.db.put("counters", "all", _day(now), day)
            eid = secrets.token_urlsafe(12)
            inst["last_id"] = eid
            if test:
                inst["day_tests"] += 1
                inst["tests"] = inst.get("tests", 0) + 1
            else:
                inst["day_triggers"] += 1
                inst["triggers"] = inst.get("triggers", 0) + 1
                inst["last_trigger"] = _iso(now)
            self.db.put("installs", "all", h, inst)
        text = calls.script(str(body.get("name") or ""), self.caller.spoken if self.caller else calls.SPOKEN_NAME, test)
        row = calls.start(self.db, self.caller, eid, contacts, text, now, test)
        log.info("%s %s: %d contact(s), %s", "test" if test else "trigger", eid, len(contacts), row["status"])
        return 200, {"id": eid, "status": row["status"]}

    def status(self, eid, install_token):
        """The app may ask how its own last trigger went (nothing shows on screen during; this is for later)."""
        inst = self.db.get("installs", "all", _hash(install_token or ""))
        if not inst or inst.get("last_id") != eid:
            return 404, {"error": "unknown"}
        row = self.db.get("calls", "all", eid)
        if not row:
            return 200, {"id": eid, "status": "gone"}
        return 200, {"id": eid, "status": row["status"], "confirmed_by": row.get("ack_by")}

    # ---- callbacks and health ----

    def webhook(self, path, url, body, signature):
        return calls.webhook(self.db, self.caller, path, url, body, signature, self.clock())

    def health(self):
        ok = bool(self.caller) and self.caller.health()
        return (200 if ok else 503), {"ok": ok}

    # ---- the half-minute tick ----

    def tick(self):
        now = self.clock()
        calls.sweep(self.db, self.caller, now)
        calls.purge(self.db, now)
        for rk, r in self.db.query("nonces", "all"):
            if now - datetime.fromisoformat(r["at"]) > NONCE_TTL:
                self.db.delete("nonces", "all", rk)
        cut = _day(now - timedelta(days=7))
        for rk, _ in self.db.query("counters", "all"):
            if rk.replace("tests:", "")[:10] < cut:
                self.db.delete("counters", "all", rk)


def make_handler(api, public_url):
    class Handler(BaseHTTPRequestHandler):
        server_version = "cunner-api"

        def log_message(self, *a):
            pass

        def send(self, status, body, ctype="application/json"):
            data = (json.dumps(body) if ctype == "application/json" else body).encode()
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)

        def body(self):
            n = int(self.headers.get("Content-Length") or 0)
            if n > MAX_BODY:
                return None
            return self.rfile.read(n)

        def do_GET(self):
            path = self.path.split("?", 1)[0]
            if path == "/health":
                return self.send(*api.health())
            if path == "/install/nonce":
                return self.send(*api.nonce())
            m = re.fullmatch(r"/trigger/([\w-]+)", path)
            if m:
                return self.send(*api.status(m.group(1), self.headers.get("X-Install-Token")))
            self.send(404, {"error": "not found"})

        def do_POST(self):
            path = self.path.split("?", 1)[0]
            raw = self.body()
            if raw is None:
                return self.send(413, {"error": "too large"})
            if path in ("/calls/status", "/calls/gather"):
                status, body, ctype = api.webhook(path.rsplit("/", 1)[1], public_url.rstrip("/") + self.path,
                                                  raw.decode(errors="replace"), self.headers.get("X-Twilio-Signature"))
                return self.send(status, body, ctype)
            try:
                body = json.loads(raw.decode() or "{}")
                if not isinstance(body, dict):
                    raise ValueError
            except ValueError:
                return self.send(400, {"error": "bad json"})
            if path == "/install":
                return self.send(*api.install(body))
            if path == "/trigger":
                return self.send(*api.trigger(body, raw, self.headers.get("X-Integrity-Token")))
            self.send(404, {"error": "not found"})

    return Handler


def main():
    env = os.environ
    logging.basicConfig(level=env.get("LOG_LEVEL") or "INFO", format="%(asctime)s %(levelname)s %(message)s")
    db = Store(env.get("DB_PATH") or "/var/lib/cunner/cunner.db")
    caller = calls.Caller.from_env(env)
    if caller is None:
        log.warning("voice settings missing: triggers will be recorded as not_configured")
    verifier = Verifier.from_env(env)
    if verifier.mode == "off":
        log.warning("INTEGRITY_MODE=off: integrity tokens are not checked")
    api = Api(db, caller, verifier)

    def ticker():
        while True:
            time.sleep(30)
            try:
                api.tick()
            except Exception as e:
                log.warning("tick failed: %s", type(e).__name__)
    threading.Thread(target=ticker, daemon=True).start()
    port = int(env.get("LISTEN_PORT") or 8090)
    log.info("listening on 127.0.0.1:%d", port)
    ThreadingHTTPServer(("127.0.0.1", port), make_handler(api, env.get("PUBLIC_URL") or "")).serve_forever()


if __name__ == "__main__":
    main()
