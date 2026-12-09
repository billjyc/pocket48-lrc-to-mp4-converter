# 07 · 回归与验收

## 阶段 A 已验证

- 同一 Android 16 Pixel 9 Pro XL 模拟器运行 0274798 对应的幕刻 APK。捕获创作首页、历史、设置和导出结果，另用仓库 sample.lrc 进入生成任务后取消。 [首页](screenshots/baseline-home.jpg) · [历史](screenshots/baseline-history.jpg) · [设置](screenshots/baseline-settings.jpg) · [结果](screenshots/baseline-result.jpg) · [任务](screenshots/baseline-task.jpg)
- 相册实际短片由 ffprobe 核对为 H.264 单视频轨、1280×480、30 FPS、6.200 秒、186 帧。图片背景和绿幕的原型封面来自先前实际 App 输出，并在 Chrome 原型中播放同源短片。
- Chrome 驱动原型逐项检查 8 张评审板的 31 个状态与媒体文件加载。360 和 393 px 视口各检查了 1.3 倍字体下的设置页宽度，未出现横向溢出。
- 点击验证粘贴表单错误、加载取消、现有草稿替换确认、模板应用确认、任务跨 Tab 共享进度、取消二次确认、演示完成和 MP4 播放。另检查作品搜索、显示名、设置返回丢弃提示、保存与主题切换。
- Impeccable 对原型目录进行静态扫描，结果为 0 项发现。
- 阶段 A 未修改 Android 生产代码，因此未重跑 Gradle 构建、核心或设备回归套件。当前 iQOO 未连接，实拍为模拟器证据。

原型复查可从首页点击「粘贴链接」，输入无效链接确认错误提示。输入任意 HTTPS 示例地址读取后可取消。回到首页生成视频，在作品的「生成中」看同一进度。评审栏「演示任务完成」可打开结果并播放短片。设置中修改配色后按返回可看到保存作用域提示及丢弃确认。

## 获批后执行

| 回归范围 | 重点通过条件 |
| --- | --- |
| JVM 与仓库 | 332 条样例、导入事务取消/写失败与进程重建竞态、草稿图片与模板/任务所有权、默认值新增字段的旧数据兼容、模板同步保留、相同秒文件名、重复提交、成功记录去重。 |
| Android UI | 360／393 dp、浅色、1.3／2 倍系统字、横屏、IME、TalkBack、系统返回、焦点和选中语义。Compose 用例以事件和语义节点覆盖导入、草稿、筛选、设置、结果及任务入口。 |
| 相册与播放 | 旧命名与新命名、别名独立、外部删除、隐私权限拒绝、移除记录保留文件、删除及系统授权、分享 URI、播放器释放。解析真实尺寸、帧率、时长、轨道、大小与路径。 |
| 模板与工作台 | 覆盖安装保留数据。模板快速应用、取消、选区／预览与成片一致。工作台面板、播放位置、全屏与样式持久化按 Phase 6 用例回归。 |
| 任务与恢复 | 切 Tab、按 Home、无通知权限、重复提交、失败、取消、相册发布恢复、进程终止后的中断、后台期间修改项目或删除模板。只允许一个任务占用编码器。 |
| 性能与设备 | iQOO 优先，再覆盖 Android 9 和近版 Android。使用同设备、同 LRC、同参数，分别比较编码与保存耗时、峰值 PSS、文件大小、帧数和平均处理速率。对比开作品列表并取封面时的后台生成情况，录入采样次数、编码器与热状态。检查绿、蓝、纯色和图片，按真实测试记录剪映播放与导入。 |

按仓库要求执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug`、`./gradlew :app:lintDebug` 和可用设备的 `./gradlew :app:connectedDebugAndroidTest`。每个独立提交记录结果，旧设备或真机限制单独标注。

## 实际使用的 Skills

- UI/UX Pro Max 做了信息层级、Compose 导航、可达状态检索。Mobile Android Design 用于紧凑底栏、宽屏轨、安全区和触控。沿用既有品牌色，保留浅色模式。
- Impeccable 用于操作型页面规范、实际 Chrome 截图及静态扫描。其自动扫描未找到根目录 DESIGN.md，本轮使用仓库的 [Phase 3 Design System](../phase-3/DESIGN.md)、Phase 6／7 规范与可见实现。
- Compose Kotlin Agent Skills、Android Kotlin Compose、Android Kotlin Architecture 及 Android Architecture Review 用于检查现有路由、组件复用、单数据源、协程生命周期及草稿持久化边界。
- Android Kotlin Testing 与 Android Testing Quality 用于设计回归矩阵、真实设备优先项和测试范围。已安装目录未找到与 design-system 同名的独立 Skill，设计系统工作依据仓库 Token 和上述视觉 Skills。
