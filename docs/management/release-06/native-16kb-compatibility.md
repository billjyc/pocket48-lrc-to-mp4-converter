# RELEASE-06 专项 D：原生库与 16KB 页面兼容性

- 日期：2026-12-22
- 对象：临时测试签名 Release APK/AAB（`/tmp/release06/artifacts/`）
- 结论：**ZIP 对齐 PASS；ELF LOAD 段 16KB 对齐 PASS（APK 与 AAB 全部 22 个 .so）；16KB 页面设备实际运行 NOT TESTED；AAB→设备 APK 安装 NOT TESTED（bundletool 离线不可用）**。不将前两项等同于完整 16KB 设备兼容。

## 1. ABI 与原生库清单

| 项 | 结果 |
| --- | --- |
| Release ABI | `arm64-v8a`、`armeabi-v7a`（badging `native-code`；APK/AAB `lib` 目录一致；无 x86/x86_64） |
| `.so` 数量 | APK 22 个（arm64-v8a 11 + armeabi-v7a 11）；AAB 22 个 |
| 库组成 | FFmpegKit：`libavcodec.so`/`libavcodec_neon.so`、`libavdevice*`、`libavfilter*`、`libavformat*`、`libavutil*`、`libswresample*`、`libswscale*`、`libffmpegkit*.so`；AndroidX：`libandroidx.graphics.path.so`；DataStore：`libdatastore_shared_counter.so` |
| 第三方版本 | `io.github.jamaismagic.ffmpeg:ffmpeg-kit-lts-min-16kb:6.1.4`（社区 16KB 构建，FFmpeg n6.1.4 / NDK r27d） |

## 2. 对齐检查结果

| 检查 | 方法 | 结果 |
| --- | --- | --- |
| APK ZIP 16KB 对齐 | `build-tools/37.0.0/zipalign -c -P 16 -v 4 app-release.apk` | **exit 0 / Verification successful**（全包对齐） |
| APK `.so` ZIP 存储与偏移 | 解析 ZIP local header：`compress_type` 必须为 0（STORED）、数据偏移 % 16384 == 0 | **22/22 通过**（issues=0） |
| APK ELF LOAD 段对齐 | 解析 ELF32/ELF64 program headers，所有 `PT_LOAD` 的 `p_align` 应为 ≥16384 的 2 的幂 | **22/22 通过**：arm64-v8a 11 个、armeabi-v7a 11 个均 `p_align=16384`（issues=0） |
| AAB ELF LOAD 段对齐 | 解压 `base/lib/**/*.so` 同样解析 | **22/22 通过**（issues=0） |
| AAB ZIP 对齐 | bundletool 校验不可用；未单独做 AAB ZIP 偏移判定 | NOT TESTED（工具缺失） |
| Android 官方 `readelf`/`apkanalyzer` 检查 | 本机无 `readelf`/`apkanalyzer`（SDK 未安装 cmdline-tools apkanalyzer），使用自写 ELF 解析脚本交叉核对 | 等效检查通过；工具级交叉检查 NOT TESTED |

证据：`evidence/verification/native-16kb.txt`、`zipalign.txt`。

## 3. 实际运行边界

| 项 | 结果 |
| --- | --- |
| API 31 模拟器（4KB 页）运行 | Release 临时签名 APK 安装启动、编辑器、Media3/FFmpeg 媒体导出成功（JNI `libffmpegkit`/`libav*` 加载正常，无 `UnsatisfiedLinkError`） |
| 16KB 页面设备/模拟器（API 35+ Pixel 16KB 镜像等）实际运行 | **NOT TESTED**：本机仅有 API 28/31 系统镜像与 API31 AVD（4KB 页）；无 16KB 镜像/设备 |
| 真实 video 解码/编码在 16KB 环境 | **NOT TESTED**（同上；仅在 API31 完成 H.264/AAC 合成导出） |
| 第三方依赖 16KB 整改 | 未发现需整改项（现有 FFmpegKit 16KB 变体对齐通过）；AndroidX/DataStore 库均对齐通过 |

## 4. 建议补验（需要设备/镜像）

1. 在 Android 15/16 16KB 页面设备或可启动的 16KB 系统镜像上安装正式签名 RC，执行冷启动、FFmpeg 转封装、Media3 编码/导出与全量解码。
2. 在可联网环境安装 bundletool，执行 `bundletool validate`、`build-apks` 并安装生成 APK 验证 AAB 链路。
3. 若后续升级依赖库，重新执行 ZIP 对齐与 ELF `PT_LOAD p_align` 检查。
