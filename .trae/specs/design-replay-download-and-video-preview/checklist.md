# Checklist

## 交付范围

- [x] 仅新增 `docs/optimization/phase-10.2/` 与 `docs/optimization/phase-10.3/` 下的设计文档与画板
- [x] `app/src/`、`gradle/`、`app/build.gradle.kts` 无任何本次改动（`git status` 核对）
- [x] 未新增依赖、未修改后端仓库、未改动 `ui/README.md` 与既有草图
- [x] 未修改 10.1 已交付的设计文档与画板

## 文档结构与一致性

- [x] 两份 `01-design.md` 章节骨架与 `phase-10.1/01-design.md` 的 12 章一致
- [x] 两份 `00-design-spec.md` 章节骨架与 `phase-10.1/design/00-design-spec.md` 的 9 章一致
- [x] 现状审计结论每条附文件路径 + 行号，且经 grep 核实真实存在
- [x] 全文无臆造 API；未核实的 Media3 API 明确标注「需按官方文档核实」
- [x] 文档语言为简体中文，术语与源码一致

## 10.2 设计内容

- [x] 硬边界写明：视频二进制不经服务器、不上传 OSS、不绕 DRM/付费/授权、不调 FFmpeg、不做通用下载器
- [x] 解析链路复用 `Pocket48Replay` 直连 `getLiveOne`，不新增后端 endpoint
- [x] HLS → 无重编码 remux 为可 seek MP4 的方案，含 A1/A2 子路线对比与推荐
- [x] 下载任务按 targetSdk 37 的前台服务设计，含通知/取消/重试/进程恢复，且不承诺强杀后自动继续
- [x] 真实字节进度；未知总量不伪造百分比；封装阶段呈现真实阶段
- [x] 落盘复用磁盘预检 → `.partial` → `fd.sync` → 原子 rename → 失败清理模式
- [x] 下载产物经 `VideoMetadataReader` 登记进 `VideoAssetStore`，`sourceId` = replay ID + 版本，`access` = `File`
- [x] 完成后校验含真实播放、音画时长、关键帧 seek、`MediaExtractor` 与导出引擎可读、与 LRC 时间对应
- [x] 异常表覆盖取消/断网/空间不足/URL 过期/格式不支持/未知总量/进程重启
- [x] 兼容性约束声明纯弹幕模式与既有普通 LRC 功能零回归

## 10.3 设计内容

- [x] 三层顺序：默认背景 → 单视频 → 弹幕；视频蓝色辅助框、弹幕绿色辅助框，辅助线不导出
- [x] 复用 `NormalizedRect` / `PictureBounds` / `RegionCanvas`，未另造一套手势与几何
- [x] Fit/Crop 为纯 Kotlin 共享计算，预览与导出共用；9:16→607.5px 仅示例不硬编码
- [x] 时间映射严格等于 `CONTRACT.md` L10，偏移只应用一次，正偏移为延后
- [x] 有视频时以其时长为基准；LRC 提前结束保留留言；超出视频提示；不冻结末帧、不循环补齐
- [x] 未新增第二套时间轴；时间面板复用 Phase 9 组件
- [x] 预览方案说明新增 `media3-exoplayer` 的用途/体积/许可证/`UnstableApi` 隔离
- [x] 视频 Surface 与 Compose Canvas 弹幕层叠放方案明确，含 z-order 处理
- [x] 播放/预览不编码、不每帧读 Bitmap；异步 seek 最新请求生效；改样式不重建播放器
- [x] 原声默认开启且可关；无音轨时禁用并说明；源区间与视频一致
- [x] 模板只存区域/适配模式/默认原声开关，不绑定 URI/偏移/区间；应用模板不清除素材
- [x] 明确 10.3 不实现正式合成导出，入口在 10.4 前禁用并说明
- [x] 未新增 ASR 字幕图层、区域或控件
- [x] `EditorTool` 顺序不变，在既有面板内扩展

## 高保真画板

- [x] 10.2 画板覆盖 `ui/README.md` 异常状态表「素材/下载」行全部场景
- [x] 10.3 画板覆盖「编辑/导出」行全部场景
- [x] 全部 SVG 通过 XML 解析，抽查渲染无溢出/无重叠
- [x] SVG 分层可编辑（Inkscape 命名图层、可编辑文本、隐藏标注层得纯设计稿）
- [x] 色值/字阶/圆角/间距全部取自 `WorkspaceTokens.kt`，无新增令牌
- [x] 标注含间距、字号、色值、组件尺寸
- [x] 关键文字对比度实测 ≥ 4.5:1，结果写入规范文档
- [x] 触控目标 ≥ 48dp
- [x] 两份规范含开发对接映射（Composable 落点、UiState 字段、UiEvent、strings key）

## 待确认项

- [x] U1–U7 全部记录在案，每项含当前假设与影响范围
- [x] 真实授权回放样本未取得的事实明确标注，未臆造协议细节