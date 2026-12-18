#!/usr/bin/env python3
"""AI-INT G2 upload transport harness (stdlib only).

Drives the documented mobile upload contract against a local backend that is
configured in upload-only mode with a verified private test OSS bucket:
  declare (POST /uploads/audio) -> direct PUT to OSS -> complete -> discard.
It never creates analysis jobs, never calls ASR/LLM, and never sends audio through
the backend. Secrets (tokens, signed URLs) are kept in memory and never printed.

Usage:
  g2_upload_harness.py --base https://127.0.0.1:18765 --cafile cert.pem --samples DIR \
      --accounts u1,u2,... --pw-dir DIR [--create-example PATH] [--results out.json] \
      [--skip-expiry] [--expiry-only]

Server limits drive the design: at most 2 pending (issued/verified) uploads and 6 grants per hour
per account. Scenarios are therefore spread over several accounts (pw file: <pw-dir>/pw-<name>) and
every upload is discarded when its scenario ends.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import http.client
import json
import ssl
import subprocess
import sys
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path
from urllib.parse import urlsplit

RESULTS: list[dict] = []


def tag(url: str) -> str:
    """Non-reversible short tag for a URL or key; never the URL itself."""
    return hashlib.sha256(url.encode()).hexdigest()[:8]


def record(name: str, ok: bool, **detail) -> bool:
    entry = {"scenario": name, "result": "PASS" if ok else "FAIL", **detail}
    RESULTS.append(entry)
    print(json.dumps(entry, ensure_ascii=False), flush=True)
    return ok


class Api:
    def __init__(self, base: str, cafile: str | None):
        self.base = base.rstrip("/") + "/api/mobile/v1"
        self.ctx = ssl.create_default_context(cafile=cafile)
        self.token: str | None = None

    def call(self, method: str, path: str, body=None, key: str | None = None, auth=True):
        data = None if body is None else json.dumps(body).encode()
        headers = {}
        if data is not None:
            headers["Content-Type"] = "application/json"
        if key:
            headers["Idempotency-Key"] = key
        if auth and self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(self.base + path, data=data, method=method, headers=headers)
        try:
            with urllib.request.urlopen(req, context=self.ctx, timeout=60) as r:
                raw = r.read()
                return r.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                return e.code, json.loads(raw)
            except ValueError:
                return e.code, None

    def login(self, user: str, password: str) -> None:
        status, body = self.call("POST", "/auth/login", {"username": user, "password": password}, auth=False)
        if status != 200:
            raise SystemExit(f"login failed for {user}: {status}")
        self.token = body["access_token"]


def probe(path: Path) -> dict:
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries",
         "stream=codec_name,sample_rate,channels:format=duration", "-of", "json", str(path)],
        capture_output=True, text=True, check=True,
    ).stdout
    j = json.loads(out)
    s = j["streams"][0]
    return {
        "codec": s["codec_name"],
        "sample_rate_hz": int(s["sample_rate"]),
        "channels": int(s["channels"]),
        "duration_ms": int(round(float(j["format"]["duration"]) * 1000)),
    }


def declaration(path: Path, data: bytes | None = None) -> dict:
    data = data if data is not None else path.read_bytes()
    p = probe(path)
    assert p["codec"] == "aac", p
    return {
        "format": "m4a",
        "mime": "audio/mp4",
        "codec": "aac",
        "sample_rate_hz": p["sample_rate_hz"],
        "channels": p["channels"],
        "size_bytes": len(data),
        "duration_ms": p["duration_ms"],
        "audio_sha256": hashlib.sha256(data).hexdigest(),
        "content_md5": base64.b64encode(hashlib.md5(data).digest()).decode(),
    }


def put_object(grant: dict, data: bytes, headers: dict | None = None) -> tuple[int, float, str]:
    """Direct PUT to the signed OSS URL. Returns (status, seconds, error_code)."""
    req = urllib.request.Request(
        grant["url"], data=data, method="PUT", headers=headers if headers is not None else grant["headers"]
    )
    t0 = time.monotonic()
    try:
        with urllib.request.urlopen(req, timeout=120) as r:
            return r.status, time.monotonic() - t0, ""
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        code = ""
        if "<Code>" in body:
            code = body.split("<Code>")[1].split("</Code>")[0]
        return e.code, time.monotonic() - t0, code


def put_interrupted(grant: dict, data: bytes, fraction: float = 0.4) -> int:
    """Announce the full Content-Length, send a fraction, then drop the connection."""
    u = urlsplit(grant["url"])
    conn = http.client.HTTPSConnection(u.netloc, timeout=30)
    conn.putrequest("PUT", u.path + ("?" + u.query if u.query else ""))
    for k, v in grant["headers"].items():
        conn.putheader(k, v)
    conn.putheader("Content-Length", str(len(data)))
    conn.endheaders()
    cut = int(len(data) * fraction)
    conn.send(data[:cut])
    conn.sock.close()  # simulated network loss
    return cut


def code_of(body) -> str:
    return (body or {}).get("error", {}).get("code", "")


def run(args) -> int:
    names = args.accounts.split(",")
    pwdir = Path(args.pw_dir)
    samples = sorted(Path(args.samples).glob("*.m4a"))
    assert samples, "no samples"
    created_ids: list[str] = []

    def account(i: int) -> Api:
        a = Api(args.base, args.cafile)
        a.login(names[i], (pwdir / f"pw-{names[i]}").read_text().strip())
        return a

    def declare(api, path, key=None, data=None, body=None):
        body = body or declaration(path, data)
        k = key or str(uuid.uuid4())
        st, g = api.call("POST", "/uploads/audio", body, key=k)
        if st == 200:
            created_ids.append(g["upload_id"])
        return st, g, body, k

    def discard(api, g) -> int:
        return api.call("DELETE", f"/uploads/audio/{g['upload_id']}")[0]

    def complete(api, g):
        return api.call("POST", f"/uploads/audio/{g['upload_id']}/complete")

    if args.expiry_only:
        return 0 if expiry(account(6), samples[0], created_ids) == 0 else 1

    api = account(0)
    st, caps = api.call("GET", "/capabilities")
    ok = st == 200 and caps["upload_enabled"] and not caps["analysis_enabled"] and not caps["highlights_enabled"]
    record("capabilities upload-only", ok, status=st, upload=caps and caps["upload_enabled"],
           analysis=caps and caps["analysis_enabled"], highlights=caps and caps["highlights_enabled"],
           profiles=caps and caps["profiles"])
    if not ok:
        return 2

    # 1/2. normal upload for all four profiles, replayed complete, then discard
    for path in samples:
        data = path.read_bytes()
        st, g, body, _ = declare(api, path)
        if st != 200:
            record(f"normal {path.name}", False, declare_status=st, code=code_of(g))
            continue
        ps, secs, perr = put_object(g, data)
        cs, cv = complete(api, g)
        cs2, cv2 = complete(api, g)
        d = discard(api, g)
        record(f"normal {path.name}", ps == 200 and cs == 200 and cv["status"] == "verified" and cs2 == 200 and cv2 == cv and d == 204,
               rate=body["sample_rate_hz"], channels=body["channels"], size_bytes=len(data),
               duration_ms=body["duration_ms"], put_status=ps, put_seconds=round(secs, 2),
               complete_status=cs, verified_size=cv and cv.get("size_bytes"),
               checksum_scope=cv and cv.get("checksum_scope"), complete_replay_identical=cv2 == cv,
               discard=d, url_tag=tag(g["url"]))

    main = samples[0]
    data = main.read_bytes()

    # 3. contract edges on a second account: duplicate declaration, key reuse, unsupported profile
    api = account(1)
    st1, g1, body, key = declare(api, main)
    st2, g2, _, _ = declare(api, main, key=key)
    record("duplicate declare same key", st1 == 200 and st2 == 200 and g1["upload_id"] == g2["upload_id"],
           s1=st1, s2=st2, same_upload=bool(g1 and g2 and g1["upload_id"] == g2["upload_id"]))
    body2 = dict(body, duration_ms=body["duration_ms"] + 1)
    st3, g3 = api.call("POST", "/uploads/audio", body2, key=key)
    record("same key different body rejected", st3 in (409, 422), status=st3, code=code_of(g3))
    st4, g4 = api.call("POST", "/uploads/audio", dict(body, sample_rate_hz=22050), key=str(uuid.uuid4()))
    record("unsupported sample rate", st4 == 422, status=st4, code=code_of(g4))
    if g1:
        discard(api, g1)

    # 5. network loss during PUT, then recovery with the same grant
    st, g, body, key = declare(api, main)
    cut = put_interrupted(g, data)
    cs, cv = complete(api, g)
    ps, secs, perr = put_object(g, data)
    cs2, cv2 = complete(api, g)
    record("network loss mid PUT then resume", cs == 409 and code_of(cv) == "upload_missing" and ps == 200 and cs2 == 200,
           bytes_sent_before_drop=cut, complete_after_drop=cs, code=code_of(cv), retry_put=ps,
           retry_seconds=round(secs, 2), complete_after_retry=cs2)
    discard(api, g)

    # 6. MD5 / size mismatch (Content-MD5 is a signed header, so OSS refuses these bodies)
    api = account(2)
    st, g, body, key = declare(api, main)
    tampered = bytearray(data)
    tampered[len(tampered) // 2] ^= 0xFF
    ps, _, perr = put_object(g, bytes(tampered))
    cs, cv = complete(api, g)
    record("md5 mismatch rejected by OSS", ps in (400, 403) and cs == 409 and code_of(cv) == "upload_missing",
           put_status=ps, oss_code=perr, complete_status=cs, code=code_of(cv))
    ps, _, perr = put_object(g, data[: len(data) // 2])
    cs, cv = complete(api, g)
    record("size mismatch rejected by OSS", ps in (400, 403) and cs == 409,
           put_status=ps, oss_code=perr, complete_status=cs, code=code_of(cv))
    discard(api, g)
    other = samples[-1].read_bytes()
    wrong = dict(declaration(main), content_md5=base64.b64encode(hashlib.md5(other).digest()).decode())
    st, g, _, _ = declare(api, main, body=wrong)
    if st == 200:
        ps, _, perr = put_object(g, data)
        cs, cv = complete(api, g)
        record("declared md5 for other content", ps in (400, 403) and cs == 409, put_status=ps,
               oss_code=perr, complete_status=cs)
        discard(api, g)

    # 7/8. cross-account access and disabled analysis capability
    api, other_api = account(3), account(4)
    st, g, body, key = declare(api, main)
    put_object(g, data)
    complete(api, g)
    c1, _ = complete(other_api, g)
    c2, _ = other_api.call("DELETE", f"/uploads/audio/{g['upload_id']}")
    record("other account cannot complete or discard", c1 == 404 and c2 == 404, complete=c1, discard=c2)
    if args.create_example:
        create = json.loads(Path(args.create_example).read_text())["Create"]
        create["upload_id"] = g["upload_id"]
        jc, jb = api.call("POST", "/analysis-jobs", create, key=str(uuid.uuid4()))
        record("analysis job creation refused", jc == 503 and code_of(jb) == "worker_unavailable",
               status=jc, code=code_of(jb))
    record("verified upload discarded by owner", discard(api, g) == 204)

    # 9. cancel at different points
    api = account(5)
    st, gc, _, _ = declare(api, main)
    d1 = discard(api, gc)
    late_put = put_object(gc, data)[0]
    c_late, _ = complete(api, gc)
    record("discard before PUT", d1 == 204 and c_late in (404, 410), discard=d1, late_put=late_put, complete=c_late)
    st, gd, _, _ = declare(api, main)
    put_object(gd, data)
    d2 = discard(api, gd)
    c_after, _ = complete(api, gd)
    record("discard after PUT before complete", d2 == 204 and c_after in (404, 410), discard=d2, complete=c_after)

    # 10. signature expiry (15 minute grant)
    if not args.skip_expiry:
        expiry(account(6), main, created_ids)

    summary = {
        "upload_ids": created_ids,
        "pass": sum(r["result"] == "PASS" for r in RESULTS),
        "fail": sum(r["result"] == "FAIL" for r in RESULTS),
    }
    print(json.dumps({"summary": {k: v for k, v in summary.items() if k != "upload_ids"}}), flush=True)
    if args.results:
        Path(args.results).write_text(json.dumps({"results": RESULTS, **summary}, ensure_ascii=False, indent=1))
    return 0 if summary["fail"] == 0 else 1


def expiry(api: Api, path: Path, created_ids: list) -> int:
    data = path.read_bytes()
    key = str(uuid.uuid4())
    st, g = api.call("POST", "/uploads/audio", declaration(path), key=key)
    if st != 200:
        record("signature expiry", False, declare_status=st, code=code_of(g))
        return 1
    created_ids.append(g["upload_id"])
    wait = max(0, g["expires_at_ms"] / 1000 - time.time()) + 15
    print(f"waiting {int(wait)} s for the signed URL to expire", flush=True)
    time.sleep(wait)
    ps, _, perr = put_object(g, data)
    cs, cv = api.call("POST", f"/uploads/audio/{g['upload_id']}/complete")
    st2, g2 = api.call("POST", "/uploads/audio", declaration(path), key=key)
    reissued = st2 == 200 and g2["upload_id"] == g["upload_id"] and g2["url"] != g["url"]
    ps2 = put_object(g2, data)[0] if reissued else None
    cs2, _ = api.call("POST", f"/uploads/audio/{g['upload_id']}/complete") if reissued else (None, None)
    ok = ps in (400, 403) and cs == 409 and reissued and ps2 == 200 and cs2 == 200
    record("signature expiry then re-declare", ok, expired_put=ps, oss_code=perr, complete_after_expiry=cs,
           reissued_same_upload_new_url=reissued, put_after_reissue=ps2, complete_after_reissue=cs2,
           status_after_wait=st2)
    api.call("DELETE", f"/uploads/audio/{g['upload_id']}")
    summary = {"upload_ids": created_ids}
    print(json.dumps({"expiry_summary": "done"}), flush=True)
    return 0 if ok else 1


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", required=True)
    ap.add_argument("--cafile")
    ap.add_argument("--samples", required=True)
    ap.add_argument("--accounts", required=True)
    ap.add_argument("--pw-dir", required=True)
    ap.add_argument("--create-example")
    ap.add_argument("--results")
    ap.add_argument("--skip-expiry", action="store_true")
    ap.add_argument("--expiry-only", action="store_true")
    sys.exit(run(ap.parse_args()))
