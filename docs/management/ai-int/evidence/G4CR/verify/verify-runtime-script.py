"""G4-C-R post-merge zero-cost runtime verification (V01-V03)."""

from __future__ import annotations

import hashlib
import json
import os
import signal
import sqlite3
import subprocess
import sys
import time
from pathlib import Path

import httpx
from fastapi.testclient import TestClient

from pocket48_summarizer.app import create_app
from pocket48_summarizer.auth import AuthRepository, hash_password
from pocket48_summarizer.config import Settings
from pocket48_summarizer.db import Database
from pocket48_summarizer.mobile import budget
from pocket48_summarizer.repository import JobRepository
from pocket48_summarizer.services import ApplicationServices

ROOT = Path("/Users/jiayicong/PycharmProjects/pocket48-summarizer")
SRC = ROOT / "src"
MIGRATIONS = SRC / "pocket48_summarizer" / "migrations"
PREFLIGHT = ROOT / "scripts" / "mobile-preflight.sh"
PYTHON = str(ROOT / ".venv" / "bin" / "python")
PROD_DB = ROOT / "data" / "pocket48.sqlite3"
BASELINE = Path("/tmp/p48-g4cr-verify-run2")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run_preflight(path: Path, *args: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["bash", str(PREFLIGHT), str(path), *args],
        capture_output=True,
        text=True,
        check=False,
    )


def migrated(path: Path) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    Database(path).initialize()
    return path


def migrated_042(path: Path) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    c = sqlite3.connect(path)
    try:
        c.execute(
            "CREATE TABLE IF NOT EXISTS schema_migrations "
            "(version TEXT PRIMARY KEY, applied_at TEXT NOT NULL)"
        )
        for migration in sorted(MIGRATIONS.glob("*.sql")):
            if migration.name.startswith("043"):
                continue
            c.executescript(migration.read_text(encoding="utf-8"))
            c.execute(
                "INSERT INTO schema_migrations VALUES(?, datetime('now'))",
                (migration.name,),
            )
        c.commit()
    finally:
        c.close()
    return path


def _job(c, state="transcribing", jid="job_1"):
    c.execute(
        """INSERT INTO mobile_jobs(id,owner_id,upload_id,source_json,audio_json,
        options_json,state,modules_json,created_ms,updated_ms,next_run_ms,
        lease_owner,lease_until_ms) VALUES(?,?,?,?,?,?,?,?,1,1,1,NULL,NULL)""",
        (jid, "u1", "up_" + jid, "{}", "{}", "{}", state, "{}"),
    )


def _ledger(c, *, spent=0, reserved=0, unknown=0, guard="ok"):
    c.execute(
        """INSERT INTO mobile_budget VALUES(
        1,'CNY',5000000,?,?,?,?,'cn-2026-12',1)""",
        (spent, reserved, unknown, guard),
    )


def _budget_call(c, state, *, reserved=100, actual=None, stage="summary"):
    c.execute(
        """INSERT INTO mobile_budget_calls
        (job_id,stage,call_key,state,reserved_micros,actual_micros,currency,
         pricing_version,created_ms,updated_ms)
        VALUES('job_1',?,?,?,?,?,'CNY','cn-2026-12',1,1)""",
        (
            stage,
            f"summary:job_1:v1:l0:n0:c1",
            state,
            reserved,
            actual,
        ),
    )


RESULTS: list[dict] = []


def record(name: str, passed: bool, detail: dict) -> None:
    entry = {"name": name, "passed": bool(passed), **detail}
    RESULTS.append(entry)
    print(json.dumps(entry, ensure_ascii=False))
    if not passed:
        raise AssertionError(f"verification failed: {name}: {detail}")


