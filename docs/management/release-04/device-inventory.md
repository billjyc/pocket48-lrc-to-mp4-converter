# RELEASE-04 设备盘点

- 盘点日期：2026-12-22
- 命令：`adb devices -l`、`adb shell getprop`、`wm size/density`、`settings get`、`dumpsys battery/thermalservice`、`media_codecs*.xml`

## 1. 已连接设备

| 项 | 值 |
| --- | --- |
| 序列号（脱敏） | `Q879****TS9P`（已连接 USB） |
| 厂商 / 型号 | OPPO / PGFM10 |
| Android 版本 / API | Android 16 / API 36 |
| 系统 ROM | ColorOS V16.0.0，构建 `PGFM10_16.0.5.701(CN01)` |
| CPU ABI | arm64-v8a（MediaTek 平台） |
| 运行内存 | 11,644,592 kB（约 11.1 GiB） |
| 屏幕 | 实际 1240×2772，density 560dpi，约 354dp 宽 |
| 默认字体缩放 | 0.9 |
| 可用存储（开始） | `/data` 剩余约 140 GiB（总 220G，已用 79G） |
| 视频编码器 | `c2.mtk.avc.encoder`（Alias `OMX.MTK.VIDEO.ENCODER.AVC`）、`c2.mtk.hevc.encoder`、`c2.android.avc.encoder` |
| 当前测试应用版本 | `com.pockt48.lrc_to_cc_video.debug` versionName 1.0 / versionCode 1 / minSdk 28 / targetSdk 37 |
| 覆盖安装前状态 | `firstInstallTime=2026-12-21 15:50:57`，`lastUpdateTime=2026-12-21 17:49:29` |
| 覆盖安装后状态 | `firstInstallTime=2026-12-21 15:50:57`（保持），`lastUpdateTime=2026-12-22 17:42:44` |
| 测试前系统设置 | `stay_on_while_plugged_in=15`、`screen_off_timeout=1800000`、`accelerometer_rotation=1`、`user_rotation=0`、`font_scale=0.9` |
| 第三方应用 | 已安装剪映 `com.lemon.lv`；未修改其数据 |
| 其他已安装变体 | `com.pockt48.lrc_to_cc_video`、`com.pockt48.lrc_to_cc_video.aiint` 未卸载、未清数据 |

设备信息证据：[oppo-pgfm10-info.txt](evidence/devices/oppo-pgfm10-info.txt)。

## 2. 可用模拟器

| AVD | API | 镜像 | 状态 |
| --- | --- | --- | --- |
| `ue04` | 31 | `android-31/google_apis/arm64-v8a` | 可用（本轮未作为主要验收设备；不作为 Pixel API 36 证据） |
| — | 28 | `android-28/google_apis_playstore/arm64-v8a` | 系统镜像存在，未创建/启动 AVD（**NOT TESTED**） |
| — | 36 | 无镜像 | **BLOCKED**（本机无 API 36 镜像） |

## 3. 安装方式与 OPPO 绕过

安装使用项目脚本 `tools/oppo-install-bypass.sh install <apks>`：临时禁用 `com.oplus.appdetail` 并设置 `oplus_customize_apk_prescan_switch=0`，`adb install -r -t` 成功后恢复原状态。本轮安装均返回 `Success`，安装后核验 `com.oplus.appdetail` enabled、`oplus_customize_apk_prescan_switch=1`。

## 4. 未覆盖设备矩阵

| 设备 | 状态 | 说明 |
| --- | --- | --- |
| HUAWEI NOH-AN00（HarmonyOS / API 31） | NOT TESTED（本轮） | 未连接；历史 D3-04/UE/RELEASE-02 证据保留，不冒充本轮结果 |
| iQOO Neo 10（OriginOS） | NOT TESTED | 未连接；需后续补测编码性能与长视频 |
| Pixel API 36 模拟器 | BLOCKED | 无 API 36 镜像 |
| Android API 35 / 33 / 29 / 28 | NOT TESTED | 无对应设备/模拟器；平台行为以 Manifest、Lint 与代码审计核对，未把推断记为 PASS |
