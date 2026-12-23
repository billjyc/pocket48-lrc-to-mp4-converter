---
name: muke-vivo-install-automation
description: 检测到 vivo/iQOO（Funtouch/OriginOS）测试机时自动点击「继续安装」等安装确认页并完成 adb 安装，避免安全守护拦截阻塞真机测试。用于准备通过 adb 安装 APK、运行 connectedDebugAndroidTest 或处理 vivo 安装拦截页时。
---

# MuKe Vivo Install Automation

## 目标
在 vivo/iQOO 测试机上自动完成 APK 安装时的确认页点击，避免 `com.android.packageinstaller` 的「安全守护提示您 / 外部来源应用」拦截页阻塞 `adb install`、重装 debug / androidTest APK 与仪器化测试；只做前台窗口轮询与语义树按钮点击，不修改系统组件、APK、签名、应用数据或生产配置。

## 适用触发条件
**检测到 vivo/iQOO 测试机并准备安装 APK 或运行真机测试时，立即自动执行本 Skill 的安装与确认点击流程，无需等待用户要求或手动点击。**

- 目标设备是 vivo / iQOO（Funtouch / OriginOS），且准备执行：
  - `adb install` / `adb install -r -t`
  - `./gradlew :app:connectedDebugAndroidTest`
  - 真机安装、重装 debug / androidTest APK
- 遇到 `com.android.packageinstaller/.PackageInterceptActivity`、`安全守护提示您`、`外部来源应用` 等 vivo 安装拦截界面。
- 其他品牌或非测试设备不得启用本流程（脚本会自动跳过点击）。

## 第一步：识别设备
先明确目标设备序列号；多设备必须设置 `ANDROID_SERIAL`，不要随机选择设备。

```bash
adb devices -l
export ANDROID_SERIAL=<目标设备序列号>
adb shell getprop ro.product.brand
adb shell getprop ro.product.manufacturer
adb shell getprop ro.product.model
adb shell getprop ro.vivo.os.name
adb shell getprop ro.vivo.os.version
adb shell pm list packages | grep -E "com.android.packageinstaller|com.vivo.safecenter"
```

满足以下任一条件即按 vivo/iQOO 流程处理：
- 品牌/厂商为 vivo 或 iQOO；
- `ro.vivo.os.name` / `ro.vivo.os.version` / `ro.vivo.product.model` 非空；
- 安装时前台出现 `com.android.packageinstaller/.PackageInterceptActivity`。

## 第二步：自动执行安装
优先复用项目脚本 `tools/vivo-install-automation.sh`：

```bash
ANDROID_SERIAL=<序列号> bash tools/vivo-install-automation.sh status
ANDROID_SERIAL=<序列号> bash tools/vivo-install-automation.sh install \
  app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

脚本行为（已在 iQOO Neo 10 / V2463A / Android 17 / Funtouch 17.0 实测）：
- 识别 vivo/iQOO 后启动 `adb install -r -t`，轮询 `dumpsys window | grep mCurrentFocus`；
- 前台出现 `PackageInterceptActivity` 等安装页时，`uiautomator dump` 解析语义树，按优先级点击可点击按钮：
  `继续安装` → `仍然安装` → `仍要安装` → `安装` → `确认安装` → `完成` → `确定` → `知道了` → `同意了` → `允许` → `下一步`；
- vivo 拦截页实际只有一个主按钮「继续安装」（页面位于底部，1080×2376 屏幕约 (540, 2223)）；点击后安装立即继续；
- 安装进程结束后校验输出包含 `Success`；失败、超时（默认 120s，可用 `--timeout <秒>`）或遇到锁屏密码页时返回非 0 并打印原因；
- 非 vivo 设备只做普通 `adb install`，不点击任何 UI。

脚本只处理已通过 `ANDROID_SERIAL` 选定的单台设备；不要在其他已连接设备上执行点击。

## 第二步补充：运行仪器化测试的前台要求与 fast_freezer 规避（vivo 实测）
vivo/iQOO 有两类会影响仪器化测试的行为，需分别处理：

0. **Gradle `connectedDebugAndroidTest` 已自动处理（推荐）**
   在 vivo 设备上直接执行 `./gradlew :app:connectedDebugAndroidTest ...` 已无需手工介入：
   - 构建脚本注册 `startVivoInstallWatch` / `stopVivoInstallWatch`，在测试期间后台调用
     `tools/vivo-install-automation.sh watch`，自动点击 UTP 重装 APK 时的安装确认页；
   - `testInstrumentationRunnerArguments["listener"]` 注入
     `com.pockt48.lrc_to_cc_video.testing.VivoForegroundBootstrapListener`，在每个 Compose /
     ActivityScenario 用例开始前以 shell 身份拉起 MainActivity 建立应用任务栈；
     非 vivo 设备与纯 headless 用例自动跳过，避免误触导出前台门禁。

1. **后台启动 Activity 限制（UI / Compose 用例）**
   手动直接执行 `am instrument` 时，Compose 测试自带的 Activity 无法弹出，测试日志停在 `run started` 后进程被冻结。方式一：附加 `-e listener com.pockt48.lrc_to_cc_video.testing.VivoForegroundBootstrapListener`；方式二（手工）：运行 UI 测试前先短暂拉起 MainActivity 再执行 instrument：

```bash
export ANDROID_SERIAL=<序列号>
adb shell input keyevent KEYCODE_WAKEUP
adb shell am start -W -n com.pockt48.lrc_to_cc_video.debug/com.pockt48.lrc_to_cc_video.MainActivity
sleep 2
adb shell am instrument -w -e class <测试类> \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

