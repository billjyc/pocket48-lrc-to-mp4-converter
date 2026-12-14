# UX-02 遗留缺陷：旋转源（rotation=90）预览与导出渲染错误

> 状态：**未修复，待诊断**。发现于 2026-12-14 真机冒烟，属于 UX-02 视频编辑功能的遗留缺陷，与 Patch-3 的 A/B/C/D 四组结论不冲突（那四组使用非旋转标记夹具）。
>
> 影响范围：导入带旋转元数据且分辨率较高的真实回放（手机竖屏录制、部分直播源）时，预览与导出都无法正确显示画面。

## 1. 现象

导入 `gate_rot90.mp4`（编码 1280×720、容器 rotation=90、显示 720×1280）后：

- 应用正确读出显示尺寸：素材卡显示 `720×1280 · 00:25 · 11.2 MB`，音轨 AAC、SDR、29 fps。
- letterbox 宽度也正确：在 960×360（8:3）画布下，竖屏内容应占 202.5px（21.1%），实测条带宽度正是 202px。
- **但内容整体下移约 92% 画布高度**，画布左中右与上方大片区域全黑，仅在画布底部露出约 202×30px 的纯蓝色块，人物区域完全不可见。
- 导出 3 秒片段（960×360 / 24fps）的首帧与预览同位置、同尺寸地复现同一错误，说明预览与导出**一致**，问题不在某一端。

## 2. 复现素材

由真实直播回放 `Gate1041-B720.mp4`（1280×720 · 07:03 · AAC）截取：

```sh
ffmpeg -ss 120 -t 25 -display_rotation 90 -i Gate1041-B720.mp4 -c copy gate_rot90.mp4
# ffprobe: width=1280 height=720 rotation=90 duration=25.03
```

产物已推送至设备 `Movies/gate_rot90.mp4`，可直接在应用内「更换视频」选择复现。

## 3. 已确认事实

| 检查项 | 结论 |
|---|---|
| 文件本身是否损坏 | 否。`ffmpeg -ss 0.5 -i gate_rot90.mp4`（autorotate）得到正确竖屏帧：蓝色弹幕板在上约 65%、人物在下约 35% |
| 编码帧内容 | `ffmpeg -noautorotate` 得到 1280×720 横屏帧：人物在左约 40%、蓝色弹幕板在右约 60% |
| 应用是否读到旋转元数据 | 是。素材卡与项目时长均按 720×1280 显示 |
| 预览与导出一致性 | 一致（都错）。导出首帧与预览截图在同一相对位置出现同一蓝条 |
| 是否与 Patch-1/2/3 的改动冲突 | 否。Patch-3 修复的是非旋转源在 Fit/Crop/越界下的矩阵与裁剪，四组断言仍全绿 |

对照截图见 `after/smoke-device/10-rotated-source-preview.png` 与 `12-preview-vs-export-rotated.png`。

## 4. 现有测试为何没发现

`Ux02RotatedPreviewTest`（9 例全过）使用的是仓库内小尺寸夹具：

| 夹具 | 编码尺寸 | rotation | 显示尺寸 |
|---|---|---|---|
| `rotation_90.mp4` | 320×240 | 90 | 240×320 |
| `region_marks_rotated.mp4` | 540×960 | 90 | 960×540 |

两者都 ≤ 540p。推断（待第一步诊断确认）：低分辨率走软件或不同的解码路径，而 1280×720 走硬件解码器，两者对 `rotation` 的处理方式不同。

## 5. 代码定位

| 位置 | 作用 | 可疑点 |
|---|---|---|
| `VideoMetadataReader` / `displayedSize()` | 把编码尺寸按 90/270 交换成显示尺寸 | 只保留显示尺寸，未保留编码尺寸与旋转角，后续无法区分「buffer 已旋转」与「未旋转」 |
| `VideoSurfaceLayer` | 用显示尺寸算 `content`（Fit/Crop 内容矩形）、`V = displayed ∩ 画布`、视口尺寸 | `content` 的宽高比取自显示尺寸，因此 letterbox 宽度是对的；但视口内的纹理几何未考虑旋转 |
| `videoPreviewMatrix` | 源矩形 = **视图物理尺寸**，目标 = `content`，做非等比 FILL | 隐含假设「解码 buffer 到视图是 identity 拉伸」。旋转源一旦不满足该假设，矩阵整体错位 |
| `CompositionPlan`（导出） | 计算导出侧的裁剪矩形与 `anchorX/anchorY` | 与预览共用显示尺寸口径；若引入旋转修正，必须同步，否则会重演「预览与导出不一致」 |

`videoPreviewMatrix` 的源矩形取视图尺寸，这一点在源码注释里也写明了：

```
矩阵以「视图物理尺寸」为源矩形、D（相对 V 的视图坐标）为目标矩形做 FILL 映射：
identity 下解码帧按视图尺寸填满 TextureView
```

