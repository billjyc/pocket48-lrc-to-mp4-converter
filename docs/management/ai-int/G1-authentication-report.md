# AI-INT G1 鉴权与 Capability 验证报告（2026-12-19 复验，最终同步）

关联 Issue：#46、#53。

结论：**PASS WITH NOTES**。2026-12-19 在隔离 Backend 上完成 API 级鉴权/Capability 矩阵 **15/15 PASS**，未创建任何上传或分析任务；设备端 capability 禁用提示与普通创作不受影响引用既有真机证据（G1-report、G4-C-device-verification），本轮未重复 G1 真机 UI 流程。

## 1. 环境

| 项 | 值 |
|---|---|
| Backend 执行时基线 | `fix/ai-int-g0-g2-closeout` @ `089bc06a4005a6faf9c39516e067ea2d183fadbe`（基于 main `237a3d0`；PR #5 已合并为 main `0049b2b`） |
| 当前 Backend main | `384239586d8d16b1a26d5c1121b85fb704fdb715`（PR #6 之后；仅新增 ASR pre-send 错误分类与测试，未修改鉴权/Capability 逻辑） |
| Android | 最终 main `15afad7773f75f55d701bbcd98c7e46ef4b73317`（PR #78 已合并；本轮无 Android 生产代码改动） |
| 隔离目录 | `/tmp/p48-g0-g2/g1`（0700；`.env` 0600） |
| 数据库 | `/tmp/p48-g0-g2/g1/data/g1-isolated.sqlite3`，完整迁移（44） |
| 配置 | `AUTH_REQUIRED=true`、`SESSION_COOKIE_SECURE=true`、`MOBILE_API_ENABLED=true`；`MOBILE_UPLOAD_ONLY_ENABLED=false`、`MOBILE_OSS_VERIFIED=false`、`MOBILE_ANALYSIS_ENABLED=false`、`MOBILE_HIGHLIGHTS_ENABLED=false`、`MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`；DashScope/LLM/OSS 凭据全部为空 |
| 测试账号 | 隔离库 `g1a`、`g1b`（仅存在于 `/tmp`，不进入仓库） |
| 服务端 | `127.0.0.1:18780`，通过本机受信代理头 `X-Forwarded-Proto: https` 模拟 TLS 终止；未启动 Worker |

## 2. API 验证矩阵（实际执行，历史证据保留）

| # | 场景 | 结果 | 证据 |
|---|---|---|---|
| 1 | 隔离 API `/healthz` | PASS：HTTP 200 | g1-results.json |
| 2 | 未授权查询 capabilities | PASS：401 `authentication_required` | g1-results.json |
| 3 | 错误密码登录 | PASS：401 `invalid_credentials` | g1-results.json |
| 4 | 合法账号登录 | PASS：200，`token_type=Bearer` | g1-results.json |
| 5 | Capability 查询 | PASS：200，`schema_version=1`，`upload_enabled=false`、`analysis_enabled=false`、`highlights_enabled=false` | g1-results.json |
| 6 | 第二账号登录 | PASS：200，Token 独立 | g1-results.json |
| 7 | 退出登录 | PASS：204 | g1-results.json |
| 8 | 会话隔离（B 退出不影响 A） | PASS：B 后续 401，A 仍 200 | g1-results.json |
| 9 | 无效 Token | PASS：401 | g1-results.json |
| 10 | 过期 Token（库内将 Token 置为过期） | PASS：401 | g1-results.json |
| 11 | 重新登录再退出 | PASS：logout 204，旧 Token 后续 401 | g1-results.json |
| 12 | 无效服务配置（`MOBILE_API_ENABLED=true` 且 `AUTH_REQUIRED=false`） | PASS：启动配置校验拒绝（`MOBILE_API_ENABLED requires AUTH_REQUIRED`） | g1-results.json |
| 13 | 明文 HTTP 访问移动 API | PASS：403（`https_required`） | g1-results.json |
| 14 | 日志泄露检查 | PASS：API 日志中密码、Token、`Bearer` 命中 0 | g1/api.log |
| 15 | API 进程 SIGTERM | PASS：立即终止，无残留 | g1-results.json |

账号/任务隔离补充：最终 Backend 全量测试包含移动端跨账号 upload complete/cancel 返回 404、账号切换与会话隔离用例（`tests/test_mobile.py` 等，最终全量 **765 passed / 4 skipped / 0 failed**；ASR/分类/核销/联合子集 **21 passed**）；G2 历史真实 OSS 证据也验证其他账号 complete/取消返回 404。

## 3. 设备与 UI 说明

- 本轮未重新执行 G1 真机登录/能力禁用流程；引用既有真机证据：
  - `G1-report.md` + `evidence/G1/`：aiInt 隔离 HTTPS 验证错误密码、合法登录、capability 禁用提示「暂时无法启动 AI 分析……普通弹幕创作仍可使用」、Token 失效、退出/重新登录、账号切换、证书异常、普通创作可用。
  - `G4-C-device-verification.md`：aiInt 验证 host 白名单拒绝非授权主机、断网/恢复、capability 关闭中文提示、普通创作不受影响。
- G3-fix 在当前 main 前序基线验证了 #53/#54 真机行为；最终 Android PR #78 另有 `AiWorkspaceScreenTest` 真机 Compose **23/23** 通过。
- 未创建任何上传、job、stage、ASR/LLM 调用；隔离库中相关业务表保持为空。

## 4. 结论与备注

- API 级鉴权、过期/撤销、账号会话隔离、Capability 关闭、无效配置与 HTTPS 强制：**PASS**。
- 未授权用户不能访问移动端任务：由 401 矩阵与 Backend 单测覆盖；本轮无真实任务创建，符合 G1 零任务要求。
- 备注 1：离线退出登录只清本地会话（服务端 Token 待过期）为既有行为；G1 报告已记录，不阻塞本阶段。
- 备注 2：G1 UI 真机流程未在最终 main 重复；如需逐项复验，可在后续真机批次按 G1 报告步骤重跑。

## 5. 费用

真实 ASR/LLM/OSS 云调用 0 次；新增费用 **CNY 0.00**。

证据：`evidence/G0-G2-closeout/g1/g1-results.json`、`g1/g1-api.log`。
