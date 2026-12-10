# 统一文字模型与持久化

现有领域没有独立的 `DanmuStyle` 类型。`VideoStyle` 在同一结构里保存项目尺寸、背景、时间、布局与文字，`ProjectDefaults` 重复保存文字字段。拟抽出 `DanmuTextStyle` 作为两个现有模型共同持有的不可变子配置。保留全局画面、项目时间和区域在各自外层。迁移调用点而非写两套同义字段。

```text
DanmuTextStyle
  referenceFontSizePx · family (现有 CommentFont)
  nickname  (RGB + TextFormat)
  message   (RGB + TextFormat)

TextFormat
  bold · italic · underline
```

| 字段 | 默认和兼容 |
| --- | --- |
| 格式 | 旧记录缺省或未知格式位按旧画面解释。昵称默认仅加粗，正文常规。显式关闭加粗需要持久化，并与“字段不存在”区分。 |
| 旧颜色、字号和字体 | 沿用现有键、范围、解析和回退。新工厂值继续采用森林直播、26 px 和无衬线。清新薄荷用来展示交互状态。 |
| 布局与输出 | 行高、可见条数、动画速度、裁剪、同步、时间及分辨率保留原字段和计算规则。这些字段仍通过画面/布局及模板路径生效。 |

在现有 `AppPreferencesStore` 增加两个格式字段，在 `ProjectDraftStore` 同步读写当前样式与导入基线，在 `CustomTemplateStore` 的模板记录上追加双格式。建议落盘使用三位掩码或等效布尔字段，旧逻辑可忽略新增键。显式格式值在设置、项目与模板之间按值复制。沿用 `StyleStore` 旧数据读取与旧版本兼容职责，签入独立草稿后由草稿成为项目样式的写入位置。运行任务从 `ExportPlan` 的同一模型读双格式。

颜色预设只改两个 RGB 值。字号和字体各使用一份共享范围与定义。预览背景、色板目标、最近色和未确认输入属于展示状态。它们不进入配置 JSON、DataStore 或任务快照。
