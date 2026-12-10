# 集成测试计划

状态为设计待确认。新 MP4、参数截图、Android 数据迁移、真机及性能结果在实现后记录。

| 旅程 | 验收信号 |
| --- | --- |
| 默认页修改与保存 | 保存后未来项目继承。取消后再次打开恢复已保存值。测试背景不改变导出背景。失败能重试。 |
| 工作台修改、播放、换页、重启 | 播放位置保留，真实监看即时更新。切工具、全屏及草稿重启正确，没有额外示例预览。 |
| 项目样式快捷菜单 | 应用默认只覆盖文字，设为默认后下一个项目继承，已有草稿与模板不变。 |
| 保存新模板与主动应用 | 新模板拥有独立格式与模板图片。项目当前配置不动，显式应用按确认范围复制。 |
| 导出期间修改默认、项目和模板 | 输出匹配提交时的快照，用户取消与系统中断路径保留。 |
| 覆盖安装 | 同时包含历史作品、旧模板及草稿，验证兼容样式、区域、默认值和导入顺序。 |

[测试规模与性能矩阵](05-test-report.md) · [渲染方案与文件清单](04-renderer-integration.md)

## Android 16 模拟器证据

| 路径 | 结果 |
| --- | --- |
| 默认页和颜色 | 进入独立示例监看，选择清新薄荷，为正文单独开启斜体和下划线。打开自定义色可见 RGB、HEX 与确认。默认页保存后，导入新的 LRC 继承了设置。 |
| 工作台和实际输出 | 工作台保留项目监看、时间轴和工具栏。新项目能看到正文独立格式，导出完成后打开相册 MP4，昵称保留加粗，正文斜体与下划线均可见。 |
| 解码核对 | 对相册 MP4 完整解码，得到单轨 H.264，1280×480，30 FPS，6.200 秒，186 帧。没有音轨。Android 仪器化用例同时对不同颜色的昵称和正文分别比较预览与解码帧的文字遮罩。 |
| 持久化 | 旧格式字段缺省保留昵称粗体和正文常规；新草稿两套格式和播放位置可重读。图片模板保存、复制及重新打开保留格式，草稿与模板图片依旧独立。 |

[默认示例](evidence/implemented-default-preview.jpg) · [默认格式](evidence/implemented-default-format.jpg) · [自定义颜色](evidence/implemented-custom-color.jpg) · [真实项目监看](evidence/implemented-project-preview.jpg) · [工作台格式](evidence/implemented-project-format.jpg) · [导出结果](evidence/implemented-export.jpg)

[导入用 LRC](evidence/style-sample.lrc) · [实际 MP4](evidence/phase-8.1-text-format.mp4) · [3.1 秒解码帧](evidence/decoded-frame.png)

```sh
ffprobe -v error -show_entries stream=codec_name,codec_type,width,height,avg_frame_rate,nb_frames,duration -of csv=p=0 phase-8.1-text-format.mp4
ffmpeg -v error -i phase-8.1-text-format.mp4 -f null -
```

原生小屏检查覆盖 360 dp／1.3 倍和 393 dp／2 倍字体。默认页标题、示例区域、共享格式区与保存操作可达。验证使用模拟器显示尺寸覆盖，完成后恢复设备设置。

仍待在 iQOO Neo10、旧 Android、横屏与 TalkBack 环境做完整回归。视频证据为本机模拟器生成，尚未在剪映中验证该样片。
