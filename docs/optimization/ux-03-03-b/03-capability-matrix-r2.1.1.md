# UX-03-03-B-00-R2.1.1 · 分辨率 × FPS 能力矩阵（R2.1.1 修订）

- 阶段：UX-03-03-B-00-R2.1.1。
- 权威来源：`04-decision-log-r2.1.1.md`。
- 关系：本文档取代 R2/R2.1 旧版（旧版已移除）。
- 铁律：不虚构 VERIFIED；理论支持/模拟器/旧管线/缺编码器身份证据不标 VERIFIED。

## 1. 双维度状态语义（不变，P0-04）

| 声明能力（`CapabilityQueryResult`） | 验证证据（`VerifiedOutputRecord`） | 最终状态（`CapabilityState`） |
|---|---|---|
| NotQueried | — | NotQueried |
| QueryFailed | — | QueryFailed |
| Unsupported | — | Unsupported |
| Supported | Missing | Unverified |
| Supported | Matched（device+environment+encoder+spec+mode） | Available |

## 2. 设备与编码器身份（含环境指纹，P1-02）

| 设备 | DeviceIdentity | 已知 AVC 编码器 | 环境指纹 | 结论 |
|---|---|---|---|---|
| NOH-AN00 | HUAWEI / NOH-AN00 / 31 | `OMX.hisi.video.encoder.avc`（硬件） | 未记录（历史证据缺） | 1080p 无编码器绑定；环境指纹需补录 |
| OPPO PGFM10 | 未记录完整身份 | 未知 | 未记录 | 无验证记录 |
| Pixel 模拟器 | Google / 模拟器 / 36 | `c2.android.avc.encoder`（软件） | — | 不计入 |

- `VerifiedOutputRecord` 现要求 `environment`；历史证据均缺环境指纹 → 全部不能直接入册。

## 3. 15 组标准声明矩阵（模式无关）

当前全 **NotQueried**。B-01 实现后逐设备填 `CapabilityQueryResult`。

| # | 规格 | 声明能力 |
|---|---|---|
| 1–5 | 480p@24/25/30/50/60 | NotQueried |
| 6–10 | 720p@24/25/30/50/60 | NotQueried |
| 11–15 | 1080p@24/25/30/50/60 | NotQueried |

## 4. 30 组验证矩阵（15 × 2 模式）+ 24/25 FPS 硬门禁

- 声明能力全 NotQueried → 最终状态全 **NotQueried**（无任何满足新标准的验证记录）。
- **24/25 FPS（#1-2/6-7/11-12 共 12 格）**：即使将来查询为 Supported 且无验证，也因 PD-4 硬门禁保持 **Block**，不因历史/自定义/QueryFailed 放行。
- 30/50/60 FPS（18 格）：按 `resolvePolicy` 五态判定。

历史证据完整性（不变）：

| 证据 | 规格/模式 | 设备 | 编码器绑定 | 输出帧率断言 | ffprobe | 结论 |
|---|---|---|---|---|---|---|
| `28-export-comp-ffprobe.txt` | 1080p@30/Composition | ✅ | ❌ | ✅ | ✅ | 不入册 |
| `31/32/33-*-ffprobe.txt` | 1080p@30/PureDanmu | ✅ | ❌ | ✅ | ✅ | 不入册 |
| `CompositionEngineTest` | 720p@30/Composition | ✅ | ❌ | ❌ | ❌ | 不入册 |
| `PureDanmuWithVideoTest`(G11) | 720p@30/PureDanmu | ✅ | ❌ | ❌ | ❌ | 不入册 |
| `04-performance-results.csv` sampleB_720 | 720p/Composition | ✅ | ✅ `OMX.hisi.video.encoder.avc` | ❌ | ❌ | 编码器名真实，非完整验证 |

## 5. 自定义尺寸规则（P0-03/PD-6）

- 按需 `supports(w,h,fps)` 查询；无验证记录 → Unverified；导出策略按 PD-6（AllowWithWarning）。
- 规范化：`Custom(1920,1080)` 与标准预设等价，24/25 FPS 仍受硬门禁（Custom 不能绕过）。

## 6. Bootstrap 首次验证计划（B-02.5，P1-03）

NOH-AN00 独立验证引导（九步，见 01-R2.1.1 §5）：

1. 记录 DeviceIdentity + DeviceEnvironmentFingerprint；
2. 查询候选 AVC 编码器（预期 `OMX.hisi.video.encoder.avc`）；
3. 独立测试 `EncoderSelector` 指定候选；
4. 测试导出（1080p@30、720p@30，分别 PureDanmu/Composition）；
5. 捕获实际编码器（独立测试机制，绑定任务 ID）；
6. 产物验证（MediaExtractor + ffmpeg 解码）；
7. 归档证据（含环境指纹）；
8. 人工审核；
9. 审核通过 → 后续版本内置 Registry。

产出 4 条五要素+环境记录。

## 7. OPPO PGFM10 验证计划（B-05）

同 NOH-AN00 流程：记录身份+环境指纹 → 查询声明 → 按模式独立验证 → 证据审核 → 发版内置。未验证前标准档 Block，历史/自定义走 PD-6 兼容。

## 8. 与 R2.1 差异

| 项 | R2.1 | R2.1.1 | 原因 |
|---|---|---|---|
| 验证记录字段 | 无 environment | 增加 environment | P1-02 |
| 24/25 FPS | 初始禁用 | 硬门禁优先于 D-007/D-019 | P0-01 |
| 兼容导出编码器 | 未明确 | 路径 B（默认选择+捕获+验证，不升级） | P0-02 |