def verify_v01(root: Path) -> None:
    # fresh 043, normal pass + main DB bytes unchanged
    p043 = migrated(root / "v01-043" / "db.sqlite3")
    before = sha256(p043)
    r = run_preflight(p043)
    c = sqlite3.connect(p043)
    versions = {row[0] for row in c.execute("SELECT version FROM schema_migrations")}
    tables = {
        row[0]
        for row in c.execute("SELECT name FROM sqlite_master WHERE type='table'")
    }
    c.close()
    record(
        "V01-043_pass",
        r.returncode == 0
        and "mobile_budget_calls_calling_or_unknown=0" in r.stdout
        and sha256(p043) == before
        and len(versions) == 43
        and "043_mobile_budget.sql" in versions,
        {
            "exit": r.returncode,
            "stdout": r.stdout.strip(),
            "migration_count": len(versions),
            "main_hash_unchanged": sha256(p043) == before,
        },
    )

    # 042 old database must fail closed and must not auto-migrate
    p042 = migrated_042(root / "v01-042" / "db.sqlite3")
    r = run_preflight(p042)
    r_first = run_preflight(p042, "--first-deploy")
    c = sqlite3.connect(p042)
    count_after = c.execute("SELECT COUNT(*) FROM schema_migrations").fetchone()[0]
    budget_tables = c.execute(
        "SELECT COUNT(*) FROM sqlite_master WHERE type='table' "
        "AND name IN ('mobile_budget','mobile_budget_calls')"
    ).fetchone()[0]
    c.close()
    record(
        "V01-042_block_and_no_auto_migration",
        r.returncode == 3
        and r_first.returncode == 3
        and "043" in r.stderr
        and count_after == 42
        and budget_tables == 0,
        {
            "exit": r.returncode,
            "first_deploy_exit": r_first.returncode,
            "stderr": r.stderr.strip(),
            "migration_count_after": count_after,
            "budget_tables_after": budget_tables,
        },
    )

    # missing 043 but budget tables exist
    p_missing = migrated(root / "v01-missing-043" / "db.sqlite3")
    c = sqlite3.connect(p_missing)
    _ledger(c)
    c.execute(
        "DELETE FROM schema_migrations WHERE version='043_mobile_budget.sql'"
    )
    c.commit()
    c.close()
    r = run_preflight(p_missing)
    record(
        "V01_missing_043_with_budget_tables_block",
        r.returncode == 3 and "043" in r.stderr,
        {"exit": r.returncode, "stderr": r.stderr.strip()},
    )

    # 043 row exists but budget tables removed
    p_no_tables = migrated(root / "v01-missing-tables" / "db.sqlite3")
    c = sqlite3.connect(p_no_tables)
    c.execute("DROP TABLE mobile_budget_calls")
    c.execute("DROP TABLE mobile_budget")
    c.commit()
    c.close()
    r = run_preflight(p_no_tables)
    record(
        "V01_missing_budget_tables_block",
        r.returncode == 3 and "missing after migration 043" in r.stderr,
        {"exit": r.returncode, "stderr": r.stderr.strip()},
    )

    # ledger inconsistent
    p_bad = migrated(root / "v01-ledger-inconsistent" / "db.sqlite3")
    c = sqlite3.connect(p_bad)
    _ledger(c, reserved=0)
    _budget_call(c, "calling", reserved=100)
    c.commit()
    c.close()
    r = run_preflight(p_bad)
    record(
        "V01_ledger_inconsistent_block",
        r.returncode == 3 and "inconsistent" in r.stderr,
        {"exit": r.returncode, "stderr": r.stderr.strip()},
    )

    # calling / unknown budget calls blocked
    for state, ledger_kwargs in (
        ("calling", {"reserved": 100}),
        ("unknown", {"unknown": 100}),
    ):
        p_call = migrated(root / f"v01-{state}" / "db.sqlite3")
        c = sqlite3.connect(p_call)
        _ledger(c, **ledger_kwargs)
        _budget_call(c, state)
        c.commit()
        c.close()
        r = run_preflight(p_call)
        record(
            f"V01_{state}_call_block",
            r.returncode == 2
            and "mobile_budget_calls_calling_or_unknown=1" in r.stdout,
            {"exit": r.returncode, "stdout": r.stdout.strip()},
        )

    # committed WAL data visible, WAL unchanged
    p_wal = migrated(root / "v01-wal" / "db.sqlite3")
    writer = sqlite3.connect(p_wal)
    try:
        writer.execute("PRAGMA journal_mode=WAL")
        writer.execute("PRAGMA wal_autocheckpoint=0")
        _job(writer, "transcribing")
        writer.commit()
        wal = Path(str(p_wal) + "-wal")
        wal_before = wal.read_bytes()
        r = run_preflight(p_wal)
        record(
            "V01_wal_committed_read",
            r.returncode == 2
            and "mobile_jobs_active=1" in r.stdout
            and wal.read_bytes() == wal_before,
            {
                "exit": r.returncode,
                "stdout": r.stdout.strip(),
                "wal_unchanged": wal.read_bytes() == wal_before,
            },
        )
    finally:
        writer.close()

    # locked database -> fail closed
    p_lock = migrated(root / "v01-lock" / "db.sqlite3")
    locker = sqlite3.connect(p_lock, isolation_level=None)
    try:
        locker.execute("PRAGMA journal_mode=DELETE")
        locker.execute("BEGIN EXCLUSIVE")
        started = time.monotonic()
        r = run_preflight(p_lock)
        elapsed = round(time.monotonic() - started, 2)
        record(
            "V01_locked_fail_closed",
            r.returncode == 3 and elapsed >= 1.0,
            {"exit": r.returncode, "elapsed_s": elapsed, "stderr": r.stderr.strip()},
        )
    finally:
        try:
            locker.execute("ROLLBACK")
        except sqlite3.Error:
            pass
        locker.close()

    # corrupt database -> fail closed
    corrupt = root / "v01-corrupt" / "corrupt.sqlite3"
    corrupt.parent.mkdir(parents=True, exist_ok=True)
    corrupt.write_bytes(b"this is not a sqlite database " * 200)
    r = run_preflight(corrupt)
    record(
        "V01_corrupt_fail_closed",
        r.returncode == 3 and "NOT SAFE" in r.stderr,
        {"exit": r.returncode, "stderr": r.stderr.strip()},
    )

    # unreadable database -> fail closed
    unreadable = migrated(root / "v01-unreadable" / "db.sqlite3")
    unreadable.chmod(0o000)
    try:
        r = run_preflight(unreadable)
    finally:
        unreadable.chmod(0o600)
    record(
        "V01_unreadable_fail_closed",
        r.returncode == 3 and "NOT SAFE" in r.stderr,
        {"exit": r.returncode, "stderr": r.stderr.strip()},
    )


