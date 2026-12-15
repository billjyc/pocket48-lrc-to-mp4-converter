# UX-03-03-B-01-D 实施报告

- 阶段：UX-03-03-B-01-D（Registry 正式实现）。
- 基线：`main @ 26751422bf17ec51908dcfde274c7a973044d602`。
- 契约：`docs/optimization/ux-03-03-b-01-closeout/02-registry-serialization-final-proposal.md`（收口修订版，已批准转 DECIDED）。

## 1. 结论

**PASS**。按已批准的收口修订版实现 Registry 数据规范化、有效性校验、确定性 JSON 序列化、完整 SHA-256 contentHash 与一致不可变快照；黄金向量与拒绝向量全部通过；原有 347 项 JVM 测试回归通过。未重新设计领域模型/策略/缓存，未改 UI/ViewModel/生产导出路径/媒体引擎，未 commit。

## 2. 契约批准记录

- 批准来源：外部审核完成最终修订，负责人批准采用收口修订版 `02-registry-serialization-final-proposal.md`。
- 范围：仅将 Rev.2.2 Final Patch 3 §4.7.3 Registry 序列化字节表示缺口由 PROPOSAL 转 DECIDED；PD-1~PD-6、D-001~D-042、其他 PENDING/UNCONFIRMED 不变。
- 已在契约文档同步更新：标题状态 → DECIDED（已批准）、§4 首项打勾、文末批准记录填写（2026-12-15）。

## 3. 实现内容

### 3.1 新增文件（`domain/registry/`）

| 文件 | 职责 |
|---|---|
| `RegistrySerializer.kt` | 规范化 JSON 序列化（固定字段顺序、唯一转义、编码器规范化、记录排序）+ SHA-256 |
| `RegistrySnapshotBuilder.kt` | 正式快照构建：校验 → 规范化 → 排序 → 序列化 → 计算版本 → 发布 |
| `RegistryBuildResult.kt` | `Success(registry)` / `Failure(reason)` |
| `RegistryValidationException.kt` | 校验失败异常（映射为 Failure，不发布快照） |

### 3.2 修改文件

| 文件 | 修改 |
|---|---|
| `domain/model/VerifiedOutputRegistry.kt` | 新增 `companion.build(schemaVersion, records): RegistryBuildResult` 正式构建入口 |

### 3.3 关键实现点

1. **唯一转义**（§1.2）：逐个 UTF-16 码元处理；孤立高/低代理项抛异常（不替换、不哈希）；合法补充平面按代理对输出两个小写 `\uXXXX`；控制字符短转义；DEL→`\u007f`；0x20-0x7E（含 `/`）原样；0x80-FFFF 非代理项 `\uxxxx`；不做 NFC/NFD。
2. **数值**：整数输出十进制字符串；Boolean 原生 `true/false`；nullable 显式 `null`。
3. **字段顺序**：严格按契约固定顺序（顶层 schemaVersion→records；record/device/environment/encoder/spec）。
4. **规范化与排序**：复用 `EncoderIdentityNormalizer.normalize`（去重+排序+冲突检测）与 `VerifiedOutputRecordOrder.sortRecords`。
5. **有效性校验**：环境完整性（编码器非空、pipelineVersion>0、buildFingerprint/media3Version 至少其一非 null、无冲突）+ 记录编码器属于其规范化环境集合 + 完全重复记录拒绝。
6. **一致快照**：`build` 一次性完成校验/规范化/排序/序列化/哈希/发布；`records` 与 `version` 同源；防御性拷贝编码器列表与记录列表。
7. **哈希**：完整 SHA-256，64 小写十六进制；`schemaVersion` 纳入输入；未新增 `hashVersion`。

## 4. 构建与测试结果

| 命令 | 结果 |
|---|---|
| `./gradlew :app:testDebugUnitTest` | SUCCESS：374 个测试，0 失败，0 错误，0 跳过（基线 347，本轮 +27） |
| `./gradlew :app:assembleDebug` | SUCCESS |
| `./gradlew :app:lintDebug` | SUCCESS；111 条均为既有 warning/note（110 warning + 1 note），0 error；未命中本轮改动文件 |

## 5. 状态汇总

| 项目 | 状态 |
|---|---|
| Registry 数据规范化 | PASS |
| 有效性校验 | PASS |
| 确定性 JSON 序列化 | PASS |
| 完整 SHA-256 contentHash | PASS |
| 一致不可变快照 | PASS |
| 黄金向量与拒绝向量 | PASS（见 `02-golden-vector-test-report.md`） |
| 原有 347 项回归 | PASS |
| Debug 构建 / Lint | PASS |
| Android/JVM 跨平台字节一致性 | NOT TESTED（需 Android 运行时验证，见 `03`） |
| 生产 MediaCodec/编码器选择/UI/导出路径 | 未实施（禁止范围） |
| B-02/B-02.5/B-03 | 未实施（禁止范围） |
