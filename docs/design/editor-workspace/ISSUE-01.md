# ISSUE-01 · 非整帧合并尾音丢失

PR #185 已创建。[后续 OBS-02 对照与影响范围](OBS-02.md)单列，以下保留提交前的验收记录。

[四项 P1 修复、二次评审与新隔离包复验](REVIEW-REGRESSION.md) · 本页保留上一轮验收口径。

2026-12-24 · [设备记录](DEVICE-ACCEPTANCE.md) · [缺陷表](DEFECTS.md) · [发布评审](FINAL-REVIEW.md)

**在所测范围内修复并通过真机复验。** 华为 NOH-AN00（Android 12，API 31）连续三轮都保留了 15ms 短尾和 100ms 长尾。提前截止没有带入下一声脉冲。隔离 API 36 模拟器也通过。使用仓库合成标记片、44.1kHz 双声道和 Android 软件 AAC 编码器。未进行扬声器听感判断。

## 场景和判定

使用 [drift_30s.mp4](../../../app/src/androidTest/assets/video/drift_30s.mp4)。前两段固定为 [2.010, 3.015) 和 [9.990, 11.000) 秒。第三段从 19.010 秒开始。源片 20 秒处有同步红闪和 100ms 音频脉冲。累加逻辑时间后，末脉冲起点应为 3005ms。区间左闭右开，视频按累计时长向上取整至 30fps，声音按采样点裁切。

|样片|源片截止|逻辑总长|视频帧数|旧真机末脉冲|新真机末脉冲|新模拟器末脉冲|
|---|---:|---:|---:|---|---|---|
|06 短尾|20.015s|3020ms|91|缺失|3005–3020ms|3005–3020ms|
|07 长尾|20.215s|3220ms|97|3042–3141ms|3005–3105ms|3005–3105ms|
|08 提前截止|19.995s|3000ms|90|未执行|无|无|

三份成片的第一处脉冲均为 1015–1115ms。06 的红闪始于 1033.333ms 和 3000ms，声音相对红闪分别提前 18.333ms 和滞后 5ms。常规合并 01 的 285 帧和顺序保持不变，三个脉冲从晚 34–41ms 变为与 1000、4000、9000ms 的红闪对齐。两份单独导出的标记仍约晚 23ms。

## 定位过程

1. **压缩包在进入解码器之前被截掉。** 原片 MP4 编辑列表跳过 1024 个采样帧。Media3 1.11.1 的 BoxParser 把它转为 encoderDelay，保留压缩包原始时间。非零起点裁切会清掉这项延迟。承载 20 秒脉冲的第 862 号包（从 0 开始）原始时间为 20.015601s，应用编辑列表后为 19.992381s。按原始时间截止到 20.015s 时，相差约 601µs，整包被排除。
2. **隔离模拟器复现。** 同一末段在 06 只收到 43 个非空包，第 44 次输入即结束。07 的第 44 包为 567 字节，解码后出现脉冲。原版 06 在 API 36 已有 133 个输出 AAC 包，末尾仍为静音。单独改变容器时长或多写输出包无法找回从未解码的声音。
3. **输出端还存在延迟与排空差异。** 将编码前 PCM 与忽略编辑列表解码的波形对齐，实际偏移为 2048 帧。DefaultCodec 为 c2.android.aac.encoder 填写 1600，差 448 帧，约 10.16ms。旧机 06 实际只写出 130 包。即使恢复编码前尾音，133182 个有效采样帧加上 2048 帧延迟也需要 133 个完整 AAC 包。裁到 132 包仍会损失约 12.7% 的尾部能量。

## 修复范围

- [Media3ExportEngine](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/Media3ExportEngine.kt) 仅对合并原声启用专用音轨加载。保留既有视频、用户片段范围、单段、静音和封装器路径。
- [ConcatenatedAudioLoader](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/ConcatenatedAudioLoader.kt) 在提取阶段保存源延迟，边界前后扩展 512ms 解码。解码后的片段按实际 PCM 采样率校正时间。时间戳空洞原位补零，重叠采样不重复提交。扩展区间中的原声音频不会直接送入成片。
- [ConcatenatedAudioWindow](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/ConcatenatedAudioWindow.kt) 以累计时长差分配采样帧，避免大量短片段逐段取整累积偏移。
- [ConcatenatedAacEncoder](../../../app/src/main/java/com/pockt48/lrc_to_cc_video/data/export/engine/ConcatenatedAacEncoder.kt) 仅包装实际选中的 c2.android.aac.encoder。末包补零后排空编码器，保留覆盖有效样本和延迟的完整包，消费额外静音包。用实测延迟生成编辑列表。其他编码器保留原延迟和排空行为。

## 设备和波形证据

