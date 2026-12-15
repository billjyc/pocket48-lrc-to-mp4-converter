# UX-03-03-B-01-B 测试报告

## 1. 执行命令与结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | BUILD SUCCESSFUL；311 个测试，0 失败，0 错误，0 跳过 |
| `./gradlew :app:assembleDebug` | BUILD SUCCESSFUL |
| `./gradlew :app:lintDebug` | BUILD SUCCESSFUL；111 条均为既有 warning/note（110 warning + 1 note），0 error；未命中本轮改动/新增文件 |

测试基线：B-01-A 结束时 268 个 JVM 测试；本轮新增 43 个（新增 6 个测试类 38 个 + 扩展 `FrameRateJsonTest` 5 个），合计 311 个，全部通过。既有测试未删除、未弱化、未跳过。

## 2. 新增/扩展测试清单

| 测试类 | 用例数 | 覆盖点 |
|---|---:|---|
| `domain/policy/ExportPolicyResolverTest` | 9 | A 组 10 防御性组合、B 组环境前置、C 组 24/25 门禁、D 组 225 个 Unsupported 断言、E 组 Custom/D-007/PD-6、§9.2 通用矩阵（30/50/60 × 12 行 × 3 类别 = 108 断言）、PendingDecision 不静默转换 |
| `domain/policy/CapabilityStateMapperTest` | 4 | 双维度映射：NotQueried/QueryFailed/Unsupported 恒定；Supported+Matched→Available；Supported+无匹配→Unverified；Supported+Ambiguous→null（待判定） |
| `domain/policy/VerifiedRecordLookupTest` | 9 | 单条匹配、无候选、五要素逐项校验、环境未就绪、跨 RegistryVersion 不复用、多编码器 Ambiguous、Supported 过滤、QueryFailed/NotQueried 不过滤、歧义不为 Matched 且输入顺序无关 |
| `domain/policy/EncoderIdentityNormalizerTest` | 7 | 去重、同名不同硬件冲突、冲突名排序、不同编码器稳定排序、两字段模型不可表达场景、输入顺序无关、冲突非规范化结果 |
| `domain/policy/VerifiedOutputRecordOrderTest` | 7 | 两条/4 条候选全排列稳定排序、编码器排序、verifiedAtUtc、environment 各 tie-breaker、avcEncoders 逐项比较、evidenceRef |
| `domain/policy/DeviceEnvironmentResolutionMapperTest` | 2 | 规范化→Ready 且输入顺序无关；冲突→Incomplete |
| `data/settings/FrameRateJsonTest`（扩展） | 11（+5） | 新增：Int 边界、Long 边界、Float 拒绝、诊断回调触发/不触发、29 解析接受但业务预设拒绝、JSON 往返一致 |

合计新增 43 个用例。

## 3. FPS 严格解析专项

`parseFrameRateFps` 本轮最小修复后覆盖：

| 输入 | 解析结果 | 诊断回调 |
|---|---|---|
| 字段缺失 | null | 不触发 |
| JSON null | null | 不触发 |
| Int（含 `Int.MIN_VALUE` / `Int.MAX_VALUE`） | 原值 | 不触发 |
| Int 范围内 Long | 安全转 Int | 不触发 |
| 超出 Int 范围 Long | null | 触发 |
| String / Double / Float / Boolean / JSONObject / JSONArray | null | 触发 |
| 合法整数 29 | 29（数据层接受） | 不触发；业务层由 `OutputPresets.FRAME_RATES` 拒绝 |
| `put("frameRateFps", 60)` 读回 | 60 | 不触发 |

`ProjectDraftStore.restore()` 将诊断回调接入 `Log.w("ProjectDraftStore", ...)`。该日志路径属 Android 运行时，纯 JVM 单测仅验证回调与解析行为。

## 4. 回归

- 全量 `:app:testDebugUnitTest` 通过，无既有用例回归。
- 未修改既有测试断言或放宽校验。

## 5. NOT TESTED（未验证事项）

| 事项 | 状态 | 说明 |
|---|---|---|
| Android `org.json` 对文本解析整数字面量的装箱行为（§5.2 / §12.9） | NOT TESTED | 需真机/模拟器验证；本轮不伪报 |
| `ProjectDraftStore` 草稿端到端持久化（含 `frameRateFps` 保留） | NOT TESTED | 需 Android 仪器化测试；本轮仅做代码路径审计与纯 JVM 解析测试 |
| 真机 MediaCodec 能力探测、编码器选择 | 不在本阶段 | 禁止范围 |
| 导出执行路径与 UI 接线 | 不在本阶段 | 禁止范围 |
| 缓存键/竞态保护（B-01-C） | 未实施 | 见 `06-known-gaps.md` |
