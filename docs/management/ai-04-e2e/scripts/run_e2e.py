#!/usr/bin/env python3
"""AI-04 联合验收：真实 Android 真机下载/重装 + 真实隔离 API/Worker + Fake OSS + Mock 供应商。

安全边界：
- 仅使用后端 scripts/mobile_e2e_fake（MOBILE_E2E_FAKE=1，沙箱在 /tmp，拒绝真实密钥/不加载 .env）；
- 供应商全部为 httpx.MockTransport，不访问外部网络、不产生真实费用；
- 不修改生产服务器、不合并 PR。
"""
from __future__ import annotations

import hashlib
import json
import os
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
from contextlib import closing
from pathlib import Path

import httpx

ROOT = Path(__file__).resolve().parents[4]
OUT = ROOT / "docs/management/ai-04-e2e/evidence"
BACKEND = Path(os.environ.get("BACKEND_DIR", "/Users/jiayicong/PycharmProjects/pocket48-summarizer"))
PYTHON = os.environ.get("PYTHON_BIN", str(BACKEND / ".venv/bin/python"))
RUNTIME = Path(__file__).resolve().parent / "runtime_wrapper.py"
API_PORT = 18781
TLS_PORT = 18780
PKG = "com.pockt48.lrc_to_cc_video.debug"
TEST_PKG = PKG + ".test"
RUNNER = TEST_PKG + "/androidx.test.runner.AndroidJUnitRunner"
TEST_CLASS = "com.pockt48.lrc_to_cc_video.data.ai.Ai04CloudRecoveryE2eDeviceTest"
PASSWORD_A = "r05-alice-only-password"
PASSWORD_B = "r05-bob-only-password"
LIVE_ID = "1341159893559480320"
PENDING_LIVE_ID = "1341159893559480321"


def run(args, *, cwd=ROOT, env=None, check=True, timeout=600):
    proc = subprocess.run(
        [str(a) for a in args],
        cwd=str(cwd),
        env=env,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=timeout,
    )
    if check and proc.returncode != 0:
        raise RuntimeError(f"command failed ({proc.returncode}): {' '.join(map(str,args))}\n{proc.stdout[-3000:]}")
    return proc.stdout


def adb(*args, check=True, timeout=120):
    serial = os.environ.get("ANDROID_SERIAL", "").strip()
    prefix = ["adb"] + (["-s", serial] if serial else [])
    return run(prefix + list(args), check=check, timeout=timeout)


