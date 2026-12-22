#!/usr/bin/env bash
# P2-02 隔离 Python 后端验证一键脚本：
# 1) 在独立临时目录创建 Python 3.12 虚拟环境（不修改系统 Python / 后端正式环境 / 不加载生产 .env）
# 2) 按 requirements.lock 安装锁定依赖 + 后端 --no-deps editable
# 3) 运行完整后端 pytest（conftest 强制临时 DATA_DIR/SQLite，provider 全部 Mock/Fake，零真实付费）
# 4) 运行隔离 API + 临时 SQLite + 隔离 Worker + Fake ASR/LLM 的 AI01–AI20 幂等/计费矩阵
#
# 用法：
#   BACKEND_DIR=/Users/xli62/PycharmProjects/pocket48-summarizer \
#   bash docs/management/d3-04/scripts/backend-isolated/run_isolated_backend_verification.sh
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../../../.." && pwd)"
cd "$ROOT"
BACKEND_DIR="${BACKEND_DIR:-/Users/xli62/PycharmProjects/pocket48-summarizer}"
VENV="${VENV:-/tmp/pocket48-d3-04-review-python}"
EVIDENCE="${EVIDENCE:-docs/management/d3-04/evidence/review-fix-01/backend-isolated}"
mkdir -p "$EVIDENCE"

echo "== 环境信息"
{
  echo "backend_dir=$BACKEND_DIR"
  echo "backend_commit=$(git -C "$BACKEND_DIR" rev-parse HEAD)"
  echo "venv=$VENV"
  uv --version || true
} > "$EVIDENCE/environment.txt"

echo "== 创建独立临时虚拟环境并安装锁定依赖"
rm -rf "$VENV"
uv venv --python 3.12 "$VENV" > "$EVIDENCE/venv-create.log" 2>&1
uv pip install --python "$VENV/bin/python" -r "$BACKEND_DIR/requirements.lock" > "$EVIDENCE/dependency-install.log" 2>&1
uv pip install --python "$VENV/bin/python" --no-deps -e "$BACKEND_DIR" >> "$EVIDENCE/dependency-install.log" 2>&1
"$VENV/bin/python" --version >> "$EVIDENCE/environment.txt"
uv pip list --python "$VENV/bin/python" > "$EVIDENCE/installed-packages.txt"

echo "== 运行后端完整 pytest（临时 DATA_DIR/SQLite）"
(
  cd "$BACKEND_DIR"
  "$VENV/bin/python" -m pytest -q
) > "$EVIDENCE/pytest-full.log" 2>&1
tail -5 "$EVIDENCE/pytest-full.log"

echo "== 运行隔离后端 AI 幂等/防重复计费矩阵（AI01–AI20）"
AI_MATRIX_OUT_DIR="$ROOT/$EVIDENCE" "$VENV/bin/python" \
  docs/management/d3-04/scripts/backend-isolated/verify_ai_matrix.py \
  > "$EVIDENCE/ai-matrix.log" 2>&1
tail -5 "$EVIDENCE/ai-matrix.log"

echo "== 完成；证据目录：$EVIDENCE"
