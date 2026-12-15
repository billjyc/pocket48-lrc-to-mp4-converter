# UX-03-03-B-00-R2.1.1 · 决策日志（R2.1.1 一致性修订版）

- 阶段：UX-03-03-B-00-R2.1.1。
- 权威来源：本文档为 R2.1.1 的决策权威来源；完整继承 R2.1 决策（D-001~D-035 + PD-1~PD-6，旧版已移除），并补充 D-004~D-015 继承说明、新增 D-036~D-042。
- 分类：FACT（证据确认）、DECIDED（决策已定）、PENDING（待确认）、UNCONFIRMED（证据不足）。
- 规则：六项 PD 已确认，不得推翻；未确认参数/阈值/迁移策略/实现细节保留 PENDING 或 UNCONFIRMED，不擅自改 DECIDED。

## 1. 决策条目（D-001 ~ D-035 继承，核心结论）

### D-001 验证模型设备化 — DECIDED
设备身份 + 编码器身份 + 规格 + 模式 + 证据五要素；设备不匹配不继承。

### D-002 能力矩阵区分模式 — DECIDED
声明 15 组（模式无关）+ 验证 30 组（×2 模式互不继承）。

### D-003 480p 表达 `Custom(854,480)` — DECIDED
不扩 `VideoSize` 枚举；`outputSpecLabel` 特判 480p。

### D-004 ~ D-015 继承说明（P1-06，DECIDED 完整性核对）

以下编号存在于 R1 原始决策日志（旧版已移除），R2/R2.1 未重新列举但保留继承关系；R2.1.1 记录其继承与修订关系：

| 编号 | R1 决策 | 现状（R2.1.1） |
|---|---|---|
| D-004 | 画布比例方案 A + 防误改（PENDING PD-2） | **被 D-025（PD-2 DECIDED）修订**：允许改比例 + 警示 + 二次确认 |
| D-005 | FPS 全局默认值语义（PENDING PD-1） | **被 D-022（PD-1 DECIDED）修订**：改为项目级 FPS |
| D-006 | 720p@30 双模式 VERIFIED 撤回 | DECIDED，仍有效 |
| D-007 | 能力查询失败顶栏按钮保持可用 | DECIDED，仍有效（受 D-036 24/25 硬门禁约束） |
| D-008 | 自定义尺寸与滑条独立 | DECIDED，仍有效 |
| D-009 | 设置页 FPS 共用门禁 | **被 PD-1 修订**：设置页不再是全局 FPS 配置 |
| D-010 | OutputTool 死代码保留 | DECIDED，仍有效 |
| D-011 | 浮层零影响保证 | DECIDED，仍有效 |
| D-012 | A 阶段测试保留方式 | DECIDED，仍有效 |
| D-013 | 纯弹幕回退（PENDING PD-3） | **被 PD-3 修订**：验证充分后关闭，门槛 PENDING |
| D-014 | Registry 随版本内置（PENDING PD-5） | **被 PD-5 修订**：DECIDED 随版本内置 |
| D-015 | 24/25 FPS 初始禁用（PENDING PD-4） | **被 PD-4 修订**：DECIDED 初始禁用，验证后开放 |

结论：**D-004~D-015 完整继承，编号保留，未被删除或补造；其语义按上表被 R2.1 的 PD 决策修订。**

### D-016 1080p@30 双 VERIFIED 降级 — DECIDED
`OMX.hisi.video.encoder.avc` 仅绑定 720p 样本；1080p 无编码器绑定 → 降 UNVERIFIED；Registry 当前为空。

### D-017 编码器「约束 + 捕获 + 核验」— DECIDED
`EncoderSelector` 约束 + 装饰器捕获 `Codec.getName()` + 发布前核验；纯弹幕关回退延后（PD-3）。

### D-018 五态能力模型 — DECIDED
`Available/Unverified/Unsupported/NotQueried/QueryFailed`；Map 缺失 ≠ Unsupported。

### D-019 历史项目与自定义尺寸导出策略 — DECIDED（PD-6）
兼容策略 B + 渐进验证 C；未经认证允许尝试导出 + 提示 + 运行时/产物验证；Unsupported 仍禁止。

### D-020 产物验证机制 — DECIDED
MediaExtractor 主验证 + ffmpeg 辅助；Fail Closed。

