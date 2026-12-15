# Registry 稳定序列化规范（DECIDED，已批准）

- 阶段：UX-03-03-B-01-D（Registry 技术契约收口）。
- 基础：B-01 Closeout 的 `02-registry-serialization-final-proposal.md`，以及 R2.1.1 Rev.2.2 Final Patch 3 §4.7、§6、D-038/D-039。
- 状态：**DECIDED（已批准）**。本文补足 §4.7.3 的字节规范缺口；仅将该缺口转为 DECIDED，其余 PENDING / UNCONFIRMED 原样保留。
- 批准后仅将本规范所覆盖的 Registry 字节表示缺口转为 DECIDED；其余 PENDING / UNCONFIRMED 原样保留。不新建 R2.1.2 或 Rev.2.3。

## 1. 规范

### 1.1 输入与输出

输入为显式 `schemaVersion: Int` 与 `List<VerifiedOutputRecord>`。输出为规范化 UTF-8 字节及 `RegistryVersion(schemaVersion, contentHash)`；`contentHash` 不参与自身输入，记录中不新增 `registryVersion`。

顶层唯一结构为 `{"schemaVersion":"1","records":[...]}`（示例版本 1）。允许合法空 Registry。固定字段顺序、无额外字段、无空白、无 BOM、无尾随换行、无注释、无尾随逗号。此格式是项目自定义规范化 JSON，不声称符合 RFC 8785。哈希输入不是原始资源文件字节，也不是两个独立 JSON 片段的拼接。

### 1.2 字符编码与唯一转义

UTF-8，无 BOM。逐个 Unicode 标量处理字符串；在 JVM 上先验证 UTF-16 代理项配对。孤立高代理项或低代理项一律拒绝，不生成哈希、不替换为 U+FFFD。合法补充平面字符转为对应高低代理对，各自用小写 `\u` 转义。

| 输入 | 唯一输出（字符串内容） |
|---|---|
| 双引号 | `\"` |
| 反斜杠 | `\\` |
| U+0008 / 0009 / 000A / 000C / 000D | `\b` / `\t` / `\n` / `\f` / `\r` |
| 其余 U+0000–001F | `\u00xx`（四位小写 hex） |
| U+0020–007E（除双引号、反斜杠） | 原样，包括 `/` |
| U+007F（DEL） | `\u007f` |
| U+0080–FFFF（非代理项） | `\uxxxx`（四位小写 hex） |
| U+10000–10FFFF | 对应两个小写四位 `\u` 转义，如 `\ud83c\udfb5` |

不进行 NFC/NFD、大小写折叠、trim、Locale 转换或任何隐式字符串替换。最终输出仅含 ASCII 字节（UTF-8 的子集）。禁止依赖不同平台 JSON writer 的默认转义策略。所有 String 字段均适用本规则。

### 1.3 数值、布尔值及 null

所有整数按其数学值输出十进制 JSON **字符串**：`"0"`、`"31"`、`"-1"`。不得有正号、前导零、小数、指数或负零；不得通过浮点数中转。Boolean 为原生 `true`/`false`；nullable 字段始终显式输出 JSON `null`，不得省略，也不得用字符串 `"null"` 代替。以上为字节规则，不扩大业务允许值域。

### 1.4 固定字段序列

以下顺序为协议常量，不依赖 Kotlin 反射、属性声明调整、Map 遍历或 JSON 库：

| 对象 | 字段顺序 |
|---|---|
| 顶层 | schemaVersion → records |
| VerifiedOutputRecord | device → environment → encoder → spec → mode → evidenceRef → verifiedAtUtc |
| DeviceIdentity | manufacturer → model → androidApi |
| DeviceEnvironmentFingerprint | buildFingerprint → avcEncoders → media3Version → pipelineVersion |
| EncoderIdentity | codecName → hardwareAccelerated |
| OutputSpec | width → height → fps |

`mode` 使用现有枚举名称 `Composition` / `PureDanmu`，不使用 ordinal、显示文本或本地化名称。`verifiedAtUtc` 保留原字符串，不重新格式化、补毫秒或转换时区。时间业务合法性仍按既有记录审核规则；本文只冻结字节表示。

### 1.5 规范化与记录排序

先对每条记录的环境编码器列表进行既有两字段规范化，再对记录进行排序。比较字段顺序：

```text
device(manufacturer, model, androidApi)
→ spec(width, height, fps)
→ mode(name)
→ encoder(codecName, hardwareAccelerated)
→ verifiedAtUtc
→ environment(buildFingerprint, avcEncoders, media3Version, pipelineVersion)
→ evidenceRef
```

