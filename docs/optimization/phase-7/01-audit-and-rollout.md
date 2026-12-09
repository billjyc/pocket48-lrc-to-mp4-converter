# Phase 7 · 现状审查与实施安排

审查基线为 `f4dbf0b`。三套图标、缩小效果、模拟系统遮罩、首页品牌栏、启动画面和关于区已汇总到[品牌视觉规范](../../../design/brand/brand-guidelines.md)。本轮验收以设计文件为准。

## Android 现状

| 检查面 | 当前状态 |
| --- | --- |
| 桌面和系统 | `AndroidManifest.xml` 已引用 `@string/app_name`、`@mipmap/ic_launcher` 和 `@mipmap/ic_launcher_round`。当前桌面名为「直播弹幕视频」。 |
| 图标 | 当前默认资源是绿色网格与 Android 机器人图形。适配图标 XML 在 `res/mipmap-anydpi/`，已声明 `monochrome`，与彩色前景共用 drawable。前景和背景在 `res/drawable/`，另有 mdpi 到 xxxhdpi 的 WebP 密度回退。 |
| 首页 | `ImportScreen.kt` 通过 `studio_brand` 显示「弹幕工坊」。`WorkspaceComponents.kt` 的 `StudioMark` 绘制三段错位横线。 |
| 主题与启动 | Compose 的 `WorkspaceTokens.kt` 已有石墨黑、荧光绿和浅色主题。Activity 目前使用 `res/values/themes.xml` 中声明的通用主题。 |
| 设置与版本 | `AppSettingsScreen.kt` 的「关于」目前显示应用名和版本。版本由 `MainActivity.kt` 从 PackageManager 读取。 |
| 通知与分享 | `ExportService.kt` 使用系统摄像机小图标和中文任务文案。系统分享调用 `GalleryActions.kt`，标题来自 `editor_strings.xml`。 |
| 工程与数据 | 当前 `applicationId` 为 `com.pockt48.lrc_to_cc_video`，minSdk 28，targetSdk 37，审查时 versionName 为 1.0。导出路径、模板及设置由现有持久化实现管理。 |

## 获批后预计修改的文件

| 范围 | 预计文件或目录 | 实施内容 |
| --- | --- | --- |
| 图标与系统名称 | `app/src/main/res/mipmap-anydpi/`、必要的版本限定目录及密度回退、`res/drawable/ic_launcher_*.xml`、`res/values/strings.xml` | 复用 Launcher 引用，落地 Adaptive、Round、独立 Monochrome 和 Legacy 资源，统一应用显示名。 |
| 系统启动 | `app/src/main/AndroidManifest.xml`、`res/values/themes.xml` 及 API 限定主题文件，必要时 `MainActivity.kt` | 使用系统启动图标和石墨背景，复用主 Activity；检查 API 28 回退与 API 31 以上系统行为。 |
| 首页与关于 | `WorkspaceComponents.kt`、`ImportScreen.kt`、`AppSettingsScreen.kt`、`studio_strings.xml`、`workspace_strings.xml` | 用获批矢量替换装饰标识，更新品牌署名及关于信息，沿用真实版本来源和已有布局。 |
| 通知与分享 | `ExportService.kt` 的通知资源引用、`editor_strings.xml`，按实际文案需要更新相应展示资源 | 仅迁移用户可见品牌表现。 |
| 交付文档 | `README.md`、`design/brand/`、`docs/optimization/phase-7/` | 更新介绍，导出被选中方案的正式 PNG 与单色源文件，补设备验证。 |

覆盖安装依赖原包名、签名及现有存储路径。本阶段实施范围限品牌资源和展示边界。业务状态继续沿用现有 ViewModel，通知仅替换展示资源，预览和视频渲染数据流继续由现有实现负责。

## 设计阶段验证与工具

- 实际读取 Impeccable、UI/UX Pro Max、Mobile Android Design、Android Kotlin Compose、Android Kotlin Architecture、Android Kotlin Testing 和 Android Testing Quality。以 Phase 3 规范及当前 Compose Token 为基线。Impeccable 的上下文扫描未自动找到归档在 `docs/optimization/phase-3/` 的设计规范，本轮直接依据该规范和 Phase 7 brief 执行。
- 本地技能目录和插件缓存未找到名称精确匹配的 `brand`、`design`、`design-system` 技能，品牌、色板和交付规范以 Impeccable 与 UI/UX Pro Max 的相关流程补足。已读取 ImageGen 适用范围，本次标识使用可编辑 SVG 路径，PNG 由矢量渲染得到。
- 对照板由 Chromium 实际渲染，检查了桌面与 390 px 视口。Impeccable 静态扫描对照板与预览页，最终结果为 0 项发现。原型中的圆形、圆角、水滴、单色及手机界面均是设计模拟。
- 以 4 倍分辨率栅格化三个透明标识。可见像素到中心的最大距离分别为 A 32.58、B 30.69、C 28.11 个设计单位，均在直径 66 的检查圆内。荧光绿对石墨黑实色对比为 14.43:1。候选 A 的 PNG 已核对为 1024 × 1024 和 512 × 512。
- Android 资源实施、APK 构建及设备验收安排在确认后。先执行 `./gradlew :app:testDebugUnitTest :app:assembleDebug` 和 `./gradlew :app:lintDebug`，再按设备运行 `./gradlew :app:connectedDebugAndroidTest`。
- 首选 iQOO Neo10／OriginOS 确认桌面遮罩、名称与缩放、系统启动、首页、关于、后台通知和覆盖安装后的设置、模板、历史。补测 Android 9 回退与支持主题图标的启动器。使用回归样例再完成短片导出、播放和相册保存，记录未验证项目。
