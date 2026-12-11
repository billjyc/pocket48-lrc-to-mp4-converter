# Phase 9.1 · Media3 API 调研（1.11.1）

> 交付物 2（`02-media3-api-research.md`）。
> 依据方式：从阿里云镜像下载 `androidx.media3:1.11.1` 的 AAR，解包 `classes.jar` 后用 `javap` 读取真实字节码签名。
> **不是**从示例代码或文档推断。

## 1. 版本选择

`https://maven.aliyun.com/repository/google/androidx/media3/media3-transformer/maven-metadata.xml` 实测可解析，最新稳定版为 **1.11.1**（`1.12.0-rc01` 为预览版，不采用）。版本固定写入 `gradle/libs.versions.toml` 的 `media3 = "1.11.1"`。

## 2. 依赖隔离方式

PoC 依赖仅加入 `androidTestImplementation`：

```kotlin
androidTestImplementation(libs.media3.transformer)
androidTestImplementation(libs.media3.effect)
androidTestImplementation(libs.media3.common)
```

实测 `./gradlew :app:dependencies --configuration debugRuntimeClasspath` 中 `media3` 出现次数为 **0**，即生产 APK 体积与运行时不引入 Media3。

## 3. 已验证的真实签名

### 3.1 `androidx.media3.effect`

```java
public abstract class TextureOverlay {
  public abstract int getTextureId(long presentationTimeUs);
  public abstract Size getTextureSize(long presentationTimeUs);
  public float[] getVertexTransformation(long presentationTimeUs);
  public void configure(Size size);
  public OverlaySettings getOverlaySettings(long presentationTimeUs);
  public void release();
}

public abstract class BitmapOverlay extends TextureOverlay { ... }

public abstract class CanvasOverlay extends BitmapOverlay {
  public CanvasOverlay(boolean useHdr);
  public abstract void onDraw(Canvas canvas, long presentationTimeUs);
  public void setCanvasSize(int width, int height);
  public void configure(Size size);
  public Bitmap getBitmap(long presentationTimeUs);
  public void release();
}

public final class OverlayEffect implements GlEffect {
  public OverlayEffect(List<TextureOverlay> overlays);
}

public final class Presentation implements MatrixTransformation {
  public static final int LAYOUT_SCALE_TO_FIT;      // 以及 _WITH_CROP / STRETCH_TO_FIT
  public static Presentation createForWidthAndHeight(int width, int height, int layout);
  public static Presentation createForAspectRatio(float aspectRatio, int layout);
}
```

关键结论：**`CanvasOverlay` 是 `TextureOverlay` 的子类**，因此可以直接放进 `OverlayEffect` 的列表；`onDraw` 的时间参数是**输出时间轴**的 presentationTimeUs。

### 3.2 `androidx.media3.transformer`

```java
public final class Effects {
  public Effects(List<AudioProcessor> audioProcessors, List<Effect> videoEffects);
}

public final class EditedMediaItem {
  public static final class Builder {
    public Builder(MediaItem mediaItem);
    public Builder setFrameRate(int frameRate);
    public Builder setRemoveAudio(boolean removeAudio);
    public Builder setDurationUs(long durationUs);
    public Builder setEffects(Effects effects);
    public EditedMediaItem build();
  }
}

public final class Transformer {
  public void start(EditedMediaItem editedMediaItem, String path);
  public int getProgress(ProgressHolder progressHolder);
  public void cancel();
  public interface Listener {
    default void onCompleted(Composition composition, ExportResult result);
    default void onError(Composition composition, ExportResult result, ExportException error);
    default void onFallbackApplied(Composition c, TransformationRequest r, TransformationRequest fallback);
  }
}

public final class Transformer.Builder {
  public Builder(Context context);
  public Builder setVideoMimeType(String videoMimeType);
  public Builder addListener(Transformer.Listener listener);
  public Builder setLooper(Looper looper);
  public Transformer build();
}
```

注意：`Effects` 位于 `androidx.media3.transformer`，**不在** `androidx.media3.common`。

### 3.3 `androidx.media3.common`

```java
public final class MediaItem.Builder {
  public Builder setUri(Uri uri);
  public Builder setImageDurationMs(long imageDurationMs);
}
```

`setImageDurationMs` 是静态图片输入的必需参数。

### 3.4 注解约束

`Transformer`、`CanvasOverlay`、`OverlayEffect`、`EditedMediaItem.Builder#setEffects` 等均标记 `@UnstableApi`。PoC 中以类级 `@UnstableApi` 显式收敛，生产迁移时必须建立独立适配边界，不得扩散到 Domain 层。

## 4. 与现有引擎的语义差异

| 语义 | 现有 `Mp4Exporter` | Media3 1.11.1 | 处理方式 |
|---|---|---|---|
| 时间原点 | 自算 `frameIndex * 1e6 / fps` | 静态图片输入从 0 起算，`presentationTimeUs` 为输出时间 | `projectTimeUs = exportStartUs + presentationTimeUs`，偏移只应用一次 |
| 帧率 | `MediaFormat.KEY_FRAME_RATE` | `EditedMediaItem.Builder.setFrameRate` | 对齐到 `ExportClip.frameRateFps` |
| 输出尺寸 | `MediaFormat` 直接指定 | `Presentation.createForWidthAndHeight` | 显式指定，避免被输入图片尺寸覆盖 |
| 采样过滤 | `GL_NEAREST` | 默认线性 | 选型时需要做画质对比 |
| 清屏 | 每帧按 `needsRedraw` 决定是否重绘 | `CanvasOverlay` 的 Bitmap 可能复用 | PoC 每帧 `PorterDuff.CLEAR` 后重绘，布局仍走 `LruCache` |
| 取消 | `Job` 取消 + `cancelAndJoin` | `Transformer.cancel()` + `Listener` 回调 | 需在适配层把 `Job` 取消映射为 `cancel()` |

## 5. 未验证项

- `ImageAssetLoader` 对静态图片连续帧的**实际回调次数与时间原点**：需真机日志确认，本轮无设备。
- `OverlayEffect` 与 `Presentation` 的效果顺序对最终像素的影响：需真机成片对比。
- `Transformer` 在多图层叠加下的纹理所有权与释放时机：需真机长时间跑测验证。
- Media3 是否会因输入为图片而自动去除音轨：PoC 已加断言（`readAudioTrackMime == null`），待真机执行确认。