WORKER_ENV = {
    "APP_HOST": "127.0.0.1",
    "APP_PORT": "18765",
    "ENABLE_WORKER": "false",
    "WORKER_MODE": "mobile",
    "AUTH_REQUIRED": "true",
    "SESSION_COOKIE_SECURE": "true",
    "MOBILE_API_ENABLED": "true",
    "MOBILE_OSS_VERIFIED": "true",
    "MOBILE_OSS_REGION": "cn-beijing",
    "ALIYUN_ACCESS_KEY_ID": "verify-fake-id",
    "ALIYUN_ACCESS_KEY_SECRET": "verify-fake-secret",
    "ALIYUN_OSS_ENDPOINT": "https://oss.invalid",
    "ALIYUN_OSS_PUBLIC_ENDPOINT": "https://oss.invalid",
    "ALIYUN_OSS_BUCKET": "verify-bucket",
    "MOBILE_ANALYSIS_ENABLED": "false",
    "MOBILE_HIGHLIGHTS_ENABLED": "false",
}


def write_env(root: Path, values: dict[str, str]) -> Path:
    data = {
        "DATA_DIR": str(root / "data"),
        "DATABASE_NAME": "mobile-verify.sqlite3",
        "MAINTENANCE_DIR": str(root / "run"),
        **values,
    }
    env_path = root / ".env"
    env_path.write_text(
        "\n".join(f"{k}={v}" for k, v in data.items()) + "\n", encoding="utf-8"
    )
    return env_path


