# UX-03-03-B-01-D 黄金向量与拒绝向量测试报告

## 1. 黄金测试向量（§2，逐字节比较文本与 SHA-256）

实现：`app/src/test/java/com/pockt48/lrc_to_cc_video/domain/registry/RegistrySerializerTest.kt`（10 用例）。

| 向量 | 说明 | 比较方式 | 结果 |
|---|---|---|---|
| 2.1 empty | 合法空 Registry，版本 1 | 文本 + SHA-256 | PASS |
| 2.2 single_record | 单记录合成夹具 | 文本 + SHA-256 | PASS |
| 2.3 multi_record_sorted | 历史字节级向量（正式入口拒绝） | 文本 + SHA-256（仅序列化单元） | PASS |
| 2.4 unicode_null_special | 历史字节级向量（正式入口拒绝） | 文本 + SHA-256（仅序列化单元） | PASS |
| 2.5 schema_version_2 | 仅 schemaVersion 1→2 | 文本 + SHA-256 | PASS |
| 2.6 multi_record_valid | 同环境两编码器，双记录 | 文本 + SHA-256 | PASS |
| 2.7 unicode_valid | DEL/斜杠/引号/反斜杠/控制字符/补充平面/NFC-NDF 不合并/小写转义 | 文本 + SHA-256 | PASS |
| 2.8 literal_null | buildFingerprint 由 JSON null 改为字符串 "null" | 文本 + SHA-256 | PASS |
| 2.9 single_field_changed | 仅改 evidenceRef | 文本 + SHA-256 | PASS |

所有 SHA-256 与契约预期一致（`dc57290c…`、`04822531…`、`85d83e87…`、`74b268eb…`、`1c340824…`、`7a890034…`、`39802acb…`、`dd1bb630…`、`a0d8e712…`）。

## 2. 拒绝与行为向量（§3）

实现：`app/src/test/java/com/pockt48/lrc_to_cc_video/domain/registry/RegistrySnapshotBuilderTest.kt`（17 用例）。

| ID | 场景 | 结果 |
|---|---|---|
| R01 | 完全相同重复记录 → 拒绝 | PASS |
| R02 | 环境编码器重排/加同身份重复后规范化重复 → 拒绝 | PASS |
| R03 | 孤立高代理项 0xD800 → 拒绝 | PASS |
| R04 | 孤立低代理项 0xDC00 → 拒绝 | PASS |
| R05 | 同名不同硬件属性冲突 → 拒绝 | PASS |
| R06 | 2.3 原始向量（encoder 不属于环境）→ 正式快照拒绝 | PASS |
| R07 | 2.4 原始向量（buildFingerprint/media3Version 均 null）→ 拒绝 | PASS |
| R08 | 空编码器 / pipelineVersion=0 / -1 → 拒绝 | PASS |
| R09 | 记录/编码器重排与同身份重复 → 与 2.6 同版本 | PASS |
| R10 | 同查找键不同 evidenceRef → 不合并，保留两条 | PASS |
| R11 | 合法代理对拆为孤立码元/反序 → 拒绝 | PASS |
| R12 | 失败不发布快照，与合法空 Registry 区分 | PASS |

## 3. 补充行为（§4 门禁）

| 行为 | 测试 | 结果 |
|---|---|---|
| 排序 tie-breaker（environment、evidenceRef） | 复用 `VerifiedOutputRecordOrder`，多记录排序验证 | PASS |
| UTF-16 顺序 / 数值比较 / null 顺序 / 列表前缀 | 2.3/2.6 排序 + 契约既有排序测试 | PASS |
| 不同输入排列 | `reorderedRecordsAndEncodersProduceSameVersion`、`repeatedBuildsProduceIdenticalVersionAndRecords` | PASS |
| 多轮运行确定性 | `repeatedBuildsProduceIdenticalVersionAndRecords` | PASS |
| 返回快照与原始输入集合修改隔离 | `publishedSnapshotIsIsolatedFromMutableInput` | PASS |
| 单字段变化导致哈希变化 | 2.2/2.9、2.5、2.8 | PASS |

## 4. 说明

- 黄金向量期望值取自修订契约（独立 Python/OpenSSL 生成），非待测实现生成。
- 字节级非法样本（2.3/2.4）仅调用 `RegistrySerializer.canonicalText` 验证字节；正式入口 `VerifiedOutputRegistry.build` 对它们拒绝（R06/R07）。
- Android/JVM 跨平台字节一致性未在 Android 运行时验证，未标 PASS（见 `03`）。
