"""The few HTTP calls the API makes, on the standard library (the VM has no requests)."""
import base64
import json
import urllib.error
import urllib.parse
import urllib.request


class HTTPError(Exception):
    def __init__(self, status, body=b""):
        super().__init__(f"HTTP {status}")
        self.status, self.body = status, body


class Response:
    def __init__(self, status, body):
        self.status_code, self.body = status, body

    def json(self):
        return json.loads(self.body.decode() or "null")

    def raise_for_status(self):
        if self.status_code >= 400:
            raise HTTPError(self.status_code, self.body)


def _send(req, timeout):
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return Response(r.status, r.read())
    except urllib.error.HTTPError as e:
        return Response(e.code, e.read())


def post(url, auth=None, timeout=15, data=None, json_body=None, headers=None):
    h = dict(headers or {})
    if json_body is not None:
        body, h["Content-Type"] = json.dumps(json_body).encode(), "application/json"
    else:
        body, h["Content-Type"] = urllib.parse.urlencode(data or {}).encode(), "application/x-www-form-urlencoded"
    if auth:
        h["Authorization"] = "Basic " + base64.b64encode(f"{auth[0]}:{auth[1]}".encode()).decode()
    return _send(urllib.request.Request(url, data=body, headers=h, method="POST"), timeout)


def get(url, timeout=10, headers=None):
    return _send(urllib.request.Request(url, headers=dict(headers or {}), method="GET"), timeout)
