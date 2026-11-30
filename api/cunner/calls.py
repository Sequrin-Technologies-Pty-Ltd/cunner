"""Distress calls: the one thing Cunner's server does.

When a trigger arrives (server.py), the person's emergency contacts are called one at a time, in the order they
chose. Each call reads the alert twice and asks the person to press 1 to confirm they have it. A confirmation ends
the calls; no answer, a busy line, voicemail or no key pressed moves on to the next contact, and after the last back
to the first, ROUNDS times in all. Every step is kept in a "calls" row for as long as the calls run, then the row is
deleted (purge, KEEP): Cunner does not keep who was called.

The calls are placed through a Twilio-compatible voice API (Caller). Cunner's own voice bridge answers the same
requests, so API_BASE pointing at it is the whole switch. The provider calls back two URLs under PUBLIC_URL:
/calls/status when a call ends and /calls/gather with the key pressed, both checked against the request signature.
If a status callback never arrives, sweep() (every half minute) moves the calls on.

Settings (Caller.from_env): VOICE_API_BASE, VOICE_ACCOUNT, VOICE_TOKEN (also checks the callbacks), VOICE_FROM (the
line's number, E.164), PUBLIC_URL (this API's base, https://api-cunner.sequrin.com). Optional: VOICE_NAME and
VOICE_LANGUAGE (the TTS voice for a real Twilio), SPOKEN_NAME (how "Cunner" is written so the voice says it right).
"""
import base64
import hashlib
import hmac
import json
import os
import secrets
from datetime import datetime, timedelta, timezone
from urllib.parse import parse_qsl, quote
from xml.sax.saxutils import escape, quoteattr

from . import http as stdhttp

ROUNDS = 2                       # times through the list before the calls stop unconfirmed
RING_SECONDS = 30                # how long each phone rings
STALE = timedelta(minutes=4)     # a call with no status callback by then is taken as not reached
GATHER_SECONDS = 8               # after the alert, how long to wait for a key
ENDED = {"completed", "no-answer", "busy", "failed", "canceled"}
MAX_CONTACTS = 5
RETRY_FOR = timedelta(minutes=30)  # how long calls are retried while the line is down
KEEP = timedelta(hours=2)        # a call row is deleted this long after it opened, finished or not
SPOKEN_NAME = "Sanna"            # Cunner is said "SAN-a" (the a as in "sun" said the South African way); the voice reads this spelling


class Caller:
    def __init__(self, account, token, sender, base, api, voice="Polly.Ayanda-Neural", language="en-ZA",
                 spoken=SPOKEN_NAME, http=None):
        self.account, self.token, self.sender, self.base = account, token, sender, base.rstrip("/")
        self.api = api.rstrip("/") + "/2010-04-01"
        self.auth = (account, token)
        self.voice, self.language, self.spoken = voice, language, spoken
        self.http = http or stdhttp

    @classmethod
    def from_env(cls, env=None, http=None):
        env = env if env is not None else os.environ
        need = ("VOICE_API_BASE", "VOICE_ACCOUNT", "VOICE_TOKEN", "VOICE_FROM", "PUBLIC_URL")
        if not all(env.get(k) for k in need):
            return None
        return cls(env["VOICE_ACCOUNT"], env["VOICE_TOKEN"], env["VOICE_FROM"], env["PUBLIC_URL"], env["VOICE_API_BASE"],
                   env.get("VOICE_NAME") or "Polly.Ayanda-Neural", env.get("VOICE_LANGUAGE") or "en-ZA",
                   env.get("SPOKEN_NAME") or SPOKEN_NAME, http)

    def url(self, path, **query):
        return f"{self.base}/calls/{path}?" + "&".join(f"{k}={quote(str(v), safe='')}" for k, v in sorted(query.items()))

    def place(self, to, twiml, status_url, priority="high"):
        """Starts a call; returns its sid. Raises on a refusal (bad number, line down), which counts as not reached.
        priority "low" marks a test call: the voice bridge hands free lines to real alerts first (X-Priority; a real
        Twilio ignores the header)."""
        r = self.http.post(f"{self.api}/Accounts/{self.account}/Calls.json", auth=self.auth, timeout=15,
                           data={"To": to, "From": self.sender, "Twiml": twiml, "Timeout": RING_SECONDS,
                                 "StatusCallback": status_url, "StatusCallbackMethod": "POST",
                                 "StatusCallbackEvent": "completed"}, headers={"X-Priority": priority})
        r.raise_for_status()
        return r.json()["sid"]

    def hangup(self, sid):
        try:
            self.http.post(f"{self.api}/Accounts/{self.account}/Calls/{sid}.json", auth=self.auth, timeout=15,
                           data={"Status": "completed"})
        except Exception:
            pass  # it may already have ended

    def valid(self, url, params, signature):
        """Twilio's request signature: HMAC-SHA1 of the URL and the sorted POST parameters, with the token."""
        data = url + "".join(k + v for k, v in sorted(params.items()))
        want = base64.b64encode(hmac.new(self.token.encode(), data.encode(), hashlib.sha1).digest()).decode()
        return bool(signature) and hmac.compare_digest(want, signature)

    def _say(self, text):
        return f"<Say voice={quoteattr(self.voice)} language={quoteattr(self.language)}>{escape(text)}</Say>"

    def twiml(self, script, gather_url):
        say, pause = self._say(script), '<Pause length="1"/>'
        return (f'<Response>{pause}<Gather numDigits="1" timeout="{GATHER_SECONDS}" action={quoteattr(gather_url)} method="POST">'
                f"{say}{pause}{say}</Gather>"
                f"{self._say(f'No key was pressed. {self.spoken} will call the next person. Goodbye.')}</Response>")

    def reply(self, text):
        return f"<Response>{self._say(text)}<Hangup/></Response>"

    def health(self):
        """Whether the voice line is up (the bridge's /health; a real Twilio is taken as up)."""
        if "api.twilio.com" in self.api:
            return True
        try:
            r = self.http.get(self.api.rsplit("/2010-04-01", 1)[0] + "/health", timeout=10)
            return r.status_code == 200 and bool(r.json().get("registered"))
        except Exception:
            return False


