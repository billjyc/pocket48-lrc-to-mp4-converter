# Phase 10.2 UI 设计规范 · 口袋48回放下载与视频预览（v2.1）

> **版本：v2.1**（入口变更修订）。变更说明：创作入口改为**创作首页（ImportScreen）导入弹层粘贴口袋48录播分享链接**（不再直接粘贴 LRC 链接），解析建项后进入编辑页**视频 Tab 自动加载录播信息卡**；编辑页内无链接输入控件，相册导入保留为并列入口。v2.1：新建任务移除本地文件导入；弹幕随解析一起下载。
> 配套需求：`docs/optimization/phase-10.2/01-design.md`（v2.1，权威，尤其 §3.1 两阶段流程、§4.5 UI 改动、§5.3 状态与事件、§6 ProjectDraft.replay、§7 异常表、§10 决策 4）；决策记录：`docs/optimization/phase-10.2/00-decisions.md`；产品边界：`PROJECT.md` §2.3。
> 本规范只描述 UI/UX 与状态呈现，不改变 01-design.md 的架构与数据决策；冲突时以 01-design.md 为准。
> 视觉基准：`app/src/main/java/com/pockt48/lrc_to_cc_video/ui/theme/WorkspaceTokens.kt`（M3 深色工作台）。所有画板为 1× 密度（dp/sp 数值即像素）。

## 0. 阅读方式

- `01–12` 每张 SVG 为 760×840 画板：左侧 360×800 手机框（@20,20），右侧 x412–740 为标注列（尺寸、状态、事件、文案）。
- SVG 使用 Inkscape 命名图层（`inkscape:groupmode="layer"`），可在 Inkscape 中按层隐藏；标注层 `layer-annot` 可整体隐藏得到纯 UI 稿。
- 全部文字为可编辑 `<text>`（无路径轮廓文字）。中文族：`Roboto, 'Noto Sans SC', 'PingFang SC', 'Microsoft YaHei', sans-serif`；数值/ID/时间码：`'Roboto Mono', 'SF Mono', Menlo, monospace`。
- 稿内标题、主播、字节数、liveId、链接等均为**示意数据**，非真实业务数据。

## 1. 交付物清单

| 文件 | 内容 | 关键状态 |
|---|---|---|
| `01-import-link.svg` | 创作首页 + 导入弹层（空态） | 弹层输入 replayInput；首页在 scrim 下 |
| `02-import-resolving.svg` | 导入弹层 · 解析中 | replayResolving=true；无百分比 |
| `03-import-resolve-error.svg` | 导入弹层 · 解析失败 | replayResolveError != null；不建项 |
| `04-replay-info-card.svg` | 视频 Tab · 录播信息卡（自动加载） | replayInfo != null；下载/相册并列入口 |
| `05-replay-download-confirm.svg` | 下载前确认（由 04「下载视频」触发） | 预估大小/磁盘预检/Wi-Fi 优先；开始下载 |
| `06-replay-downloading-known.svg` | 下载中 · 已知总大小 | 确定进度条 + 百分比 + 速率 |
| `07-replay-downloading-unknown.svg` | 下载中 · 未知总大小 | 不确定进度条 + 已接收字节，无百分比 |
| `08-replay-paused.svg` | 已暂停 | 继续下载/取消任务；进度保留 |
| `09-replay-remux-verify.svg` | 封装/校验中 | 下载完成后处理，无百分比 |
| `10-replay-failed.svg` | 失败 | 三类失败卡 + 各自恢复动作 |
| `11-replay-completed.svg` | 完成 | 素材卡 + 来源 sourceId；更换视频/移除 |
| `12-components-tokens.svg` | 组件与令牌规格 | 按钮/输入/进度/Chip/色板/字阶 |

**分层说明**：

- **01–03（首页 + 弹层场景）** 六层 id：`layer-bg`（背景与框架）/ `layer-topbar`（顶栏与状态栏）/ `layer-home`（首页内容）/ `layer-sheet`（导入弹层，含 scrim）/ `layer-nav`（底部导航）/ `layer-annot`（标注，可隐藏）。注意：Inkscape 按文档顺序渲染图层，为保证 scrim 与弹层正确遮盖底部导航，**文档顺序为 bg → topbar → home → nav → sheet → annot**（nav 层先于 sheet 绘制，图层 id 与集合不变）。
- **04–12（工作台场景）** 沿用既有六层 id：`layer-bg` / `layer-topbar` / `layer-monitor` / `layer-panel` / `layer-toolbar` / `layer-annot`。