class Sandbox:
    def __init__(self, name: str, *, policy: str | None = None):
        self.name = name
        self.dir = Path(tempfile.mkdtemp(prefix=f"ai04-{name}-"))
        self.policy = policy
        self.env = {
            **os.environ,
            "AI04_BACKEND_DIR": str(BACKEND),
            "MOBILE_E2E_FAKE": "1",
            "MOBILE_E2E_SANDBOX": str(self.dir),
            "MOBILE_E2E_API_PORT": str(API_PORT),
            "MOBILE_E2E_TLS_PORT": str(TLS_PORT),
            "POCKET48_ENV_FILE": str(self.dir / "empty.env"),
        }
        if policy:
            self.env["MOBILE_E2E_AUTHORIZATION_POLICY"] = policy
        Path(self.env["POCKET48_ENV_FILE"]).write_text("", encoding="utf-8")
        self.procs: dict[str, subprocess.Popen] = {}
        self.logs = self.dir / "logs"
        self.logs.mkdir(parents=True, exist_ok=True)
        run([PYTHON, RUNTIME, "seed-users"], env=self.env, cwd=BACKEND, check=True)

    @property
    def db_path(self) -> Path:
        return self.dir / "data" / "mobile-e2e.sqlite3"

    @property
    def cert(self) -> Path:
        return self.dir / "tls/cert.pem"

    def issue_grant(self, scope: str, max_budget_cny: str, key: str) -> dict:
        code = r"""
import json, os, sys
from pathlib import Path
backend = Path(os.environ["AI04_BACKEND_DIR"])
sys.path[:0] = [str(backend / "src"), str(backend / "scripts/mobile_e2e_fake")]
import common
from pocket48_summarizer.db import Database
from pocket48_summarizer.mobile import budget
from pocket48_summarizer.mobile.authorization import GrantScope, issue_grant, now_ms
settings = common.make_settings(Path(os.environ["MOBILE_E2E_SANDBOX"]))
policy = os.environ.get("MOBILE_E2E_AUTHORIZATION_POLICY")
if policy:
    settings.mobile_authorization_policy = policy
db = Database(settings.database_path)
db.initialize()
at = now_ms()
budget.ensure(db, settings, at)
validity = 3_600_000
result = issue_grant(
    db, settings,
    scope=GrantScope.from_features([x for x in os.environ["E2E_GRANT_SCOPE"].split(",") if x]),
    authorization_reference="AI04-E2E-" + os.environ["E2E_GRANT_KEY"],
    max_budget_micros=int(float(os.environ["E2E_GRANT_BUDGET_CNY"]) * 1_000_000),
    created_by="ai04-e2e-operator",
    expires_ms=at + validity,
    issue_key=os.environ["E2E_GRANT_KEY"],
    validity_ms=validity,
    at_ms=at,
)
print(json.dumps(result, ensure_ascii=False))
"""
        env = {
            **self.env,
            "E2E_GRANT_SCOPE": scope,
            "E2E_GRANT_BUDGET_CNY": max_budget_cny,
            "E2E_GRANT_KEY": key,
        }
        out = run([PYTHON, "-c", code], env=env, cwd=BACKEND, check=True)
        lines = [line for line in out.strip().splitlines() if line.strip()]
        return json.loads(lines[-1])

    def spawn(self, name: str, args: list[str]):
        log = (self.logs / f"{name}.log").open("ab")
        proc = subprocess.Popen(
            [PYTHON, str(RUNTIME), *args],
            env=self.env,
            cwd=str(BACKEND),
            stdout=log,
            stderr=subprocess.STDOUT,
        )
        self.procs[name] = proc

    def start_api(self):
        self.spawn("api", ["api"])
        deadline = time.time() + 25
        while time.time() < deadline:
            if self.procs["api"].poll() is not None:
                raise RuntimeError("api exited: " + (self.logs / "api.log").read_text()[-1500:])
            try:
                if httpx.get(f"http://127.0.0.1:{API_PORT}/healthz", timeout=1).status_code == 200:
                    return
            except Exception:
                pass
            time.sleep(0.15)
        raise RuntimeError("api not ready")

    def start_proxy(self):
        self.spawn("proxy", ["proxy"])
        deadline = time.time() + 15
        while time.time() < deadline:
            try:
                if self.cert.is_file() and httpx.get(f"http://127.0.0.1:{API_PORT}/healthz", timeout=1).status_code == 200:
                    return
            except Exception:
                pass
            time.sleep(0.15)
        raise RuntimeError("proxy/cert not ready")

    def start_worker(self):
        self.spawn("worker", ["worker"])
        ready = self.dir / "run/mobile-worker-ready"
        deadline = time.time() + 20
        while time.time() < deadline:
            if ready.is_file():
                return
            if self.procs["worker"].poll() is not None:
                raise RuntimeError("worker exited: " + (self.logs / "worker.log").read_text()[-1500:])
            time.sleep(0.15)
        raise RuntimeError("worker not ready")

    def stop(self, name: str, force: bool = False):
        proc = self.procs.pop(name, None)
        if proc is None:
            return
        (proc.kill if force else proc.terminate)()
        try:
            proc.wait(timeout=8)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=5)

    def close(self):
        for name in ("worker", "api", "proxy"):
            self.stop(name)

    def db(self) -> sqlite3.Connection:
        conn = sqlite3.connect(str(self.db_path), timeout=10)
        conn.row_factory = sqlite3.Row
        return conn

    def provider_counts(self) -> dict[str, int]:
        counts: dict[str, int] = {}
        file = self.dir / "provider-counts.jsonl"
        if file.is_file():
            for line in file.read_text(encoding="utf-8").splitlines():
                if line.strip():
                    ev = json.loads(line)["event"]
                    counts[ev] = counts.get(ev, 0) + 1
        return counts

    def reset_provider_counts(self):
        file = self.dir / "provider-counts.jsonl"
        if file.exists():
            file.unlink()

    def proxy_requests(self) -> list[dict]:
        file = self.dir / "proxy-log.jsonl"
        if not file.is_file():
            return []
        out = []
        for line in file.read_text(encoding="utf-8").splitlines():
            if line.strip():
                out.append(json.loads(line))
        return out

    def reset_proxy_log(self):
        file = self.dir / "proxy-log.jsonl"
        file.write_text("", encoding="utf-8")

    def proxy_count(self, method: str, suffix: str) -> int:
        return sum(1 for r in self.proxy_requests() if r["method"] == method and r["path"].endswith(suffix))

    def proxy_count_prefix(self, method: str, prefix: str) -> int:
        return sum(1 for r in self.proxy_requests() if r["method"] == method and r["path"].startswith(prefix))

    def set_proxy_faults(self, rules: list[dict]):
        (self.dir / "proxy-faults.json").write_text(json.dumps({"rules": rules}), encoding="utf-8")

    def set_provider_faults(self, faults: dict):
        (self.dir / "provider-faults.json").write_text(json.dumps(faults), encoding="utf-8")

    def db_summary(self) -> dict:
        with closing(self.db()) as c:
            jobs = [dict(r) for r in c.execute(
                "SELECT id, state, owner_id, result_version, live_id, source_json FROM mobile_jobs ORDER BY created_ms,id"
            )]
            uploads = c.execute("SELECT COUNT(*) FROM mobile_uploads").fetchone()[0]
            actions = [dict(r) for r in c.execute("SELECT operation, COUNT(*) c FROM mobile_actions GROUP BY operation")]
            results = [dict(r) for r in c.execute("SELECT job_id, result_version, payload_json FROM mobile_results ORDER BY job_id, result_version")]
            budget = c.execute("SELECT * FROM mobile_budget WHERE id=1").fetchone()
            budget_calls = [dict(r) for r in c.execute("SELECT * FROM mobile_budget_calls ORDER BY stage, call_key")]
            stages = [dict(r) for r in c.execute("SELECT stage,submit_state,COUNT(*) c FROM mobile_stages GROUP BY stage,submit_state ORDER BY stage,submit_state")]
            grants = []
            if c.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='mobile_authorization_grants'").fetchone():
                grants = [dict(r) for r in c.execute(
                    "SELECT grant_id,policy,generation,state,authorized_scope_json,job_id,owner_id,consumed_ms FROM mobile_authorization_grants ORDER BY generation"
                )]
            ledger_ops = c.execute("SELECT COUNT(*) FROM mobile_operation_ledger").fetchone()[0] if c.execute("SELECT 1 FROM sqlite_master WHERE type='table' AND name='mobile_operation_ledger'").fetchone() else None
        return {
            "jobs": jobs,
            "jobs_count": len(jobs),
            "uploads": uploads,
            "actions": actions,
            "budget": dict(budget) if budget else None,
            "budget_calls": budget_calls,
            "stages": stages,
            "grants": grants,
            "operation_ledger_rows": ledger_ops,
            "results": [
                {
                    "job_id": r["job_id"],
                    "result_version": r["result_version"],
                    "payload_sha256": hashlib.sha256(r["payload_json"].encode("utf-8")).hexdigest(),
                }
                for r in results
            ],
        }

    def wait_job_terminal(self, job_id: str, timeout: float = 90.0) -> dict:
        deadline = time.time() + timeout
        last = {}
        while time.time() < deadline:
            with closing(self.db()) as c:
                row = c.execute("SELECT id, state, result_version FROM mobile_jobs WHERE id=?", (job_id,)).fetchone()
                if row:
                    last = dict(row)
                    if last["state"] in ("completed", "partial_failed", "failed", "cancelled"):
                        return last
            time.sleep(0.3)
        raise RuntimeError(f"job {job_id} not terminal: {last}")