def script(holder, spoken=SPOKEN_NAME, test=False):
    """What the call says. Only that the person has signalled distress: no advice, no location, nothing else."""
    holder = " ".join((holder or "").split()) or "someone who listed you as an emergency contact"
    if test:
        return (f"This is a test call from {spoken}, for {holder}. {holder} has set you up as an emergency contact. "
                f"If they ever signal distress, {spoken} will call you like this. Press 1 to confirm you have this message. "
                f"If you do not, {spoken} will call the next person.")
    return (f"This is an automated call from {spoken}, for {holder}, who has signalled that they are in distress. "
            f"Press 1 to confirm you have this message. If you do not, {spoken} will call the next person.")


def _iso(t):
    return t.astimezone(timezone.utc).isoformat()


def start(db, caller, eid, contacts, text, now, test=False):
    """Opens the calls for a trigger. contacts: [{"name", "phone"}] in calling order. Returns the row."""
    row = {"id": eid, "contacts": json.dumps(contacts[:MAX_CONTACTS]), "script": text, "i": 0, "round": 0,
           "sid": None, "placed_at": None, "ack_at": None, "log": "[]", "opened": _iso(now), "test": bool(test)}
    if caller is None:
        row["status"] = "not_configured"
    elif not contacts:
        row["status"] = "no_contacts"
    else:
        row["status"] = "calling"
    db.put("calls", "all", eid, row)
    if row["status"] == "calling":
        row = _dial(db, caller, row, now)
    return row


def _log(row, entry):
    log = json.loads(row.get("log") or "[]")
    log.append(entry)
    row["log"] = json.dumps(log[-40:])


def provider_down(e):
    """Whether a failed call request was the line's failure, not the contact's: no answer from the provider, a 5xx
    (the bridge says 503 while its SIP line is not registered) or a 429. A 4xx otherwise is about the call itself,
    such as a number the provider will not dial."""
    status = getattr(e, "status", None)
    if status is None:
        status = getattr(getattr(e, "response", None), "status_code", None)
    return status is None or status >= 500 or status == 429


def _dial(db, caller, row, now):
    """Calls the current contact; a call refused for the contact (a bad number) moves straight on, while one the
    line could not place keeps the contact and waits (sweep retries, for RETRY_FOR). Stops after ROUNDS rounds."""
    contacts = json.loads(row["contacts"])
    for _ in range(len(contacts) * ROUNDS + 1):
        if row["round"] >= ROUNDS:
            row.update(status="exhausted", sid=None)
            db.put("calls", "all", row["id"], row)
            return row
        c = contacts[row["i"]]
        q = {"c": row["id"], "n": row["i"], "r": row["round"]}
        try:
            sid = caller.place(c["phone"], caller.twiml(row["script"], caller.url("gather", **q)), caller.url("status", **q),
                               "low" if row.get("test") else "high")
        except Exception as e:
            if provider_down(e):
                first = row.get("status") != "waiting"
                since = row.get("down_since") or _iso(now)
                if now - datetime.fromisoformat(since) >= RETRY_FOR:
                    row.update(status="failed", sid=None)
                    _log(row, {"at": _iso(now), "outcome": "calls could not be placed"})
                    db.put("calls", "all", row["id"], row)
                    return row
                row.update(status="waiting", sid=None, down_since=since)
                if first:
                    _log(row, {"at": _iso(now), "n": row["i"], "outcome": "line unavailable, retrying"})
                db.put("calls", "all", row["id"], row)
                return row
            _log(row, {"at": _iso(now), "n": row["i"], "outcome": "refused", "why": type(e).__name__})
            _next(row, len(contacts))
            continue
        row.update(status="calling", sid=sid, placed_at=_iso(now), down_since=None)
        _log(row, {"at": _iso(now), "n": row["i"], "outcome": "calling"})
        db.put("calls", "all", row["id"], row)
        return row
    return row


