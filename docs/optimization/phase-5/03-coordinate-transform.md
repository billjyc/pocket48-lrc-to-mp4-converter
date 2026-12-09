# 选区坐标与输出映射

选区在按 EXIF 定向后的原图上定义。权威值为纯 Kotlin `NormalizedRect(left, top, right, bottom)`，四边均为有限值且在 `[0, 1]` 内，左小于右、上小于下。坐标原点在左上，Y 向下。原图像素、Compose 容器像素、Fit 后图片像素、缩放并平移后的图片像素、归一化值和视频输出像素使用同一映射规则。

## 视图变换

图片在容器中的 Fit 比例为 `min(containerWidth / imageWidth, containerHeight / imageHeight)`，Fit 后矩形居中。使用矩形中心 `C`、缩放倍数 `z`、平移 `T` 计算画布位置，并反解触摸点。

```text
imageLocal = (normalized.x * fitWidth, normalized.y * fitHeight)
fitPoint = fitOrigin + imageLocal
displayPoint = C + z * (fitPoint - C) + T

fitPoint = C + (displayPoint - C - T) / z
normalized = (fitPoint - fitOrigin) / (fitWidth, fitHeight)
originalImagePixel = normalized * (imageWidth, imageHeight)
```

在容器留白按下时不创建区域；从有效图片点开始拖拽后，将逆映射结果限制在 `[0, 1]`。选区创建取两端点的逐轴最小与最大值，四个方向都可起笔。区域编辑最小宽、高初设为图片的各 2%。过短的创建手势保留上一个矩形。缩放控制点时固定对侧边，触边或达到最小尺寸即停止。移动保持宽高不变，先限制平移增量，再平移四边。双指锚点与视图变换独立于选区。容器尺寸变化时重算 Fit，并限制或重置纯显示变换。

## 输出变换

使用同一 Fit 规则将原图居中放入输出画布。默认优先原图比例，16:9 选 1280×720 或 1920×1080，9:16 选 720×1280 或 1080×1920。其他比例按原图长边 1280 或 1920 生成目标尺寸，复用 `VideoFrameSize.Custom` 的边长和面积约束。候选尺寸需对齐编码器宽高要求，并通过 H.264 Surface 编码能力和 30 FPS 检查。能力允许多个近似值时优先更接近原图比例的值；无法编码目标尺寸时提示可选档位。已手工指定的输出尺寸不自动改变。输出画布与图片比例不同时居中留黑边，透明像素同样合成在不透明黑色上。

```text
outputX = fittedOutput.left + normalizedX * fittedOutput.width
outputY = fittedOutput.top + normalizedY * fittedOutput.height
```

例如 1600×1200 图放入 1280×720 输出时，显示图为 960×720，X 起点为 160。归一化选区 `(0.25, 0.25, 0.75, 0.75)` 在画面中的像素四边为 `(400, 180, 880, 540)`。百分比面板使用图内坐标；像素面板使用画面坐标并含留黑边偏移。转回归一化时先减去图像起点，拒绝进入留边的输入。

渲染时以同一投影结果计算有效栅格区域。左、上向上取整，右、下向下取整，保证文字裁剪在数学矩形内部；空栅格区域只显示背景。预览和输出复用这一取整，交互绘制和持久化保持浮点精度，避免多次切换尺寸累积误差。

[编码器尺寸、对齐及帧率能力](https://developer.android.com/reference/android/media/MediaCodecInfo.VideoCapabilities)
