# Tasks

> 本次仅交付设计文档与高保真画板，**不写任何 `app/src/` 业务代码、不改 Gradle、不新增依赖**。

- [x] Task 1: 核实 Media3 1.11.1 与口袋48协议的设计前提（U1–U4）
  - [x] SubTask 1.1: 查阅 Media3 1.11.1 官方文档，核实 Transformer 对 HLS 输入的支持度、transmux（无重编码）触发条件、`Muxer`/`InAppMuxer` 相关真实 API 名称与签名；记录可断言的部分与仍需样本验证的部分
  - [x] SubTask 1.2: 核实 `media3-exoplayer` / `media3-ui` 的 artifact 坐标、版本对齐 1.11.1、`UnstableApi` 范围与隔离方式；估算包体增量（可用现有 Release 包体基线对比说明方法，不编造数值）
  - [x] SubTask 1.3: 复核 Android 侧 `Pocket48Replay` 现有响应消费字段，与后端 `PocketLiveContent` 字段对照，列出 10.2 需新增消费的字段清单；标注 U1/U2/U3 为待样本验证
  - [x] SubTask 1.4: 产出结论纪要，直接写入两份 `01-design.md` 的「现状审计结论」与「风险与未验证项」章，不单独建文档

- [x] Task 2: 编写 `docs/optimization/phase-10.2/01-design.md`
  - [x] SubTask 2.1: 第 1–2 章：功能边界（本期要做 / 硬边界：不经服务器、不上传 OSS、不绕 DRM、不调 FFmpeg、不做通用下载器）+ 现状审计证据表（路径 + 行号）
  - [x] SubTask 2.2: 第 3 章核心逻辑：解析链路、清晰度与 LRC 呈现、下载前确认（预估大小 / 磁盘 / Wi-Fi 优先）、A1 与 A2 两条 remux 子路线对比与推荐、完成后校验清单
  - [x] SubTask 2.3: 第 4–6 章：模块划分（新增/修改文件清单）、Domain 契约与 UI 状态事件接口定义、下载任务持久化结构与 `VideoAsset` 登记结构（`sourceId` = replay ID + 版本）
  - [x] SubTask 2.4: 第 7–9 章：异常处理表（取消/断网/空间不足/URL 过期/格式不支持/未知总量/进程重启）、兼容性约束（纯弹幕模式与普通 LRC 回归、旧草稿旧模板）、测试方案（JVM + 仪器化 + 真实样本）
  - [x] SubTask 2.5: 第 10–12 章：已确认决策、风险与未验证项（U1–U4、U7）、实施步骤

- [x] Task 3: 编写 `docs/optimization/phase-10.3/01-design.md`
  - [x] SubTask 3.1: 第 1–2 章：功能边界（单视频图层、不含 ASR 字幕、不实现正式合成导出）+ 现状审计证据表（路径 + 行号）
  - [x] SubTask 3.2: 第 3 章核心逻辑：三层顺序与归一化几何复用、Fit/Crop 共享纯 Kotlin 计算、手势复用 `RegionCanvas`、预览引擎与 Surface 叠放方案（含 U5）、异步 seek 最新请求生效、样式变更不重建播放器
  - [x] SubTask 3.3: 第 3 章时间小节：`projectTimeUs`/`danmuSourceUs` 映射、偏移只应用一次、有视频时的时长基准、LRC 提前结束与超出视频的处理、原声源区间、不新增第二套时间轴
  - [x] SubTask 3.4: 第 4–6 章：模块划分、`VideoStyle` 图层字段增量与契约、模板/草稿持久化增量与旧数据缺省兼容
  - [x] SubTask 3.5: 第 7–12 章：异常处理表、兼容性约束（纯弹幕模式零回归、旧模板旧草稿、依赖与 UnstableApi 隔离）、测试方案、已确认决策、风险与未验证项（U5/U6）、实施步骤

