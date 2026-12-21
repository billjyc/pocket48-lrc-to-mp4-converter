# RELEASE-02 Android 正式发布准备与稳定性专项

- 仓库：`https://github.com/billjyc/pocket48-lrc-to-mp4-converter`
- 基线：`origin/main` `ba0c70c`（已合入 PR #142/#143）
- 分支：`trae/release-02-stability`（独立 worktree `/Users/jiayicong/StudioProjects/pocket48-release-02`）
- 关联 Issue：#116（正式签名资料缺失）、#129（HarmonyOS 熄屏/后台导出冻结）、#5（历史回归与发布证据缺口）
- 真机：HUAWEI NOH-AN00 / Android 12 / API 31 / HarmonyOS 4.2（硬件编码器 `OMX.hisi.video.encoder.avc`）
- 正式包名：`com.pockt48.lrc_to_cc_video`（未修改）；Debug `.debug`；aiInt `.aiint`

## 发布判定：**NO-GO**

依据任务判定标准，**正式签名资料缺失（#116）**属于明确的 NO-GO 条件：当前无法签发正式 Release Candidate，也无法验证正式证书指纹与历史正式签名覆盖升级。

同时 #129 已确认真实根因为 HarmonyOS 系统策略（熄屏/无可视前台 Activity 时 `SWAP_Scene FREEZE` 并回收 WakeLock），在不使用隐藏 API/Root/强制亮屏/滥用权限的前提下，**完全熄屏不间断完成长导出为 BLOCKED**；本轮已实现前台长导出稳定、冻结超时安全收敛与可重试、OEM 提示、WakeLock 与结构化诊断，并全部真机验证。

除上述两点外，其余工程、构建、导出、恢复、媒体质量与升级机制验证通过；正式 keystore 就绪后按 [release-checklist.md](release-checklist.md) 重新签发并复验，可进入 **GO** 评估。

## 交付物索引

| 文档 | 内容 | 状态摘要 |
|---|---|---|
| [release-readiness.md](release-readiness.md) | 发布就绪度与 GO/NO-GO 判定矩阵 | NO-GO（#116；#129 系统限制已收敛） |
| [signing-guide.md](signing-guide.md) | #116 签名审计、安全配置模板、缺失项、CI 注入、临时测试密钥声明 | 正式签名 BLOCKED；门禁 PASS |
| [build-verification.md](build-verification.md) | 签名门禁、最终源码临时签名 Release APK/AAB 构建、apksigner/zipalign/aapt2/Manifest/BuildConfig/ABI/SHA-256 | 流程 PASS（临时测试签名，非正式 RC） |
| [harmonyos-investigation.md](harmonyos-investigation.md) | #129 根因调查（日志/dumpsys/对照实验/10 类候选结论） | 根因已证实 |
| [background-export-report.md](background-export-report.md) | FGS 规范核对、WakeLock、卡死检测/诊断、OEM 提示、5 分钟熄屏冻结恢复、系统状态矩阵 | 恢复 PASS；熄屏不间断 BLOCKED |
| [long-video-test-report.md](long-video-test-report.md) | 真机长视频矩阵（30s/3m/10m/30m，720p/1080p/1080p60，纯弹幕/合成原声/多片段） | 前台 PASS；后台/熄屏 BLOCKED |
| [failure-recovery-report.md](failure-recovery-report.md) | 状态机、卡死检测、强杀/重启恢复、AI 批处理恢复、文件系统故障注入 | PASS（等价注入；直接满盘/MediaStore 失败 NOT TESTED） |
| [media-verification.md](media-verification.md) | ffprobe/ffmpeg 全解码、PTS 单调、帧数、音视频尾部漂移、黑帧/静帧、音画同步、合并边界 | PASS |
| [upgrade-report.md](upgrade-report.md) | 安装/启动/数据保留/versionCode 覆盖升级、正式签名兼容阻塞 | 临时签名机制 PASS；正式兼容 BLOCKED |
| [test-results.md](test-results.md) | 构建、JVM 单元测试、Lint、真机设备测试命令与统计 | 见文档 |
| [remaining-issues.md](remaining-issues.md) | 残余风险、NOT TESTED 项与发布前补验清单 | 见文档 |
| [release-checklist.md](release-checklist.md) | 正式发布逐项检查清单与操作顺序 | 当前 NO-GO |
| [screenshots/](screenshots/) | 脱敏 Release 冒烟截图（首页/工作台/导出/通知权限/升级） | 已归档 |
| [media-verification/](media-verification/) | 脱敏媒体验证文本摘要、音频连续性、弹幕抽样、1080p60 能力 | 已归档 |
| [evidence/](evidence/) | 冻结恢复/强杀恢复/AI 恢复/产物校验日志与摘要 | 已归档 |
| [scripts/](scripts/) | 产物校验、媒体验证、长视频 profile、熄屏冻结恢复编排脚本 | 可重复执行 |

