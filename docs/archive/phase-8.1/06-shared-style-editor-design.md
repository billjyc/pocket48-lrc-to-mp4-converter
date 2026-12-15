# 共享样式编辑器架构

```mermaid
flowchart LR
    S["默认样式页<br/>设置 ViewModel · 临时文字草稿"]
    E["工作台样式面板<br/>编辑 ViewModel · 当前项目"]
    T["模板编辑器<br/>模板 ViewModel · 模板草稿"]
    D["DanmuStyleEditor<br/>预设 · 字号 · 字体 · 颜色 · B/I/U"]
    SP["示例留言预览"]
    EP["现有监看与播放控制"]
    R["共用文字布局"]
    S <-->|值与变更回调| D
    E <-->|值与变更回调| D
    T <-->|同一文字控件| D
    S --> SP --> R
    E --> EP --> R
```

两个入口分别持有设置草稿和项目状态。模板编辑时，已存在的模板页嵌入同一文字控件，使用自己的模板草稿、画面与保存流程。这里的模板接入属于配置复用，评审范围为默认页和视频工作台两个场景。

```kotlin
@Composable
internal fun DanmuStyleEditor(
    style: DanmuTextStyle,
    onStyleChange: (DanmuTextStyle) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
)
```

- `DanmuTextStyle` 是不可变的文字子配置。组件按当前输入和值生成新配置，页面映射成类型化事件；主要状态继续由各 ViewModel 的只读 `StateFlow` 提供。颜色面板的未提交 RGB/HEX、所选目标、精确字号弹窗和展示状态在组件实例中；依页面与项目 ID 隔离。
- 配色枚举定义集中保留一份，复用六套当前值和资源名称。预设原子更新两色，匹配只比较两色。色板合并常用色、最近确认色和当前自定义色，去重并限制最近颜色为 6 个。基线方案将最近色保存在当次编辑会话，选择目标互相独立。单路复用 `WorkspaceColorDialog` 的 RGB、`parseRgbColor` 和取消规则。优先将其增量适配成样式色面板。现有背景颜色弹窗继续按原路径工作。
- 共用现有滑块和字体标签。字号快捷值 22／26／34，范围 18–40 px，数值按钮打开精确输入。当前色卡显示 HEX 和格式摘要，格式为三个独立开关。无效输入禁用提交，取消不发出样式事件。支持键盘、TalkBack 读出当前值、选中状态及至少 48 dp 触控。
- 默认页负责示例预览、保存条、读取及失败恢复。工作台负责监看、时间轴、样式菜单和自动保存。模板页负责选区、图片、应用、保存。任何资源读取、模板写入、导航和导出由各自现有宿主处理。

[页面设计](02-ui-ux-design.md) · [重复组件审计](08-style-component-reuse-audit.md) · [配置隔离](07-style-configuration-isolation.md)
