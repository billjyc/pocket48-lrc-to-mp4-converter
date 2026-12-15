# UX-03-03-B-01-B 策略矩阵覆盖报告

实现：`app/src/main/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyResolver.kt`
测试：`app/src/test/java/com/pockt48/lrc_to_cc_video/domain/policy/ExportPolicyResolverTest.kt`

## 1. 决策顺序（§3.5.1 / §9.1）

```text
1. 前置硬禁止：CapabilityQueryResult == Unsupported → Resolved(Block)
2. 第一层：EnvironmentResolution.Pending → Resolved(ResolveThenDecide)
            EnvironmentResolution.Incomplete → Resolved(Block)
            Ready → 继续
3. 第二层：VerifiedMatchResult.EnvironmentPending → Resolved(ResolveThenDecide)（全部 FPS）
            VerifiedMatchResult.EnvironmentIncomplete → Resolved(Block)（全部 FPS）
4. 第三层：仅 fps ∈ {24, 25}
            Matched → 通过门禁，进入第四层
            NotMatched → Resolved(Block)
            Ambiguous → PendingDecision("ambiguous-encoder-match", ...)
5. 第四层：通用矩阵（§9.2）
```

测试 `unsupportedAlwaysReturnsBlockAcrossTheFullCrossMatrix` 对 15 组
`EnvironmentResolution × VerifiedMatchResult` × `{24,25,30,50,60}` ×
`{StandardPreset, Historical, Custom}` 逐项断言 `Resolved(Block)`，测试内计数断言 `225`。

## 2. 通用矩阵（§9.2）实现与测试

| 环境 | 声明查询 | 验证匹配 | 标准预设 | 历史/自定义 | 测试覆盖 |
|---|---|---|---|---|---|
| Ready | NotQueried | NotMatched | Resolved(ResolveThenDecide) | Resolved(ResolveThenDecide) | 矩阵测试 × 3 FPS |
| Ready | NotQueried | Matched | PendingDecision("not-queried-matched") | 同左 | 矩阵测试 × 3 FPS |
| Ready | NotQueried | Ambiguous | PendingDecision("ambiguous-encoder-match") | 同左 | 矩阵测试 × 3 FPS |
| Ready | QueryFailed | NotMatched | Resolved(AllowWithWarning) | Resolved(AllowWithWarning) | 矩阵测试 × 3 FPS |
| Ready | QueryFailed | Matched | PendingDecision("query-failed-matched") | 同左 | 矩阵测试 × 3 FPS |
| Ready | QueryFailed | Ambiguous | PendingDecision("ambiguous-encoder-match") | 同左 | 矩阵测试 × 3 FPS |
| Ready | Unsupported | 任意 | Resolved(Block) | Resolved(Block) | 矩阵测试 + 225 前置硬禁止 |
| Ready | Supported | NotMatched | Resolved(Block) | Resolved(AllowWithWarning) | 矩阵测试 × 3 FPS |
| Ready | Supported | Matched | Resolved(Allow) | Resolved(Allow) | 矩阵测试 × 3 FPS |
| Ready | Supported | Ambiguous | PendingDecision("ambiguous-encoder-match") | 同左 | 矩阵测试 × 3 FPS |

矩阵测试循环：`{30, 50, 60}` × 12 行 × `{StandardPreset, Historical, Custom}` = 108 组断言。

## 3. 测试门禁逐项对照

| 门禁要求 | 测试方法 | 结果 |
|---|---|---|
| 225 个 Unsupported 参数化断言 | `unsupportedAlwaysReturnsBlockAcrossTheFullCrossMatrix`（内含 `assertEquals(225, assertions)`） | PASS |
| 10 组防御性组合（24/25/30/50/60 × EnvironmentPending/Incomplete） | `defensiveEnvironmentMatchHandlingCoversAllFrameRatesBeforeTheFpsGate`（内含计数 10） | PASS |
| 环境先于防御性与 FPS（§3.5.3 B 组 11/12） | `environmentStateTakesPrecedenceBeforeDefensiveChecksAndFpsGate` | PASS |
| 24/25 FPS 非 Matched → Block（C 13，覆盖三种规格类别与四类查询） | `fpsGateBlocksUnmatched24And25AcrossQueryStatesAndSpecCategories` | PASS |
| 24/25 FPS Ambiguous → PendingDecision（C 14） | `fpsGateMapsAmbiguousToPendingDecisionForAllNonUnsupportedQueries` | PASS |
| 24/25 FPS Matched 进入通用矩阵（C 15~18） | `fpsGateLetsMatchedContinueIntoTheGeneralMatrix` | PASS |
| Custom 不绕过 24/25 门禁（E 34） | `customEntryCannotBypassFpsGateAndCompatibilityRulesHold` | PASS |
| QueryFailed + NotMatched → AllowWithWarning（E 35 / D-007） | 同上 | PASS |
| 30 FPS Historical Unverified → AllowWithWarning（E 36 / PD-6） | 同上 | PASS |
| 通用矩阵（30/50/60 × 规格类别 × 查询 × 匹配） | `generalMatrixMatchesSection92ForAllNonGatedFrameRates` | PASS |
| PendingDecision 不被转为 Allow/决定态 | `pendingDecisionIsNeverSilentlyConvertedIntoAnAllowOrDecidedPolicy` | PASS |

## 4. PendingDecision 常量

| 组合 | decisionId | 说明 |
|---|---|---|
| Ambiguous（24/25 门禁或通用矩阵） | `ambiguous-encoder-match` | 契约 §4.6.3 冻结值 |
| QueryFailed + Matched | `query-failed-matched` | 契约未固定字符串，实现自描述常量 |
| NotQueried + Matched | `not-queried-matched` | 契约未固定字符串，实现自描述常量 |

## 5. 未覆盖项说明

- 业务执行层二次校验、真实导出拦截、UI 按钮状态：不在 B-01-B 范围（禁止修改导出执行路径/UI）。
- 缓存与竞态保护、`VerificationCacheKey`：属后续阶段（B-01-C）。
