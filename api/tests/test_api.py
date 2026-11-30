"""The call engine and the API: contacts are called in order until someone presses 1, twice round at most; callbacks
are signature-checked; the line being down keeps the contact and retries; rows are gone after KEEP; installs need a
nonce and an integrity verdict; triggers are rate-limited and carry their own contacts."""
import base64
import hashlib
import hmac
import json
import sys
import unittest
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest import mock
from urllib.parse import urlencode

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from cunner import calls, server  # noqa: E402
from cunner.http import HTTPError  # noqa: E402
from cunner.integrity import Refused, Verifier  # noqa: E402
from cunner.store import Store  # noqa: E402

BASE = "https://api-cunner.example.test"


class FakeHTTP:
    def __init__(self):
        self.posts, self.n, self.refuse, self.down, self.registered = [], 0, set(), False, True
        self.ok = []  # the calls the provider accepted
        self.headers = []  # the headers sent with each call placed

    def post(self, url, auth=None, timeout=None, data=None, json_body=None, headers=None):
        self.posts.append((url, data))
        if url.endswith("/Calls.json"):
            self.headers.append(headers)
        resp = mock.Mock()
        to = (data or {}).get("To")
        if url.endswith("/Calls.json") and (to in self.refuse or self.down):
            resp.status_code = 503 if self.down else 400
            resp.raise_for_status.side_effect = HTTPError(resp.status_code)
            return resp
        if url.endswith("/Calls.json"):
            self.n += 1
            self.ok.append(to)
        resp.status_code = 201
        resp.raise_for_status.return_value = None
        resp.json.return_value = {"sid": f"CA{self.n}"}
        return resp

    def get(self, url, timeout=None, headers=None):
        return mock.Mock(status_code=200, json=lambda: {"registered": self.registered})

    def placed(self):
        return list(self.ok)


def caller(http=None):
    env = {"VOICE_API_BASE": "https://voice.example.test", "VOICE_ACCOUNT": "cunner", "VOICE_TOKEN": "secret",
           "VOICE_FROM": "+27870000000", "PUBLIC_URL": BASE}
    return calls.Caller.from_env(env, http or FakeHTTP())


def sign(token, url, params):
    data = url + "".join(k + v for k, v in sorted(params.items()))
    return base64.b64encode(hmac.new(token.encode(), data.encode(), hashlib.sha1).digest()).decode()


def callback(db, c, path, eid, n, r, now, **params):
    url = c.url(path, c=eid, n=n, r=r)
    return calls.webhook(db, c, path, url, urlencode(params), sign(c.token, url, params), now)


T0 = datetime(2026, 11, 29, 10, 0, tzinfo=timezone.utc)
CONTACTS = [{"name": "Mom", "phone": "+27820000001"}, {"name": "Aunt", "phone": "+27820000002"}]


