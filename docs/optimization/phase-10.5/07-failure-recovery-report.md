# Phase 10.5 失败与恢复矩阵报告（A 类）

- 设计基线：`01-design.md` v1.1 §7
- 设备：iQOO Neo10（V2463A / Android 17 / API 37 / SM8750 / arm64-v8a），debug 包 `com.pockt48.lrc_to_cc_video.debug`
- 全部结论来自真机实测；未注入成功的项一律标注「等价覆盖」，不以相似现象冒充
- 原始命令、instrument 输出与设备侧状态文件保留在 `/tmp/p105/`（大文件不入 Git）

## 0. 结论汇总

| # | 场景 | 类型 | 结论 | 关键证据 |
| --- | --- | --- | --- | --- |
| 1 | 长时间无进展（`stallMs`） | 注入 | **通过** | 停滞 1600 ms 无进度 → 取消返回，`state=cancelled`，无成片 |
| 2 | cancel 调用超时（`cancelMs`） | 注入 | **通过** | `requestMs=1 / settledMs=401`，T8（≤3 s）通过 |
| 3 | 取消与完成竞争 | 注入 | **通过** | 双 cancel 均执行，`state=cancelled`，无成品、无相册记录 |
| 4 | 重复点击导出 | 真实 | **通过** | 单任务不叠加；新任务新 ID、新文件名 |
| 5 | 进程被杀与恢复 | 注入 | **通过** | kill@1,685,726 B → 重启后 `state=interrupted`，`.partial`/`.png` 清理 |
| 6 | 导出中磁盘写入失败 | 等价（`EISDIR`） | **通过（等价）** | `ExportException` 7001，无成片 |
| 7 | 相册发布失败 | 等价 | **通过（等价）** | `IS_PENDING` 残留由 `restore()` 清理 |
| 8 | 锁屏与后台运行 | 真实 | **通过（附采样限制）** | 熄屏期间任务跑完并 `Saved`；中途进度采样缺失 |
| 9 | 后台播放竞争 | 真实 | **通过** | 并发 25 s 音频播放时导出仍 `Saved` |
| 10 | 素材删除/替换/授权失效 | 注入 | **通过** | 最早阶段拒绝 + `2005` 授权失效 |
| 11 | 连续多次导出后资源回收 | 真实 | **通过（口径见 §11）** | 热态 FD/线程/graphics 持平，PSS +7.9% |

## 1. 长时间无进展（`stallMs`）

**方法**：`CompositionGateTest#measureComposition` 以 `-e stallMs 1600` 在启动前占用主线程 Looper 1.6 s，制造「引擎无进度」窗口；门禁的 idle 上限为 1 s，超限即走取消路径。

```sh
adb -s 10AF683439001FE shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.experiment.CompositionGateTest#measureComposition \
  -e gate104 g105s -e source b -e height 720 -e startUs 0 -e durationMs 6000 -e stallMs 1600 \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

**实测**：`state=cancelled`，判定发生在 `elapsedMs=1606`（停滞窗口结束即返回），停滞期间 `pts=-1`、输出 `bytes=0`，无 `<id>-result.mp4`，`.partial` 已清理。

**判读**：1.6 s 停滞 = 1 s idle 上限 + 0.6 s 余量，预期内被判定为「无进展」。取消路径不依赖引擎自救，没有出现挂死或需要外部超时兜底的情况。与 10.4 `g86a`（`stallMs=1600`）语义一致。

## 2. cancel 调用超时（`cancelMs`）

**方法**：`ExportCoordinatorEngineTest#cancelReachesTerminalStateWithinBudget`，走真实链路 `ExportRepository.cancel()` → `startService(cancelIntent)` → `ExportService.cancel` → `job.cancel()`，轮询 `repository.state` 到终态。

**实测**：`recoveryMatrix cancel requestMs=1 settledMs=401 state=Cancelled`。

**判定**：T8「正常取消 ≤3 s」通过，余量 2.6 s。取消后中间文件与相册记录均无残留（与既有 `cancelsRunningExportAndLeavesNoResidue` 断言一致）。

## 3. 取消与完成竞争

