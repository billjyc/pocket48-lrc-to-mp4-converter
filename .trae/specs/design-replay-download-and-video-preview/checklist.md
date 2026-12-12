# Checklist

## 交付范围

- [x] 仅新增 `docs/optimization/phase-10.2/` 与 `docs/optimization/phase-10.3/` 下的设计文档与画板
- [x] 边界外冒烟验证（用户授权「先跑样本 B 的 Transformer 冒烟测试」）：新增 `app/src/androidTest/.../experiment/TransformerReplaySmokeTest.kt`、`app/build.gradle.kts` debug 加 `applicationIdSuffix = ".debug"`（真机与正式签名包共存所需）；**未新增依赖、未改后端、未改业务代码**；`gradle/gradle-daemon-jvm.properties` 为 Gradle 自动生成，已清理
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
- [x] 真实回放样本已取得 2 条并实测（大视频 `liveId=1327018188228857856`、小视频 `1337961670523031552`），U1/U2/U3 结论回填 10.2 §2.1；小视频 73 段全量拼接 + 无损转封装 + 全量解码均通过；发现并回填「真实样本存在中途内容空洞 → 禁止归一化 PTS」；未覆盖场次（加密/多码率）仍标注待验证，未臆造协议细节
- [x] U4 真机冒烟（样本 B）：Transformer 对本地拼接 TS 的 transmux **长时卡死**（`joined.ts` 423s 卡在输出 43MB、`pre.ts` 129.5s 卡在 30.8MB，`gap.ts` 29.9s 含 4s 空洞却完成）——卡死非确定性、与内容空洞无关；结论「A2 的 remux 落地 MediaExtractor/MediaMuxer 兜底，Transformer transmux 不可依赖」已回填 10.2 §3.4 / §11 U4 / §12 门禁
- [x] FFmpeg Remux PoC（样本 B 四分段真机）：三路线对比结论——Transformer 129.5s 卡死；MediaExtractor+MediaMuxer（`NativeMp4Remuxer`）≤264s 通过但 423s 卡死 @414s；**FFmpeg stream copy 唯一稳定处理 423s**（1.9s、输出 150,125,644 字节 == 桌面 `-c copy` 基线）。调研报告 `docs/optimization/phase-10.2/02-ffmpeg-remux-poc.md`，选型「FFmpeg stream copy 主路线 + MediaExtractor+MediaMuxer 短回放兜底」已回填 10.2 §3.4/§11 U8/§12、两份 Skill；30/60/180 分钟长回放、APK 体积增量、LGPL 合规、剪映兼容仍待验证
- [x] **FFmpeg 生产接入与专项验收（2026-12-11，用户授权）**：
  - [x] 依赖由 `androidTestImplementation` 改为 `implementation`；release 增加 ABI 过滤（arm64-v8a + armeabi-v7a）
  - [x] 独立适配组件：`FfmpegEngine`（唯一 FFmpegKit 静态 API 调用点）、`FfmpegRemuxCommand`（纯 Kotlin 参数数组）、`FfmpegRemuxer`（生产 remux）、`Mp4Probe`（输入探测 + 输出全量校验）、`ReplayRemuxer` 契约与 `ReplayModule` 绑定
  - [x] 不自动兜底：`NativeMp4Remuxer` 仅作实验对照，未绑定生产
  - [x] 上一轮 PoC 报告 6 处勘误已修正（倍率 219×、字节级一致撤回、≤264s 非阈值、pre/post 补测、根因未证实、包版本 vs 核心版本）
  - [x] 依赖审计：FFmpeg 核心 n6.1.4（Lavc60.31.102/Lavf60.16.100）、`--enable-version3` 且无 `--enable-gpl`、min 包（mediacodec+zlib）、NDK r27d、`--disable-programs`、arm64 全部 `.so` LOAD 段 0x4000 对齐、APK `zipalign -P 16` 校验通过
  - [x] APK 体积：release 38,290,601 字节（FFmpeg .so 占 28,560,356 字节）；debug 105,976,850 字节（四 ABI .so 61,241,664 字节）
  - [x] 真机专项（NOH-AN00 / Android 12）：`gap`/`pre`/`post`/`b_full` 与 30/60/97 分钟真实回放，各 3 次取中位数（97 分钟：2.15GB → 中位 78.5s、74×、输出 2,081,981,344 B、视频 116,340 帧 / 音频 250,526 samples）
  - [x] 取消/失败/无音轨/连续任务/旧 partial 场景测试 **7/7 通过**：取消返回码 255、157ms 退出、退出后文件不再增长、无 `.partial` 残留；损坏源抛 `RemuxException`；无音轨输出仅 video
  - [x] 文档：`docs/adr/ADR-0010-Use-FFmpeg-For-Replay-Remux.md`、`docs/optimization/phase-10.2/03-production-acceptance.md`、10.2/10.3 设计、需求文档、两份 Skill
  - [ ] 未验证：180 分钟真实回放（无样本）、磁盘不足与 native 崩溃注入、剪映实际导入、16KB 设备实机运行、社区 fork 长期维护与 LGPL 法务确认、streamhash 字节级校验、下载层（HLS 分片下载/续传）尚未实现
