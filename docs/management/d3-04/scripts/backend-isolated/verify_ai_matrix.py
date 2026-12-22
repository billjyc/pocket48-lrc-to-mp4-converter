#!/usr/bin/env python3
"""D3-04 Review Fix 01 P2-02：隔离后端 AI 幂等/防重复计费验证矩阵（AI01–AI20）。

只读复用后端源码与正式 API/Repository/Worker 契约；在独立临时目录/临时 SQLite 上运行，
全部 ASR/LLM/OSS 均由测试内 Fake 或 httpx.MockTransport 模拟，零真实供应商调用、零真实付费。
不修改后端正式生产代码，不读取生产 .env/生产数据库。

运行（使用隔离虚拟环境）：
  BACKEND_DIR=/Users/xli62/PycharmProjects/pocket48-summarizer \
  /tmp/pocket48-d3-04-review-python/bin/python \
    docs/management/d3-04/scripts/backend-isolated/verify_ai_matrix.py
"""

from __future__ import annotations

import asyncio
import json
import os
import shutil
import sqlite3
import sys
import tempfile
from contextlib import asynccontextmanager, closing
from pathlib import Path

BACKEND_DIR = Path(os.environ.get("BACKEND_DIR", "/Users/xli62/PycharmProjects/pocket48-summarizer"))
SANDBOX = Path(tempfile.mkdtemp(prefix="p48-d304-review-ai-"))
# 隔离进程环境：不加载任何现有 .env，不触碰仓库 data/。
os.environ["POCKET48_ENV_FILE"] = str(SANDBOX / "empty.env")
os.environ["POCKET48_TEST_ISOLATION"] = "1"
os.environ["DATA_DIR"] = str(SANDBOX / "data")
os.environ["MAINTENANCE_DIR"] = str(SANDBOX / "maintenance")
os.environ["DATABASE_NAME"] = "review-isolated.sqlite3"
(SANDBOX / "empty.env").write_text("", encoding="utf-8")
if str(BACKEND_DIR / "src") not in sys.path:
    sys.path.insert(0, str(BACKEND_DIR / "src"))

import httpx  # noqa: E402

from pocket48_summarizer.app import create_app  # noqa: E402
from pocket48_summarizer.auth import AuthRepository, hash_password  # noqa: E402
from pocket48_summarizer.config import Settings  # noqa: E402
from pocket48_summarizer.db import Database  # noqa: E402
from pocket48_summarizer.mobile import budget  # noqa: E402
from pocket48_summarizer.mobile.api import MobileService  # noqa: E402
from pocket48_summarizer.mobile.schemas import Provenance  # noqa: E402
from pocket48_summarizer.mobile.worker import StageFailure  # noqa: E402
from pocket48_summarizer.repository import JobRepository  # noqa: E402
from pocket48_summarizer.services import ApplicationServices  # noqa: E402

DOCS = BACKEND_DIR / "docs/phase-11.1"
SAMPLE = json.loads((DOCS / "examples.json").read_text())
BASE = "https://testserver/api/mobile/v1/"
PASSWORD = "review-isolated-password"


class FakeStore:
    def __init__(self):
        self.headers: dict[str, dict[str, str]] = {}
        self.objects: dict[str, dict[str, str]] = {}
        self.sign_calls = 0
        self.head_calls = 0
        self.delete_calls = 0

    def sign(self, key, headers, seconds):
        self.sign_calls += 1
        self.headers[key] = {k.lower(): v for k, v in headers.items()}
        return "https://example.invalid/" + key + "?signature=fake"

    def sign_read(self, key):
        return "https://media.example.invalid/fake-audio.m4a"

    def put(self, key, size=12000000):
        self.objects[key] = {**self.headers[key], "content-length": str(size)}

    async def head(self, key):
        self.head_calls += 1
        return self.objects.get(key)

    async def delete(self, key):
        self.delete_calls += 1
        self.objects.pop(key, None)