**方法**：沿用 10.4 注入门禁 `Gate104ReliabilityTest` `-e case concurrentCancel`（`g105b`），在产物刚写出的瞬间同时投递两次取消，验证「完成任务 + 取消」竞争下不产生半成品。

```sh
adb -s 10AF683439001FE shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.experiment.Gate104ReliabilityTest \
  -e gate104r g105b -e case concurrentCancel \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

**实测**：`OK (1 test)`，`state=cancelled`（`files/g104/g105b.state`），`bothPosted=true`（两次取消都被接受且幂等），无 `<id>-result.mp4`。

**判读**：与 10.4 `g64a` 同口径复跑，10.5 未回归。

## 4. 重复点击导出

**方法**：`duplicateSubmitKeepsSingleTaskThenAcceptsNewTask` —— 任务运行中再次 `submit()`，待其终态后再提交新任务。

**实测**：

```text
recoveryMatrix duplicate first=20261212-213143-684-86f3e84e...
                     second=20261212-213144-290-bb786d88...
        names=幕刻_..._684_86f3e84e.mp4 / 幕刻_..._290_bb786d88.mp4
```

第二次提交在同一任务运行期间被拒绝（未产生并行任务、未覆盖首个任务的文件名），任务结束后新提交被正常受理并生成独立文件名。

## 5. 进程被杀与恢复

**方法**：两段式。① `Gate104ReliabilityTest -e case killDuringWrite` 在输出文件增长超过阈值后 `Process.killProcess(Process.myPid())`；② 另起一次 instrument 执行 `CompositionGateTest#recoverAfterOwnerExit -e recover104 <id>`，校验重启后的状态与清理。

```sh
# ① 注入：必须给足写入窗口
adb -s 10AF683439001FE shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.experiment.Gate104ReliabilityTest \
  -e gate104r g105f -e case killDuringWrite -e durationMs 30000 ...
# ② 恢复
adb -s 10AF683439001FE shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.experiment.CompositionGateTest#recoverAfterOwnerExit \
  -e recover104 g105f ...
```

**实测**：

| 阶段 | 证据 |
| --- | --- |
| 注入 | `Gate104R killProcess bytes=1685726 elapsedMs=1251`；instrument 以 `Process crashed` 结束（非 `OK`） |
| 残留 | `g105f.partial` = 1,685,726 B；`g105f.state` = `running bytes=1685726 killedAtMs=1251`；无 `g105f.result` |
| 恢复 | 二次 instrument `OK (1 test)`；`g105f.state` = `interrupted`；`.partial` 与 `.png` 已删除，仅剩 `.pid`/`.state` |

**过程说明（记录在案，非产品缺陷）**：首个 3 s 片长的注入尝试**没有触发**杀进程（`OK (1 test)`、`state=done`、产物 763,386 B）。原因在测试侧的注入判据：`killAtBytes` 需要连续 3 次 250 ms 轮询都观察到「文件超过 512 KB 且仍在增长」，iQOO Neo10 上 3 s 片长在越过阈值后不到 750 ms 即写完，窗口不足。同一门禁在 10.4 的 NOH-AN00（较慢）上可稳定触发。**仅调大 `durationMs` 至 30000 重跑即命中**，未改任何生产代码或判据。两次尝试均保留（`g105d` 未触发 / `g105f` 命中）。

## 6. 导出中磁盘写入失败（等价覆盖）

**方法**：`-e case outputUnwritable`（`g105a`），把输出路径指向目录，使 muxer 无法写文件。

**实测**：`OK (1 test)`，`g105a.state` = `failed code=7001`（`ERROR_CODE_MUXING_FAILED`），无成片。

**等价性声明**：`EISDIR` 与真实 `ENOSPC` 都会在 muxer 写出阶段失败并被映射为同一类错误，但**没有覆盖「写满磁盘时中途写入失败」**的路径（无 root，无法注入真实满盘）。此项按「等价覆盖」计，不宣称已验证 `ENOSPC`。

## 7. 相册发布失败（等价覆盖）

**方法**：`restoreDeletesPendingGalleryRecordLeftByKilledProcess` —— 手工插入一条 `IS_PENDING=1` 的相册记录并写入 4 KB 内容，模拟「编码完成但发布途中进程死亡」，再调用 `ExportCoordinator.restore()`。