## Issue 验收结论摘要

| Issue | 结论 | 说明 |
|---|---|---|
| #116 正式 Release 签名资料缺失 | **BLOCKED / 未关闭** | 已完善安全签名机制（本地 `keystore.properties`/环境变量/CI Secret、完整性校验、缺失明确失败、无 Debug 回退、版本参数化、受保护人工 Release 工作流）；仍缺正式 keystore、密码、别名、历史证书指纹与正式版本号规划。临时测试密钥仅验证流程，非正式 RC。 |
| #129 HarmonyOS 熄屏及后台导出进程冻结 | **根因已查明并已实现工程收敛；真机熄屏不间断长导出受系统策略 BLOCKED** | 系统 `SWAP_Scene FREEZE` + 回收 WakeLock；已实现 WakeLock、180s 双条件/心跳 gap 卡死检测、持久化诊断、安全 Timeout 重试、OEM 提示、文案更新；5 分钟熄屏冻结恢复、30m 前台长导出、10m 1080p60 等真机 PASS。 |
| #5 历史回归与发布证据缺口 | **本轮证据补齐 PASS；正式发布证据仍受 #116 阻塞** | 真实 Release（临时签名）冒烟、强杀/冻结/批量恢复、长视频/媒体全解码、多片段合并/分别导出、升级机制与自动化/设备测试证据已归档；正式签名 RC、正式签名升级兼容、GitHub 受保护流水线实跑仍待正式密钥。 |

## 关键验证结果（概要）

| 项 | 结果 |
|---|---|
| 无签名/部分/keystore 不存在时打包 Release | FAIL-fast 明确报错（未生成 fallback 包） |
| Debug / 测试 / Lint 不依赖正式签名 | PASS |
| 最终源码临时签名 `assembleRelease`/`bundleRelease` + SDK 校验 | PASS（v3 APK SHA-256 `ad763197...7605206`；AAB `6e91cf65...d57716e4`；v2 签名、16KB 对齐、无 debuggable、仅 arm64-v8a/armeabi-v7a、无 Debug 入口、`AI_USE_FAKE=false`） |
| 5 分钟熄屏冻结恢复（30m 720p 导出，301s 冻结） | PASS：`Failed(Timeout)`、清理临时文件、无半成品、WakeLock 释放、3s 重试 `Saved` 可读 |
| 主导出强杀恢复 / AI 批量强杀恢复 | PASS：`Interrupted`/部分成功不重复导出，仅重试失败/待处理片段 |
| 长视频矩阵 | 30s/3m/10m/30m 前台、10m 1080p60 前台 PASS；10m 后台/30m 熄屏 BLOCKED（OEM 策略，安全收敛已验） |
| 媒体全解码 | 全部关键产物 `ffmpeg -v error -xerror -f null -` OK；PTS 单调、帧数精确、尾部轨长差 ≤ 4ms、0 黑帧（30m/10m/3m/30s/60fps/多片段） |
| 安装/升级 | 临时签名 v1→v2 覆盖升级成功、`firstInstallTime` 保持、项目保留；正式签名兼容 BLOCKED |

## 可重复执行脚本

```sh
# 1) Release 产物校验（apksigner/zipalign/aapt2/jarsigner/SHA-256）
bash docs/management/release-02/scripts/verify_release_artifacts.sh \
  app/build/outputs/apk/release/app-release.apk \
  app/build/outputs/bundle/release/app-release.aab /tmp/release02-artifact-verification

# 2) 媒体质量验证（ffprobe/ffmpeg 全解码/PTS/尾部漂移/黑帧/首尾帧）
bash docs/management/release-02/scripts/verify_media.sh <input.mp4> docs/management/release-02/media-verification <name>

# 3) 长视频/能力 profile（设备需先安装 debug 与 androidTest APK）
bash docs/management/release-02/scripts/run_release02_profiles.sh 30m1080p30_foreground /tmp/release02-media

# 4) 熄屏冻结恢复（需解锁、保持屏幕唤醒后执行；脚本自动熄屏 300s→唤醒拉起主界面）
bash docs/management/release-02/scripts/run_freeze_recovery.sh 300 /tmp/release02-freeze
```

## 敏感与隔离声明

- 仓库不包含任何正式 keystore、密码、私钥或 `keystore.properties`；构建日志未打印密码。
- `/tmp/release02-temp*.keystore` 为明确标注的临时测试自签名密钥，仅用于隔离测试设备与构建流程验证，**不得作为正式发布密钥或正式 RC**。
- 大体积 MP4 产物与原始 logcat 仅保留于本地/测试设备，仓库仅归档脱敏文本指标与摘要。
- 未修改 `applicationId`、未修改签名配置身份、未替换生产渲染引擎、未改动 UE100-E 普通编辑器功能（仅导出进行中页面增加 #129 OEM 提示与文案，AI 批量导出页增加同提示）。
