# 发布就绪度评估（Release Readiness）

## 1. 结论

### **NO-GO**

按照任务十四判定标准，命中以下任一即 NO-GO：**正式签名缺失（#116）**。当前没有正式 keystore/密码/别名，无法生成正式签名 RC、验证正式证书指纹与历史正式包签名兼容升级；任何临时测试密钥产物均不得冒充正式发布包。

补充因素：#129 的 HarmonyOS 熄屏/后台不间断长导出被厂商系统策略冻结，属于已确认的 **BLOCKED**（系统限制）项；在不使用隐藏 API/Root/强制亮屏/滥用权限的前提下无法根治。本轮已将该风险收敛为“前台稳定完成 + 冻结后安全超时/可重试 + 明确提示 + 不发布半成品”，并已完成真机验证。

## 2. 判定标准对照

| 判定条件（GO 要求） | 当前状态 | 证据 |
|---|---|---|
| 正式签名验证通过 | **BLOCKED**：#116 正式 keystore/密码缺失；仅完成临时测试签名构建与工具验证 | [signing-guide.md](signing-guide.md)、[build-verification.md](build-verification.md) |
| 可以全新安装及兼容升级 | **BLOCKED（正式签名）**：临时签名 v1→v2 覆盖升级、数据保留 PASS；正式签名兼容升级需历史正式证书 | [upgrade-report.md](upgrade-report.md) |
| 无未解决 P0 问题 | **存在阻塞**：#116 正式签名缺失；#129 OEM 熄屏/后台不间断导出系统限制 | [remaining-issues.md](remaining-issues.md) |
| 关键导出工作流通过 | **PASS**：纯弹幕、原片合成、保留原声、静音合成、多片段分别/合并、AI 批量导出（Debug 生产链路）；Release R8 构建运行冒烟（临时签名） | [long-video-test-report.md](long-video-test-report.md)、[media-verification.md](media-verification.md) |
| 长视频及后台稳定性达到验收要求 | **部分**：30s/3m/10m/30m 前台与 10m 1080p60 前台 PASS；后台/熄屏不间断 BLOCKED；冻结恢复 301s 安全收敛 PASS | [background-export-report.md](background-export-report.md)、[long-video-test-report.md](long-video-test-report.md) |
| 无已知数据丢失风险 | **PASS**：强杀/AI 批量/冻结恢复不发布半成品、不重复发布、清理临时文件；临时签名升级数据保留；不清理用户已有作品 | [failure-recovery-report.md](failure-recovery-report.md)、[upgrade-report.md](upgrade-report.md) |

## 3. 已达标项

1. **签名机制与门禁**：本地 `keystore.properties`（示例模板已提供、`.gitignore` 忽略）、`MUKE_RELEASE_*` 环境变量、CI 受保护 Secret；四值不完整/keystore 不存在/请求 Release 打包但无签名均在配置阶段明确失败；无 Debug 签名回退；`applicationId` 不变；`versionCode`/`versionName` 参数校验；Release 默认 `AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED=false`。
2. **Automation**：`.github/workflows/android-release.yml` 仅 `workflow_dispatch` + `environment: release-signing`，PR 永远无法获取正式 Secrets；校验 Secrets 存在不打印；临时目录解码 keystore 600 权限；运行单测/Debug/Lint/Release Lint；签名构建 APK/AAB；apksigner/zipalign/aapt2/jarsigner/SHA-256/版本与构建元数据归档；测试/Lint 报告归档；R8 mapping 归档；失败摘要写入 Step Summary；不自动上传商店/不自动创建 GitHub Release。现有 `android.yml` 保持 PR/main 的 Debug UT/Lint/APK 门禁。
3. **构建与产物**：最终源码（含 #129 最终改动）临时签名 `assembleRelease`/`bundleRelease` 成功；apksigner v2 校验、16KB zipalign、权限/前台服务类型 `0x2001`、`allowBackup=false`、`usesCleartextTraffic=false`、无 debuggable/testOnly、ABI 仅 arm64-v8a/armeabi-v7a、dex 无 `DebugExportEntryPoint`、R8 mapping 347,518 行归档。
4. **#129 工程收敛**：前台服务规范、`PARTIAL_WAKE_LOCK`（10min 超时、3min 续期、仅编码期、幂等、全终态释放）、10s 心跳/180s 双条件+心跳 gap 卡死检测、结构化诊断持久化、`Failed(Timeout)` 可重试且不发布半成品、OEM 提示与文案、5 分钟熄屏冻结恢复实测 PASS。
5. **异常恢复**：Phase105 主导出强杀恢复 PASS、AI 批量强杀恢复 PASS（已成功片段不重复导出）、`restore()` 幂等、Pending MediaStore 记录清理、临时文件清理；文件系统异常等价注入测试 PASS。
6. **长视频与媒体**：30s/3m/10m/30m 前台、10m 1080p60 前台 PASS；全部关键输出 ffmpeg 全解码 OK、PTS 单调无重复、帧数精确、长视频尾部无漂移（轨长差 ≤4ms）、0 黑帧、原声参考音对齐、多片段顺序/分别/边界验证 PASS。
7. **自动化质量门禁**：Debug 全量单元测试、`assembleDebug`、`assembleDebugAndroidTest`、`lintDebug`、`lintRelease`；真机定向设备测试（19 项组合 + Gate 11 + 恢复 2 + Phase105 2 阶段 + AI 恢复 2 阶段 + Ue07 3 + 长视频 profiles 6 + 冻结恢复 1）。详细统计见 [test-results.md](test-results.md)。

