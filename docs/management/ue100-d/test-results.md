# UE100-D 测试结果

真机：HUAWEI NOH-AN00，Android 12（API 31）。测试包：`com.pockt48.lrc_to_cc_video.debug.test`；升级探针使用隔离包 `com.pockt48.lrc_to_cc_video.ue100d`。

## 1. 构建、JVM 单元测试与 Lint

执行命令（仓库根目录）：

```sh
./gradlew :app:assembleDebug \
  :app:assembleDebugAndroidTest \
  :app:testDebugUnitTest \
  :app:lintDebug
```

结果：**BUILD SUCCESSFUL**

| 项 | 结果 |
|---|---|
| `assembleDebug` | PASS |
| `assembleDebugAndroidTest` | PASS |
| `testDebugUnitTest` | **130 类 / 981 用例 PASS**，0 失败 / 0 错误 / 0 跳过（UE100-C 基线 971 + 本轮新增 10：`EditorViewModelTest` 6、`ProjectDraftStoreCompatTest` 3、`AiWorkspaceViewModelTest` 1） |
| `lintDebug` | **0 errors, 144 warnings, 1 hint**（均为既有基线级检查与非阻断警告；本轮新增测试文件无 Lint 警告；未关闭或压制任何检查） |

## 2. 真机 Instrumentation 回归

### 2.1 必跑重点回归类

| 测试类 | 用例数 | 结果 |
|---|---:|---|
| `EditorViewModelTest`（JVM） | 含于 981 | PASS |
| `ProjectDraftStoreRecoveryTest` | 6 | PASS |
| `ReplayAssetReuseTest` | 1 | PASS |
| `UnifiedWorkspaceTest` | 7 | PASS |
| `UnifiedPlaybackTimelineTest` | 6 | PASS |
| `AiPanelWorkflowTest` | 15 | PASS |
| `ClipsPanelWorkflowTest` | 17 | PASS（大字体修复后复跑） |
| `ProjectExportUiTest` | 8 | PASS（大字体修复后复跑） |
| `Ue06EndToEndFlowTest` | 1 | PASS |
| `Ue07ProjectExportDeviceTest` | 7 | PASS |
| `Ai02WorkspaceDeviceTest` | 4 | PASS |
| `Ai02PreviewDeviceTest` | 7 | PASS |
| `Ai03CloseoutDeviceTest` | 1 | PASS |
| `Ai02CacheAndAccountDeviceTest` | 4 | PASS |

### 2.2 本轮新增真机测试

| 测试类 | 用例数 | 结果 | 覆盖 |
|---|---:|---|---|
| `SharedReplayDownloadDeviceTest` | 1 | PASS | P0-02 可控 HLS 服务并发提交计数、只登记一次、完成后合并、失效后重下 |
| `ProjectDraftStoreTest`（含新增存储绑定用例） | 2 | PASS | P0-01 `updateVideoBinding` 重启保留、旧记录缺省 `Automatic` |
| `Ue100dR1ExportDeviceTest` | 3 | PASS | R1 1080p30 正偏移区间合成、720p30 负偏移纯弹幕、720p60 支持检测与真实导出 |
| `Ue100dUiEvidenceTest` | 14 | PASS | P1-04 UI 矩阵截图、五入口/主要操作可达、所有点击节点语义标签、2.0 字体弹层输入可达 |

说明：`Ue100dUiEvidenceTest` 首次编写时弹层截图与滚动断言方式不当（非产品缺陷），调整测试后复跑 14/14 通过。

### 2.3 历史问题与补充回归

| 测试类 | 用例数 | 结果 |
|---|---:|---|
| `VideoRegionGestureTest` | 9 | PASS |
| `VideoRegionEditorOverlayTest` | 2 | PASS |
| `VideoRegionWarningTest` | 4 | PASS |
| `VideoAssetPanelTest` | 9 | PASS |
| `VideoSelectionBarTest` | 1 | PASS |
| `FullscreenPreviewZoomTest` | 2 | PASS |
| `CustomTemplateEditorScreenTest` | 7 | PASS |
| `VideoRegionExportTest` | 9 | PASS |
| `Mp4PresentationDurationDeviceTest` | 6 | PASS |
| `AiWorkspaceScreenTest` | 26 | PASS |
| `RelinkSheetTest` | 2 | PASS |
| `VideoAssetStoreTest` | 10 | PASS |
| `PlaybackLifecycleTest` | 1 | PASS |
| `ImportScreenAccessibilityTest` | 3 | PASS |