## 2. 设计原则与框架

1. **沿用 M3 深色工作台**：不引入新主题。颜色、字阶、圆角、间距一律取 `WorkspaceTokens.kt`（见 §3）。
2. **链接输入在创作首页导入弹层；录播信息卡与下载任务卡装配在视频面板内**（01-design §4.5）。编辑页视频 Tab 内**没有链接输入控件**；不新增导航目的地。
3. **创作首页**（`ImportScreen.kt`）：WorkspaceScaffold 标题「幕刻」+ 右上「帮助」；「开始创作」按钮打开 `ModalBottomSheet`；首页含最近项目列表与模板库区；底部导航「创作 / 作品 / 设置」。弹层打开时首页内容与底部导航在 scrim（黑 60%）下半透明呈现。
4. **导入弹层**：顶角圆角 20，surfaceContainer #1D2025，拖拽把手 34×4 #818A95；标题「导入录播」（规划文案，headlineSmall 24）；URL 输入框 + 「解析并导入」主按钮（v2.1：新建任务不提供本地导入，弹层无该次要按钮）。
5. **编辑页工作台框架不变**（04–12）：状态栏 24 + 顶栏 64（返回箭头 + 项目名 + 更多 + 「导出」按钮 64×48）+ 监视器 290 + 视频面板（顶 y379、顶角圆角 20、把手 34×4 @(163,401)、底 y716）+ 底部工具栏 83（y717，五 Tab：样式 / 视频 / 画面 / 时间 / 导出）。视频 Tab 选中态：40×25 pill `primaryContainer` 底 + `primary` 图标与文字。
6. **单一状态源**：弹层侧与编辑页侧状态均由 `EditorUiState` 派生（§5.3 of 01-design），UI 不持有私有业务状态。
7. **进度诚实**：解析/封装/校验阶段无进度量，用不确定指示器，禁止伪造百分比；下载阶段按 Content-Length 有无切换确定/不确定形态。
8. **可达性**：主按钮最小高 52，触控目标 ≥48；错误不只靠颜色（配图标 + 文案）；正文对比度满足深色底。

## 3. 令牌表（取自 WorkspaceTokens.kt）

### 3.1 颜色

| 令牌 | 色值 | 用途 |
|---|---|---|
| surface | `#15171B` | 页面/顶栏底 |
| surfaceContainer | `#1D2025` | 面板/弹层/卡片底 |
| surfaceVariant | `#252A30` | 信息卡/次级容器/禁用按钮底 |
| onSurface | `#F5F6F7` | 主文字 |
| onSurfaceVariant | `#9BA3AD` | 次文字/图标 |
| primary | `#C9F66C` | 主按钮/选中/进度 |
| onPrimary | `#19210D` | 主按钮文字 |
| primaryContainer | `#344521` | 选中 Tab/Tonal 按钮/Chip 底 |
| onPrimaryContainer | `#F0FFD4` | 容器上文字 |
| secondary | `#82CFFF` | 次强调（链接/信息） |
| secondaryContainer | `#253846` | 信息横幅底 |
| onSecondaryContainer | `#D1E8F4` | 信息横幅文字 |
| error | `#FF9B9B` | 错误图标/描边 |
| errorContainer | `#56202A` | 错误横幅底 |
| onErrorContainer | `#FFDADD` | 错误横幅文字 |
| outline | `#6C7682` | 描边按钮/未选 Chip |
| outlineVariant | `#353B43` | 分隔线/输入框描边 |
| ViewerMatte | `#0E1013` | 监视器黑边 |
| ViewerForeground | `#F5F6F7` | 监视器前景 |
| ViewerSecondary | `#ADB4BE` | 监视器次级/时间码 |

弹层 scrim：`#000000` opacity 0.6（ModalBottomSheet 默认 scrim 的稿面表达）。监视器内绿幕/弹幕彩色为内容示意，沿用既有画板，不属于 UI 令牌。

### 3.2 字阶（sp）

