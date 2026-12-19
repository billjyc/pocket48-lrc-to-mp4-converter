# AI-INT G0–G2 集中收尾报告（2026-12-19）

关联 Issue：#46；集中处理 #51、#52、#53、#54、#50。本阶段未执行真实模型调用、未新增费用、未部署生产、未合并 main。

## 0. 结论摘要

| 项 | 结论 | 说明 |
|---|---|---|
| #51 | **已修复（待 PR #5 合并）** | 自动路径已在 main；本轮收紧人工核销白名单并补反例，Backend PR #5 |
| #52 | **已修复** | 日志脱敏覆盖 API/Worker 入口 + 真实运行日志扫描 0 命中 |
| #53 | **已修复（PASS WITH NOTES）** | 当前 main aiInt 真机离线缓存结果可打开；Worker SIGTERM 正常；原片重新关联仍有既有缺口 |
| #54 | **已修复（PASS WITH NOTES）** | 当前 main aiInt 9:16 原片定位预览等比留黑边；16:9/旋转由 JVM 与既有 Debug 真机证据覆盖 |
| #50 | **BLOCKED** | 测试 OSS 仍用阿里云主账号 AccessKey，非最小权限；需所有者整改 |
| G0 | **PASS WITH NOTES** | Android / Backend 本地测试与构建通过；生产服务器内部状态无授权访问，NOT TESTED |
| G1 | **PASS WITH NOTES** | 当前 Backend 隔离 API 鉴权/Capability 15/15 PASS；真机 UI 引用既有证据 |
| G2 | **BLOCKED（流程 PASS WITH NOTES）** | 真实 OSS 上传/核验/清理有历史证据；安全前置 #50 未满足，本轮未新做真实 OSS 写入 |
| G3 启动条件 | **不具备（BLOCKED）** | #50 未关闭；#51 修复待 PR #5 合并；生产部署状态未核验 |

本阶段费用：真实 ASR/LLM/OSS 调用 **0 次**，新增费用 **CNY 0.00**。历史 G4-B-R3 付费联调（2026-12-19）实际记账 CNY 0.175221 为既有记录，不在本阶段范围内。

## 1. 基线与提交

| 仓库 | 基线 | 本轮分支/提交 | CI |
|---|---|---|---|
| Android | main `65416b157355bfde03c7c294bf053aeb93c237c5` | `fix/ai-int-g0-g2-closeout`（仅文档与证据，无生产代码改动） | main run `50488166271` success |
| Backend | main `237a3d069a327795cb79a12404e5ef9874fc0dbf` | `fix/ai-int-g0-g2-closeout` @ `089bc06a4005a6faf9c39516e067ea2d183fadbe`（PR #5，不合并） | main run `50474473928` success；PR #5 run `50489316211` **success** |

## 2. 实际执行命令与结果

### Android（本地 + CI）

- `./gradlew :app:testDebugUnitTest --rerun-tasks --console=plain` → **BUILD SUCCESSFUL**；**792 tests / 0 failed / 0 skipped（108 个测试类）**。
- `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --console=plain` → **BUILD SUCCESSFUL**（Debug APK 与 AndroidTest APK 均生成）。
- `./gradlew :app:lintDebug --console=plain` → **BUILD SUCCESSFUL**；`0 errors, 120 warnings, 1 hint`。
- `./gradlew :app:assembleAiInt -PaiIntProductionEnabled=true -PaiIntServerHost=127.0.0.1` → **BUILD SUCCESSFUL**（APK SHA-256 `6460f573…9167`）。
- GitHub Actions main CI `50488166271` → **success**。

### Backend（`env -i` 隔离，Mock/Fake，无真实凭据）

- G0 指定测试集（mobile API/ASR/summary/highlights、highlight budget/evidence/recovery、oss store）：**137 passed**。
- 全量 `pytest -q`：**750 passed，4 skipped，0 failed**（4 条 skipped 原因未逐条展开；历史记录为环境依赖）。
- Worker / 日志安全定向（`test_mobile_worker_cli.py`、`test_cli_entry.py`、`test_logsafe.py`）：**20 passed**。
- `python -m compileall -q src` 通过；生产 Web 数据库 SHA-256 前后一致（未触碰）。

### 真机（HUAWEI NOH-AN00 / Android 12 / API 31）

- 当前 main `65416b1` 构建的 aiInt（`1.0-aiint`，与设备安装 APK SHA-256 一致）在**无后端监听、无 adb reverse** 条件下：
  - 首页显示任务 `12min.mp4 / 离线缓存 / 查看`；点击进入结果版本 2，显示 `离线缓存`、`网络请求失败`、`重新同步`、中文告警与高光/总结内容（#53）。
  - 打开高光 `09:00–10:17` 的「预览原片」：定位 09:00，9:16 竖屏画面等比显示，左右留黑边，无拉伸/裁切（#54）。
