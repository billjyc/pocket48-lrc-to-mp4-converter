# 正式发布检查清单（Release Checklist）

> 每次正式发布必须逐项执行并留存脱敏证据。当前状态列为本轮 RELEASE-02 在缺少正式签名资料时的实际状态。

## A. 签名与身份（#116）

- [ ] 正式 keystore 文件、storePassword、keyAlias、keyPassword 已由发布负责人通过受保护渠道提供（本地 `keystore.properties` 或受保护 Environment Secrets）。 **状态：BLOCKED（缺失）**
- [ ] 已核对正式 keystore 证书 SHA-256 与历史正式发布证书一致（首次发布则已登记新指纹）。 **状态：BLOCKED**
- [ ] 确认未使用临时测试密钥、Debug 签名或未签名产物冒充正式包。 **状态：PASS（机制校验；临时构建已明确隔离标注）**
- [ ] `applicationId` 仍为 `com.pockt48.lrc_to_cc_video`，未擅自变更。 **状态：PASS**
- [ ] `versionCode` 大于所有已发布版本，`versionName` 格式正确。 **状态：PASS（参数化校验通过；正式版本号待发布负责人确定）**
- [ ] 正式打包缺少签名资料时明确失败（无 Debug 回退）。 **状态：PASS（实测三种缺失/不完整/路径错误场景均失败）**
- [ ] 仓库及构建产物未包含 `keystore.properties`、`*.jks`/`*.keystore`、密码或密钥日志。 **状态：PASS**

## B. 代码质量门禁

- [ ] `./gradlew :app:testDebugUnitTest` 通过且无删除/弱化测试。 **状态：PASS（132 类 / 992 用例）**
- [ ] `./gradlew :app:lintDebug` 无 errors 且未关闭检测器。 **状态：PASS（0 errors / 143 warnings / 1 hint）**
- [ ] `./gradlew :app:assembleDebug :app:assembleDebugAndroidTest` 通过。 **状态：PASS**
- [ ] `./gradlew :app:lintRelease` 通过。 **状态：PASS（0 errors / 142 warnings / 1 hint）**
- [ ] `./gradlew :app:testReleaseUnitTest`：若工程配置不存在该任务，应在发布记录中说明（不得用其他任务冒充执行）。 **状态：N/A（当前 Gradle 未生成该任务，已记录）**
- [ ] `git diff --check` 通过、代码自检完成。 **状态：PASS（提交前执行）**

## C. Release 正式构建与产物验证

- [ ] 使用**正式签名**执行 `./gradlew :app:assembleRelease :app:bundleRelease -PmukeVersionCode=... -PmukeVersionName=...`。 **状态：BLOCKED（#116）；已用临时测试签名验证流程**
- [ ] `apksigner verify --verbose --print-certs` 通过并记录正式证书 SHA-256。 **状态：BLOCKED（正式）；临时测试签名 v2 PASS**
- [ ] `zipalign -c -P 16 -v 4` 通过（16KB 对齐）。 **状态：PASS（临时测试包）**
- [ ] `aapt2 dump badging` 核对包名/版本/minSdk/targetSdk/权限/ABI。 **状态：PASS（临时测试包）**
- [ ] Manifest 无 `debuggable=true`、`testOnly=true`；`allowBackup=false`、`usesCleartextTraffic=false`。 **状态：PASS**
- [ ] `BuildConfig.DEBUG=false`、`AI_USE_FAKE=false`、`AI_PRODUCTION_ENABLED` 按授权显式设置。 **状态：PASS（默认 false）**
- [ ] APK/AAB 生成 SHA-256 摘要并归档，R8 `mapping.txt` 归档。 **状态：PASS（临时测试包已归档）**
- [ ] 确认 Release 包不包含 Debug 入口、测试账号/服务器默认配置、Fake 默认开启、写死凭据。 **状态：PASS（静态与 dex/BuildConfig 检查）**
- [ ] CI 使用受保护 `android-release.yml` 人工触发并完成审批，未自动发布商店/Release。 **状态：已配置工作流模板；实际 GitHub 运行待有 Secrets 后执行（NOT TESTED）**

## D. 真机安装与升级

- [ ] 全新安装、首次启动、权限申请正常。 **状态：PASS（临时测试签名 Release）**
- [ ] 正式签名或与历史正式版本同签名覆盖安装成功，数据不丢失、不重复创建项目。 **状态：BLOCKED（正式签名）；临时测试签名 v1→v2 覆盖与项目保留已 PASS**
- [ ] 历史作品、素材、模板、AI 历史任务恢复。 **状态：PASS（项目/素材/历史作品数据源）；模板/AI 真实历史 Release NOT TESTED**
- [ ] 缓存清理、低存储空间、素材权限撤销场景。 **状态：Debug 故障注入/恢复测试覆盖；Release 包未重复注入**
- [ ] 多版本连续升级链。 **状态：NOT TESTED（本轮仅 v1→v2）**