### D-021 顶栏按钮与导出门禁规则 — DECIDED
五态门禁 + D-019 兼容例外 + 业务层二次校验。

### D-022 帧率作用域与可用性判定 — DECIDED（PD-1）
项目级 FPS；工作台精确判定；设置页不再是跨项目全局帧率。

### D-023 OutputPresets 拆分 — DECIDED
`ResolutionPreset` 与 `OutputSpec` 分离。

### D-024 任务划分新增 B-05 与 B-02.5 — DECIDED
B-02.5 真机前置补验；B-05 多设备验证收口；独立验证引导避免空 Registry 死锁。

### D-025 标准分辨率切换画布比例 — DECIDED（PD-2）
允许改比例 + 警示 + 二次确认；取消完全不变。

### D-026 24/25 FPS 初始开放策略 — DECIDED（PD-4）
24/25 初始禁用，验证后开放。

### D-027 验证记录分发方式 — DECIDED（PD-5）
Registry 随版本内置；本地测试不自动升级。

### D-028 五态能力模型落地 — DECIDED
`CapabilityQueryResult` sealed interface 逐规格显式建模；查询结果与验证记录分开；与设备身份绑定。

### D-029 能力状态与导出策略分离 — DECIDED
`CapabilityState` 与 `ExportPolicy` 分离；规范化识别防 `Custom(1920,1080)` 绕过。

### D-030 首次验证 Bootstrap — DECIDED
独立验证引导；B-02.5 用最小捕获、不依赖 B-04。

### D-031 能力矩阵双维度语义 — DECIDED
声明 × 验证双维度。

### D-032 Loading 竞态保护 — DECIDED
缓存 + 业务层二次校验 + 执行前检查。

### D-033 编码器约束捕获细化 — DECIDED
Selector + Decorator + 核验；PureDanmu/Composition 共用；`Codec.getName()` 语义 UNCONFIRMED。

### D-034 产物验证细化 — DECIDED
MediaExtractor 主验证 + 帧率 PTS 兜底 + ffmpeg 辅助；Fail Closed。

### D-035 项目级 FPS 数据模型 — DECIDED（PD-1）
`ProjectDraft.frameRateFps` 字段；`EditorUiState.frameRateFps` 独立；`OutputPreferences.frameRateFps` 语义降级为新建项目默认（保留与否 PENDING）。

## 2. R2.1.1 新增决策（D-036 ~ D-042）

### D-036 24/25 FPS 硬性门禁优先级（P0-01）— DECIDED

- DECIDED：24/25 FPS 是独立硬性开放门禁，优先于 D-007（QueryFailed 允许尝试）与 D-019/PD-6（历史/自定义兼容）。
- 规则表见 01-R2.1.1 §1、02-R2.1.1 §2.2。
- DECIDED：`Custom` 入口不能绕过 24/25 门禁（按 fps 归一化）。

### D-037 兼容导出编码器选择路径（P0-02）— DECIDED

- DECIDED：路径 A（Allow）用验证编码器约束；路径 B（AllowWithWarning）用默认/声明支持编码器选择 + 捕获 + 运行时/产物验证；路径 B 不写 Registry、不认定 VERIFIED。
- UNCONFIRMED：`EncoderSelector` 是否保证指定编码器被实际采用。

### D-038 缓存分层（P1-01）— DECIDED

- DECIDED：声明查询缓存 Key = DeviceEnvironment + OutputSpec；最终状态缓存 Key = DeviceEnvironment + OutputSpec + ExportMode + RegistryVersion。
- 失效与竞态见 02-R2.1.1 §3。

### D-039 设备环境指纹（P1-02）— DECIDED（部分 UNCONFIRMED）

- DECIDED：`DeviceEnvironmentFingerprint` 与 `DeviceIdentity` 分离；`VerifiedOutputRecord` 增加 `environment`。
- DECIDED：环境指纹无法获取时视为不匹配 → 不复用认证记录。
- UNCONFIRMED：各字段（尤其 pipelineVersion）变化的确切失效范围。

### D-040 Bootstrap 完整流程（P1-03）— DECIDED

