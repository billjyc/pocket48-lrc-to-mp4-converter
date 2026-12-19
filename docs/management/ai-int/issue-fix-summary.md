# AI-INT G0–G2 Issue 修复汇总（2026-12-19）

关联总任务：#46。范围：#51、#52、#53、#54、#50。所有结论均基于实际源码、测试输出与设备证据；Mock 验证与真实云验证严格区分。

## 汇总表

| Issue | 标题 | 状态 | 本轮动作 | 证据 |
|---|---|---|---|---|
| #51 | ASR 明确 403 拒绝被记为未知，永久阻塞队列（P1） | **已修复（待 PR #5 合并）** | 自动路径已在 main（`d22c89b` / 测试 `0a88bca`）；本轮修复人工核销工具白名单过宽：共享 `DEFINITE_ASR_REJECTIONS`，`Evidence.validate` 只接受文档明确拒绝，拒绝泛 4xx/未列出 code，并补反例测试 | `src/pocket48_summarizer/mobile/asr_refusals.py`、`reconcile.py:35-46`、`tests/test_mobile.py`；Backend commit `089bc06`，PR #5（CI run `50489316211` success）；137 / 750 passed |
| #52 | Worker 日志泄露供应商签名结果 URL（P2） | **已修复** | main 已实现 `logsafe`（httpx/httpcore/oss2/urllib3 降级 + 查询串/Token/密钥脱敏），在 API/CLI/Worker/voice monitor/app 入口安装；本轮复核 `test_logsafe.py` 与 G4-B-R3 真实运行日志扫描（`Signature=`/`OSSAccessKeyId`/`Expires=`/`LTAI`/`sk-`/`Bearer` 命中 0） | `logsafe.py:57`、`app.py:192`、`cli.py:13`、`worker_cli.py:165`；`backend-worker-logsafe-tests.log`；`evidence/G4B-real-run-20261219/logs/` |
| #53 | 离线无法打开已缓存结果；在线误标离线；Worker SIGTERM（P2/P3） | **已修复（PASS WITH NOTES）** | Android main `0f5e350` 修复离线只读入口、离线标签与中文提示；本轮在当前 main `65416b1` 构建 aiInt 真机复验：无后端/无 adb reverse 时首页任务与已缓存结果 v2 可打开，显示 `离线缓存 / 网络请求失败 / 重新同步` 与中文告警；Worker SIGTERM 由 CLI/Worker 测试与 G3-fix 11 次模拟/ systemd SIGINT 覆盖。残余：G3-fix 记录的重新选择原片不会自动重关联（既有行为） | `AiWorkspaceViewModel.kt:1500,2972`、`AiPreviewScreen.kt`、`evidence/G0-G2-closeout/device-offline-cached-result.png`、`g1-g2-device-offline-result.txt`、`test_mobile_worker_cli.py` |
| #54 | AI 原片预览将竖屏视频横向拉伸（P2） | **已修复（PASS WITH NOTES）** | Android main `0f5e350` 按显示宽高比（含旋转元数据）在容器内等比适配、必要时留黑边，不改定位/导出；本轮在当前 main `65416b1` 的 aiInt 上打开已缓存 9:16 原片 `12min.mp4` 的 `09:00` 定位预览：竖屏比例正常、左右黑边、无拉伸/裁切；JVM 覆盖 9:16、16:9、旋转 90/180/270、超宽/方形/无效尺寸。16:9 与旋转的真机截图沿用 G3-fix（Debug Fake）证据 | `AiPreviewScreen.kt:300-323`、`AiPreviewLayoutTest.kt`、`evidence/G0-G2-closeout/device-preview-916.png`、`device-preview-916.txt` |
| #50 | OSS 测试 Bucket 独立性与最小权限 RAM 未确认（P2 → 建议 P1） | **仍阻塞（BLOCKED）** | 只读复核确认凭据仍为阿里云主账号 AccessKey（非 RAM 用户），可访问其他前缀、桶根、List/ACL/Info；不符合最小权限。本轮未修改 Bucket/凭据，未执行真实 OSS 写入；给出独立 Bucket 或前缀限定 RAM 策略与轮换方案 | `G2-upload-validation-report.md` §4、`G4-report.md`、`G4-B-final-paid-gate-report.md`、`evidence/G4/oss-scope-probe-current-key.json` |