| 角色 | 字号/行高 | 字重 | 例 |
|---|---|---|---|
| headlineSmall | 24/32 | SemiBold | 弹层标题「导入录播」 |
| titleLarge | 22/28 | SemiBold | 面板标题「视频」 |
| titleMedium | 16/24 | SemiBold | 首页区块标题、信息卡标题 |
| bodyLarge | 16/24 | Regular | 正文 |
| bodyMedium | 14/20 | Regular | 按钮文字、说明 |
| bodySmall | 12/16 | Regular | 辅助说明、Chip |
| labelLarge | 14/20 | Medium | 按钮/Tab |
| Mono | 12/16（小件 10） | Regular | 字节、速率、时间码、liveId、链接 |

### 3.3 圆角 / 间距 / 尺寸

- 圆角：按钮/输入/卡片 6–8；面板与弹层顶角 20；Chip 6；进度轨 2。
- 间距：页面水平留白 16；卡片内边距 12；控件间距 8/12。
- 尺寸：主按钮高 52、次按钮高 48、弹层输入框高 72（示意链接折两行）、Chip 高 24（任务卡状态 Chip 20）、进度轨 304×4（不确定游标 96×4）、触控 ≥48。

## 4. 状态流（两阶段，与 01-design §3.1/§5.3 对齐）

```mermaid
flowchart TD
    A[创作首页 · 开始创作] --> B[导入弹层 01<br/>粘贴录播分享链接]
    B -->|ResolveReplay| C[解析中 02<br/>转圈+禁用，无百分比]
    C -->|失败：仅更新 replayResolveError| D[解析失败 03<br/>重试]
    D -->|重试 ResolveReplay| C
    C -->|取消 CancelImport| B
    C -->|成功：resolve → 下载弹幕 LRC（随解析一起）→ 建项<br/>携带 ReplayInfo + replay 引用| F[编辑页视频 Tab<br/>信息卡 04 自动加载]
    F -->|恢复最近项目：replay != null 且无素材| H[RefreshReplayInfo 按需刷新<br/>replayRefreshing]
    H -->|刷新失败| I[刷新失败，重试<br/>不阻断编辑]
    I -->|重试| H
    F -->|下载视频| J[下载前确认 05]
    J -->|ConfirmReplayDownload| K[下载中 06/07<br/>前台服务]
    K -->|PauseReplayDownload| L[已暂停 08]
    L -->|ResumeReplayDownload| K
    K -->|CancelReplayDownload| F
    K -->|下载完成| M[封装/校验中 09]
    K -->|失败| N[失败 10]
    M -->|失败| N
    N -->|RetryReplayDownload| K
    M -->|成功| O[完成 11<br/>登记素材 → 预览]
    O -->|DeleteReplayAsset| F
```

- 弹层侧字段：`replayInput` / `replayResolving` / `replayResolveError`；事件：`ReplayInputChanged` / `ResolveReplay`（取消复用既有 `CancelImport`）。
- 编辑页侧字段：`replayInfo` / `replayRefreshing` / `replayError` / `replayVariantIndex` / `download`；事件：`RefreshReplayInfo` / `ReplayVariantSelected` / `ConfirmReplayDownload` / `PauseReplayDownload` / `ResumeReplayDownload` / `CancelReplayDownload` / `RetryReplayDownload` / `DeleteReplayAsset`。
- `DismissReplay` 已随 v2 移除（编辑页不再有链接输入与解析错误横幅）。
- 下载任务由前台服务持有，页面退出不取消；重进按任务 ID 重订阅（01-design §5.4）。

## 5. 逐屏规格

### 01 创作首页 + 导入弹层（空态）

- 首页（scrim 下）：顶栏「幕刻」+「帮助」；「开始创作」按钮 328×116 @(16,108) rx20 primaryContainer；「最近项目」区（两条示意项目，LRC 徽标 27×30）；「我的模板」区（绿幕经典 / + 新建模板，158×48 描边按钮）；底部导航 80（创作/作品/设置）。
- 弹层：顶 y420，顶角 20，把手 34×4 @(163,432)；标题「导入录播」24 @(16,486)；提示卡 328×48 @(16,502) surfaceVariant，12 号两行说明。
- 输入框 328×72 @(16,562) rx6，label「录播分享链接」12，右侧「粘贴」TextButton；示意链接 Mono 10 折两行：`https://h5.48.cn/2019appshare/memberLiveShare/` + `?id=1336456087340912640`（示意数据）。占位文案「粘贴口袋48录播分享链接」。
- 主按钮「解析并导入」328×52 @(16,650)；页脚说明 12 @(16,782)。
- 标注：两种链接形态（`/?id=<liveId>` 与 `/index.html?id=<liveId>`）均支持；成功路径 ResolveReplay → 下载弹幕 LRC（随解析一起）→ 建项 → onEdit 落视频 Tab（04 自动加载）；liveId 校验在解析层，UI 不做网络请求。