def push_fixture(sandbox: Sandbox):
    device_dir = f"/sdcard/Android/data/{PKG}/files/ai04-fixture"
    adb("shell", "mkdir", "-p", device_dir)
    adb("push", sandbox.cert, f"{device_dir}/ca.pem")
    adb("push", ROOT / "app/src/androidTest/assets/video/drift_30s.mp4", f"{device_dir}/source.mp4")


def reinstall_fresh(sandbox: Sandbox, *, push_source: bool = True):
    adb("uninstall", PKG, check=False, timeout=60)
    adb("uninstall", TEST_PKG, check=False, timeout=60)
    app_apk = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
    test_apk = ROOT / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    adb("install", "-r", "-t", app_apk, timeout=180)
    adb("install", "-r", "-t", test_apk, timeout=180)
    adb("reverse", f"tcp:{TLS_PORT}", f"tcp:{TLS_PORT}")
    adb("shell", "mkdir", "-p", f"/sdcard/Android/data/{PKG}/files/ai04-fixture")
    if push_source:
        push_fixture(sandbox)
    else:
        adb("shell", "mkdir", "-p", f"/sdcard/Android/data/{PKG}/files/ai04-fixture")
        adb("push", sandbox.cert, f"/sdcard/Android/data/{PKG}/files/ai04-fixture/ca.pem")


def uninstall_verified():
    adb("uninstall", PKG, timeout=60)
    adb("uninstall", TEST_PKG, check=False, timeout=60)
    packages = adb("shell", "pm", "list", "packages", PKG)
    assert PKG not in packages, f"package still installed after uninstall: {packages}"
    data_dir = adb("shell", f"test -d /sdcard/Android/data/{PKG} && echo present || echo absent").strip()
    return {"uninstalled": True, "packageListed": False, "externalDataDir": data_dir}


