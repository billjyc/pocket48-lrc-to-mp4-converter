# RELEASE-04：多机型兼容、真实回放、长视频稳定性与历史数据迁移专项验收

- 仓库：`https://github.com/billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` = `d83f8054738888d94e13f7ce84e6f8ae49d2deda`
- 分支：`fix/release-04-android-compatibility`（独立工作树 `/Users/xli62/AndroidStudioProjects/Lrctoccvideo-release-04`）
- 日期：2026-12-22（Asia/Shanghai）
- 关联 Issue：Refs #5、#108、#152、#100、#37
- 主验收设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（12GB RAM / MTK / `c2.mtk.avc.encoder`）
- 说明：本轮主要补齐“当前主线构建在 OPPO PGFM10 上的真实设备验收、长视频与持久化证据”，并修复发现的两项设备测试问题；整体正式发布状态保持 **BLOCKED / NO-GO**（正式签名 #116、设备矩阵与外部回放等仍阻塞）。

## 结论摘要

| 项 | 结果 |
| --- | --- |
| JVM 单测 | **147 类 / 1139 tests / 0 failures / 0 errors / 0 skipped** |
| Debug / AndroidTest APK | 构建成功（112.0MB / 12.6MB） |
| Lint | Debug **0 errors, 152 warnings, 1 hint**；Release **0 errors, 154 warnings, 1 hint** |
| OPPO 真机仪器化 | **246 项通过**（主回归 129 + 导出/AI 42 + UI/无障碍 21 + 持久化 36 + 真实 HLS 13 + H10 强杀恢复 1 + 长视频 4） |
| 长视频（OPPO 前台） | 30s 720p 9.16s / 3m 1080p 原声合成 58.13s / 10m 1080p 186.46s / **30m 720p 544.29s**，实时倍率 3.10–3.31×，Thermal Status 0，无 OOM/ANR |
| 媒体质量 | 4 个代表产物 `ffmpeg` 全量解码 OK、帧数精确（900/5400/18000/54000）、PTS 单调、无黑段；3m 保留 AAC 且尾部漂移 ≤2.3ms |
| 回放下载 | 本地真实 HLS 全链路 13 项 + 网络矩阵 11 项 + 进程强杀恢复 H10 PASS；外部真实回放供应商 **BLOCKED**（无授权源） |
| 持久化与迁移 | OPPO Android 运行时 org.json/草稿恢复/帧率迁移 36 项 PASS；同测试签名覆盖安装 `firstInstallTime` 保持；历史旧 APK 矩阵 **NOT TESTED**（仓库 0 tags/无旧 APK）；正式签名升级 **BLOCKED（#116）** |
| README | 已修正为当前 UX，清除后台导出/锁屏持续/未授权 AI/旧面板路径等错误表述 |
| 缺陷 | 2 项设备测试问题已修复并回归；无产品导出/持久化缺陷；0 项未修复 P0/P1 |
| 整体发布判定 | **BLOCKED / NO-GO**（未 READY）；详见 [release-readiness.md](release-readiness.md) |

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [baseline.md](baseline.md) | 基线、Git/工具链、基线构建与测试实测 |
| [device-inventory.md](device-inventory.md) | 设备盘点（OPPO PGFM10 详情、模拟器与镜像、未覆盖矩阵） |
| [device-compatibility.md](device-compatibility.md) | 多机型/API 兼容性与 OPPO 平台专项核对 |
| [acceptance-matrix.md](acceptance-matrix.md) | 专项 A–I 与质量门禁汇总矩阵 |
| [long-video-export.md](long-video-export.md) | 长视频矩阵、性能监控、多轮导出与未验证 |
| [performance-stability.md](performance-stability.md) | PSS/Java/Native/温度/Thermal/存储采样与稳定性结论 |
| [replay-large-file.md](replay-large-file.md) | 真实 HLS 回放下载、恢复、大文件边界与 H09 契约 |
| [lifecycle-regression.md](lifecycle-regression.md) | 四类导出 × 生命周期场景矩阵与前台策略 |
| [upgrade-migration.md](upgrade-migration.md) | 历史版本审计、覆盖安装与迁移结果 |
| [android-json-persistence.md](android-json-persistence.md) | 设备端 org.json 与草稿/帧率持久化验证 |
| [media-verification.md](media-verification.md) | ffprobe/ffmpeg 全量解码、PTS、帧数与音频校验 |
| [third-party-compatibility.md](third-party-compatibility.md) | 相册/播放器/剪映兼容结果与人工步骤 |
| [ui-accessibility.md](ui-accessibility.md) | UI/无障碍/横屏/大字体/权限自动化与人工缺口 |
| [historical-issue-5-review.md](historical-issue-5-review.md) | Issue #5 子项逐项复核与关闭建议 |
| [readme-consistency.md](readme-consistency.md) | README 与实际 UX 核对清单及修正项 |
| [defect-register.md](defect-register.md) | 缺陷/观测登记（DEF-R04-01/02、OBS/LIM） |
| [test-results.md](test-results.md) | 本轮全部命令、统计、设备批次与日志索引 |
| [self-review.md](self-review.md) | 自检清单、偏差修正与风险 |
| [remaining-issues.md](remaining-issues.md) | 未验证/BLOCKED/DEFERRED 清单与需要所有者提供 |
| [release-readiness.md](release-readiness.md) | 门禁评估与最终发布判定 |

