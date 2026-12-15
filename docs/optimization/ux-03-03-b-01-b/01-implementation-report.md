# UX-03-03-B-01-B 实施报告

- 阶段：UX-03-03-B-01-B（ExportPolicyResolver、能力映射、VERIFIED 匹配与编码器规范化）。
- 基线：`main @ 26751422bf17ec51908dcfde274c7a973044d602`。
- 冻结契约：`docs/optimization/ux-03-03-b/06-r2.1.1-errata-rev2.2.md`（Rev.2.2 Final Patch 3）及 01~04 R2.1.1 文档。
- 上一阶段：UX-03-03-B-01-A（外部审核 PASS WITH NOTES），其未提交改动已完整保留。

## 1. 结论

**PASS**（纯 JVM 数据与策略层范围）。生产导出路径、UI、Gradle、Manifest、资源均未改动；未 commit。

## 2. 开工前补证结果

### 2.1 Git 工作区

- 分支 `main`，HEAD `26751422bf17ec51908dcfde274c7a973044d602`。
- 已跟踪修改仅 `ProjectDraftStore.kt`、`ProjectDrafts.kt`（B-01-A 遗留 + 本轮最小修复与新增读取调用）。
- 其余均为未跟踪文件（B-01-A 模型/测试/报告 + B-01-B 新增 policy/测试/报告）。
- 未执行 `git reset` / `git clean` / `git commit`。详见 `07-git-diff-audit.md`。

### 2.2 ProjectDraftStore 所有更新路径对 frameRateFps 的保留核查

| 路径 | 行为 | 是否保留 `frameRateFps` |
|---|---|---|
| `replace(draft)` | 重建 JSONObject；非 null 时写入 `frameRateFps` | 是（仅新建/整体替换草稿时按 draft 值写入） |
| `rename(id, name)` | 读出完整 JSONObject，改 `name` 后写回 | 是 |
| `updateStyle(id, style, range)` | 读出完整 JSONObject，改 `exportRange`/`style` 后 `persist` | 是 |
| `updateVideo(id, videoSourceId)` | 读出后改 `video` 写回 | 是 |
| `updateExportMode(id, mode)` | 读出后改 `exportMode` 写回 | 是 |
| `updatePosition(id, positionUs)` | 读出后改 `positionUs`/`position` 写回 | 是 |
| `delete(id)` | 删除整份 manifest | 不适用 |

结论：所有局部更新均为「读取整个 JSONObject → 修改单个字段 → 写回」，不会丢失 `frameRateFps`。`replace` 只由新建导入调用（`EditorViewModel` 仅一处），旧草稿不受影响。

### 2.3 FPS 严格解析边界测试与非法字段 warning 日志核查

- 发现偏差：B-01-A 的 `parseFrameRateFps` 对类型错误/超范围仅返回 null，未按契约 §5.5 记录诊断 warning。
- 在 B-01-A 已授权范围内做最小修复：
  - `parseFrameRateFps(record, onInvalid: (String) -> Unit = {})`：缺失与 JSON null 不触发诊断；非整数类型或超出 Int 范围触发 `onInvalid` 并返回 null。
  - `ProjectDraftStore.restore()` 传入回调，用 `Log.w("ProjectDraftStore", ...)` 记录 warning；不破坏旧草稿读取。
- 补充边界测试（`FrameRateJsonTest`）：
  - Int 边界值 `Int.MIN_VALUE` / `Int.MAX_VALUE` 被类型解析接受；
  - Long 在 Int 范围内的边界值安全转 Int，超范围拒绝；
  - Float 明确拒绝（不允许截断）；
  - 非法类型/超范围触发诊断回调，缺失/JSON null/合法值不触发；
  - 合法整数 29 由数据解析接受但不在 `OutputPresets.FRAME_RATES`（数据解析与业务校验分离）；
  - 合法 FPS 经 JSONObject 保存/读取一致。
- 未实现 FPS 业务合法性校验器（不在 B-01-B 范围，保持解析与业务分离）。

### 2.4 B-00 PASS WITH NOTES 审核结论归档

- 交接指令记录：B-00 审核结论为 **PASS WITH NOTES**。
- 仓库检索结果：`docs/optimization/ux-03-03-b/` 仅存在 R2.1.1 契约文档（01~06），**未发现独立的 B-00 验收报告原文与 NOTES 清单**。
- 处理：按「不伪造」原则，仅记录交接结论，NOTES 原文标记为「不可取得」，待人工回填核对；本阶段实施以 Rev.2.2 Final Patch 3 为唯一冻结契约。
- 未发现阻断 B-01-B 的已知 NOTES。

### 2.5 Android org.json 真机解析与草稿端到端持久化

- 本轮**未执行**真机/仪器化验证，不伪报通过；列入后续验收（见 `04-test-report.md`、`06-known-gaps.md`）。