## E. 导出稳定性与恢复（#129）

- [ ] 前台服务类型/权限/通知渠道/取消动作与 targetSdk 规范一致。 **状态：PASS（dataSync+mediaProcessing，权限完整，FGS 实测启动/结束释放）**
- [ ] 导出期间 PARTIAL_WAKE_LOCK 仅实际编码时持有、超时+续期、终态/异常/onDestroy 释放。 **状态：PASS（`ExportWakeLockDeviceTest` + 30 分钟导出实测持有/释放）**
- [ ] 长任务无进度检测（≥180s 双条件）、结构化诊断、可重试 Timeout、不发布半成品、不永久处理中。 **状态：PASS（JVM 检测器测试 + 冻结恢复实测）**
- [ ] 厂商后台策略提示与文案与系统版本匹配、不强制关闭省电/不改系统设置。 **状态：PASS（OEM 提示仅在导出页显示，公开 API）**
- [ ] HarmonyOS 熄屏/后台冻结恢复路径（返回前台后可恢复或明确超时重试）。 **状态：PASS；完全熄屏不间断完成长导出为 BLOCKED（系统策略）**
- [ ] 进程强杀/重启后恢复 Interrupted、临时文件清理、可重试、已完成文件不重复发布。 **状态：PASS（Phase105 强杀恢复 + 整机重启恢复 + AI 批量恢复真机通过）**
- [ ] 文件系统异常（空间不足、写入失败、MediaStore 失败、素材失效、重名、多任务）故障注入验证。 **状态：PASS（等价注入/校验失败不发布/恢复清理）；真实满盘与 MediaStore insert 直接注入 NOT TESTED**

## F. 长视频与媒体质量

- [ ] 30s 720p30 基础、3m/10m 1080p30 合成/音频、30m 720p30 前台、30m 1080p30 长视频稳定性、10m 1080p60（设备支持）与多片段分别/合并。 **状态：PASS（前台全部 profile 含 30m720p/30m1080p/10m1080p60 真机通过）；后台/熄屏不间断因 OEM 冻结 BLOCKED，冻结恢复 PASS**
- [ ] 每类关键输出执行 ffprobe 与 `ffmpeg -v error -xerror -f null -` 完整解码。 **状态：PASS（全部关键产物全解码 OK、PTS 单调、帧数精确、尾部漂移 ≤4ms、0 黑帧，见 media-verification.md）**
- [ ] 检查分辨率、编码、轨时长、FPS、帧数、PTS 单调、首尾帧、黑帧/静帧、音频连续性、弹幕偏移/音画同步、合并边界、长视频尾部漂移。 **状态：见 media-verification.md**
- [ ] 不降低既有帧率/容器容差门槛。 **状态：PASS（未修改 VerifiedOutputRegistry/容差策略）**

## G. 发布判定

- [ ] 所有 P0 项无未解决缺陷。 **状态：NO-GO（正式签名缺失；HarmonyOS 熄屏不间断导出受系统策略限制但已有恢复方案）**
- [ ] Release 构建、签名验证、安装/升级、关键导出、长视频稳定性、无已知数据丢失风险全部满足。 **状态：未全部满足**
- [ ] 正式发布人工授权与归档完成。 **状态：NOT TESTED（不得自动发布）**

## 发布操作顺序（正式密钥就绪后）

1. 按 [signing-guide.md](signing-guide.md) 在受保护环境配置本地 `keystore.properties` 或 CI Secrets。
2. 运行 `./gradlew :app:testDebugUnitTest :app:lintDebug :app:lintRelease :app:assembleDebug :app:assembleDebugAndroidTest`。
3. 运行 `./gradlew :app:assembleRelease :app:bundleRelease -PmukeVersionCode=<N> -PmukeVersionName=<V>`。
4. 运行 `docs/management/release-02/scripts/verify_release_artifacts.sh`，核对正式证书指纹、SHA-256、对齐、Manifest、ABI、mapping。
5. 在独立测试设备用历史正式包覆盖安装验证签名兼容与数据保留，再执行 R1/R2/Release 媒体冒烟。
6. 使用受保护 `android-release.yml` 人工审批构建并归档；人工复核后由发布负责人决定是否上传商店/创建 GitHub Release。