- 字符串按原始 UTF-16 码元字典序（无 Locale），不是转义后的文本排序。
- 整数按数值，Boolean `false < true`，nullable `null` 在前。
- 列表逐项比较，公共前缀相同则较短列表在前。
- `avcEncoders` 完全相同身份去重，再按 `codecName → hardwareAccelerated` 排序；同名不同硬件属性冲突，不构造正式有效环境。
- 正式 Registry 的完全重复记录（**环境规范化后**全部七字段相等）一律拒绝，不静默去重。不同证据或其他字段不同的记录不因相同查找键而合并；仍遵循现有 0/1/多候选契约，不擅自选择第一条。

### 1.6 正式 Registry 有效性与一致快照

正式快照必须满足既有审核要求，包括环境完整性（编码器列表非空、pipelineVersion > 0、buildFingerprint 或 media3Version 至少一个非 null、无身份冲突），以及记录编码器属于其规范化环境编码器集合。样例数据不构成真机 VERIFIED 证据。既有规格、设备、记录审核规则不变。

先验证输入及规范化，再构建同一个逻辑快照，由它生成规范化字节、计算版本并提供查找记录。对外发布前一次性完成所有步骤；验证失败不生成可用版本、不发布新快照、不用假版本或未经验证的空 Registry 代替错误数据。合法空 Registry 与加载失败必须区分。

快照内 records、环境编码器列表及嵌套集合须防御性隔离，不能因调用方修改原始集合或返回集合而改变已发布版本对应的数据。仅有 Kotlin `List` 或 `toList()` 不构成深不可变证明。Registry 版本与记录必须原子读取为同一快照；禁止分别读取可变版本源和记录源造成 TOCTOU。缓存/查找消费同一快照，失效后不得发布旧请求结果；Registry A→B→A 仍须使用已有请求代际保护。

候选规范中的字节级测试可单独调用内部序列化单元，但正式入口必须经过验证；不得为测试加入生产验证绕过入口。本地 Bootstrap 结果不自动写入正式 Registry。

### 1.7 哈希

对完整规范化文本的 UTF-8 字节计算完整 SHA-256，输出 64 个小写十六进制字符（包括前导零）。`schemaVersion` 必须参与输入；不新增 `hashVersion`。禁止 `hashCode()`、时间戳、随机值、内存地址、字符串分隔符拼接替代哈希。相同规范化内容必得相同版本；内容变更应改变哈希（不声称密码学上绝无碰撞）。

## 2. 黄金测试向量

以下均为合成测试夹具。代码块中的单行文本是**实际哈希输入**，不含 Markdown 围栏及行末换行。`utf8_hex` 是该行完整字节的十六进制表达。原有五组预期值均独立重算核对；新增值由独立 Python 标准库生成并用 OpenSSL 复核，不依赖未来 Kotlin 实现。字节级向量不代表业务有效记录或真实设备测试结果。

### 2.1 empty

合法空 Registry，版本 1。

规范化文本（34 bytes）：
```text
{"schemaVersion":"1","records":[]}
```

utf8_hex：
```text
7b22736368656d6156657273696f6e223a2231222c227265636f726473223a5b5d7d
```

sha256：
```text
dc57290c71844032b4fe3dc9ab4c49b1e2d0a1bc32c6c51e464d31f8be9f62e8
```

### 2.2 single_record

结构有效的单记录合成夹具。

规范化文本（517 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

sha256：
```text
048225311297eb0079869cf66ad48fc6472a664c9da4df18d31a9fbad0fac848
```

### 2.3 multi_record_sorted（历史字节级向量）

保留原向量；第二条记录的 encoder 不属于其环境集合，正式入口必须拒绝。仅测试字节序列化。