## 3. B-01-B 实现内容

### 3.1 新增生产代码

| 文件 | 职责 |
|---|---|
| `domain/model/VerifiedOutputRegistry.kt` | Registry 快照（`version` + `records`），版本为整份 Registry 属性 |
| `domain/policy/ExportPolicyResolver.kt` | 决策顺序：Unsupported 前置 → 环境 → 防御性 → 24/25 FPS 门禁 → 通用矩阵 |
| `domain/policy/CapabilityStateMapper.kt` | `CapabilityQueryResult × VerifiedMatchResult → CapabilityState?` 双维度映射 |
| `domain/policy/VerifiedRecordLookup.kt` | 五要素查找、Supported 编码器过滤、0/1/多候选结果、版本校验 |
| `domain/policy/EncoderIdentityNormalizer.kt` | 编码器去重、同名不同硬件冲突、稳定排序 |
| `domain/policy/VerifiedOutputRecordOrder.kt` | 记录/候选稳定排序（§4.6.6 / §4.7.1） |
| `domain/policy/DeviceEnvironmentResolutionMapper.kt` | 编码器规范化 → `Ready`；冲突 → `Incomplete` |

### 3.2 修改已有文件

| 文件 | 修改 |
|---|---|
| `data/settings/ProjectDraftStore.kt` | `parseFrameRateFps` 增加 `onInvalid` 诊断回调；`restore()` 记录 warning 日志 |

### 3.3 新增测试

`ExportPolicyResolverTest`、`CapabilityStateMapperTest`、`VerifiedRecordLookupTest`、`EncoderIdentityNormalizerTest`、`VerifiedOutputRecordOrderTest`、`DeviceEnvironmentResolutionMapperTest`；扩展 `FrameRateJsonTest`。共新增 43 个 JVM 用例。

## 4. 关键技术决策

1. **决策顺序唯一实现**在 `ExportPolicyResolver.resolve`；状态转换不分散到数据类。
2. **Unsupported 最高优先级**：在读取环境、匹配、FPS 之前直接返回 `Resolved(Block)`，覆盖全部环境/匹配/FPS/规格类别组合。
3. **PendingDecision 不自动降级**：`QueryFailed + Matched`、`NotQueried + Matched`、三种 `Ambiguous` 组合统一返回 `PendingDecision`；`decisionId` 对 `Ambiguous` 使用契约冻结值 `"ambiguous-encoder-match"`，其余两个使用 `"query-failed-matched"` / `"not-queried-matched"`（契约未固定字符串，见 `06-known-gaps.md`）。
4. **CapabilityState 的 Ambiguous 组合**：契约 §9.2 标为「待判定」，五态枚举无对应值，映射函数返回 `null`，不静默转为 `Available`/`Unverified`。
5. **RegistryVersion 不写入记录**：版本作为 `VerifiedOutputRegistry` 快照属性与查找上下文；快照版本与当前版本不一致时返回 `NotMatched`。
6. **稳定排序**：所有排序使用显式比较器，不依赖 Registry 输入顺序、`MediaCodecList` 顺序或 Map/Set 遍历顺序。
7. **未实现任何哈希/序列化**：`RegistryVersion.contentHash` 仅作为字段候选来源，不计算 SHA-256、不做规范化序列化。

## 5. 构建与测试结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | SUCCESS：311 个 JVM 测试，0 失败，0 错误，0 跳过（基线 268，新增 43） |
| `./gradlew :app:assembleDebug` | SUCCESS |
| `./gradlew :app:lintDebug` | SUCCESS；报告 111 条均为既有 warning/note（无 error），未命中本轮改动文件 |

## 6. 状态汇总

| 项目 | 状态 |
|---|---|
| ExportPolicyResolver 与决策顺序 | PASS |
| CapabilityQueryResult/CapabilityState/VerifiedMatchResult/ExportPolicyResolution 映射 | PASS |
| VERIFIED 记录匹配规则（含 RegistryVersion 校验、Supported 过滤） | PASS |
| EncoderIdentity 去重/冲突/稳定排序 | PASS |
| Ambiguous.candidates 稳定排序 | PASS |
| 纯 JVM 自动化测试 | PASS |
| 原有 268 项测试回归 | PASS |
| Debug 构建 | PASS |
| Lint | PASS（无新增问题） |
| 生产导出路径未受影响 | PASS（未改动） |
| Registry contentHash / 规范化序列化 | 未实施（按契约暂缓） |
| B-01-C 内容 | 未实施 |
| Android org.json 真机解析 | NOT TESTED |
| 草稿端到端持久化（真机/仪器化） | NOT TESTED |
| B-00 验收报告原文归档 | 不可取得原文（明确标记） |