def proc_env() -> dict[str, str]:
    return {
        "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
        "HOME": os.environ.get("HOME", "/tmp"),
        "PYTHONPATH": str(SRC),
        "PYTHONUNBUFFERED": "1",
    }


def wait_ready(path: Path, process: subprocess.Popen, timeout=15) -> str:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if path.exists():
            return path.read_text(encoding="utf-8")
        if process.poll() is not None:
            output = process.stdout.read() if process.stdout else ""
            raise AssertionError(f"process exited rc={process.returncode}: {output}")
        time.sleep(0.05)
    process.terminate()
    output = process.communicate(timeout=5)[0] if process.stdout else ""
    raise AssertionError(f"ready timeout: {output}")


MOCK_API_MODULE = r"""
from pocket48_summarizer.app import create_app
from pocket48_summarizer.config import Settings
from pocket48_summarizer.db import Database
from pocket48_summarizer.mobile import budget
from pocket48_summarizer.mobile.api import MobileService
from pocket48_summarizer.repository import JobRepository
from pocket48_summarizer.services import ApplicationServices
from fastapi.testclient import TestClient
import json, sys, os

env_path, result_path = sys.argv[1], sys.argv[2]
settings = Settings(_env_file=env_path)

class Store:
    def sign(self, key, headers, seconds): return "https://example.invalid/" + key
    async def head(self, key): return None
    async def delete(self, key): return None

class Adapter:
    provenance = None
    sample_rates = (44100,)
    channels = (2,)
    highlights = False
    async def execute(self, stage, operation_id, inputs):
        raise AssertionError("mock adapter must not execute")

database = Database(settings.database_path)
database.initialize()
service = MobileService(settings, database, Store(), Adapter())
assert service.worker is not None
settings_enable_worker = settings.model_copy(update={"enable_worker": True})
app = create_app(settings_enable_worker, ApplicationServices(repository=JobRepository(database), mobile=service))
with TestClient(app) as client:
    assert client.get("/healthz").status_code == 200
    tasks_during = len(service.worker.tasks)
    lock_held = service.worker._lock_handle is not None
    ready_exists = settings.mobile_worker_ready_path.exists()
    root_ready_exists = settings.worker_ready_path.exists()
paths = {
    "api_database_path": str(settings.database_path),
    "worker_repo_database_path": str(service.worker.repo.db.path),
    "tasks_during_api_lifespan": tasks_during,
    "lock_held_by_api": lock_held,
    "mobile_ready_exists": ready_exists,
    "web_ready_exists": root_ready_exists,
    "ledger": budget.snapshot(database)["ledger"],
}
open(result_path, "w", encoding="utf-8").write(json.dumps(paths))
assert tasks_during == 0 and not lock_held and not ready_exists and not root_ready_exists
assert settings.database_path == service.worker.repo.db.path
"""