「identity 下解码帧填满视图」只在解码帧宽高比等于视图宽高比时成立。

## 6. 两个待判定分支

问题的根因取决于 MediaCodec 是否把 rotation 应用到输出 buffer。必须先实测，不能靠推断改代码。

| 分支 | 条件 | 修复方向 |
|---|---|---|
| **A** | 解码 buffer 仍是编码尺寸 1280×720（rotation 未应用） | 矩阵需显式补一次旋转：先按 90/270 交换宽高并旋转，再做等比 FILL；`VideoAsset.metadata` 需新增 `encodedWidth/encodedHeight` |
| **B** | 解码 buffer 已是显示尺寸 720×1280（rotation 已应用） | 只需把 `videoPreviewMatrix` 的源矩形从「视图物理尺寸」改为真实 buffer 尺寸，其余保持不变 |

## 7. 诊断步骤（不改产品代码）

目的：拿到三种素材的真实 buffer 尺寸与纹理变换矩阵。

1. 在 `VideoSurfaceLayer` 的 `SurfaceTextureListener` 中临时加日志，打印：
   - `SurfaceTexture.getTransformMatrix()` 的 16 个值（旋转是否被写进纹理矩阵）；
   - 解码器 `MediaCodec.outputFormat` 的 `crop-rect`（真实的解码/裁剪尺寸）。
2. 依次导入 `rotation_90.mp4`、`region_marks_rotated.mp4`、`gate_rot90.mp4`，记录三组数据。
3. 判定：
   - 720p 打印出的 buffer 尺寸为 1280×720 → 分支 A；
   - 为 720×1280 → 分支 B；
   - 小夹具与 720p 分支不同 → 说明存在双路径，两条都要覆盖。
4. 注意：**不能用 `onSurfaceTextureSizeChanged` 的宽高当 buffer 尺寸**——它恒返回视图尺寸，Patch-2 已因此得出过错误结论。

## 8. 修复方案

保持 TextureView + Matrix 架构不变（符合「不改核心渲染架构」的约束），只修正矩阵的源尺寸与旋转口径。

**共有改动**

- `VideoAsset.metadata` 增加 `encodedWidth`、`encodedHeight`、`rotationDegrees`（`rotationDegrees` 已有，`VideoAsset` 第 41 行）。
- `videoPreviewMatrix` 增加 `sourceSize` 与 `rotationDegrees` 参数，把「视图尺寸」改为「解码 buffer 尺寸」，并按旋转角生成 旋转 ∘ 等比缩放 ∘ 平移 的组合矩阵。该函数是纯数值实现，可直接用 JVM 单测覆盖。
- 导出侧 `CompositionPlan` 的裁剪矩形与 `anchorX/anchorY` 使用同一套旋转后坐标，避免预览/导出再次分叉。

**分支 A 额外改动**

- 在矩阵中补旋转步骤；`content` 的计算保持用显示尺寸（宽高比正确），但取样时按编码尺寸映射。

**分支 B 额外改动**

- 仅替换源矩形；若设备间行为不一致，则按实测的 buffer 尺寸动态选择，而不是写死。

## 9. 回归测试计划

1. **夹具升级**：把 3 秒级真实旋转片段（约 1MB）加入 `app/src/androidTest/assets/video/`，与现有小夹具并存，覆盖 720p 硬件解码路径。
2. **几何断言**：旋转源在 Fit 下断言内容宽度 = 画布高 × 720/1280、水平居中、画面亮像素占比 > 30%（当前实测接近 0）。
3. **像素法复用**：用 A/B/C/D 的标记色块法在旋转源上重跑 Fit、Crop 与四方向越界。
4. **预览/导出对照固化**：新增「导出首帧与同位置预览截图逐像素差 < 阈值」的用例，把这次的手工对照变成自动化。
5. **设备矩阵**：至少两台不同 Android 版本设备。`KEY_ROTATION` 的支持情况因设备而异，正是分支差异的来源；只在一台设备上验证容易留下「一机正常、一机黑屏」。

## 10. 风险与边界

- 该缺陷位于解码与矩阵口径，改动会触及 `videoPreviewMatrix` 签名与 `CompositionPlan` 的锚点计算，属于渲染管线内部逻辑；不在「只做收尾」范围内，需单独立项。
- 若不做两条分支的兼容，修复后可能出现「新设备正常、旧设备黑屏」的回归。
- 现有 `Ux02*` 证据包与验收结论不受影响：四组断言使用的是非旋转标记夹具，且本轮已复跑全绿。

## 11. 待办

- [ ] 执行第 7 节诊断，确定分支 A / B
- [ ] 按第 8 节实施修复
- [ ] 按第 9 节补夹具与自动化断言
- [ ] 两台设备复验并更新 `06-test-report.md`