### 02 导入弹层 · 解析中

- 同 01 框架；输入框禁用（文字 onSurfaceVariant，粘贴隐藏）。
- 主按钮禁用：surfaceVariant 底，Ø20 描边 3 转圈 + 「解析中…」14 onSurfaceVariant；**无百分比**。
- 次按钮位置改为「取消导入」TextButton（复用 CancelImport，回 01 输入保留）；解析中仅可「取消导入」。
- 标注：成功路径（resolve → 下载弹幕 LRC（随解析一起，danmakuUrl + LrcSource.fetchFile）→ 建项 → 视频 Tab）与失败路径（仅 replayResolveError → 03，不建项），引用 01-design §5.3。

### 03 导入弹层 · 解析失败

- 错误横幅 328×72 @(16,502) errorContainer：警告图标 error + 标题 14 SemiBold「该回放不允许下载或链接无效」（主示例，review=false）+ 正文 12「请检查链接后重试」。
- 输入框下移 24 至 @(16,586)，描边 error，输入保留；主按钮「重试」328×52 @(16,666)；页脚 12 @(16,750)「仅下载平台允许访问的回放 · 视频不经过服务器」（次按钮移除后页脚上移，保持视觉平衡）。
- 标注：不建立项目、不产生任务与临时文件，仅 replayResolveError；三类文案（链接非法 / 回放不存在或无权访问 / 不允许下载）；下一次 ReplayInputChanged 清除错误；新建任务无本地导入降级。

### 04 视频 Tab · 录播信息卡（自动加载）

- 工作台框架沿用 05–12（顶栏项目名 + 导出；监视器绿幕示意；底部 Tab 视频选中）。
- 信息卡 328×146 @(16,467) surfaceVariant：封面 96×54 @(28,479) rx6（示意占位）；标题 16 @(136,495)；主播·直播时间 12 @(136,517)；回放 ID Mono 12 @(136,535)；「LRC 已就绪 · 429 条」Chip 132×24 @(28,545) primaryContainer。
- 清晰度（U3 已核实为单值，01-design §2.1）：label 12 @(28,595)；**主态为单值只读 Chip「默认」**；列表形态 Chip 单选（1080P 选中 primaryContainer+primary 描边 / 720P 未选 outline）仅作多码率兼容示例，事件 ReplayVariantSelected(index)。
- 并列双按钮 158×52 间距 12：「下载视频」primary @(16,625) → 05 下载前确认；「从相册导入」Tonal @(186,625) → 10.1 PickVideo。辅助说明 12 @(16,697)。
- 标注：replayInfo != null 自动呈现，数据由弹层建项携带，**无链接输入控件**；恢复最近项目（replay != null 且无已登记素材）按需 RefreshReplayInfo（U2 签名可能过期），replayRefreshing 显示刷新指示；刷新失败子态「刷新失败，重试」（errorContainer specimen），不阻断编辑与相册导入；replayInfo == null（历史纯 LRC 项目）维持 10.1 空态。

### 05 下载前确认

- 由 04 信息卡「下载视频」触发的确认形态（装配在视频面板内，非全屏对话框）。
- 确认卡 328×120 @(16,467) surfaceVariant：预估大小行「2.2 GB（估算）」（实测 `playStreamPath` 为单码率 media playlist，**无 BANDWIDTH**，改用 HEAD 抽样 3–5 个分片取平均码率 × 总时长估算；无长度信息显示「未知」）；磁盘空间行「可用 24 GB · 需约 4.7 GB」；说明「分片 + 封装需双份空间，另留 256 MB 余量」（磁盘需求 = 预估×2 + 256 MB，U7 待验证）；分隔线；「Wi-Fi 优先」14 + Switch 52×32 @(280,555)（开：轨道 primary / 滑块 onPrimary）。
- 非 Wi-Fi 时显示流量警示横幅 328×36 @(16,599) secondaryContainer「当前为移动网络，继续下载约消耗 1.8 GB 流量」；用户可坚持继续 → `ConfirmReplayDownload(allowMobileNetwork = true)`。
- 主按钮「开始下载」328×52 @(16,647) → ConfirmReplayDownload，进入 06/07，前台服务启动；usableSpace < 预估×2 + 256 MB 时主按钮禁用，文案「空间不足」，引导清理后重试（标注 specimen）。
- 标注：同任务运行中 → 拒绝提交并提示；同 liveId 已登记 → 提示「重新下载将新增版本」。