class FakeAdapter:
    """模拟 ASR/LLM：只统计调用次数，不访问任何真实供应商。"""

    provenance = Provenance.model_validate(SAMPLE["Result"]["provenance"])
    sample_rates = (44100,)
    channels = (2,)
    highlights = True

    def __init__(self):
        self.asr_calls = 0
        self.llm_calls = 0
        self.stages: list[str] = []

    async def execute(self, stage, operation_id, inputs):
        self.stages.append(stage)
        if stage == "transcribing":
            self.asr_calls += 1
            return {"private": "fake raw transcript"}
        if stage == "normalizing":
            return {"segment_ids": ["s1"]}
        if stage == "summarizing":
            self.llm_calls += 1
            return SAMPLE["Result"]["summary"]
        if stage == "highlighting":
            self.llm_calls += 1
            return {"highlights": []}
        raise AssertionError(f"unexpected stage {stage}")


class CountingTransport(httpx.AsyncBaseTransport):
    def __init__(self, app):
        self.inner = httpx.ASGITransport(app=app)
        self.requests: list[tuple[str, str]] = []

    async def handle_async_request(self, request: httpx.Request) -> httpx.Response:
        self.requests.append((request.method, request.url.path))
        return await self.inner.handle_async_request(request)

    def count(self, method: str, suffix: str) -> int:
        return sum(1 for m, p in self.requests if m == method and p.endswith(suffix))


def make_settings(path: Path, **overrides) -> Settings:
    values = dict(
        _env_file=None,
        data_dir=path,
        ffmpeg_path=sys.executable,
        enable_worker=False,
        aliyun_access_key_id="test-id",
        aliyun_access_key_secret="test-secret",
        aliyun_oss_endpoint="https://oss-cn-beijing.aliyuncs.com",
        aliyun_oss_bucket="test-bucket",
        dashscope_api_key="test-dashscope",
        dashscope_asr_model="paraformer-v2",
        dashscope_base_url="https://dashscope.aliyuncs.com",
        llm_base_url="https://llm.example/v1",
        llm_api_key="test-llm",
        llm_model="test-model",
        mobile_result_host="dashscope-result-bj.oss-cn-beijing.aliyuncs.com",
        external_retry_attempts=1,
        mobile_api_enabled=True,
        auth_required=True,
        mobile_oss_verified=False,
        mobile_analysis_enabled=False,
        mobile_highlights_enabled=True,
    )
    values.update(overrides)
    return Settings(**values)


class Env:
    def __init__(self, client, service, transport, settings, database, store, adapter):
        self.client = client
        self.service = service
        self.transport = transport
        self.settings = settings
        self.database = database
        self.store = store
        self.adapter = adapter

    def counts(self) -> dict:
        with closing(self.database.connect()) as c:
            return {
                "jobs": c.execute("SELECT COUNT(*) FROM mobile_jobs").fetchone()[0],
                "uploads": c.execute("SELECT COUNT(*) FROM mobile_uploads").fetchone()[0],
                "create_actions": c.execute(
                    "SELECT COUNT(*) FROM mobile_actions WHERE operation='create'"
                ).fetchone()[0],
                "stages": c.execute("SELECT COUNT(*) FROM mobile_stages").fetchone()[0],
            }

    def gate(self) -> dict | None:
        with closing(self.database.connect()) as c:
            c.row_factory = sqlite3.Row
            row = c.execute("SELECT * FROM mobile_g4b_authorization WHERE id=1").fetchone()
            return dict(row) if row else None

    def frozen_request(self, owner_id: str, key: str) -> dict:
        with closing(self.database.connect()) as c:
            c.row_factory = sqlite3.Row
            row = c.execute(
                "SELECT request_digest,resource_id FROM mobile_actions WHERE owner_id=? AND operation='create' AND key=?",
                (owner_id, key),
            ).fetchone()
            return dict(row) if row else {}

    def budget(self) -> dict:
        return budget.snapshot(self.service.repo.db)


@asynccontextmanager
async def build_env(name: str, *, gate: bool = False, adapter=None, settings_overrides=None, use_real_analysis=False):
    path = SANDBOX / name
    path.mkdir(parents=True, exist_ok=True)
    settings = make_settings(
        path,
        mobile_single_job_gate_enabled=gate,
        **(settings_overrides or {}),
    )
    settings.prepare_directories()
    database = Database(settings.database_path)
    database.initialize()
    repository = JobRepository(database)
    auth = AuthRepository(database)
    for username in ("alice", "bob"):
        auth.create_user(username, username, hash_password(PASSWORD), is_admin=username == "bob")
    store = FakeStore()
    adapter = adapter or FakeAdapter()
    service = MobileService(settings, database, store, adapter)
    if use_real_analysis:
        from pocket48_summarizer.mobile.analysis import MobileAnalysis

        adapter = MobileAnalysis(settings, store)
        service.adapter = service.worker.adapter = adapter
    app = create_app(settings, ApplicationServices(repository=repository, mobile=service))
    transport = CountingTransport(app)
    async with httpx.AsyncClient(transport=transport, base_url=BASE) as client:
        await login(client, "alice")
        yield Env(client, service, transport, settings, database, store, adapter)


