---
name: muke-oppo-install-automation
description: 检测到 OPPO/ColorOS 测试机时自动绕过安装验证弹窗并安装 APK，使 adb 安装与真机仪器化测试无需手动点击。用于准备通过 adb 安装 APK、运行 connectedDebugAndroidTest 或处理 OPPO 安装确认页时。
---

# MuKe OPPO Install Automation

## 目标
在 OPPO/ColorOS 测试机上自动完成 APK 安装前置处理，避免 `com.oplus.appdetail` 的「继续安装 → 未验证应用提醒 → 仍然安装 → 锁屏密码」引导和弹窗阻塞测试；安装完成后恢复测试机状态，不修改 APK、签名、应用数据或生产配置。

## 适用触发条件
**检测到 OPPO/ColorOS 测试机并准备安装 APK 或运行真机测试时，立即自动执行本 Skill 的绕过、安装确认与恢复流程，无需等待用户要求或手动点击。**

- 目标设备是 OPPO/ColorOS/一加/realme，且准备执行：
  - `adb install` / `adb install -r -t`
  - `./gradlew :app:connectedDebugAndroidTest`
  - 真机安装、重装 debug / androidTest APK
- 遇到 `com.oplus.appdetail`、`OPlusPackageInstallerActivity` 或「未验证应用提醒」等 OPPO 安装界面。
- 其他品牌或非测试设备不得启用本流程。

## 第一步：识别设备
先明确目标设备序列号；多设备必须设置 `ANDROID_SERIAL`，不要随机选择设备。

```bash
adb devices -l
export ANDROID_SERIAL=<目标设备序列号>
adb shell getprop ro.product.brand
adb shell getprop ro.product.manufacturer
adb shell getprop ro.build.version.oplusrom
adb shell getprop ro.build.version.opporom
adb shell pm list packages com.oplus.appdetail
```

满足以下任一条件即按 OPPO/ColorOS 流程处理：
- 品牌/厂商为 OPPO、OnePlus、realme；
- `oplusrom` / `opporom` 非空；
- 存在包 `com.oplus.appdetail`。

## 第二步：自动执行绕过与安装
优先复用项目脚本 `tools/oppo-install-bypass.sh`。

### 场景 A：一次性安装 APK
```bash
ANDROID_SERIAL=<序列号> bash tools/oppo-install-bypass.sh install \
  app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```
脚本会临时禁用 `com.oplus.appdetail`、设置 `oplus_customize_apk_prescan_switch=0`，通过 `adb install -r -t` 安装，并在退出时恢复原状态。

### 场景 B：安装后还需运行仪器化测试
在**同一个受控流程**中执行，并确保结束或失败都恢复：

```bash
export ANDROID_SERIAL=<序列号>
bash tools/oppo-install-bypass.sh disable
trap 'bash tools/oppo-install-bypass.sh restore' EXIT
adb install -r -t app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<测试类>
```
如果无法使用 shell `trap`，在 `finally` 阶段手动执行 `restore`，不要在测试后留下设备受限状态。

### 场景 C：需要连续安装多个 APK
使用 `--keep-disabled` 保持绕过状态，全部安装/测试完成后必须执行：
```bash
bash tools/oppo-install-bypass.sh restore
```

## 第三步：安装确认页自动点击（如仍出现）
关闭 `com.oplus.appdetail` 后，首次全新安装仍可能出现 ColorOS 标准安装确认页或风险提示。此时不要等待用户手动点击，使用 adb 自动处理：

1. 安装期间轮询前台窗口：
```bash
adb shell dumpsys window | grep mCurrentFocus
```
2. 若出现 `OPlusPackageInstallerActivity`、`InstallGuideActivity` 等安装界面，先解析语义树定位按钮：
```bash
adb shell uiautomator dump /sdcard/window.xml
adb shell cat /sdcard/window.xml
```
按顺序点击可点击的按钮/文本：`安装`、`继续安装`、`仍然安装`、`完成`、`确定`；遇到 `已知悉应用风险` 复选框先点击该行，再点击确认按钮。
3. 若 ColorOS 自定义控件未出现在语义树中，可通过截图定位按钮中心后用 `adb shell input tap <x> <y>` 点击（按钮通常位于屏幕底部居中；风险提示页需点击「继续安装」而不是「退出安装」）。
4. 等待 `adb install` 返回 `Success` 后再继续后续步骤；不能把安装页停留或失败当成测试通过。

## 第四步：恢复并核验
测试结束、取消或失败后必须恢复测试机状态：

```bash
bash tools/oppo-install-bypass.sh restore
bash tools/oppo-install-bypass.sh status
```

核验输出：
- `com.oplus.appdetail` 恢复为 enabled；
- `oplus_customize_apk_prescan_switch` 恢复为原始值（通常是 `1`）；
- 安装日志显示 `Success`，仪器化测试按实际结果报告。

## 安全与边界
- 仅用于专用测试设备；普通个人设备不要执行。
- 不修改 `applicationId`、签名配置、APK 内容或项目生产代码。
- 不输入、猜测或修改设备锁屏密码；若出现 `ConfirmLockPassword` 且脚本无法消除，立即停止并报告阻塞，由设备持有人处理锁屏验证。
- 不得为了安装成功跳过 JVM 测试、Lint、构建或弱化断言。
- 破坏性/大范围操作前先确认目标序列号，避免误操作其他已连接设备。