def _next(row, n):
    row["i"] += 1
    if row["i"] >= n:
        row["i"], row["round"] = 0, row["round"] + 1


def _current(row, n, r):
    return row.get("status") == "calling" and str(row["i"]) == str(n) and str(row["round"]) == str(r)


def advance(db, caller, row, now, outcome):
    contacts = json.loads(row["contacts"])
    log = json.loads(row.get("log") or "[]")
    if log and log[-1].get("outcome") == "calling":
        log[-1]["outcome"] = outcome
        row["log"] = json.dumps(log)
    _next(row, len(contacts))
    row["sid"] = None
    return _dial(db, caller, row, now)


def stop(db, caller, eid, now, why):
    row = db.get("calls", "all", eid)
    if not row or row.get("status") not in ("calling", "waiting"):
        return row
    if caller is not None and row.get("sid"):
        caller.hangup(row["sid"])
    row.update(status="stopped", sid=None, stopped_at=_iso(now), stopped_why=why)
    _log(row, {"at": _iso(now), "outcome": "stopped", "why": why})
    db.put("calls", "all", eid, row)
    return row


def sweep(db, caller, now):
    """Applies the callbacks that came in, retries while the line is down, and moves on calls whose status callback
    never came. Returns how many rows moved."""
    if caller is None:
        return 0
    apply_events(db, caller, now)
    moved = 0
    for _, row in db.query("calls", "all"):
        if row.get("status") == "waiting":
            _dial(db, caller, row, now)
            moved += 1
            continue
        if row.get("status") == "calling" and row.get("placed_at") and \
                now - datetime.fromisoformat(row["placed_at"]) >= STALE:
            if row.get("sid"):
                caller.hangup(row["sid"])
            advance(db, caller, row, now, "no callback")
            moved += 1
    return moved


def purge(db, now):
    """Deletes call rows KEEP after they opened, whatever their state: Cunner keeps no record of who was called."""
    cut, gone = now - KEEP, 0
    for rk, r in db.query("calls", "all"):
        if r.get("opened") and datetime.fromisoformat(r["opened"]) < cut:
            db.delete("calls", "all", rk)
            gone += 1
    for pk, rk, e in db.scan("callevents"):
        if e.get("at") and datetime.fromisoformat(e["at"]) < cut:
            db.delete("callevents", pk, rk)
    return gone


def webhook(db, caller, path, url, body, signature, now):
    """The provider's callbacks. Returns (status, body, content type). A callback is only recorded here; the sweep
    applies it, so a callback and the sweep can never overwrite each other's step."""
    if caller is None:
        return 404, "", "text/plain"
    params = dict(parse_qsl(body or "", keep_blank_values=True))
    if not caller.valid(url, params, signature):
        return 403, "", "text/plain"
    query = dict(parse_qsl(url.split("?", 1)[1] if "?" in url else ""))
    eid = query.get("c") or ""
    if path not in ("gather", "status"):
        return 404, "", "text/plain"
    row = db.get("calls", "all", eid) if eid else None
    if row:
        db.put("callevents", eid, f"{int(now.timestamp() * 1e6):017d}{secrets.token_hex(3)}",
               {"eid": eid, "kind": path, "n": str(query.get("n")), "r": str(query.get("r")),
                "digits": params.get("Digits"), "status": params.get("CallStatus"), "at": _iso(now)})
    if path == "gather":
        if row and _current(row, query.get("n"), query.get("r")) and params.get("Digits") == "1":
            return 200, caller.reply("Thank you. Your confirmation has been recorded. Goodbye."), "text/xml"
        return 200, caller.reply(f"{caller.spoken} will call the next person. Goodbye."), "text/xml"
    return 204, "", "text/plain"


def apply_events(db, caller, now):
    """Applies recorded callbacks in the order they came: a 1 pressed confirms and ends the calls; a call that ended
    without one moves on to the next person."""
    events = sorted(db.scan("callevents"), key=lambda x: x[1])
    for pk, rk, e in events:
        row = db.get("calls", "all", e["eid"])
        if row and _current(row, e.get("n"), e.get("r")):
            if e["kind"] == "gather" and e.get("digits") == "1":
                row.update(status="acknowledged", ack_by=row["i"], ack_at=e["at"], sid=None)
                _log(row, {"at": e["at"], "n": row["i"], "outcome": "confirmed"})
                db.put("calls", "all", e["eid"], row)
            elif e["kind"] == "status" and e.get("status") in ENDED:
                advance(db, caller, row, now, e["status"])
        db.delete("callevents", pk, rk)
    return len(events)
