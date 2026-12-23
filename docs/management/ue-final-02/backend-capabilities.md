# 生产服务能力复核（任务 A）

- 执行日期：2026-12-23（Asia/Shanghai）
- 生产 API：`https://api.snh48stats.top`
- Android 基线：`origin/main` @ `79c9475`
- 后端生产 release：`bb274f4d6ee98e23d73c2fbbcf7ba4fbbf90bae2`（恢复前）/ `2cfe1893fda1c9deb04b30224b99f834b6c92037`（18:42 服务恢复后）
- 证据：[evidence/backend-health.txt](evidence/backend-health.txt)、[evidence/backend-login.txt](evidence/backend-login.txt)、[evidence/backend-capabilities-redacted.json](evidence/backend-capabilities-redacted.json)

## A-01 健康检查

| 检查项 | 实际结果 |
| --- | --- |
| HTTP 状态码 | 200 |
| 响应耗时 | 0.298 s（2026-12-23 17:29 CST） |
| `status` | `ok` |
| `release` | `bb274f4d6ee98e23d73c2fbbcf7ba4fbbf90bae2` |
| `worker_enabled` | `false` |
| `missing_configuration` | `[]` |
| `emoji_font` | `Noto Color Emoji` |

说明：生产部署文档（pocket48-summarizer `deploy/production-mobile/README.md`、`docs/management/release-03-final-fix/PRODUCTION-DEPLOYMENT.md`）规定 API 进程 `worker_enabled=false`，移动作业由独立 systemd 单元 `pocket48-mobile-worker.service` 消费；因此该字段为 false 不等价于任务执行系统不可用。本轮未登录生产主机，无法直接读取 Worker 心跳/日志。

## A-02 登录验证

| 检查项 | 实际结果 |
| --- | --- |
| 请求 | `POST /api/mobile/v1/auth/login`，JSON `{username,password}`，`Content-Type: application/json` |
| HTTP | 200（0.274 s） |
| `token_type` | `Bearer` |
| `access_token` | 存在（未记录/未提交） |
| `expires_at_ms` | 合理未来时间戳（未记录具体值） |
| 客户端解析 | Android aiInt 客户端登录页 UI 登录成功，进入已登录态（见 `real-login.md`） |

说明：凭据通过会话临时环境变量/设备输入传递，未写入 Kotlin/Python/Shell 脚本或仓库；证据不含 Token 与密码。

## A-03 capabilities 检查

| 字段 | 实测值 | 期望 | 结论 |
| --- | --- | --- | --- |
| `schema_version` | `1` | 客户端支持 | PASS |
| `upload_enabled` | `true` | `true` | PASS |
| `analysis_enabled` | `true` | `true` | PASS |
| `highlights_enabled` | `true` | 已确认开放 | PASS |
| `profiles` | 1 项：`m4a / audio/mp4 / aac / 44100,48000 Hz / 1,2 ch / max_bytes=268435456 / max_duration_ms=18000000` | 覆盖测试素材（AAC 44100Hz 2ch，16:04） | PASS |
| `features` | `["inline_danmaku","highlights"]` | 与客户端支持范围一致 | PASS |
| `max_json_bytes` | `262144` | 合理有效 | PASS |
| `max_inline_items` | `2000` | 合理有效（本次上传弹幕 346 条） | PASS |

其他能力判定：

- 高光生成：`highlights_enabled=true`，`features` 含 `highlights`。
- 高光重新分析 / 审核预算：`features` **不含** `highlight_reanalysis`、`highlight_review_budget`，即 `MOBILE_HIGHLIGHT_REANALYSIS_ENABLED=false`。Android 设置页准确展示“上传、分析、高光可用（重新推荐未开放）”（与历史 #120 修复一致）。
- 能力开启≠一次性授权可用：调用 `POST /api/mobile/v1/analysis-jobs` 时生产返回 409 `one_job_limit_reached`（“本次授权仅允许一个分析任务”），见 `real-upload.md` / `real-analysis.md`。

## A-04 能力异常处理结论

本轮 `analysis_enabled`、`highlights_enabled` 均为 true，无需按能力关闭分支回退；但真实创建任务仍被**授权门禁**阻塞：

- 对应用户侧（所有者在生产主机）执行 `scripts/mobile_authorize.py issue` 时返回 `REFUSED: authorization_gate_unavailable: 授权迁移未完成`。
- 结合后端源码（只读审计）：`MobileRepository.create` 在 `MOBILE_AUTHORIZATION_POLICY=g4b-one-job-v1`（默认遗留策略）下使用 legacy 单行门禁 `mobile_g4b_authorization`（已 consumed），返回 409 `one_job_limit_reached`；而新的多批次授权发放要求 `MOBILE_AUTHORIZATION_POLICY=g4b-multi-grant-v2` 且迁移 `046_mobile_authorization_grants.sql` 已应用（`authorization._schema_ready`）。
- 因此阻塞点分为两层：①生产 env 仍为遗留一次性策略（或新策略未生效）；②授权发放 CLI 指向的数据库缺少 046 迁移/授权表（可能未在正确 Release 虚拟环境与 `--env-file /etc/pocket48-mobile/app.env` 下执行，或部署后迁移未落到该库）。

本轮未修改后端代码、生产配置、数据库或预算账本；需项目所有者在生产主机确认并补发授权批次（详见 `remaining-tasks.md` 与最终报告）。


## A-05 服务恢复后复核（18:42 CST）

- `/healthz`：HTTP 200，release `2cfe1893fda1c9deb04b30224b99f834b6c92037`，`status=ok`，`missing_configuration=[]`。
- 登录 / capabilities：HTTP 200；`upload_enabled=true`、`analysis_enabled=true`、`highlights_enabled=true`、`features=["inline_danmaku","highlights"]`。
- 授权恢复后客户端“核验原请求”同幂等键重放成功创建唯一真实任务并完成（见 `real-upload.md`、`real-analysis.md`）；早期 409 阻塞已解除。
