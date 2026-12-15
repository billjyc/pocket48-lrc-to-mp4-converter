# Registry 稳定序列化规范候选方案（PROPOSAL）

> 状态：**PROPOSAL**，未冻结，未实施，不自动转为 DECIDED。
> 契约 §4.7.3 标记为 Technical Contract Gap；本阶段仅输出方案供技术负责人裁决。

## 1. 目标

为 `RegistryVersion.contentHash` 提供确定性字节输入，满足：相同 Registry 内容 → 相同 `contentHash`；内容/`schemaVersion` 变化 → `contentHash` 变化；跨平台（JVM/Android）一致。

## 2. 候选方案（规范化 JSON → UTF-8 → SHA-256）

### 2.1 序列化格式：JSON

采用**规范化 JSON**（Canonical JSON 风格），而非自定义二进制拼接：

- 无注释、无尾随逗号、无多余空白（紧凑输出）。
- 顶层对象字段顺序固定。
- 全部字符串按 JSON 规范转义。

### 2.2 顶层结构

```text
canonical(schemaVersion) + canonical(records)
```

具体为单层 JSON 对象：

```json
{"schemaVersion":"1","records":[<record1>, <record2>, ...]}
```

- `schemaVersion` 与所有数值字段一律以**十进制字符串**序列化（见 §2.5）。
- `records` 使用 §2.3 稳定排序后的顺序。

### 2.3 records 稳定排序（§4.7 继承，不含新增字段）

主要顺序：`device → spec → mode → encoder → verifiedAtUtc`；
tie-breaker：`environment → evidenceRef`。

字段内部比较沿用 B-01-B `VerifiedOutputRecordOrder` 的既有确定性规则（String UTF-16 字典序、Boolean `false<true`、数值按数值比较、List 逐项、nullable `null` 在前）。

### 2.4 字段序列化顺序（每个 record）

按声明顺序输出：

```text
device → environment → encoder → spec → mode → evidenceRef → verifiedAtUtc
```

嵌套对象递归规范化：

- `DeviceIdentity`：`manufacturer → model → androidApi`
- `DeviceEnvironmentFingerprint`：`buildFingerprint → avcEncoders → media3Version → pipelineVersion`
- `EncoderIdentity`：`codecName → hardwareAccelerated`
- `OutputSpec`：`width → height → fps`
- `avcEncoders` 先按 `codecName → hardwareAccelerated` 规范化排序

### 2.5 数值序列化

- 所有整数（`Int`/`Long`）以**十进制字符串**输出，无前导零、无符号歧义。
- `Boolean` 输出 JSON `true`/`false`。
- 统一约定：负数使用 `-` 前缀。

### 2.6 String 与 null 区分

- String 按 JSON 标准转义（`"` `\` 控制字符、Unicode 转义）。
- `null` 使用 JSON `null` 字面量，与字符串 `"null"` 天然区分（JSON 类型层区分，不靠拼接分隔符）。
- 建议不引入 Unicode 归一化（NFC/NFD）；如需要，应显式指定并影响所有 String 字段。

### 2.7 字符编码

- 规范化 JSON 字符串以 **UTF-8** 编码后喂给 **完整 SHA-256**，不截断（展示时另取前缀）。

### 2.8 版本化

- 顶层 JSON 对象的 `schemaVersion` 本身已表达结构版本；`contentHash` 不单独加魔数。
- 若未来需要区分「哈希算法版本」，可引入独立的 `hashVersion` 字段（需另行确认）。

## 3. 需要技术负责人确认的问题（对应 §4.7.3）

1. 序列化格式：**JSON**（本方案）还是 CBOR/二进制？
2. String 转义与 Unicode 归一化规则（是否做 NFC/NFD）。
3. 字符编码是否统一 **UTF-8**。
4. 嵌套对象字段顺序是否固定为**字段声明顺序**（本方案假设）。
5. 数值是否统一**十进制字符串**（避免 Int/Long 边界与平台差异）。
6. `null` 与字符串 `"null"` 区分：是否接受 JSON 类型层区分（本方案假设）。
7. 是否引入独立的 `hashVersion` 字段。

## 4. 与冻结契约的关系

- 本方案不改变 `RegistryVersion(schemaVersion, contentHash)` 数据结构。
- 不向 `VerifiedOutputRecord` 增加 `registryVersion`。
- 冻结后，`contentHash` 计算器才可作为 B-01 已验收内容实现。