- [x] Task 4: 生成 10.2 高保真画板与 `design/00-design-spec.md`
  - [x] SubTask 4.1: 建立与 10.1 一致的 SVG 生成模板（360×800dp 基准 + 右侧标注列、Inkscape 命名图层、可编辑文本），令牌全部取自 `WorkspaceTokens.kt`
  - [x] SubTask 4.2: 生成画板 01–06：链接输入空态 / 解析中 / 解析失败与无合法下载权限（回退相册）/ 回放确认卡 / 下载前存储与网络确认 / 下载中（已知总量）
  - [x] SubTask 4.3: 生成画板 07–12：下载中（未知总量）/ 暂停与断网重试 / 封装中 / 下载失败三态 / 完成登记素材卡 / 组件与令牌规格
  - [x] SubTask 4.4: 编写 `00-design-spec.md`：交付物与编辑方式、画板基准与适配、设计令牌、状态流图、逐屏规格、动效、可访问性实测对比度、开发对接映射、边界与未验证项

- [x] Task 5: 生成 10.3 高保真画板与 `design/00-design-spec.md`
  - [x] SubTask 5.1: 复用 Task 4 的 SVG 模板，保证跨阶段视觉一致
  - [x] SubTask 5.2: 生成画板 01–06：视频图层编辑主态 / 区域拖拽缩放中 / Fit 与 Crop 对比 / 区域精确数值调整 / 原声开关与无音轨禁用 / 时间范围与同步
  - [x] SubTask 5.3: 生成画板 07–12：播放暂停 seek 传输条 / 区间越界双向提示 / 素材缺失与权限丢失 / 合成导出入口禁用 / 模板保存与应用 / 组件与令牌规格
  - [x] SubTask 5.4: 编写 `00-design-spec.md`（同 10.2 章节结构），开发对接映射需标明在既有 Video/Canvas/Time 面板内扩展、不新增 `EditorTool` 项

- [x] Task 6: 交付物自检
  - [x] SubTask 6.1: 全部 SVG 通过 XML 解析；抽查渲染无溢出/无重叠；标注层可隐藏
  - [x] SubTask 6.2: 实测关键文字/背景对比度 ≥ 4.5:1，触控目标 ≥ 48dp，结果写入两份规范文档
  - [x] SubTask 6.3: 交叉核对两份设计文档引用的类名、函数签名、文件路径与行号确实存在（grep 验证），无臆造 API
  - [x] SubTask 6.4: 确认 `git status` 中 `app/src/`、`gradle/`、`build.gradle.kts` 无本次改动

- [x] Task 7: 修复 Task 6 查出的引用与数据错误（**只改设计文档与规范，不碰业务代码**）
  - [x] SubTask 7.1: 修正 `phase-10.2/01-design.md` 的臆造引用与错误行号（`OkHttpNetwork`/`PocketResponse`/`LiveOneInfo`/`postJson`/`postForm`/`VideoTool` 均不存在；`Pocket48Replay.kt` 仅 73 行；`VideoAssetFiles.copy` 在 :37、`usableSpace` :126、`COPY_MARGIN_BYTES` :151；`EditorViewModel.importVideo` :250）
  - [x] SubTask 7.2: 修正 `phase-10.3/01-design.md` 与 `design/00-design-spec.md` 的臆造引用与错误行号（`VideoTool` 不存在，视频面板实为 `VideoAssetPanel.kt:59 VideoAssetPanel`；`WorkspaceTokens.kt` 仅 70 行，令牌行号需按实测重填）
  - [x] SubTask 7.3: 重算并回填 `phase-10.3/design/00-design-spec.md` §7.1 对比度表（26 行中 12 行数值与 WCAG 实算不符）
  - [x] SubTask 7.4: 补全 `phase-10.3/design/00-design-spec.md` §8 开发对接映射的 `EditorUiState` 字段增量、`EditorUiEvent`、strings key 三类（现仅有 Composable 落点）
  - [x] SubTask 7.5: 修复后重跑 SVG XML 校验、对比度复算与引用 grep 核实

# Task Dependencies

- Task 2 与 Task 3 依赖 Task 1（API 与协议核实结论是设计输入）
- Task 2 与 Task 3 之间**无依赖，可并行**
- Task 4 依赖 Task 2；Task 5 依赖 Task 3 与 Task 4.1（共用 SVG 模板）
- Task 4 与 Task 5 的画板生成部分在模板就绪后**可并行**
- Task 6 依赖 Task 2–5 全部完成
- Task 7 依赖 Task 6 的验证结论；7.1 与 7.2/7.3/7.4 分属两阶段目录，**可并行**；7.5 依赖 7.1–7.4