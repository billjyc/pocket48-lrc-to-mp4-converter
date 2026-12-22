# RELEASE-06 缺陷与观测登记表

- 日期：2026-12-22
- 说明：本轮未发现生产构建/渲染/持久化/签名门禁逻辑缺陷；发现 2 项发布质量缺陷并在本轮修复，另有 4 项环境/产品设计观测与 1 项 P0 外部阻塞（#116）。

| 编号 | 级别 | 类型 | 问题与证据 | 根因 | 整改/处理 | 回归验证 | 状态 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| D-R06-01 | P2 | 文档与实际行为不一致 | `README.md` 声称正式版本可“粘贴 LRC 直链”及“使用本地 LRC 文件”；源码核对：`ImportLink` 仅接受口袋48分享链接/直播 ID（LRC 直链仅 `BuildConfig.DEBUG` 的 127.0.0.1/localhost 测试入口），Release 无本地 LRC 选择入口；Release 构建 UI 实测创建 Sheet 仅有链接输入/读取链接/导入本地视频。 | RELEASE-04 重写 README 时夸大入口范围。 | 修正 README：正式版本仅描述口袋48分享链接/直播 ID 与“导入本地视频”；注明 Debug 保留 localhost 自动化测试入口；LRC 解析说明限定为读取回放弹幕。 | Release 模拟器 UI 核对创建 Sheet；README diff 审查；未改产品功能。 | **FIXED** |
| D-R06-02 | P2 | 发布工作流安全加固 | `.github/workflows/android-release.yml` 在 runner 临时目录解码正式 keystore 但未显式清理（依赖托管 runner 销毁）；若未来迁移 self-hosted 或任务异常中断存在临时凭据残留风险。 | 工作流缺少 `always()` 清理步骤。 | 新增 `Remove temporary signing material`（`if: always()`，删除 `$RUNNER_TEMP/release.keystore`）。 | YAML 解析校验通过；未触发真实工作流（无正式 Secrets/授权）；不涉及正式密钥。 | **FIXED** |
| OBS-R06-01 | P3 | 门禁顺序观测 | 未配置签名时，非法 versionCode/versionName 的首个失败为“签名资料缺失”而非版本格式错误；配置临时签名后才命中版本校验错误。 | 构建脚本先校验签名资料再解析版本号，顺序合理但会掩盖版本参数错误。 | 保留现有顺序（安全优先），在 `release-build.md` 记录两种场景实测结果。 | 签名齐全时 `-PmukeVersionCode=0` / 非法 versionName 均明确失败。 | 观测（非缺陷） |
| OBS-R06-02 | P3 | 工具环境 | `bundletool validate` 与 AAB 生成设备 APK 安装验证无法执行：Gradle 缓存 jar 非 standalone、离线无法下载 bundletool-all；SDK 未安装 apkanalyzer/readelf。 | 本机离线/工具未预装。 | 使用 `jarsigner -verify` 验证 AAB 签名、自写 ELF 解析脚本核对 16KB 对齐；明确记录 bundletool 验证为 NOT TESTED。 | 见 `artifact-verification.md`/`native-16kb-compatibility.md`。 | NOT TESTED（外部工具） |
| OBS-R06-03 | P2 | 真机约束 | OPPO PGFM10 已存在 `com.pockt48.lrc_to_cc_video` 旧 `DEBUGGABLE` 构建（firstInstallTime 2026-12-11）；安装不同签名的临时测试 Release 包需卸载旧包，违反“不卸载用户已有应用/不清真实数据”约束。 | 测试真机存在历史包且临时测试签名与旧包不同。 | 未覆盖/未卸载 OPPO 旧的 release 包；Release 安装/升级/R8/冒烟在隔离 AVD `ue04`（API31）执行；OPPO 仅保留 Debug 证据与签名审计。 | AVD 全新安装/升级 PASS；OPPO 数据未动。 | 已规避 |
| OBS-R06-04 | P3 | 产品范围确认 | Release 版本无本地 LRC/直链导入用户入口，无法在 Release 构建上直接做 `sample.lrc` 导入与纯弹幕导出；`导出本地视频` 路径可用。 | 产品入口设计（独立 LRC 不再是用户入口）。 | 未擅自新增功能；Release 冒烟/媒体以本地视频合成路径验证，LRC/纯弹幕在 Release 标 NOT TESTED，Debug 历史证据单列。 | 见 `release-smoke-test.md`。 | 观测（产品范围） |
| B-R06-01 | P0 阻塞 | 正式签名资料缺失 | 无 `keystore.properties`/`MUKE_RELEASE_*`/keystore 文件、0 Tags/0 Releases、无历史正式证书指纹、受保护 Environment 未配置、未获所有者创建正式签名授权。 | #116；首次发布场景 B 待所有者确认授权。 | 未生成/替换正式密钥；未修改 applicationId/签名门禁；完成全部临时测试签名与无密钥验证；正式 RC 保持 BLOCKED。 | 见 `signing-audit.md`。 | **BLOCKED** |
