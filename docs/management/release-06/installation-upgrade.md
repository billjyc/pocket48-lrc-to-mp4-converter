# RELEASE-06 专项 F：正式安装与覆盖升级

- 日期：2026-12-22
- 结论：**临时测试签名 Release APK 在 API31 模拟器全新安装与同签名 v1→v2 覆盖升级机制 PASS**；**正式签名首次安装/升级 BLOCKED（#116，无正式签名产物）**；**历史正式版本升级不适用**（仓库 0 Tags / 0 Releases，无历史正式 APK/证书）；**OPPO 真机未安装 Release（已有旧包，按安全规则未覆盖/未卸载/未清数据）**。

## 1. 设备与安全隔离

| 项 | 值 |
| --- | --- |
| 使用设备 | AVD `ue04`（Android 12 / API 31 / arm64-v8a / 1080×2220 @420dpi / 4KB 页） |
| 安装前状态 | 模拟器仅安装 `com.pockt48.lrc_to_cc_video.debug` / `.debug.test`，**无** `com.pockt48.lrc_to_cc_video` 正式包 → 全新安装不覆盖任何已有数据 |
| OPPO PGFM10 | 已有 `com.pockt48.lrc_to_cc_video`（旧 `DEBUGGABLE` 构建，versionCode=1/1.0，firstInstallTime 2026-12-11）→ 未安装/未卸载/未清数据；避免违反"不覆盖具有用户实际数据的正式安装" |
| 签名 | 临时测试签名 `CN=R06 Temporary Test Signing, O=Not For Release`（SHA-256 `4508c763...66061d`），**非正式** |
| 测试数据 | 受控合成视频 `r06_source.mp4`（6s 720p30 H.264+AAC）与合成作品；无用户隐私素材 |

## 2. 全新安装（临时测试签名 Release APK，v1: code 1 / 1.0）

| 项 | 结果 |
| --- | --- |
| `adb install -r /tmp/release06/artifacts/app-release.apk` | **Success** |
| 包信息 | versionCode=1、versionName=1.0、`flags=[HAS_CODE ALLOW_CLEAR_USER_DATA]`（**无 DEBUGGABLE**）；firstInstallTime=2026-12-22 19:46:51 |
| 首次启动/冷启动 | `am start -W`：Status ok、COLD、TotalTime **1293ms**；首页、创建按钮、AI 停用状态、底部导航正常（截图 `evidence/emulator/01-home.png`） |
| 权限 | API31 无 `POST_NOTIFICATIONS` 运行时权限要求（Android 13+ 才需要）；导出保存到 `Movies/直播弹幕` 成功（无存储权限弹窗，符合 scoped storage/MediaStore）；API36 权限弹窗未在 Release 构建验证（NOT TESTED） |
| AAB 生成 APK 安装 | **NOT TESTED**（bundletool 离线不可用；AAB 仅经 Gradle 构建与 `jarsigner` 验证） |

## 3. 覆盖升级机制（临时测试签名，非真实历史发行版）

| 项 | 结果 |
| --- | --- |
| v1 数据准备 | 在 v1 中通过 UI：导入本地视频创建项目 `r06_source.mp4`、修改样式预设、导出 6s 1080p30 原声合成作品、产生作品库条目与任务中心记录、切换深色模式 |
| v2 构建 | 同临时测试密钥、`-PmukeVersionCode=2 -PmukeVersionName=1.0.1`，`BUILD SUCCESSFUL in 4m 2s`（仅升级机制用，**不是真实历史发布版**） |
| `adb install -r app-release-v2.apk`（v1→v2） | **Success** |
| versionCode / versionName | 2 / 1.0.1 |
| firstInstallTime | **2026-12-22 19:46:51（保持不变）**；lastUpdateTime=2026-12-22 19:54:02 |
| 首次启动/重复启动 | v2 冷启动 Status ok / COLD / TotalTime 1539ms；多次启动正常 |
| 升级后数据 | 最近项目 `r06_source.mp4` 保留；作品库 `幕刻作品 00:00:06.016 · 1920×1080 · 7.12 MB` 保留；任务中心记录保留；无重复创建项目/作品/任务 |
| 未重复支付/分析 | Release AI 默认关闭；无 AI 任务/网络请求；无重复导出作品（作品库仍为同一作品） |
| 降级 | 不指定 `-d`：`adb install -r v1.apk` → **Failure [INSTALL_FAILED_VERSION_DOWNGRADE]**；`-d` 可强制降级成功（adb 特权路径，非用户正常路径，且数据兼容性不保证） |

## 4. 正式签名升级边界（#116）

- 历史正式版本：仓库 0 Tags、0 Releases、无历史正式 APK/证书指纹 → **历史正式 Release 覆盖升级不适用（无历史版本可升级）**，待首次正式发布后建立基线。
- 正式签名兼容性/首次正式安装/正式签名下 R8 运行时：**BLOCKED**；临时测试签名结果仅验证机制，不替代正式签名 RC 验收。
- 深度数据迁移（项目/弹幕/模板/片段/视频引用/AI 绑定与本地结果等）本轮未在 Release 安装路径重新构造旧版本数据；由 RELEASE-04 的 OPPO 真机 36 项 Android 运行时持久化/迁移测试与 RELEASE-05 设备端真实 AI 链路证据覆盖（Debug 构建 + 同一套持久化代码），详见 `remaining-issues.md`。
- 未出现：升级后项目丢失、重复创建、作品重复生成、AI 自动提交（Release AI 关闭；以 v1 项目/作品/任务数量观测为准）。