- DECIDED：九步闭环（候选查询→选择→测试导出→捕获→验证→归档→审核→发版内置）。
- DECIDED：区分「请求/实际/已验证」三层编码器；B-02.5 独立测试机制、不依赖 B-04；B-03 UI 测试用夹具、不依赖正式 Registry。
- PENDING：验证入口实现、证据审核流程的具体交互细节。

### D-041 产物完整性验证（P1-04）— DECIDED（部分 PENDING）

- DECIDED：MediaExtractor 负责容器验证；ffmpeg `-v error -i output.mp4 -f null -` 负责完整解码验证（`-c copy` 流复制不能作解码证据）。
- DECIDED：帧率验证需 PTS 间隔/重复/非单调/丢帧检查，不只平均帧率。
- PENDING：CFR/VFR 产品语义；帧率容差阈值（无依据不编造）。
- UNCONFIRMED：ffmpeg 全量解码对长视频的耗时/资源影响。

### D-042 决策日志清理与原始决策完整性（P1-05/P1-06）— DECIDED

- DECIDED：D-028/D-030/D-031/D-032 等已 DECIDED 的架构原则不再列 PENDING；仅参数/阈值/迁移策略/实现细节保留 PENDING。
- DECIDED：D-004~D-015 完整继承自 R1，编号保留，修订关系见表 §1。

## 3. PD 决策状态汇总（不变）

| 编号 | 决策 | 状态 |
|---|---|---|
| PD-1 | FPS 项目级 | DECIDED |
| PD-2 | 允许改比例 + 警示 + 二次确认 | DECIDED |
| PD-3 | 验证充分后关回退 | DECIDED（门槛 PENDING） |
| PD-4 | 24/25 FPS 初始禁用 | DECIDED |
| PD-5 | Registry 随版本内置 | DECIDED |
| PD-6 | 历史/自定义兼容导出 | DECIDED |

## 4. PENDING 清单（清理后，P1-05）

1. **PD-1 后续**：旧项目从全局 FPS 迁移策略；新项目初始 FPS 默认值；设置页是否保留「仅新建项目默认 FPS」选项。
2. **PD-3 后续**：关闭纯弹幕回退的量化验证门槛（设备/规格/模式覆盖、成功轮次、校验、异常恢复）。
3. **Bootstrap 交互细节**：验证入口实现方式、证据审核流程（流程原则已 DECIDED，交互落地待定）。
4. **产物帧率语义**：CFR 还是 VFR 的产品要求；帧率容差阈值（无依据不编造）。
5. **五态查询实现绑定**：`CapabilityQueryResult` 到具体查询实现/DI 的绑定（模型已 DECIDED）。

## 5. UNCONFIRMED 清单

1. NOH-AN00 1080p 导出实际编码器名。
2. `Codec.getName()` 是否恒等于 `MediaCodecInfo.name`。
3. `EncoderSelector` 返回候选是否保证被实际采用。
4. ffmpeg-kit-lts-min release ABI 下 `-i`/完整解码稳定性。
5. `Mp4Probe` 扩展 `KEY_FRAME_RATE` 在 VFR 下可靠性（需 PTS 兜底）。
6. 长视频全量解码/MediaExtractor 扫描耗时、内存、取消响应。
7. `DeviceEnvironmentFingerprint.pipelineVersion` 变化的失效范围。

## 6. FACT 清单（继承 R2/R2.1 + 本轮补充）

1. Media3 1.11.1；`Codec`/`Codec$EncoderFactory`/`EncoderSelector`/`CapturingEncoderFactory` 存在。
2. FFmpeg 依赖 `ffmpeg-kit-lts-min-16kb`（min 包，无 ffprobe）；release 仅 arm64-v8a/armeabi-v7a。
3. `Mp4Probe` 已校验轨道 MIME/帧数/时长/首帧 PTS，未读帧率。
4. `OMX.hisi.video.encoder.avc` 是 NOH-AN00 真实编码器名（720p sampleB）。
5. 项目无自定义 EncoderFactory；合成关回退、纯弹幕未关。
6. `ffmpeg -c copy -f null -` 是流复制，不是解码验证；`ffmpeg -v error -i ... -f null -` 是解码验证（ffmpeg 参数语义）。
7. D-004~D-015 存在于 R1 决策日志（旧版已移除）。