def verify_v02(root: Path) -> None:
    worker_root = root / "v02-worker"
    worker_root.mkdir(parents=True, exist_ok=True)
    env_path = write_env(worker_root, WORKER_ENV)
    ready = worker_root / "run" / "mobile-worker-ready"
    lock = worker_root / "run" / "mobile-worker-instance.lock"
    db_path = worker_root / "data" / "mobile-verify.sqlite3"

    entry_code = (
        "from pocket48_summarizer.worker_cli import main_mobile; main_mobile()"
    )
    first = subprocess.Popen(
        [PYTHON, "-c", entry_code],
        cwd=worker_root,
        env=proc_env(),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    try:
        ready_value = wait_ready(ready, first)
        record(
            "V02_worker_ready_and_db",
            ready_value == str(worker_root.resolve())
            and lock.exists()
            and first.poll() is None,
            {"ready": ready_value, "lock_exists": lock.exists()},
        )
        c = sqlite3.connect(db_path)
        mig = c.execute("SELECT COUNT(*) FROM schema_migrations").fetchone()[0]
        budget_rows = c.execute("SELECT COUNT(*) FROM mobile_budget").fetchone()[0]
        c.close()
        record(
            "V02_worker_migration_and_ledger",
            mig == 43 and budget_rows == 1,
            {"migrations": mig, "budget_rows": budget_rows},
        )

        second = subprocess.Popen(
            [PYTHON, "-c", entry_code],
            cwd=worker_root,
            env=proc_env(),
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
        out2, _ = second.communicate(timeout=15)
        record(
            "V02_second_instance_rejected",
            second.returncode != 0
            and "already running" in out2
            and first.poll() is None
            and ready.read_text(encoding="utf-8") == str(worker_root.resolve()),
            {"exit": second.returncode, "output_tail": out2.strip()[-200:]},
        )

        first.terminate()
        out1, _ = first.communicate(timeout=15)
        record(
            "V02_sigterm_cleanup",
            first.returncode == 0 and not ready.exists(),
            {"exit": first.returncode, "ready_exists": ready.exists()},
        )

        # Seed an orphaned calling call; restart must freeze to unknown.
        c = sqlite3.connect(db_path)
        c.execute("PRAGMA journal_mode=WAL")
        c.execute("UPDATE mobile_budget SET reserved_micros=100 WHERE id=1")
        c.execute(
            """INSERT INTO mobile_budget_calls
            (job_id,stage,call_key,state,reserved_micros,actual_micros,currency,
             pricing_version,created_ms,updated_ms)
            VALUES('job_verify','summary','summary:job_verify:v1:l0:n0:c1',
                   'calling',100,NULL,'CNY','cn-2026-12',1,1)"""
        )
        c.commit()
        c.close()

        third = subprocess.Popen(
            [PYTHON, "-c", entry_code],
            cwd=worker_root,
            env=proc_env(),
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
        )
        try:
            assert wait_ready(ready, third) == str(worker_root.resolve())
            c = sqlite3.connect(db_path)
            calls = c.execute(
                "SELECT state,actual_micros FROM mobile_budget_calls"
            ).fetchall()
            ledger = c.execute(
                "SELECT reserved_micros,unknown_micros,spent_micros "
                "FROM mobile_budget WHERE id=1"
            ).fetchone()
            call_count = c.execute(
                "SELECT COUNT(*) FROM mobile_budget_calls"
            ).fetchone()[0]
            c.close()
            record(
                "V02_restart_freezes_calling_to_unknown",
                calls == [("unknown", None)]
                and ledger == (0, 100, 0)
                and call_count == 1,
                {
                    "calls": calls,
                    "ledger": ledger,
                    "call_count": call_count,
                },
            )
            third.send_signal(signal.SIGINT)
            out3, _ = third.communicate(timeout=15)
            record(
                "V02_sigint_cleanup",
                third.returncode == 0 and not ready.exists(),
                {"exit": third.returncode, "ready_exists": ready.exists()},
            )
        finally:
            if third.poll() is None:
                third.kill()
                third.communicate(timeout=5)
    finally:
        if first.poll() is None:
            first.kill()
            first.communicate(timeout=5)

    # Startup failure produces non-zero exit and no ready marker.
    fail_root = root / "v02-startup-fail"
    fail_root.mkdir(parents=True, exist_ok=True)
    write_env(
        fail_root,
        {**WORKER_ENV, "MOBILE_OSS_VERIFIED": "false"},
    )
    proc = subprocess.run(
        [PYTHON, "-c", entry_code],
        cwd=fail_root,
        env=proc_env(),
        capture_output=True,
        text=True,
        timeout=20,
        check=False,
    )
    fail_ready = fail_root / "run" / "mobile-worker-ready"
    record(
        "V02_startup_failure_no_ready",
        proc.returncode != 0
        and "Worker startup failed" in (proc.stdout + proc.stderr)
        and not fail_ready.exists(),
        {
            "exit": proc.returncode,
            "ready_exists": fail_ready.exists(),
            "output_tail": (proc.stdout + proc.stderr).strip()[-200:],
        },
    )

    # API never starts MobileWorker, same config/database, using the same env file.
    result_path = root / "v02-api-check.json"
    api_check = subprocess.run(
        [PYTHON, "-c", MOCK_API_MODULE, str(env_path), str(result_path)],
        cwd=worker_root,
        env=proc_env(),
        capture_output=True,
        text=True,
        timeout=30,
        check=False,
    )
    if api_check.returncode != 0:
        raise AssertionError(
            f"API check failed: {api_check.stdout}\n{api_check.stderr}"
        )
    api_result = json.loads(result_path.read_text(encoding="utf-8"))
    record(
        "V02_api_no_mobile_worker_same_db",
        api_result["tasks_during_api_lifespan"] == 0
        and not api_result["lock_held_by_api"]
        and not api_result["mobile_ready_exists"]
        and api_result["api_database_path"] == api_result["worker_repo_database_path"]
        and Path(api_result["api_database_path"]).resolve() == db_path.resolve(),
        api_result,
    )


API_BASE_ENV = {
    "APP_HOST": "127.0.0.1",
    "ALLOW_REMOTE_BIND": "false",
    "TRUSTED_HOSTS": "testserver,127.0.0.1,localhost",
    "AUTH_REQUIRED": "true",
    "SESSION_COOKIE_SECURE": "true",
    "ENABLE_WORKER": "false",
    "ENABLE_CLIPPER": "false",
    "ENABLE_AI_COVERS": "false",
    "ANNUAL_REPORT_ENABLED": "false",
    "FLIP_REPORT_ENABLED": "false",
    "DASHSCOPE_VOCABULARY_ENABLED": "false",
    "MOBILE_API_ENABLED": "true",
    "MOBILE_OSS_VERIFIED": "false",
    "MOBILE_UPLOAD_ONLY_ENABLED": "false",
    "MOBILE_ANALYSIS_ENABLED": "false",
    "MOBILE_HIGHLIGHTS_ENABLED": "false",
    "MOBILE_HIGHLIGHT_REANALYSIS_ENABLED": "false",
}


def start_api(root: Path, port: int, trusted_proxy_ips: str):
    root.mkdir(parents=True, exist_ok=True)
    write_env(
        root,
        {
            **API_BASE_ENV,
            "APP_PORT": str(port),
            "TRUSTED_PROXY_IPS": trusted_proxy_ips,
        },
    )
    # Seed a local account for Cookie Secure login verification.
    db_path = root / "data" / "mobile-verify.sqlite3"
    Database(db_path).initialize()
    AuthRepository(Database(db_path)).create_user(
        "alice", "alice", hash_password("verify-password-123"), is_admin=False
    )
    proc = subprocess.Popen(
        [PYTHON, "-m", "pocket48_summarizer.cli"],
        cwd=root,
        env=proc_env(),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
    )
    deadline = time.monotonic() + 20
    with httpx.Client(trust_env=False, timeout=5) as client:
        while time.monotonic() < deadline:
            if proc.poll() is not None:
                out = proc.stdout.read() if proc.stdout else ""
                raise AssertionError(f"API exited rc={proc.returncode}: {out}")
            try:
                if client.get(f"http://127.0.0.1:{port}/healthz").status_code == 200:
                    break
            except httpx.HTTPError:
                time.sleep(0.1)
        else:
            raise AssertionError("API health timeout")
    return proc


def verify_v03(root: Path) -> None:
    # Trusted proxy at 127.0.0.1.
    trusted_root = root / "v03-trusted"
    api = start_api(trusted_root, 18775, "127.0.0.1")
    try:
        base = "http://127.0.0.1:18775"
        with httpx.Client(trust_env=False, timeout=10) as client:
            r = client.get(
                base + "/api/mobile/v1/capabilities",
                headers={"X-Forwarded-Proto": "https"},
            )
            record(
                "V03_trusted_proxy_https_accepted",
                r.status_code == 401
                and r.json()["error"]["code"] == "authentication_required",
                {"status": r.status_code, "body": r.json()},
            )
            r = client.get(base + "/api/mobile/v1/capabilities")
            record(
                "V03_direct_http_blocked",
                r.status_code == 403
                and r.json()["error"]["code"] == "https_required",
                {"status": r.status_code, "body": r.json()},
            )
            r = client.get(
                base + "/api/mobile/v1/capabilities",
                headers=[
                    ("X-Forwarded-Proto", "https"),
                    ("X-Forwarded-Proto", "https"),
                ],
            )
            record(
                "V03_duplicate_forwarded_proto_blocked",
                r.status_code == 403
                and r.json()["error"]["code"] == "https_required",
                {"status": r.status_code, "body": r.json()},
            )
            r = client.get(
                base + "/api/mobile/v1/capabilities",
                headers={
                    "Host": "evil.example",
                    "X-Forwarded-Proto": "https",
                },
            )
            record(
                "V03_bad_host_blocked",
                r.status_code == 400,
                {"status": r.status_code},
            )
            r = client.post(
                base + "/login",
                data={"username": "alice", "password": "verify-password-123"},
                follow_redirects=False,
            )
            cookies = r.headers.get_list("set-cookie")
            record(
                "V03_cookie_secure",
                r.status_code == 303
                and any(
                    c.startswith("p48_session=") and "Secure" in c for c in cookies
                )
                and any(c.startswith("p48_csrf=") and "Secure" in c for c in cookies),
                {
                    "status": r.status_code,
                    "cookies": [
                        c.split(";", 1)[0].split("=", 1)[0] + "=..."
                        + ("; Secure" if "Secure" in c else "")
                        for c in cookies
                    ],
                },
            )
    finally:
        api.terminate()
        api.communicate(timeout=15)

    # Configured trusted proxy does not match loopback peer -> spoof ineffective.
    untrusted_root = root / "v03-untrusted"
    api2 = start_api(untrusted_root, 18776, "10.99.99.99")
    try:
        with httpx.Client(trust_env=False, timeout=10) as client:
            r = client.get(
                "http://127.0.0.1:18776/api/mobile/v1/capabilities",
                headers={"X-Forwarded-Proto": "https"},
            )
            record(
                "V03_untrusted_spoof_blocked",
                r.status_code == 403
                and r.json()["error"]["code"] == "https_required",
                {"status": r.status_code, "body": r.json()},
            )
    finally:
        api2.terminate()
        api2.communicate(timeout=15)

    # Default empty trusted proxy list trusts no forwarded header (and proves
    # uvicorn implicit loopback proxy trust is disabled).
    default_root = root / "v03-default"
    api3 = start_api(default_root, 18777, "")
    try:
        with httpx.Client(trust_env=False, timeout=10) as client:
            r = client.get(
                "http://127.0.0.1:18777/api/mobile/v1/capabilities",
                headers={"X-Forwarded-Proto": "https"},
            )
            record(
                "V03_default_no_trusted_proxy",
                r.status_code == 403
                and r.json()["error"]["code"] == "https_required",
                {"status": r.status_code, "body": r.json()},
            )
    finally:
        api3.terminate()
        api3.communicate(timeout=15)


def main() -> None:
    BASELINE.mkdir(parents=True, exist_ok=True)
    prod_before = sha256(PROD_DB)
    prod_mtime_before = PROD_DB.stat().st_mtime_ns
    verify_v01(BASELINE)
    verify_v02(BASELINE)
    verify_v03(BASELINE)
    prod_after = sha256(PROD_DB)
    prod_mtime_after = PROD_DB.stat().st_mtime_ns
    record(
        "PROD_DB_untouched",
        prod_before == prod_after and prod_mtime_before == prod_mtime_after,
        {
            "sha256_before": prod_before,
            "sha256_after": prod_after,
            "mtime_unchanged": prod_mtime_before == prod_mtime_after,
        },
    )
    out = BASELINE / "verify-results.json"
    out.write_text(
        json.dumps({"results": RESULTS}, ensure_ascii=False, indent=2),
        encoding="utf-8",
    )
    print(f"ALL_PASS={len(RESULTS)} results_file={out}")


if __name__ == "__main__":
    main()
