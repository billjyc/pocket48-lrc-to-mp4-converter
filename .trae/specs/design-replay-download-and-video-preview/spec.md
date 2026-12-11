# Phase 10.2 / 10.3 设计方案与高保真 UI 稿 Spec

> **v2 修订**：10.2 创作入口改为**创作首页（ImportScreen）导入弹层粘贴口袋48录播分享链接**（不再直接粘贴 LRC 链接），解析建项后进入编辑页**视频 Tab 自动加载录播信息卡**；编辑页内无链接输入控件，相册导入保留为并列入口。详见 `docs/optimization/phase-10.2/01-design.md`（v2.1）。
> **v2.1 修订**：新建任务移除本地文件导入（弹层「从文件导入」与 `ImportFile` 事件移除，`ImportRecent` 保留）；弹幕 LRC 随解析一起下载到本地，建项即弹幕就绪。最近项目与旧草稿（含纯 LRC 项目）仍可打开。

## Why

Phase 10.1（本地视频导入与素材管理）已实施并真机验收通过，素材层 `VideoAsset` / `VideoAssets` / `VideoAssetStore` 已就位。后续 10.2（口袋48回放手机下载）与 10.3（单视频图层与同步预览）需要先产出可评审的技术设计与高保真 UI 稿。按 `shared/ENGINEERING.md` 与 `ui/README.md` 的实施门禁，UI 任务必须先交付差异说明、状态图、高保真设计与修改文件清单，经负责人确认后才写业务代码。

**本次交付物仅为设计文档与高保真画板，不实现任何业务代码。**

## What Changes

- 新增 `docs/optimization/phase-10.2/01-design.md`：回放下载技术设计（沿用 10.1 的 12 章骨架）。
- 新增 `docs/optimization/phase-10.2/design/00-design-spec.md` + 编号 SVG 高保真画板。
- 新增 `docs/optimization/phase-10.3/01-design.md`：视频图层与同步预览技术设计（同骨架）。
- 新增 `docs/optimization/phase-10.3/design/00-design-spec.md` + 编号 SVG 高保真画板。
- 不修改任何 `app/src/` 下的生产代码、测试代码、Gradle 配置或资源文件。
- 不新增依赖（依赖变更只在设计文档中论证，实施阶段再落地）。
- 无 **BREAKING** 变更。

## Impact

- Affected specs：`implement-local-video-import`（10.1，已完成）为本次设计的上游依赖，其素材契约是 10.2 登记入口与 10.3 素材引用的基础。
- Affected code（**仅作为设计输入被引用，本次不修改**）：
  - 10.2：`data/lrc/Pocket48Replay.kt`、`data/lrc/LrcSource.kt`、`di/EditorModule.kt`（OkHttp 单例）、`data/video/VideoAssetFiles.kt`、`data/video/VideoMetadataReader.kt`、`data/video/VideoAssetStore.kt`
  - 10.3：`domain/model/NormalizedRect.kt`、`ui/editor/TemplateRegionCanvas.kt`、`ui/editor/StudioMonitor.kt`、`ui/editor/EditorPlayback.kt`、`ui/editor/VideoPreview.kt`、`domain/model/VideoStyle.kt`、`domain/model/ExportRange.kt`、`domain/model/CustomVideoTemplate.kt`、`data/export/engine/Media3ExportEngine.kt`
- Affected docs：`docs/roadmap/muke-next/ui/README.md` 的 03/04/05/06 号草图由本次高保真稿替代（草图本身保留不动）。

## 已确认的决策（负责人本轮选定）

