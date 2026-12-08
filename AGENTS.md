# Android 直播弹幕生成器工程规范

## 适用范围

- 本文件适用于整个仓库。后续每个 Codex 开发任务开始前须阅读并遵守本文件。进入子目录前，检查该目录是否有适用的 `AGENTS.md`。
- [PROJECT.md](PROJECT.md) 定义产品范围、默认参数和验收标准。[README.md](README.md) 说明构建、安装和手机操作。修改功能时，先确认对现有导入、预览、导出和已保存配置的影响。
- 项目的目标技术栈为 Kotlin、Jetpack Compose、Material Design 3、MVVM + Clean Architecture、Kotlin Coroutines + Flow、Hilt、Android MediaCodec 和 MediaMuxer。
- 当前工程为单一 Gradle 模块 `:app`。生产代码按 UI、Domain、Data 和 DI 组织，Hilt 装配应用入口、编辑器和导出服务。编辑器使用单一 `StateFlow`，导出在进程内更新进度并持久化最新任务记录。新增代码遵守目标结构，修改旧代码时在任务范围内迁移并保留已有行为。

## 目录规范

生产代码根目录为 `app/src/main/java/com/pockt48/lrc_to_cc_video/`。保持现有根包，按以下边界组织新增代码和迁移代码。

```text
com/pockt48/lrc_to_cc_video/
├── MainActivity.kt          # Android 入口、主题和界面装配
├── ui/
│   ├── editor/               # 编辑页面、ViewModel、UiState 和 UiEvent
│   └── theme/                # 现有 Material 3 主题
├── domain/
│   ├── model/                # 留言、时间线、导出参数与任务状态
│   ├── repository/           # 业务依赖的数据访问和导出契约
│   └── usecase/              # 导入、时间线处理、导出等有业务规则的操作
├── data/
│   ├── lrc/                  # HTTP、内容 URI、UTF-8 读取和 LRC 格式解析
│   ├── settings/             # DataStore 和设置映射
│   └── export/               # 前台服务、Android 渲染、编码和相册发布
└── di/                       # Hilt 模块及绑定
```

- 目录随实际实现创建。包边界足以表达当前规模的依赖关系。拆分 Gradle 模块须有具体的依赖隔离、复用或构建收益。
- `app/src/test/java/` 和 `app/src/androidTest/java/` 按被测代码的包结构组织。根目录的 `sample.lrc` 是现有回归样例。`app/src/main/res/` 存放字符串、主题及其他 Android 资源。
- `EditorViewModel` 和编辑页面归入 `ui/editor/`。`LrcSource` 及 LRC 格式解析归入 `data/lrc/`。`VideoStyle` 中的平台无关模型与规则归入 Domain，`StyleStore` 归入 `data/settings/`。`ExportService`、`Mp4Exporter` 和 `EncoderSurface` 归入 `data/export/`。预览与导出共用的 Android 绘制逻辑放在渲染实现边界，由装配层为 UI 提供预览接口。

## 命名与编码