## 代码变更（本轮）

- `app/src/androidTest/.../AiClipBatchDeviceSupport.kt`：像素抽帧改用随包 FFmpegKit 按 PTS 精确抽帧（ColorOS `MediaMetadataRetriever` 返回错误帧的规避）。
- `app/src/androidTest/.../AiClipBatchExportDeviceTest.kt`、`app/src/androidTest/.../Ai03CloseoutDeviceTest.kt`：像素/弹幕探针改用本地导出副本文件。
- `app/src/androidTest/.../RealHlsMediaDeviceTest.kt`：H11 以 journal 权威分片证明作为“已确认分片”断言口径，修复设备临界竞态。
- `README.md`：对齐当前五面板工作台、回放下载、AI、任务中心、仅前台导出限制、权限与恢复说明。
- `docs/management/release-04/`：本轮验收文档、脚本与脱敏证据。

## 证据与脚本

- 证据目录：`evidence/`（`devices/`、`screenshots/`、`test-logs/`、`performance/`、`media/`、`replay/`、`migration/`、`accessibility/`）；仅脱敏文本、小日志、CSV、verify 文本与小 PNG 截图，不含 APK/MP4/HLS 分片。
- 可重复脚本：[scripts/run_oppo_release04.sh](scripts/run_oppo_release04.sh)（OPPO 绕过安装、各批次 `am instrument`、HLS 夹具；长视频 profile 用法见脚本输出）。
- 关键日志/摘要：
  - `evidence/test-logs/baseline-summary.txt`
  - `evidence/test-logs/oppo-device-regression.log`、`oppo-export-device.log`、`oppo-ai03-closeout.log`、`oppo-ui-reviewfix.log`、`oppo-persistence-device.log`、`oppo-profile-*.log`
  - `evidence/replay/real-hls-media-device.log`、`h10-stage1.log`、`h10-stage2.log`
  - `evidence/performance/30s720p30_front.txt`、`3m1080p30_composition_audio.txt`、`10m1080p30_foreground.txt`、`30m720p30_foreground.txt`、`perf-*-clean.csv`
  - `evidence/media/*.verify.txt`
  - `evidence/screenshots/01-oppo-home.png`、`02-oppo-works.png`、`03-oppo-task-center.png`

## 未完成 / 阻塞（不冒充通过）

正式签名 #116（BLOCKED）；HUAWEI NOH-AN00 / iQOO Neo 10 / API 28–35 / Pixel API 36 模拟器（NOT TESTED / BLOCKED）；外部真实回放供应商（BLOCKED）；100MB+ 下载压力与 60/120/180 分钟真机编码（NOT TESTED）；真实 TalkBack/输入法/剪映/系统播放器人工验收（NOT TESTED，提供脚本）；真实付费 AI（OUT OF SCOPE，待 RELEASE-05）；历史 Issue #5 仍不满足关闭条件。详见 [remaining-issues.md](remaining-issues.md)。