## 4. 未达标/需决策项

1. **#116 正式签名资料**：需要发布负责人提供正式 keystore、storePassword、keyAlias、keyPassword、历史正式证书 SHA-256（或首次发布登记新指纹）、正式 versionCode/versionName。
2. **#129 系统策略限制**：HarmonyOS 熄屏/后台无可见 Activity 时系统冻结进程并回收 WakeLock。产品需接受“保持前台完成 + 失败后安全重试”的收敛方案，或在合规前提下由用户手动将应用加入系统后台允许列表（应用只提示，不修改系统设置）。
3. **正式流水线实跑**：GitHub 受保护环境与 Secrets 尚未配置/触发；需人工授权后运行一次验证。
4. **Release 专项手工项**：剪映导入、系统分享、系统播放器首播、真实 AI 历史任务（默认关闭）、模板创建恢复、低存储/权限撤销在 Release 包上的复验（Debug/历史证据已有；本轮 Release 冒烟覆盖启动/导入/合成导出/通知/相册/项目）。
5. **其他厂商真机**：仅华为真机；其余厂商为代码级提示与单测覆盖。

## 5. 转为 GO 的条件（正式密钥到位后）

1. 按 [signing-guide.md](signing-guide.md) 配置正式 keystore（本地或 GitHub 受保护 Environment Secrets）。
2. 执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease`。
3. 使用正式签名执行 `./gradlew :app:assembleRelease :app:bundleRelease -PmukeVersionCode=<N> -PmukeVersionName=<V>`，运行 `verify_release_artifacts.sh`，登记正式证书 SHA-256 与 APK/AAB SHA-256。
4. 用历史正式包（如有）在独立测试设备验证 `adb install -r` 覆盖升级、签名兼容与项目/素材/作品数据保留；执行 Release 专项手工检查清单。
5. 人工审批运行 `android-release.yml` 并归档产物、mapping、测试/Lint 报告与摘要；人工复核后再决定商店/GitHub Release 发布（本流程不自动发布）。

## 6. 残余风险清单

| 风险 | 等级 | 缓解/说明 |
|---|---|---|
| 正式签名缺失导致无法发布 | 阻塞 | #116，需正式密钥 |
| HarmonyOS 熄屏/后台冻结 | 中（已接受收敛方案） | 前台稳定 + 180s 超时安全重试 + OEM 提示；不能根治 |
| 长时冻结选择重新导出而非断点续传 | 低 | 明确不伪造断点续传；原项目/素材完整 |
| 其他厂商后台策略差异 | 低-中 | OEM 列表提示 + 统一卡死超时兜底；未真机覆盖 |
| 真实 ENOSPC/MediaStore insert 直接注入缺失 | 低 | 等价注入/校验失败不发布覆盖；发布前可补实验室注入 |
| Release 手工项未全量复验 | 低（需补验） | 正式密钥到位后按清单复验 |
| 长视频 Finalizing 校验误判卡死 | 已修复 | 容器扫描/FFmpeg 解码进展回传检测器；真卡住仍会超时失败（JVM+设备断言） |
| 测试环境挂起（ExportCoordinatorEngineTest） | 已复核关闭 | 6 用例组合复测两次 `OK (6 tests)` 干净退出 |