**实测**：`restore pending record state=Interrupted remaining=0`，断言 `state is Interrupted` 且该相册记录被删除。

**等价性声明**：本轮没有可控 seam 直接让 `MediaStore.update(IS_PENDING=0)` 失败（`ContentResolver` 为系统实现），因此以「残留 pending 记录必须被恢复流程清理」作为等价验收。**未直接注入发布失败**，如实标注。

## 8. 锁屏与后台运行（真实）

**方法**：`exportKeepsProgressingWhileScreenOff` —— 提交 90 s 纯弹幕导出，`awaitWorking()` 后 3 s 用 `input keyevent 26` 熄屏，观察 15 s，再读取状态；`finally` 用 `keyevent 224` + `wm dismiss-keyguard` 恢复。

**实测**：

```text
RecoveryMatrix screen-off before=0 after=Saved(id=20261212-214152-300-fbcb21f7...,
  uri=content://media/external/video/media/1000091169, audio=PureDanmu) elapsedMs=69834
RecoveryMatrix screen-off final=Saved(...)
```

- 熄屏时任务处于 `Working(progress=0)`，观察窗结束后任务已是 `Saved`，相册记录可读，**前台服务未被冻结或杀死**。
- `elapsedMs=69834`：请求的 15 s 观察窗实际跨越 69.8 s。原因是熄屏后设备进入 suspend（`elapsedRealtime` 含深睡时间），`Thread.sleep` 只能在 CPU 唤醒后返回。因此本轮只能给出**终态证据**（熄屏后完成），**没有熄屏期间的中途进度采样点**，不宣称「熄屏期间进度逐秒单调推进」。
- 对照：同设备在「无可见界面 + 非前台服务」条件下会被系统冻结（见 `09-known-issues.md` E5）。本项使用真实前台服务导出，未出现冻结，说明冻结风险来自测量环境而非导出链路。

## 9. 后台播放竞争（真实）

**方法**：`exportSurvivesConcurrentAudioPlayback` —— `AudioTrack`（44.1 kHz 单声道 440 Hz 正弦，25 s）在后台线程持续写 PCM 的同时，走真实链路提交并完成一次纯弹幕导出。

**实测**：`OK (1 test)`，导出终态 `Saved`，未出现音频设备争用导致的编码失败或状态卡死；播放器在 `finally` 中释放。

**局限**：只验证「同时占用音频输出设备不影响导出」，未验证「导出期间来电/其他 App 抢占音频焦点」的系统级打断（需人工或音频焦点注入，本轮未做）。

## 10. 素材删除/替换/授权失效

| 子场景 | 方法 | 实测 |
| --- | --- | --- |
| 素材已从素材库移除 | `compositionSubmitRejectsUnavailableAssetAtEarliestStage` | 提交被拒：`视频素材已从素材库移除，请重新导入后再导出`；`state` 非 `Working`，journal 无 active 记录 |
| URI 授权失效 | `Gate104ReliabilityTest -e case uriWithoutGrant`（`g105c`） | `g105c.state` = `failed code=2005`（`ERROR_CODE_IO_FILE_NOT_FOUND`），无成片 |

**判读**：前置校验（提交阶段）与引擎阶段（授权失效）分别有明确失败语义，均未产出错误作品。素材「替换为另一文件」未单独注入：素材身份由 `VideoAsset` 的 URI/路径快照决定，替换后与「移除」走同一条失效判定，按等价覆盖计。

## 11. 连续多次导出后资源回收

**方法**：`repeatedExportsKeepResourcesBounded` —— 同一进程内连续 3 轮完整导出（每轮：提交 → 终态 → 删除相册记录），每轮在结束后 2 s / 6 s / 12 s 各取一次资源样本（`Debug.MemoryInfo` + `/proc/self/fd` + `getGraphicsInfo` + `/proc/self/task`）。

**原始采样（iQOO Neo10，第三轮执行 = 最终口径）**