1. **10.2 下载路线**：HLS 分片获取 + **无重编码 remux** 为可 seek MP4，再走 10.1 登记。不采用「Media3 下载缓存直接当素材」，不采用「本期只做解析」。
2. **10.3 预览引擎**：新增 `media3-exoplayer`（+ UI 或自管 Surface），视频走独立 Surface，弹幕沿用现有 `CommentRenderer` 叠加上层。与 Phase 9.2 已统一到 Media3 的技术栈一致。
3. **交付组织**：两阶段各自独立目录，沿用 10.1 惯例（`01-design.md` + `design/00-design-spec.md` + 编号 SVG）。
4. **10.2 不新增后端 endpoint**：Android 侧 `Pocket48Replay` 已直连 `pocketapi.48.cn/live/api/v1/live/getLiveOne`（现用于取 `msgFilePath`），同一响应即可取回放媒体地址，符合 `CONTRACT.md` L29「实际接口按源码复用」。后端仓库 `pocket48-summarizer` 本次不改动。

## ADDED Requirements

### Requirement: 10.2 技术设计文档

系统 SHALL 产出 `docs/optimization/phase-10.2/01-design.md`，章节骨架与 `phase-10.1/01-design.md` 一致（功能边界 / 现状审计证据 / 核心实现逻辑 / 模块划分 / 接口定义 / 数据结构 / 异常处理 / 兼容性约束 / 测试方案 / 已确认决策 / 风险与未验证项 / 实施步骤），所有现状结论附**文件路径 + 行号**。

#### Scenario: 覆盖回放解析链路
- **WHEN** 阅读「核心实现逻辑」章
- **THEN** 能看到两阶段链路：创作首页导入弹层粘贴录播分享链接 → 链接校验与 `liveId` 提取 → `getLiveOne` 响应字段消费（`playStreamPath` / `title` / `ctime` / `user` / `coverPath` / `msgFilePath`）→ 随解析一起下载弹幕 LRC 并建立项目（携带 `ReplayInfo` 与 `ProjectDraft.replay` 引用，建项即弹幕就绪）→ 编辑页视频 Tab 自动加载录播信息卡（清晰度呈现，无链接输入控件）→ 用户确认下载 → 下载 → remux → 校验 → 登记为 `VideoAsset`，且标明每一段是复用还是新增

#### Scenario: HLS remux 方案对比与 API 核实
- **WHEN** 阅读下载与封装小节
- **THEN** 至少对比两条子路线（A1：Transformer 直接消费 HLS `MediaItem` 输出 MP4；A2：自行下载分片后本地 remux），给出推荐与升级条件；对 Media3 1.11.1 的 transmux / Muxer 相关 API **明确标注「需按官方文档核实」**，不得出现未经核实的 API 断言

#### Scenario: 硬边界写明
- **WHEN** 阅读「本期不做」小节
- **THEN** 明确列出：视频二进制不经服务器、不上传 OSS、不绕过 DRM/付费/授权、不调用 FFmpeg、不做通用视频下载器、不扩大到 10.3/10.4/11.x

### Requirement: 10.2 下载任务与素材登记契约设计

设计 SHALL 定义下载任务的宿主、状态机与素材登记入口，且与既有约束一致。

#### Scenario: 前台服务与进程恢复
- **WHEN** 阅读任务管理小节
- **THEN** 说明按 targetSdk 37 的前台服务类型与权限、通知、取消、失败重试、进程重启后的恢复策略，并明确**不承诺强杀后自动继续**（`ENGINEERING.md` L13）

#### Scenario: 真实进度与未知总量
- **WHEN** 阅读进度模型
- **THEN** 定义已下载真实字节；总量未知时不伪造百分比；remux 阶段以真实阶段而非假进度呈现

#### Scenario: 落盘安全
- **WHEN** 阅读存储小节
- **THEN** 复用 `VideoAssetFiles.copy` 已验证的模式：磁盘预检 → `.partial` 流式写 → `ensureActive` → `fd.sync` → 原子 rename → 失败/取消只清理本任务临时文件

#### Scenario: 登记复用 10.1
- **WHEN** 阅读素材登记小节
- **THEN** 下载产物经 `VideoMetadataReader` 读元数据后进入 `VideoAssetStore`，`sourceId` 采用 **replay ID + 版本**（`CONTRACT.md` L12），`access` 为 `File`；说明 `VideoAssets` 契约需要新增的下载入口与 `Downloading` 进度类型