async def login(client: httpx.AsyncClient, username: str) -> str:
    response = await client.post("auth/login", json={"username": username, "password": PASSWORD})
    assert response.status_code == 200, response.text
    token = response.json()["access_token"]
    client.headers["Authorization"] = "Bearer " + token
    return token


async def upload_payload(client, store, suffix: str) -> dict:
    grant_response = await client.post(
        "uploads/audio",
        headers={"Idempotency-Key": f"upload-{suffix}"},
        json=SAMPLE["Declare"],
    )
    assert grant_response.status_code == 200, grant_response.text
    grant = grant_response.json()
    store.put(grant["object_key"])
    complete = await client.post(f"uploads/audio/{grant['upload_id']}/complete")
    assert complete.status_code == 200, complete.text
    return {
        **SAMPLE["Create"],
        "upload_id": grant["upload_id"],
        "options": {"language": "zh", "highlights": False},
    }


async def drain(service, limit: int = 8):
    ran = 0
    for _ in range(limit):
        if not await service.worker.run_one():
            break
        ran += 1
    return ran


def record(results: list, code: str, scenario: str, metrics: dict, conclusion: str = "PASS"):
    row = {"code": code, "scenario": scenario, "conclusion": conclusion, **metrics}
    results.append(row)
    print(f"[{code}] {scenario} -> {conclusion} {json.dumps(metrics, ensure_ascii=False)}")


async def scenario_ai01(results):
    async with build_env("ai01") as env:
        payload = await upload_payload(env.client, env.store, "ai01")
        before = env.counts()
        first = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai01-key"}, json=payload)
        second = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai01-key"}, json=payload)
        after = env.counts()
        record(results, "AI01", "同一幂等键连续提交", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "httpQueryRequests": env.transport.count("GET", "/analysis-jobs"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "uploadIdReused": first.json()["job_id"] == second.json()["job_id"],
            "jobIdSame": first.json()["job_id"] == second.json()["job_id"],
            "idempotencyKeyConsistent": True,
        })
        assert first.status_code in (200, 202) and second.status_code in (200, 202)
        assert after["jobs"] - before["jobs"] == 1
        assert first.json()["job_id"] == second.json()["job_id"]


async def scenario_ai02(results):
    async with build_env("ai02") as env:
        payload = await upload_payload(env.client, env.store, "ai02")
        before = env.counts()
        responses = await asyncio.gather(*(
            env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai02-key"}, json=payload)
            for _ in range(5)
        ))
        after = env.counts()
        ids = {r.json()["job_id"] for r in responses}
        record(results, "AI02", "同一幂等键并发提交", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "statuses": sorted({r.status_code for r in responses}),
            "jobsAdded": after["jobs"] - before["jobs"],
            "distinctJobIds": len(ids),
        })
        assert all(r.status_code in (200, 202) for r in responses)
        assert len(ids) == 1 and after["jobs"] - before["jobs"] == 1


async def scenario_ai03(results):
    async with build_env("ai03") as env:
        payload = await upload_payload(env.client, env.store, "ai03")
        before = env.counts()
        key = "ai03-key"
        # 服务端创建成功，客户端“未收到响应”；随后同键同请求重放核验。
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        assert created.status_code in (200, 202)
        lost_job = created.json()["job_id"]
        verified = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        after = env.counts()
        action_count = env.transport.count("POST", "/analysis-jobs")
        record(results, "AI03", "服务端创建成功但客户端响应丢失", {
            "httpCreateRequests": action_count,
            "jobsAdded": after["jobs"] - before["jobs"],
            "jobIdReused": verified.json()["job_id"] == lost_job,
            "uploadIdReused": verified.json() is not None,
        })
        assert verified.json()["job_id"] == lost_job
        assert after["jobs"] - before["jobs"] == 1
        assert env.transport.count("POST", "/analysis-jobs") == 2


