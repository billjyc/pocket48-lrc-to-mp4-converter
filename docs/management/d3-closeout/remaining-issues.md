# 剩余问题与未验证事项

## 1. 非阻塞已知问题

1. **任务结果文件删除自动探测（既有边界）**：任务模型与 UI 支持 `TaskResultRef.available=false`（展示“结果文件已删除或不可用”），但只读来源当前未主动查询 MediaStore/文件系统判断用户是否删除成片，避免只读枚举产生副作用；真实文件在相册被删除时可能仍展示原结果引用。真实文件删除自动探测标记为 **NOT TESTED**。
2. **批量/AI 进度页“已耗时”**：单次导出展示真实已耗时；`ProjectExportBatch` 与 `AiClipExportQueue` 未持久化批次/队列开始时间，批量/AI 进度页不展示已耗时（不伪造数据）。沿用第二批已知项。
3. **跨页面任务详情入口与任务操作**：`EditorScreen.openTaskDetail(key)` + 来源返回已就绪并经 Compose 测试验证，但工作台/AI 页面的实际按钮入口、取消/重试/重新核对等跨页面操作属于 #149～#151，本轮未提前开发；任务中心保持只读，仅提供真实“打开成片”与返回。
4. **FGS `onTimeout` 真机触发**：FGS 系统超时归类修复已由 JVM `ExportServiceTerminalTest` 覆盖（`Cancelled/Interrupted → Failed(Timeout)`），但未在真机上人为触发系统 FGS 超时流程，真机验证标记为 **NOT TESTED**（代码审查 + JVM）。
5. **真机人工权限弹窗 / 分屏操作**：权限回调与临时失焦恢复已由 JVM（`ExportForegroundSessionTest`、`EditorViewModelTest`）及真机 Activity 重建（`D3TaskFoundationDeviceTest`）覆盖；真实系统权限弹窗点击、真机分屏失焦恢复未单独人工复测，标记为 **NOT TESTED**。连续临时失焦超过 180s 的卡死防误杀由 JVM 会话逻辑 + 代码路径保证，未做真机 180s 人工保持弹窗验证。
6. **精确阶段取消时点注入**：Finalizing/Saving 阶段取消由 Compose（`RenderTaskScreenTest`）与真实取消预算（`ExportCoordinatorEngineTest`）覆盖；未在真机精确注入“MediaStore 写入中段”取消时点（等价路径由 `ExportCoordinatorGateTest`/`AiClipBatchExportDeviceTest` 的取消/失败清理覆盖）。
7. **项目批量真机进程强杀恢复**：AI 片段批量已完成真机两阶段强杀恢复；项目批量中断/恢复由 JVM `ProjectExportCoordinatorTest`（系统中断停止队列、保留已发布项、恢复对账、幂等重试）与真机正常批次/取消/重试覆盖，项目批量真机强杀恢复未单独重复一轮，标记为 **NOT TESTED（真实强杀）**。
8. **10m profile 宿主机退出码**：`10m1080p30_foreground` 测试运行本身 `run finished: 1 tests, 0 failed` 且产物/证据完整；宿主机 `adb shell` 在测试完成后 teardown 阶段因系统 `UiAutomation.disconnect` 抛 `DeadObjectException` 返回 255。属设备系统/测试框架 teardown 问题，非应用或断言失败；见 `evidence/test-logs/release02-profile-10m-teardown-note.txt`。
9. **并发 lint 崩溃**：一次 lint 与长设备任务并发执行时 Kotlin FIR 内部异常崩溃（`EditorViewModelTest.kt`）；稳定环境重跑 `lintDebug`/`lintRelease` 通过。无生产代码问题，留档为环境现象。
10. **其他厂商系统**：HarmonyOS 专项在 HUAWEI NOH-AN00 / HarmonyOS 4.2.0.196 实测；其他 OEM 后台策略未逐一真机验证，`BackgroundExportAdvisory` 与 180s 卡死兜底保留。

## 2. 产品策略限制（非缺陷）

- HarmonyOS 在熄屏/无可视前台 Activity 时会冻结进程并强制回收 WakeLock；当前产品采用“前台导出”策略：权限齐备、进度页可见、交互前台才编码，切后台/锁屏触发前台资格撤销并安全中断（`Interrupted`），不承诺后台/熄屏连续导出。
- 真正发生进程冻结且无前台撤销、达到 180s 阈值时归类为可重试 `Failed(Timeout)`，清理临时文件、不发布半成品、释放 WakeLock/FGS，由用户手动重试（不支持断点续编码）。
- 编码器不支持可靠断点续编码，所有恢复均为安全中断/失败 + 从头重新导出；原项目、素材与已保存相册作品不受影响。

## 3. 未验证事项汇总

| 项 | 状态 | 说明 |
| --- | --- | --- |
| 真机系统权限弹窗 UI 点击 / 回调 | NOT TESTED | JVM 覆盖后台拒绝与焦点未恢复提交；编码准入测试覆盖等待焦点 |
| 真机分屏失焦恢复 | NOT TESTED | JVM 会话挂起/恢复覆盖 |
| 真机连续失焦 >180s 不误杀 | NOT TESTED | 会话 `isTemporarilySuspended` + watchdog 刷新逻辑已实现并 JVM 测试标记 |
| FGS `onTimeout` 真机触发 | NOT TESTED | 归类逻辑 JVM 回归通过 |
| Project 批量真机进程强杀恢复 | NOT TESTED | AI 批量真机强杀通过；Project 批量恢复由 JVM + 设备正常批次测试覆盖 |
| 真实 MediaStore 文件删除自动探测 | NOT TESTED | 现有 `available` 展示与测试覆盖，探测未接入只读来源 |
| #149～#153 跨页面入口/操作 | OUT OF SCOPE | 按任务范围不开发 |
| 真实付费 ASR/LLM 调用 | NOT TESTED | 按范围禁止调用 |
| 其他 OEM 后台限制 | NOT TESTED | 仅 HUAWEI NOH-AN00 真机验证 |
