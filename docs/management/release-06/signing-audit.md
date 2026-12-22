# RELEASE-06 正式签名资料盘点与授权边界

- 审计日期：2026-12-22（只读；未读取/打印任何密钥内容或口令）
- 结论：**场景 B 首次发布候选，但尚未获得所有者创建正式密钥的授权 → 正式签名保持 BLOCKED（#116）**。未生成、修改、替换任何正式密钥身份。

## 1. 只读盘点结果

| 项 | 结果 |
| --- | --- |
| 正式 `applicationId` | `com.pockt48.lrc_to_cc_video`（未修改；Debug `.debug`、aiInt `.aiint` 仅非正式变体） |
| 当前 `versionCode` / `versionName` | 默认 `1` / `1.0`；支持 `-PmukeVersionCode=<正整数>`、`-PmukeVersionName=<x.y[.z][-suffix]>` 覆盖（本轮临时构建使用 1/1.0；升级机制测试使用 2/1.0.1） |
| 已发布历史版本 | 仓库 `git tag` = 0；GitHub Releases API = `[]`；无历史发布 APK |
| 历史正式签名证书 SHA-256 | 无记录（仓库/文档/本机未提供） |
| Google Play App Signing | 未启用/未知（无 Play Console 上传记录、无上传证书/应用签名证书信息） |
| 上传密钥与应用签名密钥关系 | 不适用（未接入 Play App Signing） |
| 仓库根目录 `keystore.properties` | 缺失（主工作树与 release-06 工作树均无；已被 `.gitignore` 忽略） |
| 环境变量 `MUKE_RELEASE_*` | 未设置（`env` 检查无输出） |
| 本机/仓库内 `*.jks` / `*.keystore` / `*.p12` | 未发现正式 keystore（仅在 `/tmp/release06-test/` 生成了临时测试密钥用于机制验证，不属于正式签名） |
| 受保护 GitHub Environment `release-signing` | 远端 API `GET /repos/.../environments` 返回 `[]` → 尚未配置受保护 Environment/Required reviewers |
| Release 工作流 Secret 名称 | 工作流使用 `MUKE_RELEASE_KEYSTORE_BASE64`、`MUKE_RELEASE_STORE_PASSWORD`、`MUKE_RELEASE_KEY_ALIAS`、`MUKE_RELEASE_KEY_PASSWORD`；远端仓库 secrets 名称列表不可见/为空（未打印任何值） |
| 本地签名加载方式 | `app/build.gradle.kts` 仅从本地未入库 `keystore.properties` 或 `MUKE_RELEASE_STORE_FILE/STORE_PASSWORD/KEY_ALIAS/KEY_PASSWORD` 读取；四值齐全且 keystore 可读才创建 release signingConfig |
| 正式版本 AI 服务配置 | `AI_USE_FAKE=false`（Release 固定）；`AI_PRODUCTION_ENABLED` 默认 `false`（需 `-PaiProductionEnabled=true` 才开启真实 AI 网络）；`AI_ALLOWED_HOST=""`；本轮 Release 实测首页显示“正式 AI 服务尚未启用，AI 分析入口已停用” |
| 正式签名缺失时行为 | 配置阶段明确失败（`正式 Release 签名资料缺失，已阻止打包`），不会生成未签名包，不会回退 Debug 签名 |
| 现有 OPPO 正式包 | 设备上 `com.pockt48.lrc_to_cc_video`（旧 `DEBUGGABLE` 构建，firstInstallTime 2026-12-11）为历史测试安装；未覆盖、未卸载、未清数据 |

## 2. 场景判定与授权边界

- 无历史正式签名、无历史发布版本 → 属于**场景 B（首次发布）**。
- 场景 B 要求先向项目所有者确认并授权：是否确认首次正式发布、是否授权创建正式签名、密钥保管位置、备份策略、发布渠道、正式 versionCode/versionName。
- 本轮提示词未包含"授权创建正式签名密钥"的明确指令，且任务规则明确禁止"未授权创建正式签名密钥"；因此**不生成正式密钥、不修改签名身份、不将临时测试密钥冒充正式签名**。
- 已完成的替代验证：在 `/tmp` 生成一次性临时自签名密钥（`CN=R06 Temporary Test Signing, O=Not For Release, C=CN`，cert SHA-256 `4508c7638b1a9f5ec2a2732784f7e19805dab4698615ce452e89ecb62066061d`），仅用于验证 Release 构建、签名、R8、安装升级机制与 Release 运行时；**该临时证书不是正式发布身份，所有临时签名产物不得对外发布/不可作为正式 RC**。验证后已删除临时 keystore。

## 3. 需所有者提供/决定（#116 解除条件）

1. 确认首次正式发布并**明确授权创建正式签名密钥**（或提供已受控保管的正式 keystore）。
2. 正式 keystore（JKS/PKCS12）安全注入方式：本地 `keystore.properties`（仓库根目录、未入库）或受保护 GitHub Environment `release-signing` 的上述 4 个 Secrets。
3. 正式证书 SHA-256 记录与离线备份策略（至少两份受控备份、负责人、轮换/丢失应急方案）。
4. 正式发布渠道（直接分发/应用商店；如使用 Google Play App Signing 需说明上传密钥与应用签名密钥关系）。
5. 正式 `versionCode`（正整数且单调递增，建议 > 任何历史分发版本）与 `versionName`（如 `1.0.0`）。
6. 是否开启正式 AI（`aiProductionEnabled` 默认 `false`，需另行业务授权）。
7. 正式工作流执行授权（`workflow_dispatch` + 审批人）。

在获得上述授权与资料前，正式 RC 与正式签名升级验收保持 **BLOCKED**，不关闭 #116。