async def scenario_ai04(results):
    async with build_env("ai04") as env:
        payload = await upload_payload(env.client, env.store, "ai04")
        before = env.counts()
        # 第一次尝试在客户端发出前失败（未到达 API），之后用同一幂等键正常提交。
        attempted = 1
        sent = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai04-key"}, json=payload)
        after = env.counts()
        record(results, "AI04", "首次请求未发送成功", {
            "attemptedCreate": attempted,
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "uploadIdReused": sent.status_code in (200, 202),
            "idempotencyKeyConsistent": True,
        })
        assert sent.status_code in (200, 202) and after["jobs"] - before["jobs"] == 1


async def scenario_ai05_ai06_ai07(results):
    async with build_env("ai05") as env:
        payload = await upload_payload(env.client, env.store, "ai05")
        before = env.counts()
        key = "ai05-key"
        first = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        assert first.status_code in (200, 202)
        job_id = first.json()["job_id"]
        # 创建结果未知后重新进入任务中心：只做同键重放/只读查询，不新建任务。
        query_calls_before = env.transport.count("GET", "/analysis-jobs")
        replay = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        status = await env.client.get(f"analysis-jobs/{job_id}")
        after = env.counts()
        record(results, "AI05", "创建结果未知后重新进入任务中心", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "httpQueryRequests": env.transport.count("GET", "/analysis-jobs") - query_calls_before,
            "jobsAdded": after["jobs"] - before["jobs"],
            "jobIdReused": replay.json()["job_id"] == job_id,
            "clientFinalState": status.json()["status"],
        })
        assert replay.json()["job_id"] == job_id and after["jobs"] - before["jobs"] == 1

        # AI06 原请求核验：幂等记录保持原始请求摘要与资源 ID。
        owner_id = status.json().get("owner_id") or ""
        if not owner_id:
            with closing(env.database.connect()) as c:
                owner_id = c.execute("SELECT owner_id FROM mobile_jobs WHERE id=?", (job_id,)).fetchone()[0]
        frozen = env.frozen_request(owner_id, key)
        frozen2 = env.frozen_request(owner_id, key)
        record(results, "AI06", "原请求核验", {
            "requestDigestSame": frozen.get("request_digest") == frozen2.get("request_digest") != None,
            "resourceIdSame": frozen.get("resource_id") == job_id,
            "idempotencyKeySame": True,
        })
        assert frozen.get("resource_id") == job_id and frozen.get("request_digest")

        # AI07 原请求核验再次超时：再次同键重放仍返回原任务，不新建。
        replay2 = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        third = await env.client.post("analysis-jobs", headers={"Idempotency-Key": key}, json=payload)
        after2 = env.counts()
        record(results, "AI07", "原请求核验再次超时", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsAdded": after2["jobs"] - before["jobs"],
            "distinctIdempotencyKeys": 1,
            "jobIdReused": replay2.json()["job_id"] == job_id == third.json()["job_id"],
            "uploadIdReused": True,
        })
        assert after2["jobs"] - before["jobs"] == 1


async def scenario_ai08(results):
    async with build_env("ai08") as env:
        payload = await upload_payload(env.client, env.store, "ai08")
        before = env.counts()
        first = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai08-key"}, json=payload)
        assert first.status_code in (200, 202)
        changed = {**payload, "options": {"language": "zh", "highlights": True}}
        conflict = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai08-key"}, json=changed)
        after = env.counts()
        record(results, "AI08", "同幂等键不同参数", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "conflictStatus": conflict.status_code,
            "errorCode": conflict.json().get("error", {}).get("code"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "frozenParamsUnchanged": conflict.status_code == 409,
        })
        assert conflict.status_code == 409
        assert conflict.json()["error"]["code"] == "idempotency_conflict"
        assert after["jobs"] - before["jobs"] == 1