#### Scenario: 完成后校验
- **WHEN** 阅读验收前校验小节
- **THEN** 列出真实播放、音画时长、关键帧 seek、`MediaExtractor` 与选定导出引擎可读、与 LRC 时间对应关系的显式校验项

### Requirement: 10.2 高保真 UI 画板

系统 SHALL 产出覆盖 `ui/README.md` 异常状态表「素材/下载」行的编号 SVG 画板与 `00-design-spec.md`。

#### Scenario: 状态覆盖完整
- **WHEN** 清点画板
- **THEN** 至少覆盖：创作首页导入弹层（链接输入空态、解析中、解析失败/无合法下载权限；解析失败仅重试，无本地导入降级；弹幕随解析一起下载）、视频 Tab 录播信息卡（自动加载，含清晰度选择与「从相册导入」并列入口）、下载前存储与网络确认、下载中（已知总量）、下载中（未知总量）、暂停/断网重试、封装中、下载失败三态（URL 过期 / 空间不足 / 不支持格式）、完成登记素材卡、组件与令牌规格

#### Scenario: 令牌与源码一致
- **WHEN** 核对色值、字阶、圆角、间距
- **THEN** 全部取自 `ui/theme/WorkspaceTokens.kt`，不引入新令牌；石墨黑 `#15171B`、荧光绿 `#C9F66C` 与源码一致

### Requirement: 10.3 技术设计文档

系统 SHALL 产出 `docs/optimization/phase-10.3/01-design.md`，同骨架，现状结论附路径与行号。

#### Scenario: 图层与几何复用
- **WHEN** 阅读图层小节
- **THEN** 说明默认背景 → 单视频 → 弹幕的三层顺序，视频区域蓝色辅助框、弹幕绿色辅助框，复用 `NormalizedRect` / `PictureBounds` / `RegionCanvas`（`bitmap` 可空已支持纯色底）；Fit 完整显示与 Crop 保持比例填满的几何计算为**纯 Kotlin 共享函数**，预览与导出共用；辅助线不导出；9:16 在 1920×1080 约 607.5px 仅作示例不硬编码

#### Scenario: 时间语义单一
- **WHEN** 阅读时间小节
- **THEN** 严格采用 `CONTRACT.md` L10：`projectTimeUs = exportStartUs + outputTimeUs`、`danmuSourceUs = projectTimeUs - danmuOffsetUs`，正偏移为延后，**偏移只应用一次**；有视频时默认以其时长为基准；LRC 提前结束按原规则保留留言，超出视频时提示；不冻结末帧、不循环补齐；不新增第二套时间轴

#### Scenario: 预览引擎与合成方式
- **WHEN** 阅读预览小节
- **THEN** 说明新增 `media3-exoplayer`（及 UI 或自管 Surface）的用途、体积、许可证与 `UnstableApi` 隔离方式；说明视频 Surface 与 Compose Canvas 弹幕层的叠放方案及 z-order 处理；明确播放/预览不编码、不每帧读取视频 Bitmap；异步 seek 按最新请求生效；修改样式不重建播放器

#### Scenario: 模板与素材解耦
- **WHEN** 阅读模板小节
- **THEN** 模板只存视频区域、适配模式、可选默认原声开关，**不绑定 URI / 时间偏移 / 区间**；应用模板不清除当前素材；说明这些字段落在 `VideoStyle` 的具体位置与旧模板/旧草稿的兼容缺省

#### Scenario: 导出能力未完成不假装可用
- **WHEN** 阅读边界小节
- **THEN** 明确 10.3 不实现正式视频合成导出，合成入口在 10.4 完成前禁用并说明；不新增 ASR 字幕图层/区域/控件

### Requirement: 10.3 高保真 UI 画板