### 06 下载中 · 已知总大小

- 任务卡 328×150 @(16,467) surfaceVariant：标题 14 + 清晰度 Chip 60×20 @(272,477) secondaryContainer（「1080P」）；状态「正在下载媒体分片 · 42/300」12。
- 确定进度轨 304×4 @(28,525) 圆角 2（primary 填充，轨 outlineVariant）；「756 MB / 1.8 GB（估算）」Mono + 「42%」primary 右对齐 + 速率「1.2 MB/s · Wi-Fi」12（滑动窗口估算）。
- 阶段条（y597，10sp）：解析 → 下载 → 封装 → 校验 → 登记；完成 ✓ / 进行中 primary 空心环 / 待执行灰点。
- 操作：「暂停」Tonal / 「取消下载」描边红字，158 宽双列 @y629（PauseReplayDownload / CancelReplayDownload，取消需二次确认，见 §6）；helper「退出页面不会中断下载 · 进度由前台服务维持」。
- 前台服务通知同步进度；页面退出任务不取消。

### 07 下载中 · 未知总大小

- 同 06 布局；清晰度为单值形态只读 Chip「默认」（U3）；状态「正在下载媒体分片 · 87 个分片」。
- 不确定进度：304×4 轨上 96×4 primary 游标循环；仅显示「已下载 312 MB」（Mono）+「总大小未知，不显示百分比」，**无百分比、无总量**。
- 操作同 06；helper「总量未知时按已下载量动态复检磁盘空间」。
- 标注：Content-Length / BANDWIDTH 缺失时禁止伪造总量；获得总量后切换 06 形态。

### 08 已暂停

- 任务卡状态 Chip 140×20「已暂停 · 网络中断」；进度轨保留当前进度（primary 填充 opacity 0.45），42% 置灰（onSurfaceVariant）；「已下载 756 MB · 42/300 分片，进度已保留」。
- 提示「网络恢复后可继续，已完成分片不重下」；阶段条下载节点置灰。
- 操作：「继续下载」primary 158×52（ResumeReplayDownload，Range 续传）/「取消任务」描边红字 158×52 @y629；helper「取消将清理本任务临时文件，已登记素材不受影响」。取消后回信息卡 04。

### 09 封装/校验中

- 下载完成后进入 remux/校验：阶段卡 328×130 @(16,467)，Ø20 描边 3 转圈 + 「正在封装 MP4」16 + 「不重编码，仅更换封装为标准 MP4」12；子步骤（合并分片 · 完成 / 封装 MP4 · 进行中 / 校验 · 待执行）；不确定指示器，**无百分比**。
- 校验清单卡 328×88 @(16,609) 描边：可 seek·时长核对 / 音画时长差 / 关键帧 seek（头中尾）/ 真实播放冒烟 / H.264+AAC 轨道 / MediaExtractor 可读。
- 无暂停/恢复与操作按钮；成功自动登记转 11，失败转 10。

### 10 失败

- 三类失败卡 328×60 errorContainer（画板并列展示，实际同一时刻仅一张卡），失败模型 `Failed(taskId, code, message, retryable)`：
  - 「下载链接已过期」（U2，403/410）→ 动作「刷新授权并重试」：自动重新解析刷新地址后重试一次（RefreshReplayInfo + RetryReplayDownload）。
  - 「存储空间不足」（需约 3.9 GB · 当前可用 1.2 GB）→ 动作「清理空间后重试」（RetryReplayDownload）。
  - 「该回放类型暂不支持」（加密 / 分离轨 / 直播流不提供下载）→ 动作「从相册导入」（10.1 PickVideo）。
- helper「失败不登记半成品 · 可重试失败保留分片」；网络中断 / 封装失败 / 校验失败等其余分类文案按 01-design §7。

### 11 完成