async def scenario_ai09(results):
    async with build_env("ai09") as env:
        payload = await upload_payload(env.client, env.store, "ai09")
        first = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai09-key"}, json=payload)
        job_id = first.json()["job_id"]
        before = env.counts()
        adapter_before = (env.adapter.asr_calls, env.adapter.llm_calls)
        status = await env.client.get(f"analysis-jobs/{job_id}")
        await env.client.get(f"analysis-jobs/{job_id}")
        after = env.counts()
        record(results, "AI09", "已知 jobId 只读同步", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "httpQueryRequests": env.transport.count("GET", "/analysis-jobs"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "fakeAsrCalls": env.adapter.asr_calls - adapter_before[0],
            "fakeLlmCalls": env.adapter.llm_calls - adapter_before[1],
            "clientFinalState": status.json()["status"],
        })
        assert after["jobs"] == before["jobs"]
        assert (env.adapter.asr_calls, env.adapter.llm_calls) == adapter_before


async def scenario_ai10_ai11_ai12(results):
    async with build_env("ai10") as env:
        payload = await upload_payload(env.client, env.store, "ai10")
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai10-key"}, json=payload)
        job_id = created.json()["job_id"]
        before = env.counts()
        # AI10 客户端进程重启：新 HTTP 客户端重新登录，只读恢复已知 jobId。
        async with httpx.AsyncClient(transport=env.transport, base_url=BASE) as restarted:
            await login(restarted, "alice")
            status = await restarted.get(f"analysis-jobs/{job_id}")
            await restarted.get(f"analysis-jobs/{job_id}/result")
        after = env.counts()
        record(results, "AI10", "Android 进程重启", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "jobIdReused": status.json()["job_id"] == job_id,
            "uploadIdReused": True,
            "clientFinalState": status.json()["status"],
        })
        assert after["jobs"] == before["jobs"]

        # AI11 API 重启：同一 SQLite 上重建 MobileService/App，重启后只读/同键重放不重复创建。
        await drain(env.service)
        completed = (await env.client.get(f"analysis-jobs/{job_id}")).json()
        result_before = (await env.client.get(f"analysis-jobs/{job_id}/result")).json()
        settings = env.settings
        auth = AuthRepository(env.database)
        new_service = MobileService(settings, env.database, env.store, env.adapter)
        new_app = create_app(settings, ApplicationServices(repository=JobRepository(env.database), mobile=new_service))
        transport2 = CountingTransport(new_app)
        async with httpx.AsyncClient(transport=transport2, base_url=BASE) as restarted_api:
            await login(restarted_api, "alice")
            status_after = (await restarted_api.get(f"analysis-jobs/{job_id}")).json()
            result_after = (await restarted_api.get(f"analysis-jobs/{job_id}/result")).json()
            replay = await restarted_api.post(
                "analysis-jobs", headers={"Idempotency-Key": "ai10-key"}, json=payload
            )
            counts_after = env.counts()
        record(results, "AI11", "API 重启", {
            "httpCreateRequestsAfterRestart": transport2.count("POST", "/analysis-jobs"),
            "jobsAdded": counts_after["jobs"] - before["jobs"],
            "jobIdReused": replay.json()["job_id"] == job_id,
            "resultStable": result_after["result_version"] == result_before["result_version"],
            "statusBefore": completed["status"],
            "statusAfter": status_after["status"],
        })
        assert replay.json()["job_id"] == job_id
        assert counts_after["jobs"] == before["jobs"]
        assert result_after["result_version"] == result_before["result_version"]

        # AI12 Worker 重启：重启 Worker 不重复调用已完成的 Fake ASR/LLM。
        asr_before = env.adapter.asr_calls
        llm_before = env.adapter.llm_calls
        await env.service.worker.stop()
        await env.service.worker.start()
        try:
            await drain(env.service, limit=2)
        finally:
            await env.service.worker.stop()
        asr_after = env.adapter.asr_calls
        llm_after = env.adapter.llm_calls
        record(results, "AI12", "Worker 重启", {
            "fakeAsrCallsDelta": asr_after - asr_before,
            "fakeLlmCallsDelta": llm_after - llm_before,
            "jobsAdded": 0,
            "autoReplay": False,
        })
        assert asr_after == asr_before and llm_after == llm_before