系统 SHALL 产出覆盖 `ui/README.md` 异常状态表「编辑/导出」行的编号 SVG 画板与 `00-design-spec.md`。

#### Scenario: 状态覆盖完整
- **WHEN** 清点画板
- **THEN** 至少覆盖：视频图层编辑主态、区域拖拽/缩放中（把手与辅助线）、Fit 与 Crop 对比、区域精确数值调整、保留原声开关与无音轨禁用态、时间范围与同步（复用 Phase 9 时间面板）、播放/暂停/seek 传输条、区间越界双向提示、素材缺失/权限丢失、合成导出入口禁用说明、模板保存与应用、组件与令牌规格

#### Scenario: 工作台结构一致
- **WHEN** 核对布局
- **THEN** 沿用现有 `EditorWorkspaceScreen` 结构：固定预览 + 独立滚动面板 + 可横向滚动工具栏，`EditorTool` 现有顺序 Style → Video → Canvas → Time → Output 不变（10.3 在既有 Video/Canvas/Time 面板内扩展，不新增工具项）

### Requirement: 设计稿可开发对接

两份 `00-design-spec.md` SHALL 提供可直接对接的映射信息。

#### Scenario: 开发映射
- **WHEN** 阅读「开发对接映射」章
- **THEN** 给出每屏对应的 Composable 落点、`EditorUiState` 字段增量、`EditorUiEvent` 事件增量、建议 strings key

#### Scenario: 可访问性与可编辑性
- **WHEN** 检查画板与规范
- **THEN** SVG 为分层可编辑（Inkscape 命名图层、文本为可编辑节点、隐藏标注层即得纯设计稿）；标注间距/字号/色值/组件尺寸；关键文字对比度实测 ≥ 4.5:1，触控目标 ≥ 48dp

## MODIFIED Requirements

无。本次不修改任何既有需求或代码行为。

## REMOVED Requirements

无。

## 待确认项与假设前提

| 编号 | 待确认项 | 当前假设 | 影响 |
|---|---|---|---|
| U1 | `getLiveOne` 响应中回放媒体地址的真实字段与形态 | 依后端 `PocketLiveContent` 推断为 `playStreamPath`（HLS） | 决定 10.2 解析层字段映射，需真实响应核对 |
| U2 | m3u8 / 分片 URL 是否带签名与过期参数 | 后端 `security.py` 与 `hls.py` 按无签名静态地址处理，暂假设无签名 | 若带签名则需按需刷新授权，影响续传与重试设计 |
| U3 | master playlist 是否真有多清晰度 | 后端 `HLSInspector` 只取第一个 variant，未保留列表 | 决定「实际可用清晰度」是列表还是单值，UI 需两种形态 |
| U4 | Media3 1.11.1 transmux / Muxer 的确切 API 与 HLS 输入支持度 | 未核实 | 决定 A1 是否可行；设计中必须标注待核实，不得断言 |
| U5 | 视频 Surface 与 Compose Canvas 的叠放实现 | 倾向 TextureView 系（避免 SurfaceView z-order 问题） | 影响 10.3 预览合成方案与手势命中 |
| U6 | 原声开关默认值 | 需求写「可选默认原声开关」，未定默认 | 设计按默认开启原声呈现，并标注待确认 |
| U7 | 磁盘预检安全余量 | 沿用 10.1 的 256 MB 常量 | 大文件下载可能需要更大余量 |

**假设前提**：
1. 本次仅产出设计文档与画板，业务代码在后续独立 spec 中实施。
2. 后端仓库 `pocket48-summarizer` 不在本次改动范围。
3. 高保真画板基准沿用 10.1 的 360×800dp + 右侧标注列（`ui/README.md` 草图为 390×844，两者为不同用途，高保真以源码令牌与实际工作台结构为准）。
4. 真实授权回放样本尚未取得，10.2 的协议细节以「待样本验证」标注，不臆造。