# 自定义背景模板设计

设计基线为 `71f8621`。本项目已经支持绿幕、蓝幕、自定义 RGB 纯色，以及命名预设和偶数自定义分辨率。现有 `EditorViewModel` 管理导入、样式和导出，`StyleStore` 负责项目默认值，`ExportCoordinator` 持有导出任务。这一轮在同一 Gradle 模块内扩展。实现以需求第 20 节的设计确认为起点。

## 数据与状态

| 对象 | 所有者与字段 |
| --- | --- |
| 输出背景 | 编辑器画面配置继续使用现有 `VideoStyle.background` 表示纯色。输出模式提供绿幕、蓝幕、自定义 RGB 和自定义背景；相册模式关联独立的图片配置，已有纯色设置可直接恢复。 |
| `BackgroundImage` | 私有存储中的不透明资产 ID、按 EXIF 校正后的原始宽高。Data 层定位并读取文件。 |
| `CustomVideoTemplate` | UUID、名称、图片资产 ID 和原始宽高、`NormalizedRect`、`VideoStyle`、创建及修改时间、可空的最近使用时间。输出尺寸取 `VideoStyle.size`。 |
| 选区编辑草稿 | 由 `CustomTemplateViewModel` 持有，含图片、区域、样式、输出尺寸、来源模板 ID 和保存状态。完成时向现有 `EditorViewModel` 提交整组画面及样式配置，按新偏移重算时间轴。 |
| `ExportPlan` | 拷贝时间轴和样式，附带自定义画面所需的背景、区域及显示名称。提交成功后由导出协调器持有任务专属图片。 |

复用 `VideoStyle` 的昵称色、字号、行高、条数、滚动时长、偏移和视频时长。正文颜色与字体目前写在渲染器内，新增可持久化配置，默认正文 `#E4E9E1`、系统无衬线。自定义背景下提供系统无衬线、衬线、等宽三种字体，字形缺失时交给系统回退。旧 DataStore 缺少新字段时使用上述默认值，原来的尺寸键、纯色值和恢复顺序继续有效。当前项目应用某模板时沿用模板的时间字段，导入的 LRC 内容及来源沿用当前项目。应用到项目与保存到模板库是两个显式动作。

UI 通过事件发起图片导入、选区、样式和管理操作，通过只读 `StateFlow` 订阅结果。纯 Kotlin Domain 提供模型、矩形运算和模板仓库契约。Data 实现文件、DataStore、编码能力与渲染，Hilt 注入。沿用现有项目默认设置的纯色入口。模板编辑页及我的模板页沿用工作台的路由、返回和主题机制。

## 图片导入及存储

1. UI 使用 `PickVisualMedia(ImageOnly)`。返回空 URI 时，选择前的图片、选区和错误状态照常保留。仓库通过 `ContentResolver` 在 I/O 调度器上把 URI 有界流式复制到私有临时文件。
2. 用 API 28 已提供的 `ImageDecoder` 读取头信息，接受设备可解码的静态图片（含 PNG、JPEG、WebP），根据解码识别结果处理 EXIF 旋转和镜像。拒绝动画及解码器报告的部分图像。验证带 90° 旋转和镜像的真实样片后再锁定方向逻辑。
3. 建议初始上限为源文件 32 MiB、原始尺寸 64 MP 和单边 16,384 px。用流的实际字节数和 `Long` 尺寸乘积做上限检查，经采样将工作图限制到长边 4,096 px、约 9 MP。预览、缩略图和导出再按使用尺寸有界解码。导入超限、空间不足、失效 URI 和损坏文件有可辨识的错误，原草稿继续可用。
4. 将通过验证的副本移交给当前草稿，模板保存成功前为模板建立自己的私有副本。私有目录通过 `noBackupFilesDir` 保存图像和模板目录 DataStore，系统备份排除这些数据。图片由应用在本地读取和解码。
5. 使用 Preferences DataStore 保存带版本的模板记录，复用项目的文本配置映射规则与尺寸键。对模板增删改和复制串行化。写入新文件时先完成临时文件再重命名，随后提交元数据；元数据提交失败清理新文件，成功后清理已替换或删除的旧文件。进程重启后扫描同目录未被记录引用的孤立文件，串行执行以避开写入中的文件。丢失的模板资产以错误状态留在列表，可换图修复或删除。
6. 应用模板时给当前草稿创建自己的私有图片副本，复制模板也生成独立 ID 和图片。重命名与编辑更新修改时间，成功应用更新最近使用时间。编辑或删除其他模板不会影响当前草稿。删除仅针对库记录及其私有副本。
7. 当前草稿随 ViewModel 跨 Activity 重建保留，进程终止后重新打开已保存模板即可恢复。进程重启后清理未归属的临时草稿。任务接手图片和清理的详细顺序见[渲染接入](04-renderer-integration.md)。

Android 参考：[Photo Picker](https://developer.android.com/training/data-storage/shared/photo-picker) · [ImageDecoder](https://developer.android.com/reference/android/graphics/ImageDecoder)

## 实施顺序和文件范围

以下为预计文件，路径以当前应用根包为准。确认后建议从当前基线在 `feature/custom-background-template` 分支实施。

| 阶段 | 新增 | 扩展 |
| --- | --- | --- |
| 模型与存储 | `domain/model/CustomVideoTemplate.kt`、`NormalizedRect.kt`、`BackgroundPlacement.kt`，`domain/repository/CustomTemplates.kt`，`data/settings/CustomTemplateStore.kt`，`data/image/BackgroundImageFiles.kt` | `VideoStyle.kt`、`StyleStore.kt`、`EditorModule.kt` |
| 图片与区域编辑 | `ui/editor/CustomTemplateViewModel.kt`、`CustomTemplateUiState.kt`、`CustomTemplateEditorScreen.kt`、`TemplateRegionCanvas.kt`、`MyTemplatesScreen.kt` | `MainActivity.kt`、`EditorScreen.kt`、`EditorViewModel.kt`、`EditorUiState.kt`、`DraftStyleScreen.kt`、`VideoPictureInputs.kt`、相关字符串资源 |
| 预览与输出 | `data/export/BackgroundComposition.kt`，输出尺寸能力查询从现有编码器筛选逻辑抽取 | `StudioMonitor.kt`、`VideoPreview.kt`、`CommentRenderer.kt`、`EncoderSurface.kt`、`Mp4Exporter.kt`、`ExportPlan.kt`、`PrepareExportUseCase.kt`、`ExportCoordinator.kt`、`ExportState.kt`、`RenderTaskScreen.kt` |
| 验收 | 同包路径下的矩形、持久化、编辑器及渲染回归测试 | `VideoEngineTest.kt`、`README.md` 中的手机操作与验证记录、Phase 5 报告 |

新应用配置和模板文件分别迁移。现有 LRC 导入、相册发布和视频历史使用原有入口；绝对时码和顺序取自现有时间轴。
