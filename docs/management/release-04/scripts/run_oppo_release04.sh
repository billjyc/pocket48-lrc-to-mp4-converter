#!/usr/bin/env bash
# RELEASE-04 OPPO PGFM10 真机验收可重复执行脚本（仅用于专用测试设备）。
# 前置：
#   1) 设备已解锁、开启 USB 调试并授权本机；ANDROID_SERIAL 指向 OPPO/ColorOS 测试机；
#   2) 宿主机具备 ffmpeg/ffprobe；
#   3) 仓库基线 d83f805 之上已完成本轮测试修改。
# 输出：日志与摘要写入 $OUT_DIR（默认 /tmp/release04），大型 MP4 不提交到仓库。
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../../../.." && pwd)"
cd "$ROOT"
export ANDROID_SERIAL="${ANDROID_SERIAL:-Q8798X794L65TS9P}"
PKG="com.pockt48.lrc_to_cc_video.debug"
TEST_PKG="${PKG}.test"
RUNNER="${TEST_PKG}/androidx.test.runner.AndroidJUnitRunner"
OUT_DIR="${OUT_DIR:-/tmp/release04}"
mkdir -p "$OUT_DIR/logs"
APK_DEBUG="app/build/outputs/apk/debug/app-debug.apk"
APK_TEST="app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"

run() { # <name> <classes>
  local name="$1" classes="$2"
  adb shell input keyevent 224 >/dev/null 2>&1 || true
  adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
  adb shell am instrument -w -e class "$classes" "$RUNNER" 2>&1 | tee "$OUT_DIR/logs/${name}.log" \
    | grep -E "OK \(|FAILURES|Tests run" | tail -3
}

echo "== 0. 基线构建与测试"
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest --console=plain > "$OUT_DIR/logs/build.log" 2>&1
tail -3 "$OUT_DIR/logs/build.log"

echo "== 1. OPPO 绕过安装（安装后自动恢复）"
bash tools/oppo-install-bypass.sh install "$APK_DEBUG" "$APK_TEST"

echo "== 2. 主回归（21 类 / 129 项）"
run oppo-device-regression "com.pockt48.lrc_to_cc_video.ui.taskcenter.D3CrossPageUiTest,com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterScreenTest,com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterBackNavigationTest,com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterNavigationStateTest,com.pockt48.lrc_to_cc_video.ui.taskcenter.TaskCenterNavigationDeviceTest,com.pockt48.lrc_to_cc_video.ui.editor.D3RecoveryUiTest,com.pockt48.lrc_to_cc_video.ui.ai.D3AiRecoveryUiTest,com.pockt48.lrc_to_cc_video.ui.gallery.ExportHistoryScreenTest,com.pockt48.lrc_to_cc_video.ui.gallery.Ux05WorksEvidenceTest,com.pockt48.lrc_to_cc_video.ui.ai.AiHomeIntegrationTest,com.pockt48.lrc_to_cc_video.ui.editor.VideoAssetPanelTest,com.pockt48.lrc_to_cc_video.ui.editor.ImportScreenTest,com.pockt48.lrc_to_cc_video.ui.editor.RenderTaskScreenTest,com.pockt48.lrc_to_cc_video.ui.editor.ProjectExportUiTest,com.pockt48.lrc_to_cc_video.data.task.D3TaskFoundationDeviceTest,com.pockt48.lrc_to_cc_video.data.replay.ReplayResumeDeviceTest,com.pockt48.lrc_to_cc_video.data.replay.SharedReplayDownloadDeviceTest,com.pockt48.lrc_to_cc_video.data.video.ReplayAssetReuseTest,com.pockt48.lrc_to_cc_video.ui.ai.AiWorkspaceScreenTest,com.pockt48.lrc_to_cc_video.ui.editor.AiPanelWorkflowTest,com.pockt48.lrc_to_cc_video.data.replay.ReplayNetworkMatrixDeviceTest"

echo "== 3. 导出/日志/校验/门禁（41 项）+ AI 收尾（1 项）"
run oppo-export-device "com.pockt48.lrc_to_cc_video.data.export.Ue07ProjectExportDeviceTest,com.pockt48.lrc_to_cc_video.data.ai.export.AiClipBatchExportDeviceTest,com.pockt48.lrc_to_cc_video.data.export.ExportJournalTest,com.pockt48.lrc_to_cc_video.data.export.ExportWakeLockDeviceTest,com.pockt48.lrc_to_cc_video.data.export.ExportArtifactVerifierTest,com.pockt48.lrc_to_cc_video.data.export.ExportCoordinatorGateTest"
run oppo-ai03-closeout "com.pockt48.lrc_to_cc_video.ui.ai.Ai03CloseoutDeviceTest"

echo "== 4. UI / 无障碍 / 横屏 / 权限（21 项）"
run oppo-ui-reviewfix "com.pockt48.lrc_to_cc_video.ui.reviewfix.D3ReviewFix390DpUiTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3AccessibilityReviewTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3LandscapeFixturesReviewTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3PermissionAccessReviewTest,com.pockt48.lrc_to_cc_video.ui.reviewfix.D3OrientationDeviceTest"

echo "== 5. 持久化 / org.json / 迁移（36 项）"
run oppo-persistence-device "com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStoreRecoveryTest,com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStoreTest,com.pockt48.lrc_to_cc_video.data.settings.ProjectDraftStoreFrameRateTest,com.pockt48.lrc_to_cc_video.data.settings.FrameRateJsonAndroidTest,com.pockt48.lrc_to_cc_video.ui.editor.ProjectFrameRateViewModelPersistenceTest,com.pockt48.lrc_to_cc_video.data.video.VideoFormatCompatibilityTest,com.pockt48.lrc_to_cc_video.data.video.Mp4PresentationDurationDeviceTest"

echo "== 6. 真实 HLS 夹具与端到端（需先生成并推送夹具）"
if [ ! -d /tmp/pocket48-d3-04-real-hls/a_720p30_30s ]; then
  bash docs/management/d3-04/scripts/generate-real-hls-fixtures.sh /tmp/pocket48-d3-04-real-hls
fi
adb shell "mkdir -p /sdcard/Android/data/${PKG}/files/d304-real-hls"
adb push /tmp/pocket48-d3-04-real-hls/. "/sdcard/Android/data/${PKG}/files/d304-real-hls/" >/dev/null
run oppo-real-hls "com.pockt48.lrc_to_cc_video.data.replay.RealHlsMediaDeviceTest"
echo "  H10 两阶段强杀恢复：请参考 docs/management/release-04/evidence/replay/ 与 docs/management/d3-04/scripts/run-real-hls-device.sh 的 start/resume 编排"

echo "== 7. 长视频配置（长耗时，默认仅提示）"
cat <<'EOF'
长视频逐个执行示例：
  adb shell am instrument -w -e class com.pockt48.lrc_to_cc_video.data.export.Release02ExportStabilityDeviceTest#matrixProfile \
    -e release02Profile 30s720p30_front $RUNNER
  -e release02Profile 3m1080p30_composition_audio / 10m1080p30_foreground / 30m720p30_foreground / 30m1080p30_foreground / 10m1080p60_foreground
证据输出：/sdcard/Android/data/<pkg>/files/release-02-evidence/*.txt 与 *.mp4（MP4 不入库）
EOF