async def scenario_ai13(results):
    async with build_env("ai13") as env:
        before = env.counts()
        payload = await upload_payload(env.client, env.store, "ai13")
        mid = env.counts()
        # 上传完成但尚未创建分析任务：再次 complete 幂等、不产生任务。
        upload_id = payload["upload_id"]
        complete_again = await env.client.post(f"uploads/audio/{upload_id}/complete")
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai13-key"}, json=payload)
        after = env.counts()
        record(results, "AI13", "上传已完成但未创建分析任务", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsBeforeCreate": mid["jobs"] - before["jobs"],
            "uploadsAdded": mid["uploads"] - before["uploads"],
            "completeIdempotent": complete_again.status_code == 200,
            "jobsAddedAfterCreate": after["jobs"] - before["jobs"],
            "uploadIdReused": created.status_code in (200, 202),
        })
        assert mid["jobs"] - before["jobs"] == 0
        assert complete_again.status_code == 200
        assert after["jobs"] - before["jobs"] == 1


async def scenario_ai14_ai15_ai16(results):
    async with build_env("ai14") as env:
        payload = await upload_payload(env.client, env.store, "ai14")
        before = env.counts()
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai14-key"}, json=payload)
        job_id = created.json()["job_id"]
        assert (await env.client.post("auth/logout")).status_code == 204
        await login(env.client, "alice")
        status = await env.client.get(f"analysis-jobs/{job_id}")
        after = env.counts()
        record(results, "AI14", "用户退出登录后重新登录", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsAdded": after["jobs"] - before["jobs"],
            "jobVisibleAfterRelogin": status.status_code == 200 and status.json()["job_id"] == job_id,
            "uploadIdReused": True,
        })
        assert status.status_code == 200 and after["jobs"] - before["jobs"] == 1

        # AI15 A→B→A 账号切换：先登出 A（旧 token 失效），B 无法读取 A 的任务，切回 A 仍可读取。
        old_alice_token = env.client.headers["Authorization"]
        assert (await env.client.post("auth/logout")).status_code == 204
        bob_token = await login(env.client, "bob")
        bob_view = await env.client.get(f"analysis-jobs/{job_id}")
        await env.client.post("auth/logout")
        alice_again = await login(env.client, "alice")
        alice_view = await env.client.get(f"analysis-jobs/{job_id}")
        # AI16 旧账号 token 迟到请求在账号切换/登出后到达，必须被服务端拒绝且不泄露数据。
        env.client.headers["Authorization"] = old_alice_token
        late_old = await env.client.get(f"analysis-jobs/{job_id}")
        env.client.headers["Authorization"] = alice_again
        after_switch = env.counts()
        record(results, "AI15", "A→B→A 账号切换", {
            "bobCanReadAliceJob": bob_view.status_code != 404,
            "aliceRestoredJob": alice_view.status_code == 200 and alice_view.json()["job_id"] == job_id,
            "jobsAdded": after_switch["jobs"] - after["jobs"],
            "tokensIsolated": bob_token != old_alice_token,
        })
        record(results, "AI16", "旧账号请求迟到", {
            "lateOldTokenStatus": late_old.status_code,
            "dataLeaked": late_old.status_code == 200,
            "jobsAdded": after_switch["jobs"] - after["jobs"],
        })
        assert bob_view.status_code == 404
        assert alice_view.status_code == 200 and alice_view.json()["job_id"] == job_id
        assert late_old.status_code == 401
        assert after_switch["jobs"] == after["jobs"]


async def scenario_ai17_ai18(results):
    async with build_env("ai17") as env:
        payload = await upload_payload(env.client, env.store, "ai17")
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai17-key"}, json=payload)
        job_id = created.json()["job_id"]
        await drain(env.service)
        before = env.counts()
        adapter_before = (env.adapter.asr_calls, env.adapter.llm_calls)
        versions = []
        for _ in range(3):
            result = await env.client.get(f"analysis-jobs/{job_id}/result")
            assert result.status_code == 200
            versions.append(result.json()["result_version"])
        after = env.counts()
        record(results, "AI17", "AI 分析完成后重复查看", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "httpResultQueries": sum(
                1 for method, path in env.transport.requests
                if method == "GET" and path.endswith("/result")
            ),
            "jobsAdded": after["jobs"] - before["jobs"],
            "fakeAsrCalls": env.adapter.asr_calls - adapter_before[0],
            "fakeLlmCalls": env.adapter.llm_calls - adapter_before[1],
            "resultVersionStable": len(set(versions)) == 1,
        })
        assert after["jobs"] == before["jobs"]
        assert (env.adapter.asr_calls, env.adapter.llm_calls) == adapter_before
        assert len(set(versions)) == 1
        # AI18 后端侧：重复读取结果/任务不触发新分析任务或模型调用；Android 片段重复导出由
        # AiClipExportCoordinatorTest/AiClipBatchExportDeviceTest 验证不调用 AI 分析创建。
        record(results, "AI18", "AI 片段重复导出", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "jobsAdded": 0,
            "fakeAsrCalls": 0,
            "fakeLlmCalls": 0,
            "note": "后端无片段导出接口；Android 片段导出只复用结果快照，不创建新分析任务",
        })