def run_phase(sandbox: Sandbox, method: str, phase: str, extra: dict[str, str], out_name: str) -> dict:
    out_dir = OUT / sandbox.name
    out_dir.mkdir(parents=True, exist_ok=True)
    common = {
        "ai04Phase": phase,
        "ai04BaseUrl": f"https://127.0.0.1:{TLS_PORT}",
        "ai04CaName": "ca.pem",
        "ai04SourceName": "source.mp4",
        "ai04LiveId": LIVE_ID,
        "ai04PendingLiveId": PENDING_LIVE_ID,
        "ai04User": "alice",
        "ai04Password": PASSWORD_A,
        "ai04UserB": "bob",
        "ai04PasswordB": PASSWORD_B,
        **extra,
    }
    cmd = ["shell", "am", "instrument", "-w", "-e", "class", f"{TEST_CLASS}#{method}"]
    for k, v in common.items():
        cmd += ["-e", k, str(v)]
    cmd += [RUNNER]
    output = adb(*cmd, check=False, timeout=420)
    (out_dir / f"{out_name}.instrument.log").write_text(output, encoding="utf-8")
    if "OK (1 test)" not in output:
        raise RuntimeError(f"instrument failed {method}:\n{output[-4000:]}")
    evidence_name = out_name.replace(".json", "-evidence.json")
    adb("pull", f"/sdcard/Android/data/{PKG}/files/ai04-evidence/{evidence_name}", out_dir / evidence_name, check=False)
    path = out_dir / evidence_name
    if not path.is_file():
        # Some evidence files have phase-prefixed names; pull entire directory
        adb("pull", f"/sdcard/Android/data/{PKG}/files/ai04-evidence", out_dir / "device-evidence", check=False)
        candidates = list((out_dir / "device-evidence").rglob(evidence_name))
        if not candidates:
            raise RuntimeError(f"missing evidence {evidence_name}")
        shutil.copy2(candidates[0], path)
    return json.loads(path.read_text(encoding="utf-8"))


