#!/usr/bin/env python3
"""G4-C isolated mobile-only Worker launcher with a disabled provider.

Uses the fixed Backend source tree without starting the legacy Web DurableWorker.
No OSS or paid provider calls are possible: the store is local-only and the
analysis adapter is disabled (any execute attempt fails and increments a counter).
"""
import asyncio
import json
import os
import signal
import subprocess
import sys
import time
from pathlib import Path

from pocket48_summarizer.config import Settings
from pocket48_summarizer.db import Database
from pocket48_summarizer.mobile.api import MobileService
from pocket48_summarizer.mobile.repository import MobileRepository
from pocket48_summarizer.mobile.worker import MobileWorker

BASE = Path("/tmp/p48-g4b-final-gate")
LOG = BASE / "logs" / "worker.log"
STATUS = BASE / "run" / "mobile-worker-status.json"
READY = BASE / "run" / "mobile-worker-ready"


class LocalOnlyStore:
    def __init__(self):
        self.objects = {}

    def sign(self, key, headers, seconds):
        raise RuntimeError("OSS signing disabled in G4-C zero-cost worker")

    def put(self, key, value):
        self.objects[key] = value

    async def head(self, key):
        return self.objects.get(key)

    async def delete(self, key):
        self.objects.pop(key, None)


class DisabledAdapter:
    provenance = {"provider": "disabled", "version": "g4c-zero-cost"}
    sample_rates = (44100,)
    channels = (2,)
    highlights = False

    def __init__(self):
        self.provider_requests = 0

    async def execute(self, stage, operation_id, inputs):
        self.provider_requests += 1
        raise AssertionError("paid provider disabled in G4-C")

    async def close(self):
        return None


def log(event, **fields):
    payload = {
        "ts": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "event": event,
        **fields,
    }
    line = json.dumps(payload, ensure_ascii=False)
    with LOG.open("a", encoding="utf-8") as fh:
        fh.write(line + "\n")
    print(line, flush=True)


async def main():
    os.chdir(BASE)
    settings = Settings()
    settings.prepare_directories()
    database = Database(settings.database_path)
    database.initialize()
    repo = MobileRepository(database)
    adapter = DisabledAdapter()
    service = MobileService(settings, database, LocalOnlyStore(), adapter)
    assert isinstance(service.worker, MobileWorker)
    worker = service.worker
    commit = subprocess.check_output(
        ["git", "-C", str(Path(os.environ["PYTHONPATH"]).parent), "rev-parse", "HEAD"],
        text=True,
    ).strip()
    stop = asyncio.Event()
    loop = asyncio.get_running_loop()
    for sig in (signal.SIGINT, signal.SIGTERM):
        loop.add_signal_handler(sig, stop.set)
    log(
        "started",
        backend_commit=commit,
        worker_class=type(worker).__name__,
        legacy_durable_worker_loaded=False,
        database_path=str(settings.database_path),
        pid=os.getpid(),
        provider_requests=adapter.provider_requests,
    )
    await worker.start()
    STATUS.write_text(
        json.dumps(
            {
                "state": "running",
                "pid": os.getpid(),
                "worker_class": type(worker).__name__,
                "backend_commit": commit,
                "provider_requests": adapter.provider_requests,
            }
        ),
        encoding="utf-8",
    )
    READY.write_text(str(Path.cwd().resolve()), encoding="utf-8")
    await stop.wait()
    await worker.stop()
    tasks_with_cleanup = [t for t in worker.tasks]
    worker.tasks.clear()
    READY.unlink(missing_ok=True)
    STATUS.write_text(
        json.dumps(
            {
                "state": "stopped",
                "worker_class": type(worker).__name__,
                "backend_commit": commit,
                "provider_requests": adapter.provider_requests,
                "remaining_tasks": len(tasks_with_cleanup),
            }
        ),
        encoding="utf-8",
    )
    log(
        "stopped",
        backend_commit=commit,
        worker_class=type(worker).__name__,
        provider_requests=adapter.provider_requests,
        remaining_tasks=len(tasks_with_cleanup),
        release="resources_released",
    )


if __name__ == "__main__":
    try:
        asyncio.run(main())
    except KeyboardInterrupt:
        pass