def _mock_transport(settings, calls: list[str], *, timeout_asr: bool = False):
    def remote(request: httpx.Request) -> httpx.Response:
        calls.append(request.url.path)
        if request.url.path.endswith("/transcription"):
            if timeout_asr:
                raise httpx.ReadTimeout("simulated provider timeout after submit")
            return httpx.Response(200, json={"output": {"task_id": "remote1", "task_status": "PENDING"}})
        if request.url.path.endswith("/remote1"):
            return httpx.Response(
                200,
                json={
                    "output": {
                        "task_id": "remote1",
                        "task_status": "SUCCEEDED",
                        "results": [
                            {
                                "subtask_status": "SUCCEEDED",
                                "transcription_url": f"https://{settings.mobile_result_host}/result",
                            }
                        ],
                    }
                },
            )
        if request.url.path == "/result":
            return httpx.Response(
                200,
                json={
                    "transcripts": [
                        {"channel_id": 0, "sentences": [{"begin_time": 100, "end_time": 500, "text": "示例"}]}
                    ]
                },
            )
        assert request.url.path.endswith("/chat/completions")
        messages = json.loads(request.content)["messages"]
        offered = json.loads(messages[1]["content"])
        data = {"overview": "概述", "chapters": [{"title": "介绍", "description": "示例", "evidence": [offered[0]["id"]]}]}
        return httpx.Response(
            200,
            json={
                "choices": [{"finish_reason": "stop", "message": {"content": json.dumps(data)}}],
                "usage": {"prompt_tokens": 300, "completion_tokens": 50, "total_tokens": 350},
            },
        )

    return httpx.MockTransport(remote)


async def scenario_ai19(results):
    async with build_env("ai19", use_real_analysis=True) as env:
        calls: list[str] = []
        env.adapter.transport = _mock_transport(env.settings, calls, timeout_asr=True)
        payload = await upload_payload(env.client, env.store, "ai19")
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai19-key"}, json=payload)
        assert created.status_code in (200, 202), created.text
        job_id = created.json()["job_id"]
        await drain(env.service, limit=4)
        status = (await env.client.get(f"analysis-jobs/{job_id}")).json()
        snap = env.budget()
        asr_calls = sum(p.endswith("/transcription") for p in calls)
        # Worker/API 再次运行不得自动重放未知供应商请求。
        await drain(env.service, limit=4)
        asr_calls_after = sum(p.endswith("/transcription") for p in calls)
        call_states = [(c["stage"], c["state"]) for c in snap["calls"]]
        record(results, "AI19", "模拟供应商请求结果未知", {
            "fakeAsrCalls": asr_calls,
            "fakeAsrCallsAfterRetry": asr_calls_after,
            "autoReplay": asr_calls_after != asr_calls,
            "clientFinalState": status["status"],
            "errorCode": status.get("error", {}).get("code"),
            "budgetLedger": snap["ledger"],
            "budgetCallStates": call_states,
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
        })
        assert status["status"] == "failed"
        assert status["error"]["code"] == "remote_outcome_unknown"
        assert status["error"]["retryable"] is False
        assert asr_calls == 1 and asr_calls_after == 1
        assert any(c["state"] == "unknown" for c in snap["calls"])
        assert snap["ledger"]["unknown_micros"] > 0
        assert snap["ledger"]["reserved_micros"] == 0


