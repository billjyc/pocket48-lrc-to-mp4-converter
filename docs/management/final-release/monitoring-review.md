# Gate 09：生产监控、告警与可观测性

- 审计基线：Android `main` `3247cb4`；Backend `main` `f6ba90f`（生产 `c3fc00c`）；RELEASE-03 分支/PR #8/#162（未合并）
- 证据：[release/MONITORING-AND-ALERTING.md](../release/MONITORING-AND-ALERTING.md)、[release/ue-final/backend-readiness.md](../release/ue-final/backend-readiness.md)、Backend main 代码检查（无 `ops_monitor.py`、无 `/metrics`）、PR #8 描述与 CI、Issue #160。

## 1. 主分支现状（main）

| 信号/能力 | 现状 | 结论 |
| --- | --- | --- |
| `/healthz` | 存在；公开 200，含 `status/release/worker_enabled/missing_configuration/emoji_font`；`worker_enabled=false` 为 API 进程设计 | PASS（仅活性/版本） |
| API 可用性/错误率/延迟 | main 无 `/metrics`、无请求指标聚合/导出 | **FAIL** |
| Worker 存活/心跳/队列/UNKNOWN | 代码有任务状态/心跳/就绪文件基础；无指标导出与告警；生产 Worker 无只读访问 | **FAIL / NOT TESTED** |
| 数据库/WAL/磁盘/内存/证书 | 无周期性只读指标与告警；生产无访问 | **FAIL** |
| 备份失败/过期告警 | main `backup-sqlite.sh` 无 `last-success` 标记/完整性校验（PR #8 才增强）；无失败告警 | **FAIL** |
| 预算/未知调用/日费用异常告警 | 有预算账本/门禁表（迁移 043/044），但无监控告警；真实付费关闭 | **FAIL** |
| 告警渠道/去重/恢复/去死信 | main 无告警发送实现 | **FAIL** |
| 告警负责人/值班/升级/维护窗口 | 未指定（`MONITORING-AND-ALERTING.md` §4 标注待所有者确认） | **FAIL（#160）** |
| Android 崩溃/性能上报 | 无 Firebase Crashlytics/Sentry 等 SDK | NOTES（当前无客户端崩溃观测） |
| 监控自身中断发现 | main 无监控；PR #8 增加状态间隔/损坏告警与独立 deadman，但整机失联外部 watchdog 仍待配置 | FAIL（main）/待确认（PR #8） |
| 生产日志访问/轮转 | 无 SSH/只读凭据；未核验 journald 轮转/采集 | NOT TESTED |

## 2. RELEASE-03 交付但未合入的监控能力（PR #8 / #162）

PR #8（Backend，head `fa1afbb`，CI success）在分支内实现：

- 只读聚合 `GET /metrics`（默认关闭，需 `OPS_METRICS_ENABLED=true` + 非空 `OPS_METRICS_TOKEN`；Token 支持 `X-Ops-Token`/Bearer；聚合指标不含路径/查询串/Token/用户内容）。
- Worker 每 15s 原子心跳；维护模式抑制非 P0 告警且不误恢复。
- `pocket48-ops-monitor`：API 可用性/延迟/5xx/4xx/P95、Worker/队列、SQLite quick_check/WAL、磁盘/内存、备份时效/有效性、AI UNKNOWN/预算/日费用、监控自身中断/状态损坏。
- 告警生命周期：P0/P1/P2 分级、按级别重发去重、恢复通知、维护抑制（P0 不静默）、发送失败 pending 指数退避、最大尝试后脱敏死信；消息/状态不含密钥/签名 URL/用户内容。
- systemd timer 每分钟；`deploy/OPERATIONS-RUNBOOK.md` 定义信号/窗口/阈值/级别/负责人占位；阈值与负责人默认值明确待所有者确认。

隔离演练证据（PR #162 报告，来自分支文档，未入 main）：故障注入覆盖 API 503/超时/TLS 错误、Worker 停止/维护、队列积压、备份过期/损坏、预算 92%+/UNKNOWN/guard fail-closed、5xx/4xx/P95、接收端 500 重试/死信、监控中断/状态损坏、脱敏扫描；均使用本地模拟接收端，**非真实渠道送达**。

## 3. 生产验证状态

| 项 | 状态 | 说明 |
| --- | --- | --- |
| PR #8 合并到 main | **未合并（OPEN）** | Android PR #162 同步仅文档；未合并前主分支与部署均无此能力 |
| 生产 `/metrics` 启用/Token | **NOT TESTED** | 无生产只读/SSH 访问，无法确认 `OPS_METRICS_ENABLED`/Token/ops-monitor.env |
| 真实通知渠道配置 | **NOT TESTED / BLOCKED** | 未指定渠道、未配置 webhook/Token、未完成真实送达 |
| 真实告警送达/去重/恢复 | **NOT TESTED** | 仅本地模拟接收端隔离验证；不得表述为生产告警已可用 |
| 告警负责人/值班/升级流程 | **未指定** | 需所有者确认 |
| 生产 Worker/队列/备份/磁盘/数据库实际状态 | **NOT TESTED** | 无生产访问 |
| 外部 watchdog（timer 永久停摆/整机失联） | **未配置** | PR #8 有本机 deadman；整机失联外部 watchdog 待授权 |
| 阈值标定 | 待确认 | 2 vCPU/4GB 基线；默认阈值为建议值，需所有者结合真实观测确认 |

## 4. 判定：Gate 09（监控/告警部分）FAIL

main 分支无监控/告警实现（Issue #160 OPEN，P1）；监控代码仅在未合并 PR #8 中并只完成隔离模拟演练；告警负责人、通知渠道、值班升级与真实送达证据缺失；生产监控状态不可独立核验。**不满足正式发布可观测性门禁**，未按“隔离演练 PASS”降低门禁。