2. **fast_freezer 冻结后台无界面进程（导出 / 下载 / HLS 等 headless 用例，Issue #173）**
   `am instrument` 启动时会重启被测进程（事件 `am_kill ... due to start instr`），提前拉起的 MainActivity 不会保持前台；
   无可见 Activity 的 headless 用例连续运行约 5–11 秒后，系统会执行 `am_app_frozen ... from fast_freezer`，
   进程内全部线程停在 `do_freezer_trap`，表现为用例中途停滞、无失败断言（`ExportCoordinator` 停在 `Initializing` 等阶段）。
   **在仪器化运行期间手动拉起 MainActivity 又会让导出用例接入前台门禁，产生 `导出需要保持幕刻在前台` 或等待进度界面而超时。**

   解决方式：用 `tools/vivo-device-test.sh` 把用例按方法拆到独立 instrumentation 进程，每个方法都在冻结窗口内完成：

```bash
# 查看设备 / 列出类内 @Test 方法
bash tools/vivo-device-test.sh status
bash tools/vivo-device-test.sh list Ue07ProjectExportDeviceTest
# 按方法隔离运行（类内方法自动解析；每个方法新进程，默认 120s 超时）
bash tools/vivo-device-test.sh run --timeout 60 Ue07ProjectExportDeviceTest
# 已验证：Ue07ProjectExportDeviceTest 7/7 通过（39s）；RealHlsMediaDeviceTest 13/13 通过
```

- 已在 iQOO Neo 10（V2463A / Android 17 / Funtouch 17.0）验证：UI 用例先 `am start` 后正常执行；导出/下载类多方法批次被 fast_freezer 冻结，按方法隔离后全部通过。
- 依赖同进程跨方法状态或需要人工强杀的两阶段用例（如 `RealHlsProcessDeathDeviceTest`）不要按方法拆，按原方式独立批次运行。
- 若测试进程卡住，先 `adb shell am force-stop com.pockt48.lrc_to_cc_video.debug` 与 `.debug.test` 再重试。

## 第三步：仍需确认的安装页（脚本未覆盖时的手工兜底）
1. 轮询前台窗口：
```bash
adb shell dumpsys window | grep mCurrentFocus
```
2. 若仍是 `packageinstaller` / `com.vivo.safecenter` 相关界面，导出语义树定位按钮：
```bash
adb shell uiautomator dump /sdcard/window.xml
adb shell cat /sdcard/window.xml
```
3. 只点击确认类按钮（「继续安装」「仍然安装」「安装」「完成」「确定」）。不要点击顶部「权限」「搜索」「下载」「设置」等非安装流程入口，也不要点击分享/推广区域。
4. 若语义树里找不到按钮，可截图后按页面底部居中位置 `adb shell input tap <x> <y>` 点击，但必须先确认前台是安装拦截页，再点击一次并重新 dump 验证。
5. 若出现锁屏密码（`ConfirmLockPassword`、`ConfirmLockPattern` 或系统 Keyguard），立即停止并报告阻塞，由设备持有人解锁，不要尝试猜测或输入密码。

## 第四步：签名冲突与数据备份（vivo 测试机常见）
vivo 测试机上可能装有早期其他构建签名的同名包。`adb install -r` 会返回
`INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package <pkg> signatures do not match newer version`。
不要静默忽略或覆盖数据：
1. 若需要保留该机历史测试数据（如 DataStore、旧项目），先备份（仅 debuggable 包可用 `run-as`）：
```bash
adb exec-out run-as com.pockt48.lrc_to_cc_video.debug cat \
  files/datastore/workspace_preferences.preferences_pb > workspace_preferences.before.pb
shasum -a 256 workspace_preferences.before.pb
```
2. 再卸载冲突包并安装本构建：
```bash
adb uninstall com.pockt48.lrc_to_cc_video.debug
adb uninstall com.pockt48.lrc_to_cc_video.debug.test
bash tools/vivo-install-automation.sh install <debug.apk> <androidTest.apk>
```
3. 安装后如需旧数据兼容验证，再把同一数据文件回放到新包并校验 SHA-256 一致。

## 第五步：核验
```bash
adb shell dumpsys package com.pockt48.lrc_to_cc_video.debug | grep -E "versionName|lastUpdateTime|signatures"
```
- 安装日志必须显示 `Success`；仪器化测试按实际结果报告。
- 不把安装页停留、等待超时或安装失败当作测试通过。

## 安全与边界
- 仅用于专用测试设备；普通个人设备不要执行。
- 不修改 `applicationId`、签名配置、APK 内容、系统组件（不 disable 任何 package）或项目生产代码。
- 不输入、猜测或修改设备锁屏密码；遇到锁屏验证立即停止并报告。
- 不得为了安装成功跳过 JVM 测试、Lint、构建或弱化断言。
- 大批量/破坏性操作前先确认目标序列号，避免误操作其他已连接设备。