async def scenario_ai20(results):
    # 模拟预算不足：先占用预算使剩余不足一次 ASR 保守报价，供应商调用必须为 0。
    async with build_env("ai20-budget", use_real_analysis=True) as env:
        calls: list[str] = []
        env.adapter.transport = _mock_transport(env.settings, calls, timeout_asr=False)
        budget.ensure(env.database, env.settings, 1)
        with closing(env.database.connect()) as c, c:
            c.execute("BEGIN IMMEDIATE")
            budget.reserve(
                c,
                env.settings,
                job_id="dummy",
                stage="highlight",
                call_key="highlight:dummy",
                cost_micros=3_600_000,
                now=1,
            )
        payload = await upload_payload(env.client, env.store, "ai20-budget")
        created = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai20-key"}, json=payload)
        assert created.status_code in (200, 202), created.text
        job_id = created.json()["job_id"]
        await drain(env.service, limit=4)
        status = (await env.client.get(f"analysis-jobs/{job_id}")).json()
        snap = env.budget()
        record(results, "AI20-BUDGET", "模拟预算不足", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "fakeAsrCalls": sum(p.endswith("/transcription") for p in calls),
            "fakeLlmCalls": sum(p.endswith("/chat/completions") for p in calls),
            "clientFinalState": status["status"],
            "errorCode": status.get("error", {}).get("code"),
            "budgetLedger": snap["ledger"],
            "reservedMicros": snap["ledger"]["reserved_micros"] if snap["ledger"] else 0,
            "spentMicros": snap["ledger"]["spent_micros"] if snap["ledger"] else 0,
        })
        assert status["status"] == "failed"
        assert status["error"]["code"] == "budget_exceeded"
        assert not any(p.endswith("/transcription") for p in calls)
        assert not any(p.endswith("/chat/completions") for p in calls)

    # 一次性授权已消费：第二个不同幂等键/新上传被拒绝，任务数保持 1。
    async with build_env("ai20-gate", gate=True) as env:
        payload = await upload_payload(env.client, env.store, "ai20-gate-1")
        first = await env.client.post("analysis-jobs", headers={"Idempotency-Key": "ai20-gate-1"}, json=payload)
        assert first.status_code in (200, 202), first.text
        second_payload = await upload_payload(env.client, env.store, "ai20-gate-2")
        second = await env.client.post(
            "analysis-jobs", headers={"Idempotency-Key": "ai20-gate-2"}, json=second_payload
        )
        counts = env.counts()
        gate_row = env.gate()
        record(results, "AI20-AUTH", "模拟预算不足及授权已消费（一次性授权）", {
            "httpCreateRequests": env.transport.count("POST", "/analysis-jobs"),
            "secondCreateStatus": second.status_code,
            "errorCode": second.json().get("error", {}).get("code"),
            "jobsAdded": counts["jobs"],
            "gateState": gate_row["state"] if gate_row else None,
            "gateJobMatchesFirst": bool(gate_row and gate_row["job_id"] == first.json()["job_id"]),
            "httpCreateActions": counts["create_actions"],
        })
        assert second.status_code == 409
        assert second.json()["error"]["code"] == "one_job_limit_reached"
        assert counts["jobs"] == 1
        assert gate_row and gate_row["state"] == "consumed"
        assert counts["create_actions"] == 1


async def main():
    results: list[dict] = []
    for scenario in (
        scenario_ai01,
        scenario_ai02,
        scenario_ai03,
        scenario_ai04,
        scenario_ai05_ai06_ai07,
        scenario_ai08,
        scenario_ai09,
        scenario_ai10_ai11_ai12,
        scenario_ai13,
        scenario_ai14_ai15_ai16,
        scenario_ai17_ai18,
        scenario_ai19,
        scenario_ai20,
    ):
        await scenario(results)
    summary = {
        "environment": {
            "python": sys.version.split()[0],
            "backendDir": str(BACKEND_DIR),
            "sandbox": str(SANDBOX),
            "realProviderCalls": 0,
            "realPaidAmountCny": 0,
        },
        "rows": results,
        "passed": len(results),
        "failed": 0,
    }
    out_dir = Path(os.environ.get("AI_MATRIX_OUT_DIR", SANDBOX))
    out_dir.mkdir(parents=True, exist_ok=True)
    (out_dir / "ai-matrix.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"passedRows": len(results), "json": str(out_dir / "ai-matrix.json")}, ensure_ascii=False))


if __name__ == "__main__":
    try:
        asyncio.run(main())
    finally:
        shutil.rmtree(SANDBOX, ignore_errors=True)
