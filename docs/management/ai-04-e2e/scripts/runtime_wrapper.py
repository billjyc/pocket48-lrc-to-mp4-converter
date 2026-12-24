#!/usr/bin/env python3
"""AI-04 E2E：加载后端 scripts/mobile_e2e_fake/runtime.py，并允许宿主通过环境变量启用授权策略。

不修改后端仓库文件；仅测试进程内覆盖 Settings.mobile_authorization_policy。
"""
from __future__ import annotations

import os
import runpy
import sys
from pathlib import Path

backend = Path(os.environ["AI04_BACKEND_DIR"]).resolve()
scripts = backend / "scripts/mobile_e2e_fake"
src = backend / "src"
for entry in (str(src), str(scripts)):
    if entry not in sys.path:
        sys.path.insert(0, entry)

import common  # noqa: E402

_orig_make_settings = common.make_settings


def _make_settings(sandbox, *, gate=True):
    settings = _orig_make_settings(sandbox, gate=gate)
    policy = os.environ.get("MOBILE_E2E_AUTHORIZATION_POLICY")
    if policy:
        settings.mobile_authorization_policy = policy
    return settings


common.make_settings = _make_settings

runtime = scripts / "runtime.py"
sys.argv = [str(runtime)] + sys.argv[1:]
runpy.run_path(str(runtime), run_name="__main__")