- 遵循 Kotlin 官方编码规范。使用 4 个空格缩进、显式导入以及与主要类型同名的 Kotlin 文件。类型和输出界面的 Composable 用 `PascalCase`，普通函数、属性和变量用 `lowerCamelCase`，常量用 `UPPER_SNAKE_CASE`，新包名小写。优先采用表达业务含义的名称。[Kotlin Coding Conventions](https://kotlinlang.org/docs/coding-conventions.html)
- 按职责命名，例如 `EditorScreen`、`EditorViewModel`、`EditorUiState`、`EditorUiEvent`、`CommentRepository`、`ImportCommentsUseCase`、`Mp4Exporter`。Repository 实现名应体现数据源或平台职责。测试类使用 `<被测类型>Test`，测试方法描述场景和预期结果。
- 在时间、尺寸和速率命名中明确单位，例如 `offsetMs`、`presentationTimeUs`、`widthPx` 和 `frameRateFps`。统一在系统 API 边界转换单位，保留时间戳精度并显式表达取整规则。
- 每个类和函数承担单一职责。优先复用经过验证的实现，保持最小可见性和不可变数据。仅在抽取能表达独立职责、形成测试边界或消除真实重复时增加类型和函数。

## 架构与状态管理

- 依赖方向为 `UI → Domain ← Data`。Activity 和 Hilt 装配层负责连接实现。Domain 使用纯 Kotlin 模型及必要的协程契约，禁止依赖 Android、Compose、OkHttp、DataStore、MediaCodec 和 MediaMuxer。Data 实现 Domain 契约，禁止依赖页面、ViewModel 或 UI 状态。
- UI 层负责把领域结果映射成展示状态，并处理权限、文件选择和系统分享等 Android 界面交互。Composable 只渲染状态、派发事件以及处理焦点、滚动、纯展示动画等界面行为。禁止在 Composable 中执行 LRC 解析、业务校验、文件读写、网络请求或导出调度。
- 每个页面由 ViewModel 暴露一个只读 `StateFlow<FeatureUiState>`。页面使用 `collectAsStateWithLifecycle()`，内容 Composable 接收状态和事件回调。事件由 ViewModel 处理，状态通过私有 `MutableStateFlow` 的原子 `update` 或从上游 Flow 派生。界面采用 `用户事件 → ViewModel → 业务操作 → UiState → 界面` 的单向数据流。
- 导入结果、校验错误和任务进度属于可重新订阅的状态。必须依赖界面生命周期执行的一次性动作在界面边界处理，并明确其重复消费行为。可保留纯界面临时状态，例如样式面板的展开状态。
- Repository 抽象 HTTP、内容 URI、偏好设置或导出等外部数据和能力，负责选择数据源、映射结果及处理底层失败。DataSource 对应具体 SDK 或存储入口。仅在存在真实的调用边界、替换需求或测试价值时引入接口。
- UseCase 封装复杂规则、跨数据源的协调或需要复用和独立测试的业务，例如组合导入和解析、构建时间线、验证参数及提交导出。简单委托可直接调用 Repository，避免只转发一次调用的 UseCase。
- 以 Hilt 作为依赖注入标准，优先构造器注入。接入时由 `@HiltAndroidApp` 和 `@AndroidEntryPoint` 装配 Android 入口，`@HiltViewModel` 装配 ViewModel。接口绑定用 `@Binds`，第三方对象和需要工厂构建的依赖用 `@Provides`。字段注入限系统实例化等必要边界。按资源的实际生命周期设定作用域。不要引入 Service Locator，或通过全局可变对象传递新任务。领域模型和规则保持可脱离容器测试。

## 线程、错误和导出任务

- 使用结构化并发。ViewModel 的页面业务协程使用 `viewModelScope`，长任务由前台服务或具有明确生命周期的任务执行器持有。禁止 `GlobalScope` 和无宿主的协程。上游任务的存续不依赖页面是否正在收集其状态。
- 阻塞式 HTTP、内容 URI 和文件 I/O 在 `Dispatchers.IO` 或库提供的后台执行器上运行，大批量解析、排序和时间线计算使用合适的 CPU 调度器。数据源和业务操作负责保证自身可从主线程安全调用。测试需要控制时序时注入调度器。
- MediaCodec、MediaMuxer 和 EGL 工作在受控后台执行器上。同一导出任务应串行操作编码器、Surface 和 Muxer，EGL 创建、绘制和释放遵守线程归属。按目标帧率和帧序号产生 PTS，保持时间顺序，执行编码排空及 EOS 封装，按设备能力校验尺寸与帧率。限制帧与位图缓存的大小。
- 预览与导出共用时间线和排列规则。保留同时间戳的留言顺序、时间偏移、总时长及字符处理规则。涉及格式变更时核对 [PROJECT.md](PROJECT.md) 的 H.264 MP4、无音频及默认绿幕要求。
- 在合适的边界捕获可处理异常，保留原因并转换为可定位的日志、明确的任务状态或本地化错误。降级、重试和清理失败须有可追踪的处理。禁止空 `catch`、忽略失败结果或把取消包装成普通失败。捕获协程异常时须继续传播 `CancellationException`，由任务所有者处理取消状态。
- 长任务使用前台服务，按目标 Android 版本声明类型与权限。任务提交时记录 ID 和参数快照，定义排队或拒绝重复启动的行为。状态覆盖运行、保存、成功、失败和取消等阶段。对外进度在同一任务内单调，处理重复取消、资源耗尽和启动失败。
- Activity 重建、退到后台再返回时应按任务 ID 重新订阅并显示最新进度。涉及任务状态的改动须明确进程死亡后的恢复策略。需要跨进程重建恢复时，持久化必要的任务信息和状态，启动后校验实际文件与任务状态。无法安全续编码的任务标记为中断并允许从头重试。
- 编码循环、输出排空、复制和发布前都须考虑取消或超时。用 `finally` 或资源所有者释放编码器、EGL、Surface、Muxer 和流。成功封装后再发布相册文件。失败和取消时清理应用创建的临时文件及未完成的 MediaStore 记录，保留已成功发布的文件。

## 测试与交付

- 核心业务必须有 JVM 单元测试。涉及 LRC 时覆盖 BOM、小数秒、相同时间戳、乱序和坏行，保留 332 条样例的首尾时间和默认导出时长断言。涉及时间线或导出状态时覆盖偏移、裁剪或取整、失败、取消和重试的相关边界。
- ViewModel 测试以输入事件与输出状态为断言，优先使用 Fake 和可控调度器。修改 Compose 交互时验证关键界面状态，用语义节点定位。修改编解码、前台服务、MediaStore 或分享时，在受影响的 Android 版本或真机上验证相关流程。
- 每次新增功能后从仓库根目录运行 Gradle Wrapper。改动 Android 代码或配置时同时运行 Lint。设备验证可用时运行相关仪器化测试，用实际生成的文件核对媒体格式、分辨率、帧率、时长、轨道及播放结果。

```sh
./gradlew :app:testDebugUnitTest :app:assembleDebug
./gradlew :app:lintDebug
# 连接设备或启动模拟器后，运行相关仪器化测试
./gradlew :app:connectedDebugAndroidTest
```

- 报告执行的命令、结果和未验证事项。构建失败时定位原因并修复或记录阻塞。禁止为通过构建删除测试、弱化断言、跳过失败任务、压制有效检查或降低代码质量。

## 代码审查清单

- [ ] 变更符合产品要求、现有入口和已存数据的兼容性，目录和命名体现各自职责。
- [ ] UI、Domain、Data 依赖方向正确，Composable 无业务逻辑，ViewModel 以只读 StateFlow 实现单向数据流。
- [ ] 依赖通过构造器注入或必要的 Android 入口装配，Repository 和 UseCase 的边界清晰，没有空转的抽象或重复实现。
- [ ] 网络、文件和编码在适当的后台执行器上运行，协程和 Flow 的生命周期有明确所有者，异常、取消及重试结果可追踪。
- [ ] 涉及导出时，已核对时间戳、资源释放、重复启动、进度重订阅、进程重建策略、相册发布与取消清理。
- [ ] 核心业务和回归测试覆盖改动，已运行要求的测试和构建，审查记录说明设备验证结果及未验证事项。