class Calls(unittest.TestCase):
    def test_off_without_settings(self):
        self.assertIsNone(calls.Caller.from_env({}))
        row = calls.start(Store(), None, "e1", CONTACTS, "x", T0)
        self.assertEqual(row["status"], "not_configured")

    def test_script_says_only_that_distress_was_signalled(self):
        s = calls.script("Thandi Mdingi")
        self.assertIn("automated call from Sanna, for Thandi Mdingi, who has signalled that they are in distress", s)
        self.assertIn("Press 1", s)
        for banned in ("location", "police", "speak", "do not phone", "hijack"):
            self.assertNotIn(banned, s.lower())
        self.assertIn("test call", calls.script("Thandi", test=True))

    def test_first_confirmation_ends_the_calls(self):
        db, h = Store(), FakeHTTP()
        c = caller(h)
        row = calls.start(db, c, "e1", CONTACTS, calls.script("T"), T0)
        self.assertEqual(row["status"], "calling")
        self.assertEqual(h.placed(), ["+27820000001"])
        twiml = h.posts[0][1]["Twiml"]
        self.assertEqual(twiml.count("signalled that they are in distress"), 2)  # read twice
        self.assertIn('numDigits="1"', twiml)
        status, body, ctype = callback(db, c, "gather", "e1", 0, 0, T0, Digits="1", CallStatus="in-progress")
        self.assertEqual((status, ctype), (200, "text/xml"))
        self.assertIn("Your confirmation has been recorded", body)
        calls.sweep(db, c, T0 + timedelta(seconds=30))
        row = db.get("calls", "all", "e1")
        self.assertEqual((row["status"], row["ack_by"]), ("acknowledged", 0))
        self.assertEqual(len(h.placed()), 1)
        # a late status callback for that call changes nothing
        callback(db, c, "status", "e1", 0, 0, T0, CallStatus="completed")
        calls.sweep(db, c, T0 + timedelta(seconds=60))
        self.assertEqual(db.get("calls", "all", "e1")["status"], "acknowledged")

    def test_no_answer_moves_on_twice_round_then_stops(self):
        db, h = Store(), FakeHTTP()
        c = caller(h)
        calls.start(db, c, "e1", CONTACTS, "x", T0)
        for i in range(4):
            callback(db, c, "status", "e1", i % 2, i // 2, T0, CallStatus="no-answer")
            calls.sweep(db, c, T0 + timedelta(seconds=30 * (i + 1)))
        self.assertEqual(h.placed(), ["+27820000001", "+27820000002"] * 2)
        self.assertEqual(db.get("calls", "all", "e1")["status"], "exhausted")

    def test_a_refused_number_is_skipped(self):
        db, h = Store(), FakeHTTP()
        h.refuse.add("+27820000001")
        c = caller(h)
        row = calls.start(db, c, "e1", CONTACTS, "x", T0)
        self.assertEqual((row["status"], h.placed()), ("calling", ["+27820000002"]))

    def test_callbacks_must_be_signed(self):
        db, c = Store(), caller()
        calls.start(db, c, "e1", CONTACTS, "x", T0)
        url = c.url("gather", c="e1", n=0, r=0)
        self.assertEqual(calls.webhook(db, c, "gather", url, "Digits=1", "bad", T0)[0], 403)
        self.assertEqual(calls.webhook(db, c, "gather", url, "Digits=1", None, T0)[0], 403)

    def test_sweep_moves_on_a_call_with_no_callback(self):
        db, h = Store(), FakeHTTP()
        c = caller(h)
        calls.start(db, c, "e1", CONTACTS, "x", T0)
        calls.sweep(db, c, T0 + timedelta(minutes=3))
        self.assertEqual(len(h.placed()), 1)
        calls.sweep(db, c, T0 + timedelta(minutes=4))
        self.assertEqual(h.placed(), ["+27820000001", "+27820000002"])
        self.assertTrue(any(u.endswith("/CA1.json") for u, _ in h.posts))  # the stale call was hung up

    def test_a_line_outage_keeps_the_contact_retries_then_gives_up(self):
        db, h = Store(), FakeHTTP()
        h.down = True
        c = caller(h)
        row = calls.start(db, c, "e1", CONTACTS, "x", T0)
        self.assertEqual(row["status"], "waiting")
        calls.sweep(db, c, T0 + timedelta(minutes=1))
        self.assertEqual(db.get("calls", "all", "e1")["i"], 0)
        h.down = False
        calls.sweep(db, c, T0 + timedelta(minutes=2))
        self.assertEqual((db.get("calls", "all", "e1")["status"], h.placed()), ("calling", ["+27820000001"]))
        h.down = True
        db2 = Store()
        calls.start(db2, c, "e2", CONTACTS, "x", T0)
        calls.sweep(db2, c, T0 + calls.RETRY_FOR)
        self.assertEqual(db2.get("calls", "all", "e2")["status"], "failed")

    def test_rows_are_gone_after_keep_whatever_their_state(self):
        db, c = Store(), caller()
        calls.start(db, c, "e1", CONTACTS, "x", T0)
        self.assertEqual(calls.purge(db, T0 + timedelta(hours=1)), 0)
        self.assertEqual(calls.purge(db, T0 + calls.KEEP + timedelta(seconds=1)), 1)
        self.assertIsNone(db.get("calls", "all", "e1"))

    def test_health_asks_the_bridge(self):
        h = FakeHTTP()
        self.assertTrue(caller(h).health())
        h.registered = False
        self.assertFalse(caller(h).health())


class ApiTests(unittest.TestCase):
    def setUp(self):
        self.now = T0
        self.h = FakeHTTP()
        self.db = Store()
        self.api = server.Api(self.db, caller(self.h), Verifier("com.sequrin.cunner", mode="off"), clock=lambda: self.now)

    def install(self):
        _, n = self.api.nonce()
        status, body = self.api.install({"nonce": n["nonce"], "integrity_token": "t"})
        self.assertEqual(status, 200)
        return body["install_token"]

    def trigger(self, token, test=False, **extra):
        body = {"install_token": token, "name": "Thandi", "contacts": CONTACTS, "test": test}
        body.update(extra)
        raw = json.dumps(body).encode()
        return self.api.trigger(body, raw, "t")

    def test_install_needs_a_fresh_nonce_once(self):
        self.assertEqual(self.api.install({"nonce": "made-up", "integrity_token": "t"})[0], 400)
        _, n = self.api.nonce()
        self.assertEqual(self.api.install({"nonce": n["nonce"], "integrity_token": "t"})[0], 200)
        self.assertEqual(self.api.install({"nonce": n["nonce"], "integrity_token": "t"})[0], 400)  # used
        _, n = self.api.nonce()
        self.now += server.NONCE_TTL + timedelta(seconds=1)
        self.assertEqual(self.api.install({"nonce": n["nonce"], "integrity_token": "t"})[0], 400)  # expired

    def test_a_trigger_calls_the_contacts_it_carries(self):
        tok = self.install()
        status, body = self.trigger(tok)
        self.assertEqual((status, body["status"]), (200, "calling"))
        self.assertEqual(self.h.placed(), ["+27820000001"])
        self.assertIn("for Thandi, who has signalled", self.h.posts[0][1]["Twiml"])
        # nothing but the hashed token and counters is kept about the install
        inst = self.db.query("installs", "all")[0][1]
        self.assertNotIn("Thandi", json.dumps(inst))
        self.assertNotIn("+2782", json.dumps(inst))
        self.assertEqual(self.api.status(body["id"], tok)[1]["status"], "calling")
        self.assertEqual(self.api.status(body["id"], "wrong")[0], 404)

    def test_unknown_install_and_bad_contacts_are_refused(self):
        self.assertEqual(self.trigger("nope")[0], 401)
        tok = self.install()
        self.assertEqual(self.trigger(tok, contacts=[{"name": "x", "phone": "0821234567"}])[0], 400)  # not E.164
        self.assertEqual(self.trigger(tok, contacts=[])[0], 400)

    def test_contacts_are_cleaned_and_capped_at_five(self):
        raw = [{"name": f"c{i}", "phone": f"+2782000000{i}"} for i in range(7)]
        raw.insert(0, {"name": " Mom  Dlamini ", "phone": "+27 82 000-0009"})
        out = server.clean_contacts(raw)
        self.assertEqual(len(out), 5)
        self.assertEqual(out[0], {"name": "Mom Dlamini", "phone": "+27820000009"})

    def test_rate_limits_per_install(self):
        tok = self.install()
        status, first = self.trigger(tok)
        status, again = self.trigger(tok)
        self.assertEqual((status, again.get("note"), again["id"]), (200, "already calling", first["id"]))
        self.assertEqual(len(self.h.placed()), 1)  # not called twice
        # once that chain has ended, a new signal inside the ten minutes starts a new chain
        self.db.put("calls", "all", first["id"], {**self.db.get("calls", "all", first["id"]), "status": "exhausted"})
        self.now += timedelta(minutes=2)
        status, third = self.trigger(tok)
        self.assertEqual((status, third.get("note")), (200, None))
        self.assertNotEqual(third["id"], first["id"])
        self.assertEqual(len(self.h.placed()), 2)
        for i in range(3):
            self.now += server.TRIGGER_EVERY
            self.assertEqual(self.trigger(tok)[0], 200)
        self.now += server.TRIGGER_EVERY
        self.assertEqual(self.trigger(tok)[0], 429)  # five a day
        self.now += timedelta(days=1)
        self.assertEqual(self.trigger(tok)[0], 200)

    def test_a_test_call_rings_only_the_first_contact_once_a_day(self):
        tok = self.install()
        status, body = self.trigger(tok, test=True)
        self.assertEqual(status, 200)
        self.assertEqual(self.h.placed(), ["+27820000001"])
        self.assertIn("test call from Sanna", self.h.posts[0][1]["Twiml"])
        self.assertEqual(json.loads(self.db.get("calls", "all", body["id"])["contacts"]), CONTACTS[:1])
        self.assertEqual(self.api.status(body["id"], tok)[1]["status"], "calling")  # a test call can be looked up too
        self.assertEqual(self.trigger(tok, test=True)[0], 429)
        self.assertEqual(self.trigger(tok)[0], 200)  # a real trigger is not blocked by the test

    def test_global_daily_cap_counts_real_alerts_only(self):
        with mock.patch.object(server, "GLOBAL_PER_DAY", 1):
            self.assertEqual(self.trigger(self.install(), test=True)[0], 200)   # a test does not use the alert cap
            self.assertEqual(self.trigger(self.install())[0], 200)
            self.assertEqual(self.trigger(self.install())[0], 503)
            self.assertEqual(self.trigger(self.install(), test=True)[0], 200)   # and the cap does not block tests

    def test_hourly_test_cap_tells_the_app_to_try_later(self):
        with mock.patch.object(server, "TESTS_PER_HOUR", 1):
            self.assertEqual(self.trigger(self.install(), test=True)[0], 200)
            status, body = self.trigger(self.install(), test=True)
            self.assertEqual((status, body["error"]), (429, "test calls are busy right now, try again later"))
            self.assertEqual(self.trigger(self.install())[0], 200)              # real alerts are unaffected
            self.now += timedelta(hours=1)
            self.assertEqual(self.trigger(self.install(), test=True)[0], 200)

    def test_test_calls_are_low_priority_on_the_line(self):
        tok = self.install()
        self.trigger(tok, test=True)
        self.trigger(tok)
        headers = [h for h in self.h.headers if h]
        self.assertEqual(headers, [{"X-Priority": "low"}, {"X-Priority": "high"}])

    def test_health_and_tick(self):
        self.assertEqual(self.api.health(), (200, {"ok": True}))
        self.h.registered = False
        self.assertEqual(self.api.health()[0], 503)
        tok = self.install()
        self.trigger(tok)
        self.now += calls.KEEP + timedelta(seconds=1)
        self.api.tick()
        self.assertEqual(self.db.count("calls"), 0)


class IntegrityTests(unittest.TestCase):
    def payload(self, **over):
        p = {"requestDetails": {"requestPackageName": "com.sequrin.cunner", "timestampMillis": 1_000_000, "nonce": "abc"},
             "appIntegrity": {"appRecognitionVerdict": "PLAY_RECOGNIZED", "packageName": "com.sequrin.cunner",
                              "certificateSha256Digest": ["CERT1"]},
             "deviceIntegrity": {"deviceRecognitionVerdict": ["MEETS_DEVICE_INTEGRITY"]}}
        for k, v in over.items():
            sect, key = k.split("__")
            p[sect][key] = v
        return p

    def verifier(self, payload):
        v = Verifier("com.sequrin.cunner", mode="google", certs=["CERT1"])
        v.decode = lambda token: payload
        return v

    def test_off_mode_accepts_anything(self):
        self.assertEqual(Verifier("x", mode="off").verify(None)["mode"], "off")

    def test_good_token(self):
        self.verifier(self.payload()).verify("t", nonce="abc", now_ms=1_000_000)

    def test_each_check(self):
        for over, nonce in (({"requestDetails__requestPackageName": "other"}, "abc"),
                            ({"requestDetails__timestampMillis": 1}, "abc"),
                            ({}, "wrong-nonce"),
                            ({"appIntegrity__appRecognitionVerdict": "UNRECOGNIZED_VERSION"}, "abc"),
                            ({"appIntegrity__certificateSha256Digest": ["OTHER"]}, "abc"),
                            ({"deviceIntegrity__deviceRecognitionVerdict": []}, "abc")):
            with self.assertRaises(Refused):
                self.verifier(self.payload(**over)).verify("t", nonce=nonce, now_ms=1_000_000)
        with self.assertRaises(Refused):
            self.verifier(self.payload()).verify("", nonce="abc", now_ms=1_000_000)

    def test_request_hash_binding(self):
        raw = b'{"a":1}'
        p = self.payload()
        del p["requestDetails"]["nonce"]
        p["requestDetails"]["requestHash"] = server.request_hash(raw)
        self.verifier(p).verify("t", request_hash=server.request_hash(raw), now_ms=1_000_000)
        with self.assertRaises(Refused):
            self.verifier(p).verify("t", request_hash=server.request_hash(b"other"), now_ms=1_000_000)
        classic = self.payload(requestDetails__nonce=server.request_hash(raw))  # the classic API binds via the nonce
        self.verifier(classic).verify("t", request_hash=server.request_hash(raw), now_ms=1_000_000)


if __name__ == "__main__":
    unittest.main()
