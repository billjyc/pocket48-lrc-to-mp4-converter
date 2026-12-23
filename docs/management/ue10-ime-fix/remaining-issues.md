# 剩余问题与未验证事项（Issue #177）

| 项目 | 状态 | 说明 |
| --- | --- | --- |
| API 35 真机 | NOT TESTED | API 35 在 `P4_API35` 模拟器完整验证；未连接 API 35 真机 |
| OPPO PGFM10 真机 | NOT TESTED | 当前未连接，不影响本 Issue 的 IME 主缺陷验收 |
| API 28 模拟器 AVD 配置 | 已恢复 | 验收期间临时将 `UE10_API28` 的 `hw.keyboard=yes` 调整为 `no` 以验证真实软件键盘效果；验收后已恢复为 `yes`，并恢复 `show_ime_with_hard_keyboard=1`。API 28 最终在恢复后的软件键盘环境下通过 11/11。 |
| 截图覆盖 | 部分 | 修复前后截图覆盖 API 36 原始问题（1080×2340 竖屏 1.0 深色 IME 可见/输入错误/收起）；其余尺寸、横屏、浅色、1.3/2.0 字体通过自动化断言与测量日志验证，未逐项截图 |
| 极小窗口下顶栏/面板栏临时折叠 | 设计允许 | 横屏大键盘或 `adjustResize` 极小高度时临时折叠顶栏、底部面板栏与拖动手柄，将高度让给当前编辑项；收起键盘后恢复。面板切换在常规竖屏键盘可见时仍可用（已测试），极小高度下需先收起键盘 |
| API 28 编解码器 | BLOCKED（非本 Issue） | `UE10_API28` 已知 `c2.android.avc.encoder` 0x80000000；本 Issue 测试不依赖编解码器 |
| 其他输入框场景 | 部分覆盖 | 已覆盖时间偏移/时长、输出规格自定义分辨率、片段编辑弹层与起止时间弹层接入自动滚动；模板名称等独立页面已有 `imePadding` 布局，未纳入本轮设备矩阵逐一验证 |
| 极窄/折叠屏/多窗口 | NOT TESTED | 本轮覆盖 360dp、384dp、390dp、411dp 与横屏；未覆盖折叠屏展开/多窗口分屏 |
| 真实付费 AI / 导出编码 | 不在范围 | 未调用真实付费 AI；导出引擎相关测试仅回归既有夹具，不涉及编码策略修改 |
| 旋转状态持久化细节 | PASS（测试覆盖） | `landscapeImeDoesNotCollapseEditor` 实际旋转 Activity 并验证切换过程中输入/面板可用；未单独验证系统“不保留活动”进程重建场景 |
| Issue #171 回归依赖 | BLOCKED（等待 PR #176 合并） | 本分支基于 `origin/main`，未合并 PR #176 的测试夹具修复；API 36 `D3ReviewFix390DpUiTest#galleryReachable...` 与 API 28 `UnifiedWorkspaceTest#temporaryTiming...` 仍按 #171 基线失败，非 IME 修复回归。PR #176 合并后需重跑确认 |
| API 28 MediaStore 权限用例 | BLOCKED（既有环境限制） | `TaskCenterScreenTest#deletedMediaStoreResultIsDetectedWithoutOpeningAPlayer` 在 API 28 模拟器写入 MediaStore 需 `WRITE_EXTERNAL_STORAGE` 权限，与本 Issue 无关 |
| API 35 真机 | NOT TESTED | API 35 仅模拟器验证，未连接 API 35 真机 |
| API 35 完整 9 类回归 | NOT TESTED | API 35 已验证 `EditorImeLayoutTest` 全部 10 项 + 字体 1.3 单项；9 类完整回归在 API 36、API 31 真机与 API 28 执行 |
