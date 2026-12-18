#!/usr/bin/env python3
"""Merge a local, untracked OSS test config into an AI-INT instance .env for G2.

Usage: g2_apply_oss.py <instance .env> <oss local env (mode 600)>
The local file must define: ALIYUN_ACCESS_KEY_ID, ALIYUN_ACCESS_KEY_SECRET, ALIYUN_OSS_ENDPOINT,
ALIYUN_OSS_PUBLIC_ENDPOINT, ALIYUN_OSS_BUCKET, MOBILE_OSS_REGION.
Sets MOBILE_UPLOAD_ONLY_ENABLED and MOBILE_OSS_VERIFIED; analysis, highlights and re-ranking stay off.
Never prints values; only key names and validation results.
"""
from __future__ import annotations

import os
import re
import stat
import sys
from pathlib import Path

REQUIRED = [
    "ALIYUN_ACCESS_KEY_ID",
    "ALIYUN_ACCESS_KEY_SECRET",
    "ALIYUN_OSS_ENDPOINT",
    "ALIYUN_OSS_PUBLIC_ENDPOINT",
    "ALIYUN_OSS_BUCKET",
    "MOBILE_OSS_REGION",
]
FORCED_OFF = [
    "MOBILE_ANALYSIS_ENABLED",
    "MOBILE_HIGHLIGHTS_ENABLED",
    "MOBILE_HIGHLIGHT_REANALYSIS_ENABLED",
]


def parse(path: Path) -> dict[str, str]:
    out = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.strip() and not line.startswith("#") and "=" in line:
            k, _, v = line.partition("=")
            out[k.strip()] = v.strip().strip('"').strip("'")
    return out


def main() -> int:
    env_path, local_path = Path(sys.argv[1]), Path(sys.argv[2])
    mode = stat.S_IMODE(local_path.stat().st_mode)
    if mode & 0o077:
        print("refusing: oss local env must be mode 600")
        return 2
    local = parse(local_path)
    missing = [k for k in REQUIRED if not local.get(k)]
    if missing:
        print("missing keys:", ", ".join(missing))
        return 2
    problems = []
    for k in ("ALIYUN_OSS_ENDPOINT", "ALIYUN_OSS_PUBLIC_ENDPOINT"):
        if not local[k].startswith("https://"):
            problems.append(f"{k} must be https")
    if not re.fullmatch(r"oss-[a-z0-9-]+", local["MOBILE_OSS_REGION"]) and not re.fullmatch(
        r"[a-z0-9-]+", local["MOBILE_OSS_REGION"]
    ):
        problems.append("MOBILE_OSS_REGION format")
    region = local["MOBILE_OSS_REGION"].removeprefix("oss-")
    for k in ("ALIYUN_OSS_ENDPOINT", "ALIYUN_OSS_PUBLIC_ENDPOINT"):
        if region not in local[k]:
            problems.append(f"{k} does not match region")
    if problems:
        print("invalid:", "; ".join(problems))
        return 2
    updates = {k: local[k] for k in REQUIRED}
    updates.update(
        {
            "MOBILE_UPLOAD_ONLY_ENABLED": "true",
            "MOBILE_OSS_VERIFIED": "true",
            **{k: "false" for k in FORCED_OFF},
        }
    )
    lines = env_path.read_text(encoding="utf-8").splitlines()
    seen = set()
    out = []
    for line in lines:
        key = line.split("=", 1)[0] if "=" in line and not line.startswith("#") else None
        if key in updates:
            out.append(f"{key}={updates[key]}")
            seen.add(key)
        else:
            out.append(line)
    out.extend(f"{k}={v}" for k, v in updates.items() if k not in seen)
    fd = os.open(env_path, os.O_WRONLY | os.O_TRUNC | os.O_CREAT, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("applied keys:", ", ".join(sorted(updates)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
