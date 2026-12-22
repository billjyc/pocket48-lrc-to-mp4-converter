# RELEASE-03-REVIEW-FIX-01 集中修复报告

- 日期：2026-12-22（Asia/Shanghai）
- 关联 PR：[Android #162](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/pull/162)、[Backend #8](https://github.com/billjyc/pocket48-summarizer/pull/8)
- 关联 Issue：[billjyc/pocket48-lrc-to-mp4-converter#159](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/159)、[billjyc/pocket48-lrc-to-mp4-converter#160](https://github.com/billjyc/pocket48-lrc-to-mp4-converter/issues/160)（保持 OPEN，待生产验证/所有者确认）
- 上一轮审核基线：Android `7949fa0f040186ecc1789b3f4ab816bd2a89ca9d`；Backend `e2831a529917bec002dc49f29ff1861e7ddd4b9a`
- 本轮同步后的 `origin/main`：Android `dc5b881...`（已合入 RELEASE-04/05 文档）；Backend `f6ba90f...`（已合入 RELEASE-05 隔离测试工具）。两端在现有 PR 分支 `release-03/ops-readiness` 通过 `git merge origin/main` 安全同步，无强制推送、无覆盖其他分支改动。
- Backend REVIEW-FIX-01 提交：`a8429ec6a066d45fcf948d3fb3161d6c987cc353`；Android 最终 HEAD 见 PR #162 head。
- 边界：全部实现、测试、故障注入与演练均在隔离环境完成；未访问生产数据、未修改 Nginx/DNS/证书/生产服务器、未发送真实通知、未调用付费供应商、未自动合并 PR/关闭 Issue。

## 1. 修复结果总表

| 问题 | 修复位置 | 测试证据 | 隔离结果 | 生产验证状态 |
| --- | --- | --- | --- | --- |
| P1-01 适配腾讯云 Mobile API + Nginx 架构 | Backend `src/pocket48_summarizer/ops_profile.py`、`ops_preflight.py`、`ops_monitor.py`；`scripts/mobile_prod_preflight.py`、`check_mobile_deploy.py`、`install_mobile_ops.py`、`rollback_mobile_release.py`、`backup_sqlite.py`；`deploy/production-mobile/**`；`deploy/OPERATIONS-RUNBOOK.md` | `tests/test_review_fix_mobile_ops.py`（5 项）；`tests/test_ops_monitor.py`；扩展 drill `review_fix_01.mobile_layout`/`release_rollback`；历史 legacy 测试通过 | **PASS** | **NOT TESTED / 待授权**：未在生产执行只读预检、增量安装或 timer 启用；真实数据库文件名、当前运行 Release、systemd drop-in 需授权预检确认 |
| P1-02 数据库恢复生产保护与 fail-closed | Backend `scripts/ops_restore.py`（目标分类、别名/硬链接/inode、写入方严格状态、`/proc` 占用扫描、独占维护锁、journal、维护标记） | `tests/test_review_fix_restore.py` 目标分类/服务状态/查询失败/不可用/进程占用/锁竞争/中断 journal 等；`tests/test_backup_restore.py` 更新；drill 备份恢复 | **PASS** | **NOT TESTED / 待授权**：未对真实生产库执行恢复或停止生产服务 |
| P1-03 历史恢复差异审计与外部副作用安全 | Backend `scripts/ops_restore.py`（`audit_restore_diff`、`--disaster-recovery/--authorization-reference/--recovery-plan`、`calling->unknown` 冻结、`restore-safety-gate.json`）；`src/pocket48_summarizer/mobile/safety_gate.py`、`mobile/api.py`、`mobile/worker.py`；`ops_monitor.py` 门禁告警 | `tests/test_review_fix_restore.py`：settled/calling/unknown 新增、授权转换、云端任务/remote_id、OSS 引用、损坏库 UNKNOWN、灾难门禁、Worker/API 付费关闭、重复恢复幂等；drill | **PASS** | **NOT TESTED / 待授权**：真实供应商账单/OSS 对象外部对账、生产门禁人工解除均未执行 |
| P1-04 恢复文件权限与失败安全 | Backend `scripts/ops_restore.py`（分阶段结果、原所有者/组与安全权限保留、服务账户访问校验、fsync、WAL/SHM 复制+移出+失败回拷、原子替换、切换后校验、临时门禁与故障保护） | `tests/test_review_fix_restore.py` 19 项中含 mkstemp/复制/校验/chown/WAL/切换/切换后失败/进程被杀/权限测试；drill | **PASS** | **NOT TESTED / 待授权**：真实 root 下 `pocket48` 账户访问权限未在生产实测；仅隔离模拟校验 |
| P2-05 轻量监控补齐 | Backend `src/pocket48_summarizer/ops_monitor.py`（内存/OOM/进程 RSS、TLS 证书 30/14/7 分级与域名、备份 SHA-256 周期复核、性能统计）；`scripts/ops_deadman.py`；`deploy/production-mobile/systemd/pocket48-ops-deadman-mobile.*`；`ops-monitor-mobile.env.example` | `tests/test_ops_monitor.py` 新增 5 项；drill `memory_pressure`/`certificate_expiry_ok`/`backup_corruption_detected`/`deadman`/performance；单次监控 `duration_ms=40.0`、`db_query_ms=2.56`、`network_requests=2`、`state_bytes=2542`、`monitor_peak_traced_bytes≈1.06MB` | **PASS（实现+隔离验证）** | **部分待授权**：真实接收渠道/负责人/生产送达、外部 watchdog 渠道、阈值标定、生产启用 `OPS_METRICS_ENABLED` 未确认；**不得宣称整机失联覆盖完成** |

## 2. P1-01 关键实现与验证

- 明确区分 profile：`mobile`（当前：`pocket48-mobile-api.service` / `pocket48-mobile-worker.service`、`/opt/pocket48-mobile/releases/<sha>`、`/etc/pocket48-mobile/app.env`、`/var/lib/pocket48-mobile`、`/var/backups/pocket48-mobile`、`/run/pocket48-mobile`、现有 Nginx 与 `/etc/nginx/ssl/pocket48-api/`）与 `legacy`（历史 Caddy 蓝绿）。
- 实际数据库路径由 `app.env DATA_DIR + DATABASE_NAME` 解析；缺失时 mobile profile fail closed，不猜测；不将不存在的蓝绿槽位文件视为异常；不依赖 Caddy。
- API 服务状态、Worker 服务状态分别采集；`/healthz` 的 `worker_enabled=false` 与独立 Worker active + 心跳新鲜组合识别为健康；`worker_enabled=true` 触发 `api_worker_role_mismatch`。
- Release 路径从 systemd `WorkingDirectory`/`ExecStart` 或显式链接解析；`/healthz.release` 与解析值比对；不硬编码猜测历史部署仍为最新。
- 增量安装脚本只写 `pocket48-ops-*`/`pocket48-mobile-backup*`/备份脚本副本/缺失 ops env，不动 Nginx/其他 service，支持 `--dry-run`、幂等 `unchanged`、升级重渲染、manifest 备份、`--rollback`、`--uninstall`；失败自动回滚；不打印密钥。
- 应用版本回滚与数据库恢复分离：`rollback_mobile_release.py` 只用目标 Release 的 drop-in 替换 API/Worker 路径，先做当前 schema 与目标 Release 迁移兼容只读校验，保持 DB 哈希、预算账本、一次性授权、恢复安全门禁不变；失败恢复备份 drop-in 并重启；schema 不兼容拒绝并要求独立数据库灾难恢复。
- 备份脚本改为 `backup-sqlite.py` 可移植实现（保留 `backup-sqlite.sh` 入口），mobile 从 `app.env` 派生路径，共享操作锁与恢复独占锁互斥，写 sha256 成功标记。

## 3. P1-02/03/04 关键实现与验证

- **目标分类**：内置保护 `/var/lib/pocket48-mobile`、`/var/lib/pocket48-summarizer`、解析出的实际 DB、符号链接/硬链接 inode 别名、附加 `--protected-path`；`--isolate` 不能覆盖生产路径；`--production-db` 仅为追加保护，不能替换内置保护；无明确隔离/生产身份的目标拒绝覆盖。
- **写入方确认**：mobile/legacy 写入方单元逐个要求 `LoadState=loaded & ActiveState=inactive & SubState=dead & MainPID=0`；active/activating/deactivating/reloading/failed/not-found/query_failed/timeout/permission_denied/systemd 不可用全部拒绝；`/proc/*/fd` 扫描防止仍有进程持有 DB/WAL/SHM。
- **互斥与中断**：独占 `ops-operation.lock`；`ops-restore-in-progress.json` journal；进程在 staging 被 SIGKILL 后原库不变、journal/维护标记保留，下一次恢复必须 `--acknowledge-interrupted`；成功清理 journal/维护标记。
- **差异审计字段**（来自真实 schema）：`mobile_budget`、`mobile_budget_calls`、`mobile_g4b_authorization`、`mobile_jobs`、`mobile_stages`、`mobile_summary_nodes`、`mobile_highlight_calls`、`mobile_results`、`mobile_reconciliations`、`mobile_uploads`、以及 `jobs`/`video_clips`/`video_clip_exports`/`ai_cover_assets`/`room_voice_processing_jobs` OSS 引用；输出仅计数/状态转换，无 key/对象或请求 ID/用户内容；始终声明供应商账单/OSS 存在性/在途调用未在本地核验。
- **默认阻止与灾难恢复**：存在差异或当前库不可读（UNKNOWN）时普通生产恢复拒绝；灾难恢复需 `--disaster-recovery --authorization-reference --recovery-plan`，写持久安全门禁 `<data_dir>/restore-safety-gate.json`（独立于 DB，不被历史库恢复回退）；恢复副本将 `calling` 冻结为 `unknown`（重复恢复幂等、不重复扣费/释放）；门禁生效时 MobileService 强制关闭分析/高光/重分析（adapter=None），创建任务返回 `503 restore_safety_gate`，Worker 不 claim/不清理/不调用供应商，重启不自动解除。
- **损坏当前库**：不视为无差异；保存原始损坏主库、`-wal`、`-shm`、审计与结果文件；标 UNKNOWN；严格灾难恢复后可恢复。
- **权限与失败安全**：保留原库 UID/GID 与安全权限（0600/0640，不 777），校验服务账户对父目录执行与目标读写权限；fsync 文件/目录；临时副本二次验证；旧 WAL/SHM 先复制现场再移出目标（失败回拷），避免旧 WAL 应用于新恢复库；区分 `pre_switch_failed`、`switched_post_validation_failed`、`unknown`；切换后失败不声称原库未改，保留维护标记/门禁与服务停止；禁止自动回退更早备份。
- 维护标记：生产恢复创建 `ops-restore-maintenance` 与 `worker-maintenance`；成功移除；失败/被杀保留，防止 Worker 自动恢复工作。

## 4. P2-05 监控补齐与性能

- **内存**：`/proc/meminfo` `MemAvailable` 连续样本阈值（默认 3 次、300MiB）触发 `memory_pressure_low`；`/proc/vmstat` `oom_kill` 增量触发 `oom_kill_detected`；systemd `MainPID` + `/proc/<pid>/status VmRSS` 采集 API/Worker 进程内存（默认 API 512MiB / Worker 1GiB，待确认）。
- **TLS 证书**：默认对 `OPS_HEALTH_URL` 公网 HTTPS 域名执行系统 CA 校验握手（保持 TLS 校验），或读取 `OPS_TLS_CERT_PATH` 离线检查；检查有效期与 SAN/CN 域名匹配；30/14/7 天分级（P2/P1/P0）；只告警不自动续期/替换证书。
- **监控自身失联**：保留 `monitor_interrupted`/`monitor_state_corrupt`；新增独立于主监控 timer 的 `pocket48-ops-deadman-mobile.timer` + `scripts/ops_deadman.py`，检测主监控状态过期（本机 timer 停止）并发送去重/恢复告警；整机失联需外部 watchdog；`OPS_EXTERNAL_WATCHDOG_PING_URL` 为空时明确 `not_configured_pending_authorization`，不宣称完整覆盖。
- **备份 SHA-256 复核**：校验标记 sha256 与文件一致；默认每 24h 或文件/标记变化时流式计算，不每分钟全量哈希；检测同大小内容篡改；状态记录 `backup_hash_check.last_verified_ms`；不更新失败时的验证时间。
- **通知渠道**：保留通用 webhook、去重、退避重试、恢复通知、脱敏死信；隔离本地模拟接收端验证成功/失败/恢复/未配置；真实渠道/负责人/生产送达仍待所有者确认，不发送真实告警。
- **性能**（隔离单次监控）：`duration_ms=40.0`、`db_query_ms=2.56`、`network_requests=2`、`state_bytes=2542`、`monitor_peak_traced_bytes=1,060,754`（约 1.06MB）；备份 SHA-256 周期复核单次 48 字节测试文件；无后台常驻、仅 timer 单次只读执行，SQLite 只读单快照/短事务。

## 5. 测试统计

- Backend 全量：`847 passed / 3 skipped / 0 failed`（上一轮 818 passed / 3 skipped；净新增 29 项测试，未削弱已有断言）。
- 新增/调整专项：`tests/test_review_fix_restore.py` 19 项、`tests/test_review_fix_mobile_ops.py` 5 项、`tests/test_ops_monitor.py` 新增 5 项（内存/OOM/进程、证书、备份哈希、deadman、性能）；`tests/test_backup_restore.py`/`tests/test_rollback_ops.py` 适配严格 fail-closed 接口。
- 静态：`check_deployment_config.py` OK；`bash -n` 全部脚本 exit 0；`py_compile`/`compileall` exit 0。
- 隔离演练：`scripts/ops_readiness_drill.py` rc=0，证据见 [release-03-drill.json](evidence/release-03-drill.json)；包含 Mobile/Nginx 布局、独立 Worker、状态未知、内存压力、证书分级、备份篡改、deadman、安装幂等/回滚、应用 Release 回滚、restore 差异/门禁/故障注入、WAL 与旧部署兼容场景。
- 演练脱敏：令牌/用户内容标记未出现在报告；`forbidden` 扫描通过。

## 6. 状态标签与剩余事项

- **已实现**：P1-01、P1-02、P1-03、P1-04、P2-05 代码与配置模板；Mobile 生产架构专用预检、监控、安装、备份、恢复审计、应用回滚、撤销/回退方案。
- **隔离已验证**：上述全部 P1/P2 功能、故障注入、演练、单元测试；本地密码学/权限逻辑模拟（非真实 root/pocket48 用户）。
- **生产已验证**：无。未授权且未对生产执行任何操作。
- **待所有者授权/确认**：
  1. 真实告警负责人/值班升级、真实接收渠道、生产送达验证、阈值标定。
  2. 生产 `OPS_METRICS_ENABLED`/`OPS_METRICS_TOKEN`、`/etc/pocket48-mobile/ops-monitor.env` 配置与 timer 启用。
  3. 生产只读预检以确认实际数据库文件名、当前运行 Release、systemd drop-in、Nginx/cert、`TRUSTED_HOSTS`/域名配置；历史部署 `c3fc00c` 仅记录，不宣称最新运行版本。
  4. 生产 root 下 `pocket48` 账户访问数据库权限、真实备份/恢复、应用 Release 回滚、外部 OSS/账单对账、真实门禁解除演练。
  5. 外部 watchdog 服务与外部探测渠道（整机失联覆盖）；当前仅本机 deadman，不能宣称整机失联完整覆盖。
- **NOT TESTED / BLOCKED**：生产真实恢复/回滚/通知/OSS 对账、#116 正式签名、设备矩阵等非本轮范围项；发布结论继续保持 **BLOCKED**，直至实际发布门禁通过。
