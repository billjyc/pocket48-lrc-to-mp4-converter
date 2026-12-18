import hashlib
import json
import sqlite3
from pathlib import Path

import httpx

CERT = "/tmp/p48-g4/tls/cert.pem"
HTTPS = "https://127.0.0.1:18770"
HTTP = "http://127.0.0.1:18771"
DB = "/tmp/p48-g4b-final-gate/data/mobile-g4b-final-gate.sqlite3"
PW = Path("/tmp/p48-g4c/pw").read_text(encoding="utf-8").strip()


def show(name, response):
    try:
        body = response.json()
    except Exception:
        body = response.text[:200]
    code = body.get("error", {}).get("code") if isinstance(body, dict) else None
    print(
        json.dumps(
            {
                "test": name,
                "status": response.status_code,
                "error_code": code,
                "body_keys": sorted(body.keys()) if isinstance(body, dict) else None,
                "body": body if name in ("capabilities", "healthz") else None,
            },
            ensure_ascii=False,
        )
    )


with httpx.Client(verify=CERT, timeout=15, trust_env=False) as client:
    show("https_healthz", client.get(HTTPS + "/healthz"))
    show("https_capabilities_no_token", client.get(HTTPS + "/api/mobile/v1/capabilities"))
    show(
        "https_capabilities_bad_token",
        client.get(
            HTTPS + "/api/mobile/v1/capabilities",
            headers={"Authorization": "Bearer invalid-token"},
        ),
    )
    show(
        "https_proxy_overrides_forwarded_proto",
        client.get(
            HTTPS + "/api/mobile/v1/capabilities",
            headers={"X-Forwarded-Proto": "http"},
        ),
    )
    with httpx.Client(trust_env=False, timeout=15) as plain:
        show(
            "http_capabilities_no_forwarded_header",
            plain.get(HTTP + "/api/mobile/v1/capabilities"),
        )
        show(
            "http_host_whitelist_reject",
            plain.get(HTTP + "/healthz", headers={"Host": "evil.example"}),
        )
        show(
            "http_malformed_login_json",
            plain.post(
                HTTP + "/api/mobile/v1/auth/login",
                content="{",
                headers={"Content-Type": "application/json"},
            ),
        )
    login = client.post(
        HTTPS + "/api/mobile/v1/auth/login",
        json={"username": "g4cuser", "password": PW},
    )
    print(
        json.dumps(
            {
                "test": "https_login",
                "status": login.status_code,
                "has_token": bool(login.json().get("access_token"))
                if login.status_code == 200
                else False,
            }
        )
    )
    token = login.json()["access_token"]
    Path("/tmp/p48-g4c/token").write_text(token, encoding="utf-8")
    Path("/tmp/p48-g4c/token").chmod(0o600)
    print("token_sha256=" + hashlib.sha256(token.encode()).hexdigest()[:16] + "...")
    headers = {"Authorization": "Bearer " + token}
    show("capabilities", client.get(HTTPS + "/api/mobile/v1/capabilities", headers=headers))
    show(
        "job_status_nonexistent",
        client.get(HTTPS + "/api/mobile/v1/analysis-jobs/job_does_not_exist", headers=headers),
    )
    show(
        "job_result_nonexistent",
        client.get(
            HTTPS + "/api/mobile/v1/analysis-jobs/job_does_not_exist/result",
            headers=headers,
        ),
    )
    cancel_headers = {**headers, "Idempotency-Key": "g4c-cancel-duplicate"}
    show(
        "job_cancel_nonexistent",
        client.post(
            HTTPS + "/api/mobile/v1/analysis-jobs/job_does_not_exist/cancel",
            headers=cancel_headers,
        ),
    )
    show(
        "job_cancel_duplicate_same_key",
        client.post(
            HTTPS + "/api/mobile/v1/analysis-jobs/job_does_not_exist/cancel",
            headers=cancel_headers,
        ),
    )
    show(
        "job_retry_nonexistent",
        client.post(
            HTTPS + "/api/mobile/v1/analysis-jobs/job_does_not_exist/retry",
            headers={**headers, "Idempotency-Key": "g4c-retry-duplicate"},
        ),
    )
    # Token expiry handling on isolated test token only.
    with sqlite3.connect(DB) as conn:
        conn.execute("UPDATE mobile_tokens SET expires_ms=0 WHERE owner_id='g4cuser'")
        conn.commit()
    show(
        "capabilities_expired_token",
        client.get(HTTPS + "/api/mobile/v1/capabilities", headers=headers),
    )
    login2 = client.post(
        HTTPS + "/api/mobile/v1/auth/login",
        json={"username": "g4cuser", "password": PW},
    )
    print(json.dumps({"test": "https_relogin_after_expiry", "status": login2.status_code}))
    token2 = login2.json()["access_token"]
    headers2 = {"Authorization": "Bearer " + token2}
    show(
        "capabilities_after_relogin",
        client.get(HTTPS + "/api/mobile/v1/capabilities", headers=headers2),
    )
    Path("/tmp/p48-g4c/token").write_text(token2, encoding="utf-8")
    Path("/tmp/p48-g4c/token").chmod(0o600)