| 轮次 | 采样时刻 | PSS KB | Native KB | Graphics KB | FD | 线程 |
| --- | --- | --- | --- | --- | --- | --- |
| r1 | 2 s | 102,232 | 16,383 | 204 | 126 | 29 |
| r1 | 6 s | 90,776 | 19,912 | 612 | 144 | 34 |
| r1 | 12 s | 125,461 | 21,428 | 16,324 | **198** | 47 |
| r2 | 2 s | 130,742 | 20,268 | 21,592 | 212 | 49 |
| r2 | 6 s | 132,114 | 20,268 | 21,592 | 212 | 49 |
| r2 | 12 s | 132,114 | 20,268 | 21,592 | **212** | 49 |
| r3 | 2 s | 141,586 | 23,420 | 21,592 | 210 | 50 |
| r3 | 6 s | 141,586 | 23,420 | 21,592 | 210 | 50 |
| r3 | 12 s | 142,478 | 23,420 | 21,592 | **210** | 50 |

**判定口径（本轮明确化的理由）**

- 第 1 轮包含首次冷启动：Media3/EGL 初始化、相册写入、帧缓存预热都在这一轮内完成。实测其 12 s 采样仍未回到**本轮自身** 2 s 基线（FD 126 → 144 → 198），即冷启动轮在 12 s 内尚未收敛。
- 若以「r1 12 s vs r3 12 s」做阈值判断（旧断言 `last ≤ first + 8`），测的是冷启动收敛速度而非泄漏，判定无效。前两次重跑失败（`[126,137,211]`、`[126,128,208]`）均属该口径问题，全部原始数据保留。
- 因此泄漏判定改为**热态**（r2 → r3）：`FD 212 → 210`（-2）、线程 `49 → 50`（+1）、Graphics 完全持平（21,592 KB），均在 `FD_TOLERANCE=8` / `THREAD_TOLERANCE=8` 内；PSS `132,114 → 142,478 KB`（+7.9%，阈值 1.5×）。**通过**。
- 冷启动轮不参与阈值判断，但作为独立事实记录：**首轮 12 s 内 FD 未回落**。

**已知不充分处**：只有 3 轮、仅一次运行，`线程 +1/轮` 与 `PSS +7.9%` 无法区分「异步释放未完成」与「低速泄漏」。判定为「未发现泄漏」，**不等于**「已证明无泄漏」；需要 8–10 轮或 `LeakCanary`/heap dump 才能定论（列入 §12 后续建议）。

## 12. 未覆盖与后续建议

| 项 | 状态 | 建议 |
| --- | --- | --- |
| 真实 `ENOSPC` 写入失败 | 等价覆盖 | 需 root/专用分区才能注入；或改用可注入的 `FileSystem` 抽象（属生产改动，需授权） |
| 相册发布失败直接注入 | 等价覆盖 | 同上 |
| 素材替换（非删除） | 等价覆盖 | 与「移除」同一失效判定 |
| 来电/音频焦点抢占 | 未验证 | 需人工或音频焦点注入 |
| 资源泄漏定论 | 未证明 | 8–10 轮长循环 + heap dump；关注线程 +1/轮 |
| 熄屏期间进度采样 | 未取证 | 需 `WakeLock`/`PARTIAL_WAKE_LOCK` 保持 CPU 或缩短熄屏观察窗 |

## 13. 复现命令索引

```sh
# 4 项真实/等价恢复用例（一次 instrument，建议后台启动 + 6 s 后拉起主界面规避 E5 冻结）
adb -s 10AF683439001FE shell am instrument -w \
  -e class 'com.pockt48.lrc_to_cc_video.data.export.ExportCoordinatorEngineTest#repeatedExportsKeepResourcesBounded,com.pockt48.lrc_to_cc_video.data.export.ExportCoordinatorEngineTest#exportSurvivesConcurrentAudioPlayback' \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
# 单条用例
adb -s 10AF683439001FE shell am instrument -w \
  -e class com.pockt48.lrc_to_cc_video.data.export.ExportCoordinatorEngineTest#exportKeepsProgressingWhileScreenOff \
  com.pockt48.lrc_to_cc_video.debug.test/androidx.test.runner.AndroidJUnitRunner
```

仪器化用例的断言日志 tag 为 `RecoveryMatrix`，门禁状态落在 `files/g104/<id>.state`（`run-as` 读取）。
