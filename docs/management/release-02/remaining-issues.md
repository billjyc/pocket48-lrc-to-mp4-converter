# 剩余问题与发布风险

## 1. 阻塞项（导致 NO-GO）

### ISSUE-01 正式 Release 签名资料缺失（#116）— BLOCKED

- 缺失：正式 keystore 文件、`storePassword`、`keyAlias`、`keyPassword`、历史正式发布证书 SHA-256（用于升级兼容核对）、正式版本号规划。
- 影响：无法生成正式签名 RC APK/AAB，无法完成正式证书指纹验证、正式签名兼容升级验证；临时测试自签名构建（`/tmp/release02-temp.keystore`）仅验证流程，**不是正式 RC，不得发布**。
- 处理：按 [signing-guide.md](signing-guide.md) 通过受保护渠道配置本地 `keystore.properties` 或 GitHub Environment `release-signing` Secrets，然后执行 [release-checklist.md](release-checklist.md) 操作顺序。

### ISSUE-02 HarmonyOS 熄屏/后台连续长导出被系统冻结（#129）— BLOCKED（系统策略）

- 证据：熄屏或无可视前台 Activity 时 `SWAP_Scene EventType:FREEZE`，FGS 仍存活但系统强制释放 PARTIAL_WAKE_LOCK，编码暂停。
- 已缓解：前台长导出稳定；冻结超 180 秒后安全归类可重试 `Timeout`，清理临时文件、不发布半成品；OEM 提示；WakeLock 仅编码期持有并续期。
- 残余：HarmonyOS 上「完全不亮屏、切后台持续 30 分钟导出」无法通过公开 Android API 根治；长时冻结采用安全重新导出而非断点续编码。需要产品或用户接受「保持前台 + 失败后安全重试」的收敛方案。

## 2. 非阻塞但需发布前补验（CONDITIONAL / 正式密钥到位后）

1. **正式签名构建与覆盖升级**：必须用正式 keystore 重新执行 `assembleRelease`/`bundleRelease`、`verify_release_artifacts.sh`、真实历史正式包覆盖安装与数据保留检查；临时测试签名 v1→v2 升级与 v4 最终源码静态构建仅证明机制。
2. **GitHub Actions 受保护流水线实跑**：`.github/workflows/android-release.yml` 仅静态配置与本地等价步骤验证；需配置 `release-signing` Environment Required reviewers 与 Secrets 后执行一次人工触发验证（不自动发布商店/Release）。
3. **Release 包专项手工走查**：最终代码的临时签名 Release 已复跑构建/签名/SDK 工具检查与冒烟；剪映导入、系统分享、系统播放器首播、真实 AI 历史任务（正式门禁默认关闭）、模板创建恢复在 Release 上未逐一复测（Debug/UE100 历史证据存在）。
4. **多版本连续升级**：本轮仅完成 v1→v2 覆盖升级（v4 最终源码仅完成静态构建/SDK 校验，未覆盖安装设备），需在正式密钥后补多轮连续升级与失败回退保护验证。
5. **其他厂商系统与机型**：真机仅 HUAWEI NOH-AN00（HarmonyOS 4.2 / API 31）；OPPO/vivo/小米/荣耀等仅代码级 OEM 提示与单元测试，未逐一真机验证后台策略。
6. **30 分钟 1080p30 / 10 分钟 1080p60 设备能力**：以本轮实测结果为准（见 [long-video-test-report.md](long-video-test-report.md)）；不同编码器性能与温升可能不同。
7. **故障注入直接性**：真实写满存储中途 `ENOSPC` 与 `MediaStore.insert/update` 抛错未直接注入（不填满真实设备存储），采用异常映射/队列/校验等价测试；如具备系统级故障注入实验室可补。
8. **其余恢复路径**：强杀恢复、整机重启恢复、AI 批量强制终止恢复、5 分钟熄屏冻结恢复均已实测 PASS；编码器异常退出/发布阶段中断由 `ExportArtifactVerifierTest`/`ExportCoordinatorGateTest` 的异常注入与失败校验覆盖（未真实拔电/破坏系统）。
9. **通知栏取消按钮人工点击**：服务取消路径已由自动化测试覆盖，本轮未人工点击通知按钮走查。
10. **`testReleaseUnitTest`**：当前 Gradle 工程未生成该任务（仅 `testDebugUnitTest`），按 N/A 记录，未用其他任务冒充执行。
11. **已修复：长视频 Finalizing 校验防误杀**：`ExportArtifactVerifier` 将容器扫描与 FFmpeg 完整解码进展回传给卡死检测器，避免慢速设备/长视频校验超过 180s 被误判卡死；真正失去进展仍会超时失败。
12. **已复核：测试环境挂起**：`ExportCoordinatorEngineTest` 恢复/取消/重复提交 6 用例组合复测两次均 `OK (6 tests)` 干净退出，前期一次挂起为设备环境因素，无需生产代码修改。

## 3. 已确认非阻塞/可接受项

- Release 正式 AI 默认关闭（`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED` 默认 false），首页明确提示“正式 AI 服务尚未启用”；开启真实 AI 需显式发布参数与业务授权。
- 长视频输出体积较大（30m 720p 纯弹幕约 156MB，30m 1080p 见报告），发布说明中建议提示用户预留存储；设备空余 165GB 测试正常。
- 临时测试 keystore 位于 `/tmp`，未入库；仓库 `keystore.properties`、`*.jks`/`*.keystore` 已由 `.gitignore` 忽略；构建日志未打印密码。
