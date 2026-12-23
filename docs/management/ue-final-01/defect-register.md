# 缺陷与观察项登记（本轮）

- 日期：2026-12-23
- 基线：`f3ab729` + `ec35868` + `ddd3033`

## 1. 缺陷统计

| 级别 | 新增缺陷数 | 说明 |
| --- | ---: | --- |
| P0 | 0 | 未发现用户数据丢失、作品误删、必现崩溃或安全事故 |
| P1 | 0 | 未发现核心导出/编辑/恢复/AI 模拟链路失败或严重重复下载/资源泄漏 |
| P2 | 0 | 未发现新的确定性产品交互缺陷 |
| P3 | 2（已修复） | 第一轮：测试未使用变量 `expectedRestoredValue`（`ec35868`）；第二轮：PR 新增日志/文档曾含开发机绝对路径与 Homebrew/临时路径，已脱敏（普通新增提交，见 README §5.1） |

## 2. 详细登记

| 编号 | 级别 | 类型 | 描述 | 处理 | 状态 |
| --- | --- | --- | --- | --- | --- |
| FIX-UE01-01 | P3 | 测试清理 | `EditorImeLayoutTest` 中 `expectedRestoredValue` 仅赋值未读取 | 删除变量与赋值（`ec35868`），断言语义不变 | 已修复 |
| FIX-UE01-02 | P3 | 证据脱敏 | PR #179 新增 3 个构建/Lint 日志含开发机项目绝对路径 97 处、`media-probe-report.md` 1 处 Homebrew 路径、`README.md` 1 处 `/tmp` 前缀 | 替换为 `<PROJECT_ROOT>`、`<HOMEBREW_PREFIX>`、`<TEMP_DIR>`（第二轮普通新增提交）；日志行数/统计/警告不变；剩余匹配 0 | 已修复 |
| CLEAN-UE01-01 | P3 | 旧代码清理 | 9 处生产代码无引用辅助/字段（`AiJson.jsonText`、`AiLabels.moduleState`、`TaskActionRules.detailActionOf`、`outputCapabilityResolving`、`AiPanelCallbacks.onViewVideoAi`、`EditorPlayback.clearLocateError`、`AiHighlightReviewRules.secondsToMs`、`VideoSelection.isManual`、`ExportHistoryScreen.bareEmpty`） | 删除（`ddd3033`） | 已修复 |
| ENV-UE01-01 | — | 环境（非缺陷） | API 36 首次运行 `EditorImeLayoutTest` 13 项失败：AVD `hw.keyboard=yes` 不弹出软键盘 | 临时 `hw.keyboard=no` 后 13/13 通过并恢复配置 | 已处理（环境约定） |
| ENV-UE01-02 | — | 环境（非缺陷） | API 28 模拟器 codec2 编解码不可用，媒体类用例 BLOCKED | 应用 fail-closed；媒体验收由 API 36 模拟器 + API 31 真机覆盖 | BLOCKED（环境） |
| ENV-UE01-03 | — | 环境（非缺陷） | NOH-AN00 无前台 UI 时 HarmonyOS 冻结 headless 编码用例（首次 60s 无进展） | 按既有约定拉起 `MainActivity` 后重跑通过；首次中断不计结果 | 已处理 |
| OBS-UE01-01 | — | 观察 | API 36 无 Vulkan 关闭参数时模拟器曾异常退出（既有记录）；本轮始终使用 `-feature -Vulkan`，全程稳定 | 保持启动约定 | 已规避 |
| OBS-UE01-02 | P3 | 历史文档卫生 | 历史文档存在个别未脱敏设备序列号（如 `docs/optimization/ux-03-03-b-02-a/02-test-and-acceptance-report.md`、`docs/management/release/evidence/07-long-video-matrix.txt` 等，均非本轮引入） | 本轮新增证据零序列号；历史证据未改写（仅 PR #179 新增的 3 个日志已脱敏） | 待后续统一脱敏 |
| OBS-UE01-03 | P3 | 文档一致性 | `README.md` §验证记录仍写“正式 Release 签名资料缺失（#116）BLOCKED”，而 `docs/management/release-116/README.md` 记录 2026-12-23 本地正式签名构建已完成（未上传/未发布） | 记录于 `qa-gap-reconciliation.md` §12，未在本轮改 README | 待所有者确认后修订 |
| OBS-UE01-04 | P3 | 既有 UI 体验 | 2.0 字体下预览时间码尾部与音量图标轻微重叠（iQOO 360dp，既有记录） | 本轮未修改（不扩大 UI 范围） | 既有观察 |
| OBS-UE01-05 | P3 | 既有测试健壮性 | 少量历史 Compose 测试硬编码中文系统“取消”，依赖 zh-CN 区域（既有记录） | 本轮未修改；`D3ReviewFix390DpUiTest` 已用 `android.R.string.cancel` | 既有观察 |
| OBS-UE01-06 | — | 既有手动探针 | `ExportKillProbeTest` 标注 `@Ignore`（需人工 `adb force-stop` 配合） | 保留说明，不属跳过失败断言 | 既有设计 |

## 3. 外部阻塞（非本轮缺陷）

| 项 | 状态 | 解除条件 |
| --- | --- | --- |
| 真实付费 AI 登录/分析/计费 | BLOCKED（历史服务端 401、无账号/费用授权） | 提供获授权测试账号、测试服务地址、费用授权；见 `ai-workflow.md` §2.3 |
| OPPO PGFM10 真机当前构建回归 | NOT RUN（未连接） | 连接设备后复跑核心 UI/导出矩阵 |
| iQOO Neo 10 当前构建回归 | NOT RUN（未连接；既有 `2417695` 证据） | 连接设备后复跑 |
| API 28 媒体类用例 | BLOCKED（环境编解码） | 可用编解码器的 API 28 镜像或真机 |