### 2.4 真机执行统计

- 批次 1（编辑器/AI/剪辑 UI）：54 项通过；批次 2（AI/恢复/素材/真实导出）：30 项通过；批次 3（历史问题/预览/模板/帧率）：75 项通过；新增 P0 设备测试：3 项通过；R1 导出矩阵：3 项通过；UI 矩阵最终版：14 项通过；大字体修复后工作台/剪辑/导出 UI 复跑：32 项通过；补充回归：16 项通过。
- 去重后本轮实际执行的真机用例约 195 项（含复跑共 227 项），最终全部通过，0 失败 / 0 跳过；早期编写中的测试断言失败已修正测试后复跑通过，无产品代码失败。
- 独立自查补充“已绑定同一回放素材时不重复 adopt/推进 revision”保护后，在最终 Debug 构建上复跑核心 7 个测试类共 39 项（`ProjectExportUiTest`、`UnifiedWorkspaceTest`、`ClipsPanelWorkflowTest`、`Ue06EndToEndFlowTest`、`SharedReplayDownloadDeviceTest`、`ProjectDraftStoreTest`、`Ue100dR1ExportDeviceTest`）全部通过。

## 3. 升级探针（P0-03 / M1–M3）

- 旧版 APK：基线 `b1ab950`，通过 `isolated.gradle -Pue100dVersionCode=1` 构建，`applicationIdSuffix=.ue100d`，与新版同 Debug 签名。
- 新版 APK：本分支，`-Pue100dVersionCode=2`。
- 执行：
  1. 卸载同名隔离测试包后安装旧版 APK + 旧版测试 APK；
  2. 运行 `UpgradeProbe#seed`：`OK (1 test)`，`versionCode=1`，`firstInstallTime=lastUpdateTime=2026-12-21 22:05:46`；
  3. `adb install -r` 覆盖安装新版 APK 与测试 APK，保留数据：`versionCode=2`，`firstInstallTime=2026-12-21 22:05:46`，`lastUpdateTime=2026-12-21 22:05:54`；
  4. 运行 `UpgradeProbe#verify`：`OK (1 test)`；
  5. `adb shell am force-stop com.pockt48.lrc_to_cc_video.ue100d` 后再次运行 `UpgradeProbe#verify`：`OK (1 test)`。
- 完整输出见 [upgrade-probe.txt](upgrade-probe.txt)。探针源码见 [UpgradeProbeD.kt](UpgradeProbeD.kt) 与构建脚本 [isolated.gradle](isolated.gradle)。

## 4. 媒体宿主机核验

- 13 个真机导出 MP4 全部执行 `ffprobe` 与 `ffmpeg -v error -xerror -f null -`，全部完整解码、PTS 单调，格式/分辨率/帧率/轨道/时长符合预期。
- R1 同步标记抽检全部 PASS（详见 [media-verification.md](media-verification.md) 与原始报告 [media-verification-report.txt](media-verification-report.txt)）。

## 5. 未执行 / 未验证

- 真实云端 AI（付费）与真实直播回放下载（数百 MB）未执行；
- TalkBack 人工走查、真实软键盘弹出遮挡人工走查未执行；
- iQOO、OPPO 等其他机型未执行（本轮仅 NOH-AN00 / Android 12）；
- 系统外部真实深链逐个唤起未执行。

## PR #143 合并前补测

以下结果覆盖本次评审修复，前文保留原提交的测试记录。

- JVM 单测 984 项通过，无失败、错误或跳过。新增同场已完成回放与旧底片冲突、主动移除后索引命中、另一场下载覆盖共享状态后切回原项目三项用例。
- 独立测试包真机复跑 ProjectDraftStoreTest、ProjectDraftStoreRecoveryTest、SharedReplayDownloadDeviceTest、ReplayAssetReuseTest，共 10 项通过。旧记录缺少绑定来源时，空项目允许自动关联，已有视频的项目保留原引用。
- 本次专项复测未调用真实云端 AI 或真实直播下载服务。
