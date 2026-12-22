# RELEASE-04 多机型与系统版本兼容性

- 执行日期：2026-12-22
- 主验收设备：OPPO PGFM10 / Android 16 / API 36 / ColorOS V16.0.0（`PGFM10_16.0.5.701(CN01)`）
- 结论：OPPO 当前主线构建兼容性 **PASS（自动化 246 项真机）**；整体设备矩阵 **FAIL（未完成）**——HUAWEI/iQOO/API 28/29/33/35/API 36 模拟器未测，不冒充通过。

## 1. 设备范围

| 设备 | 系统 | 本轮状态 | 说明 |
| --- | --- | --- | --- |
| OPPO PGFM10 | Android 16 / API 36 / ColorOS V16.0.0 | **PASS** | 本轮 246 项真机仪器化 + 主应用冒烟 + 长视频导出 + ffmpeg 验证 |
| HUAWEI NOH-AN00 | Android 12 / API 31 / HarmonyOS 4.2 | **NOT TESTED** | 未连接；D3-04/UE/RELEASE-02 历史证据单列，不计入本轮 |
| iQOO Neo 10 | OriginOS | **NOT TESTED** | 未连接 |
| Pixel API 36 模拟器 | API 36 | **BLOCKED** | 本机无 API 36 镜像（仅有 API 31 AVD `ue04` 与 API 28 系统镜像） |
| Android API 28/29/33/35 | — | **NOT TESTED** | 无对应设备/已启动模拟器；不把代码/Lint 推断记为 PASS |

详见 [device-inventory.md](device-inventory.md)。

## 2. OPPO 平台专项核对（API 36 / targetSdk 37 / minSdk 28）

| 项 | 结果 | 说明 |
| --- | --- | --- |
| 安装与启动（冷/热启动） | PASS | OPPO 绕过脚本安装 `Success`；冷启动 `Status: ok` / `LaunchState: COLD` / `TotalTime: 487ms`；已在前台热启动 `UNKNOWN(0)` |
| 前台服务类型与权限 | PASS（代码/Manifest + 真机运行） | `ExportService` `foregroundServiceType="dataSync|mediaProcessing"`，`FOREGROUND_SERVICE_MEDIA_PROCESSING`、`FOREGROUND_SERVICE_DATA_SYNC`、`POST_NOTIFICATIONS`、`WAKE_LOCK`；真实导出在 OPPO 前台运行成功；真实系统 FGS 限制注入 NOT TESTED |
| 通知权限 | PASS（测试内自动授权并可运行） | `grantRuntimePermission(POST_NOTIFICATIONS)`；未单独测拒绝后降级 UI |
| 存储/MediaStore/Scoped Storage | PASS（API 36） | 导出发布到 MediaStore `Movies/直播弹幕`（测试校验记录唯一、可读、可删）；Android 9 存储权限路径未在真机测（NOT TESTED） |
| 读取相册视频（SAF/持久 URI） | PASS（自动化） | `VideoAssetPanelTest`、`D3PermissionAccessReviewTest`（真实 `SecurityException`/删除与恢复）；人工系统文件选择器操作 NOT TESTED |
| 系统返回手势 / Edge-to-edge / Insets | PASS（自动化） | `D3OrientationDeviceTest`、主回归 UI 类；真机逐页人工遍历 NOT TESTED |
| 横竖屏/旋转/重建 | PASS | `D3OrientationDeviceTest` 真机旋转重建；`D3LandscapeFixturesReviewTest` 844×390；`D3ReviewFix390DpUiTest` 390dp×字体×深浅色 11 项 |
| 深色/浅色模式 | PASS（Compose 矩阵）；真机系统主题切换人工 NOT TESTED | 390dp 矩阵深浅色全部覆盖 |
| Android 15/16 行为 | 部分验证 | 在 Android 16（API 36）真机运行全部批次通过；未单独验证 Android 15（API 35）设备 |
| 16KB 页面 | 配置/构建验证 | 使用 `ffmpeg-kit-lts-min-16kb`；未在 16KB 设备实测 |
| 原生库 ABI | PASS（配置核对） | Debug 含 arm64-v8a/armeabi-v7a/x86/x86_64；Release `abiFilters` 仅 arm64-v8a/armeabi-v7a；OPPO 为 arm64-v8a |
| 设备 ROM 差异 | 观测并处理 | ColorOS `MediaMetadataRetriever.getFrameAtTime` 返回错误时间帧 → 测试改用随包 FFmpegKit 精确抽帧（DEF-R04-01）；不影响导出、播放与数据 |

## 3. ColorOS / OEM 后台策略观察

- 项目导出策略为仅前台执行：切后台或锁屏时 `MainActivity`/`ExportForegroundSession` 将未完成项安全停止，已发布作品保留，未完成输出清理；OPPO 前台 30m 导出稳定完成（544.293s，Thermal Status 0）。
- 本轮未在 OPPO 上注入后台/熄屏冻结；历史 HarmonyOS 冻结策略与超时收敛由 RELEASE-02/D3-04 证据单列。不通过关闭系统省电策略或修改系统安全配置绕过限制。

## 4. 设备冒烟（OPPO 实际）

- 安装、冷/热启动、创作首页、作品页、任务中心、30m 导出与相册保存/可读/清理均已实际执行（截图见 `evidence/screenshots/01–03`）。
- 导入 `sample.lrc` 的全部 UI 流程由 `ImportScreenTest` 等 Compose 自动化在 OPPO 执行通过；未做人工逐项点按（部分人工 NOT TESTED）。