- 复用 10.1 素材卡 328×118 @(16,467)：封面 96×54 + 时长角标「1:02:30」（Mono）；标题 16「周末歌回点歌场_林小满」；meta 14「1920×1080 · 1:02:30 · 1.8 GB」；属性 Chip：音轨 AAC / SDR / 30 fps。
- 「素材已就绪 · 本地私有副本」状态行 + 来源 Mono「来源 replay-12345678-v1」；素材已登记，监视器切换本地素材预览。
- 操作：「更换视频」Tonal 158×48 /「移除」描边红字 158×48 @y635（DeleteReplayAsset，二次确认）；helper「移除仅删除本地副本，不影响平台回放」。移除后回信息卡 04（replayInfo == null 时回 10.1 空态）。
- 导出沿用 10.1 流程，不在本 Phase 改动。

### 12 组件与令牌

- 组件 specimen：主按钮（52）/Tonal（48）/描边按钮/TextButton；输入框（圆角 6，**仅用于创作首页导入弹层**，编辑页无链接输入）；确定/不确定进度轨（304×4，圆角 2）；圆形指示器 Ø20 描边 3；Chip（24，选中/未选/只读）；错误/信息横幅。
- 色板与字阶按 §3 全量列出；标注层给出令牌名与色值对照。

## 6. 交互与文案约定

- 取消下载/移除素材为破坏性操作：触发后弹二次确认（AlertDialog，M3 默认），文案说明将清理临时文件/本地素材副本。
- 错误文案分类见 01-design §7；弹层解析失败主示例「该回放不允许下载或链接无效」；不使用「解析失败(code)」类裸错误码。
- 字节显示：≥1GB 用 GB（1 位小数），≥1MB 用 MB，否则 KB；速率同单位 + `/s`；时间码短时长 `mm:ss`、超 1 小时 `h:mm:ss`（稿内 00:12 / 1:02:30）。
- 直播时间仅作展示，不参与弹幕偏移；LRC 条数取实际解析结果（稿内 429 为示意）。
- 弹层标题「导入录播」、占位「粘贴口袋48录播分享链接」、按钮「解析并导入」为规划文案，实现时进 strings 资源。

## 7. 可访问性实测与验收对照

### 7.1 对比度（Python 复算，WCAG 2.x 相对亮度公式）

| 用途 | 前景 / 背景 | 实算 |
|---|---|---|
| 页面主文字 | `#F5F6F7` / `#15171B` | 16.58:1 |
| 页面次文字 | `#9BA3AD` / `#15171B` | 7.04:1 |
| 弹层面板主文字 | `#F5F6F7` / `#1D2025` | 15.10:1 |
| 弹层面板次文字 / helper | `#9BA3AD` / `#1D2025` | 6.41:1 |
| 信息卡主文字 | `#F5F6F7` / `#252A30` | 13.36:1 |
| 信息卡次文字 / 禁用文字 | `#9BA3AD` / `#252A30` | 5.67:1 |
| 主按钮文字 | `#19210D` / `#C9F66C` | 13.35:1 |
| Tonal / 选中态文字 | `#F0FFD4` / `#344521` | 9.88:1 |
| 主色文字 / 进度条 | `#C9F66C` / `#344521` | 8.36:1 |
| 信息容器文字 | `#D1E8F4` / `#253846` | 9.56:1 |
| 信息强调文字 / 图标 | `#82CFFF` / `#253846` | 7.11:1 |
| 错误文字 | `#FF9B9B` / `#1D2025` | 8.10:1 |
| 错误卡次文字 | `#FF9B9B` / `#252A30` | 7.17:1 |
| 错误容器文字 | `#FFDADD` / `#56202A` | 9.98:1 |
| 描边 / 分隔线（非文本） | `#6C7682` / `#1D2025` | 3.54:1（≥3:1） |
| 监视器主文字 | `#F5F6F7` / `#0E1013` | 17.61:1 |
| 监视器次文字 | `#ADB4BE` / `#0E1013` | 9.12:1 |
| 监视器进度 / 主色 | `#82CFFF`、`#C9F66C` / `#0E1013` | 11.18:1 / 15.32:1 |
| 弹层 scrim 上白字 | `#FFFFFF` / `#000000` | 21.00:1 |