真机全新安装 `com.pockt48.lrc_to_cc_video.ue101tail` 及其 `.test` 包。安装前确认两个包名空闲，核对离线 Fake、生产开关关闭、签名相同及测试目标，使用 `install -R` 拒绝替换。旧的 `.ue101` 等包保留。真机使用移除临时诊断日志后的构建，安装时主代码和仪器测试源码与工作树逐文件一致。之后仅补充 Media3 实验接口的 OptIn 声明，重新构建后测试 APK 相同。主 APK 只有 classes6.dex 条目变化，dexdump 比对全部指令字节一致，行号和局部变量调试信息有差异。未覆盖安装。没有使用生产 AI、真实账号、私人素材或全量 connected 任务。

|真机样片|AAC 包|MediaExtractor 音轨|ffprobe 音轨|视频时长|
|---|---:|---:|---:|---:|
|旧 06|130|3.018594s|2.982290s|3.033333s|
|新 06|133|3.088253s|3.041791s|3.033333s|
|新 07|141|3.274013s|3.227596s|3.233333s|
|新 08|132|3.065034s|3.018594s|3.000000s|

新真机两种口径相差约 46.44ms，接近 2048 帧延迟。最后一个 AAC 包可能含有静音填充。三份样片保留原有的容器、视频帧数与音视频轨道差不超过 150ms 的检查，另对声音内容独立判定。

- 真机 06–08 逐一以正常模式和忽略编辑列表模式解码，三次导出的左右声道分别逐采样相同。06 尾部 661 个采样帧与源片 20 秒处的归一化相关系数为 0.999998905，能量比为 0.99828568。截止后有轻微编码残余，峰值 99/32768，延续不到 3ms。留出 1ms 后的越界能量比小于 0.000001。
- 07 尾部 4410 个采样帧相关系数为 0.999726589。08 从第 2 秒开始两声道峰值均为 0。08 同时要求首个脉冲完整，防止整条静音误通过。
- [真机修复前](evidence/issue-01/phone31-before.json) · [真机修复后](evidence/issue-01/phone31-after.json) · [模拟器修复前](evidence/issue-01/avd36-before.json) · [模拟器修复后](evidence/issue-01/avd36-after.json) · [轨道与双声道对照](evidence/issue-01/tracks.json) · [逐项执行记录](evidence/issue-01/tests.tsv)

## 复验方法和边界

在空闲隔离包名的离线构建中，定向运行 [Ue07ProjectExportDeviceTest](../../../app/src/androidTest/java/com/pockt48/lrc_to_cc_video/data/export/Ue07ProjectExportDeviceTest.kt) 的三个 nonFrameAlignedConcat 用例，另跑常规合并和分别导出。仅获取该测试包自己生成的合成证据。将目录传给 [离线脚本](verify_audio_tail.py)。

```sh
python3 docs/design/editor-workspace/verify_audio_tail.py "$EVIDENCE_DIR" --require-before
```

只复测 06–08 时追加 `--tail-only`。核对没有 08 的历史目录才省略 `--require-before`。返回 0 代表通过，1 代表内容不符，2 代表证据缺失或解码工具错误。两个修复前目录均返回 1，失败集中于 06 缺少末脉冲。两种修复后设备均返回 0。

设备端与宿主机均检查脉冲数量、宽度、能量及越界情况，允许 1ms 测量差。宿主机另核对红闪、逐帧间隔和音画偏差，目标 50ms、上限 100ms。[单元测试](../../../app/src/test/java/com/pockt48/lrc_to_cc_video/data/export/engine/ConcatenatedAudioWindowTest.kt) 覆盖边界、累计采样、低采样率、时间空洞、重叠和排空数量。未在其他厂商 AAC 编码器、API 28–29 或不同采样率上实机验证本次修复。升级 Media3 时应重验延迟和结束缓冲行为。

## 开发对照和未通过项

以下为[独立诊断批次](evidence/issue-01/diagnostics.tsv)，不计入正式验收的通过数。

- API 36 的 base 旧版容器断言两项通过，独立解码查到 06 末脉冲缺失。fit 初版两项因缺少 SampleConsumer 输入缓冲实现而失败。修复后 fit2 三项、fit3 六项通过，最终去除诊断代码的 fit5 六项通过。
- API 28 的全新 arm64 模拟器在 fit28 缺少读取测试媒体的权限，三项进入发布文件名检查时失败。仅在空白模拟器中给隔离包补足旧存储权限，fit28b 三项均在系统视频编码阶段失败。真机未作此权限操作。
- 同一 API 28 模拟器另用交接提交 `78c303a` 直接构建离线对照包 `.ue101baseline28`，control28 重跑 06 也失败。四次均出现 `C2SoftAvcEnc::setEncodeArgs` 调用 `ConvertRGBToPlanarYUV` 时触发 `Codec2BufferUtils.cpp:214` 宽度偶数断言，导致共享媒体进程退出。应用层有时先收到 AAC 编码器异常。没有产生有效成片，无法据此判定 API 28 的音频结果。保留原视频编码选择和校验，需在可用的旧系统设备独立复测。
