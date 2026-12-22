# 正式 Release 签名指南（#116）

## 1. 当前签名配置状态（仅审计存在性，不读取/不打印密码）

| 项 | 当前状态 |
|---|---|
| 正式 `applicationId` | `com.pockt48.lrc_to_cc_video`（未修改） |
| 默认 `versionCode` | `1`（支持 `-PmukeVersionCode=<正整数>` 覆盖） |
| 默认 `versionName` | `1.0`（支持 `-PmukeVersionName=<x.y[.z][-suffix]>` 覆盖） |
| `minSdk` / `targetSdk` / `compileSdk` | 28 / 37 / 37 |
| Debug `applicationIdSuffix` | `.debug`；`aiInt` 为 `.aiint`（与正式包隔离共存） |
| Release `signingConfig` | 仅在完整签名资料存在时创建并绑定；当前仓库**未配置** |
| 仓库根目录 `keystore.properties` | 不存在（被 `.gitignore` 忽略） |
| 仓库/父目录 `*.jks` / `*.keystore` | 未发现正式 keystore 文件 |
| 环境变量 `MUKE_RELEASE_*` | 本地当前未设置 |
| GitHub Environment/Secrets | 仓库内仅提供受保护工作流；无法从本地审计远程 Secrets 是否已配置 |
| Debug 签名回退 | **无**：未配置正式签名时不会用 Debug 签名冒充正式构建 |
| 历史发布签名兼容性 | 仓库未包含历史正式发布签名证书/APK；无法在本轮确认与历史正式签名指纹一致 |

## 2. 安全签名机制

`app/build.gradle.kts` 支持且仅支持以下两种来源（不落库、不写死密码）：

1. **本地安全配置**：仓库根目录未入库的 `keystore.properties`（模板见 [keystore.properties.example](../../../../keystore.properties.example)）。
2. **环境变量 / CI Secret 注入**：
   - `MUKE_RELEASE_STORE_FILE`
   - `MUKE_RELEASE_STORE_PASSWORD`
   - `MUKE_RELEASE_KEY_ALIAS`
   - `MUKE_RELEASE_KEY_PASSWORD`

所有安全约束：

- 四个值必须同时提供；仅配置部分会立即失败并明确指出不完整。
- keystore 文件不存在或不可读会立即失败。
- 请求 `assembleRelease` / `bundleRelease` / `packageRelease*` / `signReleaseBundle` / `installRelease` / `build` 等正式打包任务但未配置完整签名时，**配置阶段明确失败**，不会产出未签名包或使用 Debug 签名回退。
- Debug / `aiInt` / `testDebugUnitTest` / `lintDebug` / `lintRelease` 不依赖正式签名。
- 仓库 `.gitignore` 已忽略 `keystore.properties`、`*.jks`、`*.keystore`；任何密码/私钥不得提交、不得打印到日志。
- 不修改正式 `applicationId`、不生成/替换正式发布密钥；如已有历史正式版本，必须先核对历史发布证书 SHA-256 与原 keystore 指纹一致。

## 3. 当前缺失资料（#116 阻塞项）

正式 RC 前必须由发布负责人提供并安全配置：

1. 正式 keystore 文件（JKS/PKCS12），本地路径或 CI `MUKE_RELEASE_KEYSTORE_BASE64`。
2. `storePassword`。
3. `keyAlias`。
4. `keyPassword`。
5. 历史正式发布证书 SHA-256 指纹（用于确认覆盖升级兼容；若为首次发布需明确记录新指纹并受控保管）。
6. 首次/后续正式 `versionCode` 规划（必须单调递增；本仓库默认 1 仅用于初始占位）。

在获得上述资料前，**不得签发正式 Release Candidate，也不得将临时测试签名包作为正式发布包**。

## 4. CI/CD 安全注入

已新增仅人工触发的受保护工作流 [.github/workflows/android-release.yml](../../../../.github/workflows/android-release.yml)：

- 触发方式仅 `workflow_dispatch`，不在 PR/push 上运行，PR 永远无法获取正式签名密钥。
- 使用 `environment: release-signing`；发布前需在仓库 Settings → Environments 配置 Required reviewers，实现人工授权门禁。
- 所需 Secrets：`MUKE_RELEASE_KEYSTORE_BASE64`、`MUKE_RELEASE_STORE_PASSWORD`、`MUKE_RELEASE_KEY_ALIAS`、`MUKE_RELEASE_KEY_PASSWORD`。
- 工作流在 runner 临时目录解码 keystore，chmod 600，构建后不上传 keystore、不打印任何 Secret；仅归档 APK/AAB/mapping/校验摘要/测试与 Lint 报告。
- 不自动上传应用商店、不自动创建 GitHub Release；发布动作必须由人工另行执行。
- 输入 `version_code` / `version_name` 做格式校验；`ai_production_enabled` 默认 `false`。
- 失败时写入失败摘要，提示优先检查 Secrets/版本号/测试 Lint/产物校验。

## 5. 临时测试密钥验证（非正式发布）

本轮在 `/tmp` 生成了**仅用于隔离构建流程验证**的临时自签名密钥（从未提交、从未作为正式发布身份）：

- 早期临时密钥 `CN=Muke Release02 Temporary Test Only`（SHA-256 `d439c577dca5c78bb05d77db5fcee05f5a06aa9beb03f0c1542897d2f51ffb3d`）：用于 v1/v2 构建、运行冒烟与覆盖升级验证；
- 最终源码临时密钥 `CN=Muke Release02 Temporary Test Only Final`（SHA-256 `09bf50dc00d740c353723054495e6c20f77c88bd3401646451ba3a61189becf2`）：用于最终源码 v4 APK/AAB 构建与 SDK 工具校验。

验证结果见 [build-verification.md](build-verification.md)。正式签名到位后必须以正式 keystore 重新构建、验证指纹并重新签发 RC；任何临时密钥产物不得作为正式发布包。

## 6. 操作命令

本地配置：

```sh
cp keystore.properties.example keystore.properties
# 编辑 keystore.properties 填入真实路径与密码，确保文件未被 Git 跟踪
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:lintDebug
./gradlew :app:assembleRelease :app:bundleRelease \
  -PmukeVersionCode=<新versionCode> -PmukeVersionName=<新versionName>
```

环境变量：

```sh
export MUKE_RELEASE_STORE_FILE=/secure/path/release.keystore
export MUKE_RELEASE_STORE_PASSWORD='***'
export MUKE_RELEASE_KEY_ALIAS='***'
export MUKE_RELEASE_KEY_PASSWORD='***'
./gradlew :app:assembleRelease :app:bundleRelease \
  -PmukeVersionCode=<新versionCode> -PmukeVersionName=<新versionName>
```

构建后必须按 [release-checklist.md](release-checklist.md) 执行 `apksigner`、`zipalign`、`aapt2`、SHA-256 与真机安装/覆盖升级验证。