规范化文本（998 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"},{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:01Z"}]}
```

sha256：
```text
85d83e874c7970fd238a2f7dc1d177e10916225ddc6080532b5a5ade30895072
```

### 2.4 unicode_null_special（历史字节级向量）

保留原向量；两个补充环境字段均为 null，正式入口必须拒绝。仅测试字节序列化。

规范化文本（540 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":null,"avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":null,"pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"854","height":"480","fps":"24"},"mode":"PureDanmu","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 \"\u5f15\u7528\" \\ \u6362\u884c\n","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

utf8_hex：
```text
7b22736368656d6156657273696f6e223a2231222c227265636f726473223a5b7b22646576696365223a7b226d616e756661637475726572223a22485541574549222c226d6f64656c223a224e4f482d414e3030222c22616e64726f6964417069223a223331227d2c22656e7669726f6e6d656e74223a7b226275696c6446696e6765727072696e74223a6e756c6c2c22617663456e636f64657273223a5b7b22636f6465634e616d65223a224f4d582e686973692e766964656f2e656e636f6465722e617663222c226861726477617265416363656c657261746564223a747275657d5d2c226d656469613356657273696f6e223a6e756c6c2c22706970656c696e6556657273696f6e223a2231227d2c22656e636f646572223a7b22636f6465634e616d65223a224f4d582e686973692e766964656f2e656e636f6465722e617663222c226861726477617265416363656c657261746564223a747275657d2c2273706563223a7b227769647468223a22383534222c22686569676874223a22343830222c22667073223a223234227d2c226d6f6465223a225075726544616e6d75222c2265766964656e6365526566223a225c75386263315c75363336652d5c75643833635c7564666235205c225c75356631355c75373532385c22205c5c205c75363336325c75383834635c6e222c2276657269666965644174557463223a22323032362d31322d31355430303a30303a30305a227d5d7d
```

sha256：
```text
74b268ebafedc27434fb3bf352300af62ec9db277d419b792ca1e5d8fd0b3943
```

### 2.5 schema_version_2

仅 schemaVersion 由 1 改为 2；用作哈希协议测试，不表示生产加载器已经支持 schema 2。

规范化文本（517 bytes）：
```text
{"schemaVersion":"2","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

sha256：
```text
1c3408243fa40e6ef69a6439fa48e925d8cce421614a402e8b7f905cd269b28e
```

### 2.6 multi_record_valid

结构有效的两记录合成夹具：同一环境含两个编码器。将 records 和每条 avcEncoders 反转，或加入完全相同的编码器身份，规范化后必须得到本向量。两条记录均匹配时为 Ambiguous，不自动放行。

规范化文本（1132 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-1","verifiedAtUtc":"2026-12-15T00:00:00Z"},{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"c2.android.avc.encoder","hardwareAccelerated":false},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:01Z"}]}
```

sha256：
```text
7a890034193751bbd3322265c9c7bd9bad2c0e7ac17d7ca84545c8986bdddd38
```

### 2.7 unicode_valid

结构有效的序列化合成夹具（media3Version 非 null）；覆盖 DEL、斜杠、引号、反斜杠、控制字符、补充平面、NFC/NFD 不合并与小写转义。

规范化文本（579 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":null,"avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 / \"\u5f15\u7528\" \\ \u007f \u0000\u0001\b\t\n\f\r \u00e9 e\u0301","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

utf8_hex：
```text
7b22736368656d6156657273696f6e223a2231222c227265636f726473223a5b7b22646576696365223a7b226d616e756661637475726572223a22485541574549222c226d6f64656c223a224e4f482d414e3030222c22616e64726f6964417069223a223331227d2c22656e7669726f6e6d656e74223a7b226275696c6446696e6765727072696e74223a6e756c6c2c22617663456e636f64657273223a5b7b22636f6465634e616d65223a224f4d582e686973692e766964656f2e656e636f6465722e617663222c226861726477617265416363656c657261746564223a747275657d5d2c226d656469613356657273696f6e223a22312e31312e31222c22706970656c696e6556657273696f6e223a2231227d2c22656e636f646572223a7b22636f6465634e616d65223a224f4d582e686973692e766964656f2e656e636f6465722e617663222c226861726477617265416363656c657261746564223a747275657d2c2273706563223a7b227769647468223a2231323830222c22686569676874223a22373230222c22667073223a223330227d2c226d6f6465223a22436f6d706f736974696f6e222c2265766964656e6365526566223a225c75386263315c75363336652d5c75643833635c7564666235202f205c225c75356631355c75373532385c22205c5c205c7530303766205c75303030305c75303030315c625c745c6e5c665c72205c753030653920655c7530333031222c2276657269666965644174557463223a22323032362d31322d31355430303a30303a30305a227d5d7d
```

sha256：
```text
39802acb28efb27328fc53115d07482360c5810ef0e120710e91ae9eb7be4fdc
```

### 2.8 literal_null

仅将 2.7 的 buildFingerprint 从 JSON null 改为字符串 "null"；字节和哈希必须不同。

规范化文本（581 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"null","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"\u8bc1\u636e-\ud83c\udfb5 / \"\u5f15\u7528\" \\ \u007f \u0000\u0001\b\t\n\f\r \u00e9 e\u0301","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

sha256：
```text
dd1bb630bcd81a88e9890a6252cde1a2a9fcafa9da7fa75009c77ecfd596a46d
```

### 2.9 single_field_changed

仅修改 2.2 的 evidenceRef，版本必须变化。

规范化文本（517 bytes）：
```text
{"schemaVersion":"1","records":[{"device":{"manufacturer":"HUAWEI","model":"NOH-AN00","androidApi":"31"},"environment":{"buildFingerprint":"HUAWEI/NOH-AN00/...:31","avcEncoders":[{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true}],"media3Version":"1.11.1","pipelineVersion":"1"},"encoder":{"codecName":"OMX.hisi.video.encoder.avc","hardwareAccelerated":true},"spec":{"width":"1280","height":"720","fps":"30"},"mode":"Composition","evidenceRef":"evidence-2","verifiedAtUtc":"2026-12-15T00:00:00Z"}]}
```

sha256：
```text
a0d8e712d3363334c198f104f0764381df12a3e572d47947144896313ea4c52c
```

## 3. 拒绝与行为向量（无预期哈希）

| ID | 输入构造（以 §2 合成数据为基准） | 预期 |
|---|---|---|
| R01 | 2.2 的 records 重复一条完全相同记录 | 拒绝正式快照；无版本发布 |
| R02 | R01 的第二条只改变环境编码器顺序或增加同身份重复项 | 规范化后重复，拒绝 |
| R03 | 2.2 的 evidenceRef 含孤立 UTF-16 高代理项 0xD800 | 拒绝；不替换、不哈希 |
| R04 | 同上，孤立低代理项 0xDC00 | 拒绝 |
| R05 | 2.2 的环境新增同 codecName、hardwareAccelerated 相反的项 | 身份冲突，拒绝 |
| R06 | 2.3 原始向量 | 字节单测可用；正式快照拒绝 |
| R07 | 2.4 原始向量 | 字节单测可用；正式快照拒绝 |
| R08 | 2.2 的环境编码器清空 / pipelineVersion=0 或 -1（分别测试） | 拒绝 |
| R09 | 2.6 任意记录排列、编码器排列及同身份重复项 | 与 2.6 规范化文本和哈希完全一致 |
| R10 | 2.6 记录相同但 evidenceRef 不同（仍符合既有审核） | 不静默合并；按排序保留并按候选数量匹配 |
| R11 | 2.7 的合法代理对拆为孤立码元或反序代理项 | 拒绝 |
| R12 | 资源加载失败或版本与记录不一致 | 不发布新快照；不得伪装为 2.1 的合法空 Registry |

## 4. 实现与验收门禁（批准之后执行）

- [x] 已由负责人批准本文（2026-12-15，收口修订版 §4 实施与验收门禁）。
- [ ] 只实现 Registry 规范化、校验、序列化、哈希和一致快照所需最小代码；不改产品策略、编码器身份字段或导出路径。
- [ ] JVM 测试逐字节比较 §2 的预期文本与 SHA-256；有效样本通过正式入口，字节级非法样本仅测试内部序列化单元且正式入口拒绝。不得用待测实现自身生成预期值。
- [ ] §3 拒绝与行为向量全部覆盖；补充排序 tie-breaker（environment、evidenceRef）、UTF-16 顺序、数值比较、null 顺序、列表前缀、不同输入排列、多轮运行。
- [ ] 对每个参与哈希的字段分别构造保持业务有效的单字段变化，或明确属于字节级测试，验证实际输入与哈希变化；规范化等价变化不要求哈希变化。
- [ ] 验证返回快照与原始输入的集合修改隔离、版本和 records 同源、缓存版本隔离与失效竞态；沿用 B-01 Closeout 的 Mutex/代际机制，不声称已经通过真实多线程验收。
- [ ] 回归现有 347 项 JVM 测试及新增测试；执行 `:app:testDebugUnitTest`、`:app:assembleDebug`、`:app:lintDebug`，记录实际结果。Android/JVM 跨平台字节一致性需另行在 Android 运行时验证，未执行不标 PASS。
- [ ] Git 变更证明须含实际基线、前后状态、完整未跟踪清单及内容差异；不自动 commit，不覆盖已有未提交修改。

## 5. 权威关系与后续边界

本文是 §4.7.3 的补充候选契约。经明确批准后，才可作为该缺口的实施依据；审批记录应同步引用到原契约的 Technical Contract Gap/准备度条目，不删除历史。保持 PD-1~PD-6、D-001~D-042、其他 PENDING/UNCONFIRMED、既有策略矩阵及编码器匹配规则不变。B-00 NOTES 原文不可取得的事实继续记录。

本次仅修订文档与独立测试向量，没有修改 Kotlin、Gradle、UI、ViewModel、MediaCodec、Media3、FFmpeg 或实际导出路径，没有执行项目构建、真机测试或 Git 操作。正式哈希实现尚未开始。批准后可实施 B-01-D 的代码部分；B-02 Android 适配、DI 和 ViewModel、B-02.5 独立 Bootstrap、B-03 UI、B-04 产物验证及 B-05 联合验收继续按原依赖推进。

**批准记录：已批准（负责人批准，2026-12-15；文档版本：收口修订版）。仅 Registry §4.7.3 字节表示缺口转 DECIDED。**
