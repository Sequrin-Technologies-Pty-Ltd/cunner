"""Play Integrity: proves a request came from the real Cunner app, installed from Google Play, on a device that
passes Play's checks. The app asks Play for an integrity token tied to a nonce (install) or to a hash of the request
(trigger); this module has Google decode the token and checks the verdicts.

Settings: INTEGRITY_MODE = "google" (verify with the Play Integrity API; needs INTEGRITY_SERVICE_ACCOUNT, the path
of a Google service-account JSON key with the Play Integrity API role) or "off" (every token is accepted: only for
development, before the app is on Play). PACKAGE_NAME defaults to com.sequrin.cunner. INTEGRITY_CERT_SHA256 (optional):
the app's signing certificate digests, comma-separated base64url, if set the token must carry one of them.

RS256 for the service-account JWT needs the cryptography package (apt: python3-cryptography)."""
import base64
import json
import os
import threading
import time

from . import http as stdhttp

TOKEN_URL = "https://oauth2.googleapis.com/token"
SCOPE = "https://www.googleapis.com/auth/playintegrity"
API = "https://playintegrity.googleapis.com/v1"
MAX_AGE_MS = 10 * 60 * 1000  # a token older than this is refused


class Refused(Exception):
    """The token did not pass; the message says which check, in words safe to log."""


def _b64url(b):
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


class Verifier:
    def __init__(self, package, mode="off", key_path=None, certs=(), http=None):
        self.package, self.mode, self.key_path = package, mode, key_path
        self.certs = {c.rstrip("=") for c in certs if c}
        self.http = http or stdhttp
        self._token, self._expiry, self._lock = None, 0, threading.Lock()

    @classmethod
    def from_env(cls, env=None, http=None):
        env = env if env is not None else os.environ
        certs = [c.strip() for c in (env.get("INTEGRITY_CERT_SHA256") or "").split(",") if c.strip()]
        return cls(env.get("PACKAGE_NAME") or "com.sequrin.cunner", env.get("INTEGRITY_MODE") or "off",
                   env.get("INTEGRITY_SERVICE_ACCOUNT"), certs, http)

    # ---- Google access token from the service account ----

    def _jwt(self, key):
        from cryptography.hazmat.primitives import hashes, serialization
        from cryptography.hazmat.primitives.asymmetric import padding
        now = int(time.time())
        header = _b64url(json.dumps({"alg": "RS256", "typ": "JWT"}).encode())
        claims = _b64url(json.dumps({"iss": key["client_email"], "scope": SCOPE, "aud": TOKEN_URL,
                                     "iat": now, "exp": now + 3600}).encode())
        signing = f"{header}.{claims}".encode()
        private = serialization.load_pem_private_key(key["private_key"].encode(), password=None)
        sig = private.sign(signing, padding.PKCS1v15(), hashes.SHA256())
        return f"{header}.{claims}.{_b64url(sig)}"

    def _access_token(self):
        with self._lock:
            if self._token and time.time() < self._expiry - 60:
                return self._token
            with open(self.key_path) as f:
                key = json.load(f)
            r = self.http.post(TOKEN_URL, data={"grant_type": "urn:ietf:params:oauth:grant-type:jwt-bearer",
                                                "assertion": self._jwt(key)}, timeout=15)
            r.raise_for_status()
            body = r.json()
            self._token, self._expiry = body["access_token"], time.time() + int(body.get("expires_in", 3600))
            return self._token

    def decode(self, token):
        r = self.http.post(f"{API}/{self.package}:decodeIntegrityToken", json_body={"integrityToken": token},
                           headers={"Authorization": f"Bearer {self._access_token()}"}, timeout=15)
        if r.status_code >= 400:
            raise Refused(f"decode refused ({r.status_code})")
        return r.json().get("tokenPayloadExternal") or {}

    # ---- the check ----

    def verify(self, token, nonce=None, request_hash=None, now_ms=None):
        """Raises Refused unless the token is for this app, from Play, on a device of integrity, fresh, and bound to
        the nonce (install) or request hash (trigger) given. Returns the decoded payload."""
        if self.mode == "off":
            return {"mode": "off"}
        if not token:
            raise Refused("no integrity token")
        payload = self.decode(token)
        req = payload.get("requestDetails") or {}
        app = payload.get("appIntegrity") or {}
        device = payload.get("deviceIntegrity") or {}
        if req.get("requestPackageName") != self.package:
            raise Refused("package mismatch")
        now_ms = now_ms if now_ms is not None else int(time.time() * 1000)
        if abs(now_ms - int(req.get("timestampMillis") or 0)) > MAX_AGE_MS:
            raise Refused("token too old")
        if nonce is not None and (req.get("nonce") or "").rstrip("=") != nonce.rstrip("="):
            raise Refused("nonce mismatch")
        if request_hash is not None and request_hash not in ((req.get("requestHash") or ""), (req.get("nonce") or "").rstrip("=")):
            raise Refused("request hash mismatch")  # a standard request carries it as requestHash, a classic one as the nonce
        if app.get("appRecognitionVerdict") != "PLAY_RECOGNIZED":
            raise Refused("app not recognised by Play")
        if app.get("packageName") != self.package:
            raise Refused("app package mismatch")
        if self.certs and not self.certs & {c.rstrip("=") for c in app.get("certificateSha256Digest") or []}:
            raise Refused("signing certificate mismatch")
        if "MEETS_DEVICE_INTEGRITY" not in (device.get("deviceRecognitionVerdict") or []):
            raise Refused("device integrity not met")
        return payload
