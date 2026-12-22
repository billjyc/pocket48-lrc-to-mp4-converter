# 安装、升级与版本管理报告

> 正式签名资料缺失（#116），因此**正式签名兼容升级无法验证，状态 BLOCKED**。本轮使用隔离的临时测试自签名密钥（非正式身份、非正式 RC）完成安装、启动、数据保留与 versionCode 覆盖升级机制验证；结果不得记为正式发布签名兼容通过。

## 1. 版本与安装身份

| 项 | 值 | 状态 |
|---|---|---|
| 正式 `applicationId` | `com.pockt48.lrc_to_cc_video` | 未修改，稳定 |
| Debug 包 | `com.pockt48.lrc_to_cc_video.debug` | 与正式包/aiInt 隔离共存 |
| aiInt 包 | `com.pockt48.lrc_to_cc_video.aiint` | 隔离 |
| `versionCode` 覆盖 | `-PmukeVersionCode=<正整数>`，非法值配置阶段失败 | 本轮 v1=1 → v2=2 验证 |
| `versionName` 覆盖 | `-PmukeVersionName=<x.y[.z][-suffix]>`，格式非法失败 | 本轮 `1.0-release02-test` → `1.0.1-release02-test` |
| `minSdk` / `targetSdk` | 28 / 37 | 与基线一致 |

## 2. 隔离测试设备操作结果（HUAWEI NOH-AN00 / Android 12 / API 31）

设备本轮安装前只有 Debug/aiInt 测试包，未安装正式包名 Release，因此不存在用户正式应用数据。

| 场景 | 操作 | 结果 | 证据 |
|---|---|---|---|
| 全新安装（临时签名 Release v1） | `adb install -r app-release.apk`（versionCode=1，versionName=1.0-release02-test） | **PASS**：安装成功，冷启动进入首页，无崩溃；`firstInstallTime=2026-12-22 00:39:01` | `screenshots/release-home.png` |
| 首次启动/权限 | 启动后进入首页；首次导出期间弹出通知权限系统对话框，授予后正常 | **PASS**（普通路线不强制登录；未授权通知时导出仍可完成，授权后通知可用） | 权限弹窗截图/日志 |
| 已有项目/素材/模板恢复 | 导入本地视频 `release02_drift_30s.mp4` 创建项目、保存最近项目；模板空状态正常；导出作品保存到相册 | **PASS**：最近项目、项目素材引用、相册导出均可用 | Release 冒烟截图与相册产物 |
| 覆盖升级（临时签名 v1 → v2） | 构建同一临时签名 v2（versionCode=2）；`adb install -r` | **PASS（仅机制验证）**：安装成功；`firstInstallTime=2026-12-22 00:39:01` 保持不变，`lastUpdateTime=2026-12-22 00:43:44`；`versionCode=2`、`versionName=1.0.1-release02-test` | `screenshots/release-upgrade-home.png` |
| 升级后已有项目恢复 | 启动 v2 后查看首页 | **PASS**：最近项目 `release02_drift_30s.mp4` 仍存在（今天 00:39 · 16:9），未重复创建、未清空历史数据；无 `FATAL EXCEPTION` | 同上 |
| 历史作品查看 | 相册目录与作品历史数据源存在升级前导出作品 | **PASS（数据源存在；历史页/分享未重复 UI 走查）**：`/sdcard/Movies/直播弹幕/幕刻_20261222_004106_645_349cf3ba.mp4` 未受影响 | 相册列表 |
| AI 历史任务恢复 | Release 正式 AI 门禁关闭，首页明确显示“正式 AI 服务尚未启用”；Debug `Ai02CacheAndAccountDeviceTest` 负责 AI 历史任务恢复回归 | **PASS（Release 门禁）/ 真实 AI 历史任务 NOT TESTED** | 首页截图；JVM/设备 AI 测试 |
| 素材恢复/模板恢复 | 项目素材路径与最近项目在升级后保留；模板未创建，模板恢复依赖 Debug/历史专项测试 | **PASS（项目与素材）/ 模板创建恢复 NOT TESTED（本轮 Release 未创建模板）** | 升级截图 |
| 多版本连续升级 | 本轮仅验证 v1→v2 一次连续覆盖；最终源码 v4 为不同临时密钥仅静态验证，未覆盖安装 | **PARTIAL / NOT TESTED（多轮）** | — |
| 缓存清理/权限重新授权 | 升级后未清除应用数据；通知权限在升级后仍授予；素材权限撤销恢复由 Debug `RelinkSheetTest`/`VideoAssetStoreTest` 覆盖 | **PASS（数据保留/通知）**；Release 素材撤销未重复 | — |
| 低存储空间场景 | 不填充用户真实存储；失败注入由 `ExportCoordinatorGateTest`/`ExportArtifactVerifierTest`/`B05AcceptanceTest` 历史覆盖，本轮未在 Release 包注入 | **NOT TESTED（Release）** | — |
| 正式签名覆盖升级兼容 | 需要正式历史 APK 与正式 keystore 证书指纹 | **BLOCKED（#116）** | [signing-guide.md](signing-guide.md) |

## 3. 结论与限制

- 版本号参数化、覆盖安装与主要项目数据保留机制在临时签名隔离环境下通过。
- 正式发布前必须在获得正式 keystore 后，使用**真实历史正式签名 APK** 验证 `adb install -r` 覆盖升级与证书指纹一致；本报告的临时测试签名升级**不能替代**正式签名兼容验证。
- Release 真实 AI 历史任务、模板恢复、多轮连续升级、低存储故障注入仍为发布前补充项，见 [remaining-issues.md](remaining-issues.md)。