全部文本组合 ≥4.5:1；`#353B43`（outlineVariant）仅作装饰性极细分隔，不承载信息，不计入文本对比度。画板中 `#FFE066`、`#7FD4FF` 为预览区示意弹幕文字，不属于工作台 UI 文本，不纳入本表。

### 7.2 触控目标与状态表达

| 元素 | 视觉尺寸 | 触控热区 | 说明 |
|---|---|---|---|
| 主按钮（解析并导入 / 开始下载） | 高 52 | ≥52×304 | 满足 48dp 下限 |
| 次级 / Tonal 按钮 | 高 48 | ≥48 | 满足下限 |
| 底部工具栏 Tab | pill 40×25 | 列宽 72×83 | 热区由整列提供 |
| 属性 Chip | 高 24 | ≥48（上下外扩） | 只读 Chip 不可点，不设热区 |
| 拖拽把手 | 34×4 | 弹层 header 整条 34×48 | 手势热区外扩 |
| 进度条 / 指示器 | 轨 304×4 / Ø20 | 不可交互 | 仅展示 |

状态表达：错误均配图标 + 文案 + 恢复动作，不只靠颜色（红 `#FF9B9B` 仅作辅助）；不可用态同时降低不透明度并给禁用语义；不确定进度不显示百分比，避免误导。

### 7.3 验收清单

- [ ] 01–12 画板齐备，图层/文字可编辑，令牌与 WorkspaceTokens 一致。
- [ ] 创作入口在首页弹层；编辑页视频 Tab 无链接输入控件；相册导入并列保留。
- [ ] 解析/封装/校验无百分比；下载按 Content-Length 切换确定/不确定。
- [ ] 错误态有图标 + 文案 + 恢复动作；破坏性操作有二次确认。
- [ ] 状态/事件命名与 01-design §5.3 一致（无 DismissReplay/ResolveAddress/ImportFile；既有 `AddressChanged` 由 `ReplayInputChanged` 取代）。

## 8. 开发映射（实现时对照，非本交付物范围）

| 画板 | 代码落点 |
|---|---|
| 01–03 | `ui/editor/ImportScreen.kt` 弹层改造：`OutlinedTextField`（:238–264）改为录播链接输入；`ModalBottomSheet`（:232–278）标题/占位/按钮文案；`ImportLink`（:96，现主按钮 :265–267）语义改为解析录播；事件 `AddressChanged`（:95）改名 `ReplayInputChanged`。弹层侧 `EditorUiState`：`replayInput` / `replayResolving` / `replayResolveError`；事件 `ReplayInputChanged` / `ResolveReplay`（取消复用 `CancelImport` :97）。v2.1：弹层不新增本地文件导入 |
| 建项跳转 | `ui/editor/EditorScreen.kt:382–395` `onEdit` 落视频 Tab；`ProjectDraft.replay` 引用见 `data/settings/ProjectDrafts.kt:6–16` |
| 04 | 视频面板信息卡：编辑页侧 `EditorUiState`：`replayInfo` / `replayRefreshing` / `replayError` / `replayVariantIndex`；事件 `RefreshReplayInfo` / `ReplayVariantSelected`；`replayInfo == null` 走 10.1 空态 |
| 05–11 | 视频面板任务卡：`download` 状态；事件 `ConfirmReplayDownload` / `PauseReplayDownload` / `ResumeReplayDownload` / `CancelReplayDownload` / `RetryReplayDownload` / `DeleteReplayAsset`；前台服务与任务恢复按 01-design §5.4 |
| 12 | `ui/theme/WorkspaceTokens.kt`（只读基准）；strings 增量：弹层标题/占位/按钮/错误分类文案 |

移除/改名项：`AddressChanged` 改名 `ReplayInputChanged`；`DismissReplay`、`ResolveAddress`、`ImportFile` 在工程中本就不存在；编辑页面板内链接输入与解析错误横幅不新增（v2）；弹层不提供本地文件导入（v2.1），`ImportRecent` 保留。

## 9. 已知限制

- 画板为静态示意，动效（转圈、不确定进度游标、弹层升降）以 M3 默认实现为准。
- 封面缩略图加载策略：实测 `coverPath` 为根相对路径，须拼 `https://source.48.cn`（01-design §2.1）；无签名过期问题，加载失败按占位处理。
- 单值清晰度形态（U3）的 Chip 只读样式为规范建议，实现可按 M3 AssistChip 只读态微调。