def wait_api_restart(sandbox: Sandbox):
    sandbox.start_api()
    sandbox.start_worker()


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for sub in ("main", "pending", "reanalysis"):
        shutil.rmtree(OUT / sub, ignore_errors=True)
    report: dict = {
        "startedAt": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "serial": os.environ.get("ANDROID_SERIAL", ""),
        "liveId": LIVE_ID,
        "pendingLiveId": PENDING_LIVE_ID,
    }
    report["device"] = {
        "model": adb("shell", "getprop", "ro.product.model").strip(),
        "manufacturer": adb("shell", "getprop", "ro.product.manufacturer").strip(),
        "android": adb("shell", "getprop", "ro.build.version.release").strip(),
        "sdk": adb("shell", "getprop", "ro.build.version.sdk").strip(),
        "size": adb("shell", "wm", "size").strip(),
    }

    print("== build debug + androidTest APKs")
    build_log = run([ROOT / "gradlew", ":app:assembleDebug", ":app:assembleDebugAndroidTest", "--console=plain"], cwd=ROOT, timeout=600)
    (OUT / "build.log").write_text(build_log, encoding="utf-8")

    # ------------------------------------------------------------------ main scenario
    main_sb = Sandbox("main")
    try:
        print("== main: start api/proxy/worker", main_sb.dir)
        main_sb.start_api(); main_sb.start_proxy(); main_sb.start_worker()
        reinstall_fresh(main_sb, push_source=True)

        print("== main phase1: first analysis + local review")
        main_sb.reset_provider_counts(); main_sb.reset_proxy_log()
        p1 = run_phase(main_sb, "phase1FirstAnalysisAndLocalReviewSaves", "phase1", {}, "phase1.json")
        host_p1 = {
            "db": main_sb.db_summary(),
            "provider_calls": main_sb.provider_counts(),
            "proxy": {
                "upload_grant": main_sb.proxy_count("POST", "/uploads/audio"),
                "complete_upload": main_sb.proxy_count_prefix("POST", "/api/mobile/v1/uploads/audio/"),
                "create_job": main_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": main_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
                "mock_oss_put": main_sb.proxy_count_prefix("PUT", "/mock-oss/"),
            },
        }
        assert main_sb.db_summary()["jobs_count"] == 1
        assert host_p1["proxy"]["upload_grant"] == 1
        assert host_p1["proxy"]["create_job"] == 1
        assert host_p1["proxy"]["by_live"] == 0
        assert host_p1["db"]["jobs"][0]["live_id"] == LIVE_ID
        assert host_p1["provider_calls"].get("asr_submit") == 1
        assert host_p1["provider_calls"].get("asr_result") == 1
        assert host_p1["provider_calls"].get("llm_summary") == 1
        assert host_p1["provider_calls"].get("llm_highlight") == 1
        assert p1["reviewPersistedLocally"] is True
        report["main"] = {"phase1": p1, "host_phase1": host_p1}

        print("== main: real adb uninstall + reinstall")
        uninstall_info = uninstall_verified()
        before_phase2 = main_sb.db_summary()
        main_sb.reset_provider_counts(); main_sb.reset_proxy_log()
        reinstall_fresh(main_sb, push_source=True)

        print("== main phase2: recovery after full reinstall + account isolation")
        extra2 = {
            "ai04ExpectedJobId": p1["jobId"],
            "ai04ExpectedResultVersion": str(p1["resultVersion"]),
            "ai04ExpectedSummaryHash": p1["summaryHash"],
            "ai04ExpectedHighlightsHash": p1["highlightsHash"],
            "ai04ExpectedEditedStartMs": str(p1["editedStartMs"]),
            "ai04ExpectedEditedEndMs": str(p1["editedEndMs"]),
        }
        p2 = run_phase(main_sb, "phase2RecoveryAfterFullUninstallReinstall", "phase2", extra2, "phase2.json")
        host_p2 = {
            "db": main_sb.db_summary(),
            "provider_calls": main_sb.provider_counts(),
            "proxy": {
                "upload_grant": main_sb.proxy_count("POST", "/uploads/audio"),
                "complete_upload": main_sb.proxy_count_prefix("POST", "/api/mobile/v1/uploads/audio/"),
                "create_job": main_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": main_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
                "mock_oss_put": main_sb.proxy_count_prefix("PUT", "/mock-oss/"),
            },
        }
        assert p2["localDataCleared"] is True
        assert p2["bobLookupStatus"] == "not_found" and p2["bobLeakedJobId"] is False and p2["bobSyncRejected"] is True
        assert p2["aliceReloginRecovered"] is True and p2["summaryHashMatched"] and p2["highlightsHashMatched"]
        assert p2["jobId"] == p1["jobId"] and p2["resultVersion"] == p1["resultVersion"]
        assert host_p2["provider_calls"] == {}, host_p2["provider_calls"]
        assert host_p2["proxy"]["upload_grant"] == 0
        assert host_p2["proxy"]["create_job"] == 0
        assert host_p2["db"]["jobs_count"] == 1
        assert host_p2["db"]["uploads"] == before_phase2["uploads"] == 1
        assert host_p2["db"]["budget"] == before_phase2["budget"], (host_p2["db"]["budget"], before_phase2["budget"])
        report["main"].update({
            "uninstall": uninstall_info,
            "phase2": p2,
            "host_phase2_recovery": host_p2,
        })

        print("== main faults: GET by-live drop_response then delay/timeout then retry")
        main_sb.set_proxy_faults([
            {"method": "GET", "path_prefix": "/api/mobile/v1/analysis-jobs/by-live/", "action": "drop_response", "times": 1},
            {"method": "GET", "path_prefix": "/api/mobile/v1/analysis-jobs/by-live/", "action": "delay", "delay_ms": 3000, "times": 1},
        ])
        main_sb.reset_provider_counts(); main_sb.reset_proxy_log()
        faults = run_phase(main_sb, "networkFaultsDoNotBecomeNotFoundAndRetryRecovers", "faults", extra2, "faults.json")
        host_faults = {
            "provider_calls": main_sb.provider_counts(),
            "proxy": {
                "upload_grant": main_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": main_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": main_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
            },
            "db": main_sb.db_summary(),
        }
        assert faults["droppedFailure"] is True and faults["timedOutFailure"] is True
        assert faults["retryStatus"] == "completed" and faults["summaryHashMatched"]
        assert host_faults["provider_calls"] == {}
        assert host_faults["proxy"]["upload_grant"] == 0 and host_faults["proxy"]["create_job"] == 0
        assert host_faults["db"]["jobs_count"] == 1
        main_sb.set_proxy_faults([])
        report["main"].update({"faults": faults, "host_faults": host_faults})

        print("== main restart: restart API + Worker and re-query")
        main_sb.stop("api"); main_sb.stop("worker")
        time.sleep(0.4)
        main_sb.start_api(); main_sb.start_worker()
        main_sb.reset_provider_counts(); main_sb.reset_proxy_log()
        restart = run_phase(main_sb, "restartRecoveryStillQueriesCloud", "restart", extra2, "restart.json")
        host_restart = {
            "provider_calls": main_sb.provider_counts(),
            "proxy": {
                "upload_grant": main_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": main_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": main_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
            },
            "db": main_sb.db_summary(),
        }
        assert restart["summaryHashMatched"] is True
        assert host_restart["provider_calls"] == {}
        assert host_restart["proxy"]["upload_grant"] == 0 and host_restart["proxy"]["create_job"] == 0
        assert host_restart["db"]["jobs_count"] == 1
        report["main"].update({"restart": restart, "host_restart": host_restart})

        print("== main legacy-gate reanalysis: authorization scope enforcement check")
        results_before = {r["result_version"]: r["payload_sha256"] for r in main_sb.db_summary()["results"]}
        budget_before = main_sb.db_summary()["budget"]
        main_sb.reset_provider_counts(); main_sb.reset_proxy_log()
        legacy_gate = run_phase(
            main_sb,
            "legacyGateExplicitReanalysisBlockedByAuthorizationScope",
            "legacy-gate",
            extra2,
            "legacy-gate.json",
        )
        time.sleep(0.8)
        host_legacy_gate = {
            "provider_calls": main_sb.provider_counts(),
            "proxy": {
                "upload_grant": main_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": main_sb.proxy_count("POST", "/analysis-jobs"),
                "reanalyze": main_sb.proxy_count_prefix("POST", "/api/mobile/v1/analysis-jobs/"),
            },
            "db": main_sb.db_summary(),
            "worker_log_scope_mismatch_count": (main_sb.logs / "worker.log").read_text(encoding="utf-8", errors="ignore").count("authorization_scope_mismatch"),
        }
        results_after = {r["result_version"]: r["payload_sha256"] for r in host_legacy_gate["db"]["results"]}
        assert host_legacy_gate["provider_calls"] == {}
        assert host_legacy_gate["proxy"]["upload_grant"] == 0
        assert host_legacy_gate["proxy"]["create_job"] == 0
        assert host_legacy_gate["db"]["jobs_count"] == 1
        assert host_legacy_gate["db"]["budget"] == budget_before
        assert results_after == results_before
        report["main"].update({
            "legacy_gate_reanalysis": legacy_gate,
            "host_legacy_gate_reanalysis": host_legacy_gate,
            "legacy_gate_reanalysis_defect": {
                "observed": "旧 v1 授权范围不含 highlight_reanalysis；API 接受并入队，但 Worker 拒绝执行 authorization_scope_mismatch，任务停留在 queued",
                "scopeMismatchLogged": host_legacy_gate["worker_log_scope_mismatch_count"] > 0,
                "providerCalls": host_legacy_gate["provider_calls"],
                "resultVersionsUnchanged": True,
            },
        })
    finally:
        main_sb.stop("api"); main_sb.stop("worker"); main_sb.stop("proxy")
        time.sleep(0.5)

    # ------------------------------------------------------------------ pending scenario
    pending_sb = Sandbox("pending")
    try:
        print("== pending: start api/proxy (worker stopped)", pending_sb.dir)
        pending_sb.start_api(); pending_sb.start_proxy()
        reinstall_fresh(pending_sb, push_source=True)
        print("== pending phase create (queued)")
        pending_sb.reset_provider_counts(); pending_sb.reset_proxy_log()
        pending1 = run_phase(pending_sb, "pendingPhaseCreateWithoutWorker", "pending1", {}, "pending1.json")
        host_pending1 = {
            "db": pending_sb.db_summary(),
            "provider_calls": pending_sb.provider_counts(),
            "proxy": {
                "upload_grant": pending_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": pending_sb.proxy_count("POST", "/analysis-jobs"),
            },
        }
        assert host_pending1["db"]["jobs_count"] == 1
        assert host_pending1["provider_calls"] == {}
        assert host_pending1["proxy"]["upload_grant"] == 1 and host_pending1["proxy"]["create_job"] == 1
        report["pending"] = {"phase1": pending1, "host_phase1": host_pending1}

        print("== pending: start worker with slow LLM and wait until ASR done / LLM in flight")
        pending_sb.set_provider_faults({"llm_summary": "slow", "slow_ms": 30_000})
        pending_sb.reset_provider_counts(); pending_sb.reset_proxy_log()
        pending_sb.start_worker()
        deadline = time.time() + 30
        mid = {}
        while time.time() < deadline:
            with closing(pending_sb.db()) as c:
                row = c.execute("SELECT state FROM mobile_jobs WHERE id=?", (pending1["jobId"],)).fetchone()
                stage = c.execute(
                    "SELECT submit_state FROM mobile_stages WHERE job_id=? AND stage='summarizing' ORDER BY attempt DESC LIMIT 1",
                    (pending1["jobId"],),
                ).fetchone()
            counts = pending_sb.provider_counts()
            mid = {
                "job_state": row["state"] if row else None,
                "summarizing_submit_state": stage["submit_state"] if stage else None,
                "provider_calls": counts,
            }
            if counts.get("llm_summary", 0) >= 1 and mid["job_state"] in (
                "summarizing",
                "transcribing",
                "normalizing",
            ):
                break
            time.sleep(0.2)
        assert mid["provider_calls"].get("llm_summary") == 1, mid
        assert mid["job_state"] in ("summarizing", "transcribing", "normalizing"), mid

        print("== pending: real uninstall + reinstall while LLM call in flight")
        pending_uninstall = uninstall_verified()
        pending_sb.reset_proxy_log()
        provider_before_pending2 = pending_sb.provider_counts()
        reinstall_fresh(pending_sb, push_source=False)
        extra_pending = {"ai04ExpectedPendingJobId": pending1["jobId"]}
        print("== pending phase recover (still in flight)")
        pending2 = run_phase(pending_sb, "pendingPhaseRecoverAfterReinstall", "pending2", extra_pending, "pending2.json")
        provider_after_pending2 = pending_sb.provider_counts()
        host_pending2 = {
            "provider_calls_during_recovery": {
                key: provider_after_pending2.get(key, 0) - provider_before_pending2.get(key, 0)
                for key in set(provider_after_pending2) | set(provider_before_pending2)
            },
            "proxy": {
                "upload_grant": pending_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": pending_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": pending_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
            },
            "db": pending_sb.db_summary(),
        }
        assert pending2["lookupStatus"] == "pending" and pending2["jobId"] == pending1["jobId"]
        assert pending2["jobStatus"] in ("transcribing", "normalizing", "summarizing", "highlighting"), pending2
        assert all(v == 0 for v in host_pending2["provider_calls_during_recovery"].values())
        assert host_pending2["proxy"]["upload_grant"] == 0 and host_pending2["proxy"]["create_job"] == 0
        assert host_pending2["db"]["jobs_count"] == 1
        report["pending"].update({
            "mid_llm_processing": mid,
            "uninstall": pending_uninstall,
            "phase2": pending2,
            "host_phase2": host_pending2,
        })

        print("== pending: worker finishes in-flight original job")
        final_job = pending_sb.wait_job_terminal(pending1["jobId"], timeout=120)
        host_pending_complete = {
            "final_job": final_job,
            "provider_calls": pending_sb.provider_counts(),
            "db": pending_sb.db_summary(),
        }
        assert final_job["state"] == "completed"
        assert host_pending_complete["provider_calls"].get("asr_submit") == 1
        assert host_pending_complete["provider_calls"].get("asr_result") == 1
        assert host_pending_complete["provider_calls"].get("llm_summary") == 1
        assert host_pending_complete["provider_calls"].get("llm_highlight") == 1
        assert host_pending_complete["db"]["jobs_count"] == 1
        assert host_pending_complete["db"]["uploads"] == 1
        report["pending"]["host_worker_complete"] = host_pending_complete

        print("== pending phase complete lookup (0 extra provider calls)")
        pending_sb.reset_provider_counts(); pending_sb.reset_proxy_log()
        pending3 = run_phase(pending_sb, "pendingPhaseCompletesOriginalJob", "pending3", extra_pending, "pending3.json")
        host_pending3 = {
            "provider_calls": pending_sb.provider_counts(),
            "proxy": {
                "upload_grant": pending_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": pending_sb.proxy_count("POST", "/analysis-jobs"),
            },
            "db": pending_sb.db_summary(),
        }
        assert pending3["lookupStatus"] == "completed" and pending3["jobId"] == pending1["jobId"]
        assert host_pending3["provider_calls"] == {}
        assert host_pending3["proxy"]["upload_grant"] == 0 and host_pending3["proxy"]["create_job"] == 0
        assert host_pending3["db"]["jobs_count"] == 1
        report["pending"].update({"phase3": pending3, "host_phase3": host_pending3})
    finally:
        pending_sb.stop("api"); pending_sb.stop("worker"); pending_sb.stop("proxy")
        adb("reverse", "--remove", f"tcp:{TLS_PORT}", check=False)

    # ------------------------------------------------------------------ reanalysis success scenario (grant policy)
    re_sb = Sandbox("reanalysis", policy="g4b-multi-grant-v2")
    try:
        print("== reanalysis: grant-policy sandbox + issue authorization with highlight_reanalysis")
        grant = re_sb.issue_grant("analysis,highlights,highlight_reanalysis", "5.0", f"ai04-grant-{int(time.time())}")
        re_sb.start_api(); re_sb.start_proxy(); re_sb.start_worker()
        reinstall_fresh(re_sb, push_source=True)
        re_sb.reset_provider_counts(); re_sb.reset_proxy_log()
        rp1 = run_phase(re_sb, "phase1FirstAnalysisAndLocalReviewSaves", "phase1", {}, "phase1.json")
        host_rp1 = {
            "grant": grant,
            "db": re_sb.db_summary(),
            "provider_calls": re_sb.provider_counts(),
        }
        assert host_rp1["db"]["jobs_count"] == 1
        assert host_rp1["db"]["jobs"][0]["live_id"] == LIVE_ID
        print("== reanalysis: uninstall + reinstall recovery, then explicit reanalysis")
        uninstall_verified()
        reinstall_fresh(re_sb, push_source=True)
        extra_re = {
            "ai04ExpectedJobId": rp1["jobId"],
            "ai04ExpectedResultVersion": str(rp1["resultVersion"]),
            "ai04ExpectedSummaryHash": rp1["summaryHash"],
            "ai04ExpectedHighlightsHash": rp1["highlightsHash"],
            "ai04ExpectedEditedStartMs": str(rp1["editedStartMs"]),
            "ai04ExpectedEditedEndMs": str(rp1["editedEndMs"]),
        }
        re_sb.reset_provider_counts(); re_sb.reset_proxy_log()
        rp2 = run_phase(re_sb, "phase2RecoveryAfterFullUninstallReinstall", "phase2", extra_re, "phase2.json")
        host_rp2 = {
            "provider_calls": re_sb.provider_counts(),
            "proxy": {
                "upload_grant": re_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": re_sb.proxy_count("POST", "/analysis-jobs"),
                "by_live": re_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
            },
            "db": re_sb.db_summary(),
        }
        assert rp2["aliceReloginRecovered"] is True
        assert host_rp2["provider_calls"] == {}
        assert host_rp2["proxy"]["upload_grant"] == 0 and host_rp2["proxy"]["create_job"] == 0

        results_before = {r["result_version"]: r["payload_sha256"] for r in re_sb.db_summary()["results"]}
        budget_before = re_sb.db_summary()["budget"]
        re_sb.reset_provider_counts(); re_sb.reset_proxy_log()
        reanalysis = run_phase(re_sb, "explicitReanalysisGeneratesNewVersionAndKeepsOld", "reanalysis", extra_re, "reanalysis.json")
        host_reanalysis = {
            "provider_calls": re_sb.provider_counts(),
            "proxy": {
                "upload_grant": re_sb.proxy_count("POST", "/uploads/audio"),
                "create_job": re_sb.proxy_count("POST", "/analysis-jobs"),
                "reanalyze": re_sb.proxy_count_prefix("POST", "/api/mobile/v1/analysis-jobs/"),
                "by_live": re_sb.proxy_count_prefix("GET", "/api/mobile/v1/analysis-jobs/by-live/"),
            },
            "db": re_sb.db_summary(),
        }
        results_after = {r["result_version"]: r["payload_sha256"] for r in host_reanalysis["db"]["results"]}
        assert reanalysis["newResultVersion"] > reanalysis["baseResultVersion"]
        for version, digest in results_before.items():
            assert results_after.get(version) == digest, f"old result v{version} changed/removed"
        assert host_reanalysis["proxy"]["create_job"] == 0
        assert host_reanalysis["db"]["jobs_count"] == 1
        assert host_reanalysis["db"]["budget"]["spent_micros"] >= budget_before["spent_micros"]
        assert host_reanalysis["proxy"]["reanalyze"] >= 1
        report["reanalysis"] = {
            "phase1": rp1,
            "host_phase1": host_rp1,
            "phase2": rp2,
            "host_phase2_recovery": host_rp2,
            "reanalysis": reanalysis,
            "host_reanalysis": host_reanalysis,
            "results_before": results_before,
            "results_after": results_after,
        }
    finally:
        re_sb.stop("api"); re_sb.stop("worker"); re_sb.stop("proxy")
        time.sleep(0.5)

    report["finishedAt"] = time.strftime("%Y-%m-%dT%H:%M:%S%z")
    (OUT / "e2e-report.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({
        "ok": True,
        "main_job": report["main"]["phase1"]["jobId"],
        "main_result_version": report["main"]["phase1"]["resultVersion"],
        "main_recovery_provider_calls": report["main"]["host_phase2_recovery"]["provider_calls"],
        "main_recovery_upload_grant": report["main"]["host_phase2_recovery"]["proxy"]["upload_grant"],
        "main_recovery_create_job": report["main"]["host_phase2_recovery"]["proxy"]["create_job"],
        "bob_isolated": report["main"]["phase2"]["bobLookupStatus"],
        "review_recovered_after_uninstall": report["main"]["phase2"]["localReviewRecovered"],
        "pending_phase": report["pending"]["phase2"]["jobStatus"],
        "pending_provider_calls": report["pending"]["host_worker_complete"]["provider_calls"],
        "reanalysis_versions": report["reanalysis"]["host_reanalysis"]["db"]["results"],
        "report": str(OUT / "e2e-report.json"),
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