- 证据：`evidence/G0-G2-closeout/device-offline-cached-result.png`、`device-preview-916.png`、`g1-g2-device-offline-result.txt`、`device-preview-916.txt`、`device-context.txt`。

## 3. 生产只读核验结果

- `GET https://p48.ruokezhang.com/healthz` → HTTP 200，`release=77c3e013d3861ae4c7b7b7fbc0e0d6c63e4d7c56`，`worker_enabled=false`，`missing_configuration=[]`。
- 该 Release SHA 不在本地 Backend 仓库历史中，不能映射到当前 main；**Web/Worker 同版本、迁移 038–041、备份与回滚、磁盘/CPU/内存、API/Worker 配置一致性均 NOT TESTED**（本环境无授权 SSH 访问；未读取/输出 `app.env`、Token、OSS URL、密钥、音频正文）。
- 已确认配置不一致：`deploy/app.env.example` 为 `DASHSCOPE_ASR_MODEL=fun-asr`，而 `MobileAnalysis` 强制 `paraformer-v2`；`deploy/mobile-integration.env.example` 已正确设置 `paraformer-v2`。仅在隔离配置处理，**未改共享 Web 模型**。
- 部署风险：`deploy-common.sh` 的 worker 切槽 drain 未包含 mobile 任务；正式部署前需补 mobile 租约/在途调用门禁。Worker systemd 使用 `SIGINT`、`TimeoutStopSec=30`，CLI 处理 SIGINT/SIGTERM，测试与历史复验退出正常。

## 4. 回答本次收尾问题

1. **哪些 Issues 已修复？** #51（自动路径 + 本轮人工核销白名单收紧，PR #5 待合并）、#52（日志安全）、#53（Android 离线缓存/标签 + Worker SIGTERM 验证，附既有原片重新关联缺口备注）、#54（AI 原片预览比例）。
2. **哪些仍然阻塞？** #50：OSS 测试 Bucket/凭据未最小化（仍为主账号 AccessKey）；另 #51 修复需 PR #5 合并生效。
3. **G0 是否通过？** **PASS WITH NOTES**：本地 Android/Backend 测试与构建通过；生产服务器内部状态核验 NOT TESTED，生产健康端点 Release 与当前仓库不一致。
4. **G1 是否通过？** **PASS WITH NOTES**：隔离 API 15/15 PASS（登录/错误密码/过期/退出/会话隔离/Capability/无效配置/HTTPS 强制/日志无泄露）；真机 capability 禁用提示引用既有 G1/G4-C 证据，本轮未重复。
5. **G2 是否通过？** **整体 BLOCKED**：真实 OSS 上传、MD5 校验、断网恢复、取消、清理等流程有历史真实证据且 PASS WITH NOTES；但前置条件 #50 未满足，按安全门禁不得标记 PASS。本轮真实 OSS 写入 0 次。
6. **是否具备 G3 启动条件？** **不具备（BLOCKED）**。需先满足：PR #5 合并且 CI 绿；#50 关闭（独立 Bucket 或前缀限定 RAM 用户 + 旧 Key 轮换），或所有者明确书面风险例外且报告中保留 NOT VERIFIED；取得授权后完成生产只读核验/备份回滚确认；再由所有者批准预算与单次任务授权。
7. **是否有尚未确认的费用或安全风险？** 有：① 当前测试 OSS 主账号 AccessKey 权限过大（#50），历史 G2 OSS 账单未核对；② 本阶段费用为 0，但历史 G4-B-R3 记账 CNY 0.175221 的阿里云 BSS 最终账单仍 pending；③ 生产 Release SHA 未知、部署 drain 未含 mobile、生产配置未核对；④ AI-03 后重新选择原片不会自动重关联（#53 备注，非付费风险）。
8. **下一阶段最小工作范围？** ① 合并 Backend PR #5 并关闭 #51/#52；② 所有者完成 #50 凭据整改或书面风险例外；③ 用新的受限凭据/独立 Bucket 重跑一次 upload-only G2 复验（不开启分析）；④ 仅在有授权且通过门禁后，按既有单任务硬门禁与 CNY 上限执行一次短样本真实分析，不扩展高光重排/长视频/新功能；⑤ 本轮不进入 D3、UX-06、Media3 或导出引擎改造。

## 5. 证据索引

- 本目录：`G0-preparation-report.md`、`G1-authentication-report.md`、`G2-upload-validation-report.md`、`issue-fix-summary.md`
- 测试日志与设备证据：`evidence/G0-G2-closeout/`
- 历史真实 OSS 证据：`evidence/G2/`、`G2-report.md`
- 历史 G1 真机证据：`evidence/G1/`、`G1-report.md`
- G4 真机/日志安全/OSS 权限证据：`G4-B-R3-execution-report.md`、`evidence/G4B-real-run-20261219/`、`G4-report.md`、`G4-B-final-paid-gate-report.md`、`evidence/G4/oss-scope-probe-current-key.json`