补充：#49（upload-only 清理依赖模型凭据）已在 Backend main `0a88bca` / PR #4 增加 upload-only worker 清理测试并关闭；不在本轮重复修复范围。

## 关键细节

### #51 队列阻塞与人工核销

- 明确拒绝（允许清单：`400 InvalidParameter`、`401 InvalidApiKey`、`403 AccessDenied`、`403 AccessDenied.Unpurchased`、`403 AllocationQuota.FreeTierOnly`、`404 ModelNotFound`，且无 task id）：阶段 `failed`，审计错误码 `rejected:<status>:<code>`，任务 `asr_submit_rejected` 不可重试、不重投，后续 queued 任务可领取。
- 真正未知（超时、断连、5xx、429、未列出 4xx、非 JSON、带 task id、200 无 task id）：保持 `remote_outcome_unknown`，继续 fail-closed 阻塞队列且重启后不重投，符合防重复付费要求。
- 人工核销仅支持终态任务的单条 `unknown` 且无 `remote_id` 的 transcribing 阶段，要求 provider request id、精确 status+code 白名单、说明、操作人，单事务条件更新并写只追加审计表；不支持批量/自动。
- 本轮提交：`089bc06a4005a6faf9c39516e067ea2d183fadbe`（Backend PR #5），新增反例：`403 SomeUnlistedPolicy`、`403 Arrearage`、`429 Throttling`、`400 InvalidParameter.Unknown` 均拒绝核销。

### #52 日志安全

- `logsafe.install()` 对根 logger 所有 handler 加过滤器，最终消息与异常文本中的 URL 查询串、Bearer/Authorization、签名/Token/密码字段、`LTAI`/`sk-` 密钥统一替换 `[REDACTED]`；HTTP/OSS SDK 日志降到 WARNING。
- 真实运行日志扫描（G4-B-R3，2026-12-19）：`docs/management/ai-int/evidence/G4B-real-run-20261219/logs/` 中无完整签名 URL、AccessKey、Token；测试使用伪造签名/密钥字符串，无真实凭据。

### #53 / #54 真机复验条件

- Android commit `65416b1`；构建 `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1`，APK SHA-256 `6460f573…9167`，`adb install -r` 保留原有缓存数据。
- 设备 HUAWEI NOH-AN00 / Android 12 / API 31；测试时 18790/18791 无监听、无 `adb reverse`，确认走离线缓存路径。
- #54 仅验证了 9:16 真实 aiInt 原片（定位 09:00）；16:9 与旋转 90° 的画面来自 G3-fix 报告中的 Debug Fake 真机截图，且与本轮 JVM `AiPreviewLayoutTest` 共用同一布局对象。
- #53 Worker SIGTERM：`test_mobile_worker_cli.py` 验证真实子进程 ready → SIGTERM exit 0、ready 移除、重启恢复与在途预算冻结；未复现历史偶发不退出问题。

## 未解决与后续

- #50 需所有者完成最小权限凭据/独立 Bucket 与旧主账号 Key 轮换；在此之前 G2 安全门禁不得标记 PASS，G3 不得启动。
- #51 修复待 Backend PR #5 合并；合并后建议关闭 #51。
- #52 已有代码、测试与真实运行日志证据，建议关闭。
- #53 建议保留备注（原片重新关联未自动恢复），其余可关闭。
- #54 建议关闭；如需在 aiInt 上补 16:9/旋转真实样本，可在后续真机批次追加。
- 本阶段未修改生产导出引擎、未部署、未触发真实模型调用、未产生费用。
