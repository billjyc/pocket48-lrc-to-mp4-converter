# 10.4.1 · AAC 与取帧专项复验

实验环境为 NOH-AN00，Android 12，Media3 1.11.1。沿用 [10.4 门禁](02-gates.md)，全部合成在手机上完成。仅修改 androidTest 和验证资料。以下两组实验独立开关，不能将其中一组结果外推给另一组。

## A. 只切换 AAC 处理方式

用生产 FfmpegRemuxer 生成的 checkedB.mp4，设置 `audioCopy=yes`，保持原透明图片时钟和副流最近帧策略。以源包 PTS 落入 [start,end) 的 AAC 数据为参考，ffprobe 取 SHA-256 按顺序一一比对，再核对相对时间。既看包级差异也看目标区间边界，最后用解码波形交叉验证。未按包判断是否直通的单纯“文件里有 AAC”不足以验收。

### 可复现命令

复用 [run_gate_test](02-gates.md) 和私有目录，先放入 checkedB.mp4。每次运行使用新 ID。以下为 720p 示例，1080p 更换 height 和 ID。

```sh
run_gate_test CompositionGateTest#measureComposition -e gate104 copyB720 -e source checkedB -e height 720 -e startUs 0 -e durationMs 423299 -e audioCopy yes
adb exec-out run-as "$pkg" cat files/g104/copyB720-result.mp4 >copyB720.mp4
python3 verify_aac.py checkedB.mp4 copyB720.mp4 0 423299
python3 compare_b.py checkedB.mp4 copyB720.mp4 --full
python3 verify.py copyB720.mp4 720 423299 --audio
```

目录中的两个 verify 脚本均按目标区间检查边界，超一个 AAC 包返回非零。源文件尾部缺音也照实报告，不将保留原始内容解释为填满目标区间。verify_aac.py 仅用于本批 AAC-LC 1024 样本/包夹具。长 A 用 AacPacketTest 直接比对手机上源 MP4 与短片，避免把长素材再复制到电脑。

### 已测数据

|样本与起点|实际输出|AAC 逐包比对|首包相对时间 / 尾部相对目标|
|---|---|---|---|
|B 完整 720p|12,699 帧，205,742,306 B，103.598s|18,169/18,169，PTS 最大差 0|0 / −197.685ms|
|B 完整 1080p|12,699 帧，414,195,343 B，179.234s|18,169/18,169，PTS 最大差 0|0 / −197.685ms|
|B 136.012345s，12s 1080p|360 帧|464/464，最大差 59µs|10.091ms / +2.109ms|
|B 142.500s，4s 720p|120 帧|142/142，最大差 0|708.005ms / +5.238ms|
|B 419.299s，4s 720p|120 帧|163/163，最大差 44µs|17.506ms / −197.642ms|

上述输出所有 AAC 包哈希和顺序与源区间一致。完整 B 两档视频均 423.299989s，实测 30fps，最大 PTS 网格误差 22µs，完整解码无错误。AAC 423.101315s，与源音轨一致。在 30、136、144、155、180、240、299、400、420s 用 8kHz 单声道波形做相关性比对，两档各 9 个窗口均为 0ms，最低相关系数 0.9645。分辨率为 0.125ms，不能外推为任意设备播放或相机原始口型绝对同步。前轮默认转码在 144s 提前 1207.875ms、420s 提前 1207.750ms，直通样本未重现。

严格区间门禁保留红灯。完整 B 和尾片缺少末尾约 198ms 的音频，空洞内切入的 4s 片段首包晚 708.005ms，均为原始时间轴已有缺音。原样保留 PTS 符合不删时间的要求，但不能声称每个播放器都自动补出静音。不能把首包强行归零。若要求 AAC 轨始终覆盖整个区间，需另验按 PTS 插入静音的转码方案。

ExoPlayer 两档均收到 0 和 211650ms 渲染回调，seek 通过。两次完整导出非独立性能基准，设备同时发生了测试数据传输等操作，不比较吞吐。

A 的 97 分钟 TS 使用生产 FFmpeg stream copy 在本机重新封装，准备耗时 91.72s。2900.123456s 起、6s 的短片使用长回放 LRC。720p 导出 3.628s、3,364,854 B，1080p 导出 4.485s、6,282,157 B。两档均 180 帧、AAC 6.013991s。AacPacketTest 分别验证源区间 259 包，全部哈希相符，Android MediaExtractor 读出的首包 90µs，最大偏差 37µs。

剪映 22.5.0 实测通过本地编辑入口导入两条完整 B 音频直通对照。720p 时间线 07:03，播放至 00:02。第二次导入后显示 1080P，时间线含两条素材共 14:06，定位至第二段 07:25 并播放至 07:28，画面与弹幕变化。未发布、未导出剪映二次成片，未验证剪映内部解码后的波形或整段听感。保留了本机剪映自动保存的测试草稿与 Download/Gate1041-B720.mp4、Download/Gate1041-B1080.mp4 两个引用文件。该组剪映素材仍是最近帧算法，不作为最终合成产品。

## B. 独立取帧对照

保留 A1 Composition、原始图片时钟和顶层弹幕。在视频 item 的 Crop 后串接 FrameCache(2) 与测试专用 PreviousFrameEffect。使用 Media3 提供的 GlShaderProgram 和第二个双槽 FrameCache。持有前驱与后继，在输出 tick 严格早于后继时才复制前驱，到达后继时换帧。收到 EOS 后只排空到左闭右开区间末端。根据释放回调限制在途纹理，不回读像素。音频从原始起点独立提取，视频可向前预滚，两个起点差仅在视频 item 内扣除一次。此路径不对源视频 setFrameRate(30)，避免先删掉取帧所需的 60fps 帧。

|实验参数|观测|
|---|---|
|仅 audioCopy=yes|完整 B 720p 以 30Hz 前驱规则作参考，12,699 帧中 6,528 帧亮度平均绝对误差大于 3。此为筛查计数，不能等同于丢帧数|
|增加 hold=yes|1.012345s 起点首帧正确选中 1.000s，137.800s 正确保留 137.155s。片段开头仍有异常重复，3s 片段 5/90、跨空洞 6/300 超阈值|
|再增加 warm=yes|提前至少 500ms 寻找前一个同步帧，靠预滚避开启动缺帧。四个短片筛查无超阈值，但 0 起点无预滚空间。日志观测到源回调从 0 直接跳至 250000µs|
|hold=yes，singlePending=yes，不开 warm|仅在 API 31+ 的测试路径包装 DefaultDecoderFactory，覆盖 getMaxPendingFrameCount 为 1。真实解码器和其他 Media3 实现不变。0 起点日志恢复 0、50、100、150、200、250ms 顺序。这是单机观察，不将丢帧根因归结为特定硬件|

复验命令在前述 measureComposition 参数上增加 `-e hold yes -e singlePending yes`。以 `verify_hold.py checkedB.mp4 片段.mp4 startUs durationMs --height 720` 对短片逐帧比较。参考侧按显示 PTS 选择不晚于项目时刻的最新画面。取源画面对应的裁剪范围和输出视频区，缩至 96×64 灰度，排除红标所在左侧 20 列。亮度平均绝对误差阈值 3 仅针对同一测试图样，不能证明像素相等或排除非常相似帧间的差异。全片用 `verify_full_b.py checkedB.mp4 joint720.mp4 720`，逐帧流式读取。

- 720p：零起点 90 帧最大误差 1.519，1.012345s 起 90 帧 1.420，135s 起 300 帧 1.690，137.8s 空洞内起 180 帧 1.386。
- 1080p：135s 起 300 帧最大误差 1.630；60fps 无声夹具取 90 帧最大误差 1.606。六组共 1,050 帧均未超过阈值。
- 30fps B 帧夹具取 [0.345678, 1.545678)s，解码首帧最接近 0.333333s，第二帧最接近 0.366667s，末帧最接近 1.500s。帧间差异小，作为辅助证据。
- CompositionOverlayTest 对非零起点和跨空洞成片各抽 8 帧，均满足原文字掩膜阈值。

## C. 联合验证与解释

联合参数为 `audioCopy=yes hold=yes singlePending=yes`，保留默认 `order=clock`，不开 warm。复用上文完整 B 命令，改测试 ID 为 joint720 或 joint1080，并新增这两个取帧开关。通过 ffprobe 检查每个 AAC 包和视频 PTS，FFmpeg 对成片做全解码，再用原始显示时刻逐帧筛查。相邻比较仅用来解释超阈值原因，不覆盖失败结果。

720p 成片耗时 137.849s、205,927,986 B，12,699 帧，最大 PTS 网格误差 22µs，18,169 个 AAC 包内容和时间戳与源文件完全一致。与仅直通组相比，亮度误差超过 3 的帧数由 6,528 降至 3。原始阈值检查仍为非零退出。复核超限帧如下，三帧最接近的均为预期前驱，未见选到未来画面的证据。

|帧号（从 0 开始）|项目时间 µs|预期及实测最近源帧 µs|平均亮度误差|次优误差|
|---|---:|---:|---:|---:|
|5900|196666666|196638000|3.062|11.692|
|5901|196700000|196688000|3.181|4.210|
|5902|196733333|196688000|3.171|4.209|

注意 `verify.py` 原先把轨道 duration 与目标的差描述成终点误差。本轮保留 duration 检查，同时独立校验 start_time + duration。空洞中切入的片段首包较晚、轨道持续时间较短，真实轨道终点仅超 5.238ms。不能据持续时间推断尾部缺少 700ms。

## D. 性能多轮中位数与 1080p 联合组逐帧复查（待真机执行）

C 节的 137.849s / 179.234s 是单次完整导出的墙钟耗时，不是多轮中位数，只能说明"能跑完"，不能作为容量承诺或设备对比依据。本节的命令用于把性能口径补成多轮中位数，并把联合组逐帧复查做到 1080p。**两条命令均需在真机（NOH-AN00 / Android 12）上执行，本轮未运行，结果待补录。**

### 前置条件

- 真机已连接（`adb devices -l` 只剩模拟器时不要执行，模拟器软编耗时没有参考价值）。
- `checkedB.mp4` 已放入被测应用的私有目录，`run_gate_test` 定义见 [02-gates.md](02-gates.md)，`pkg` 取 `com.pockt48.lrc_to_cc_video.debug`。
- 每轮使用新 ID，否则会覆盖已有产物文件，无法回溯。

### 720p 联合组多轮中位数

保持 C 节的联合参数不变（`audioCopy=yes hold=yes singlePending=yes`，默认 `order=clock`、不开 warm），只是把同一配置跑 5 轮并取中位数。

```sh
for round in 1 2 3 4 5; do
    adb logcat -c
    run_gate_test CompositionGateTest#measureComposition \
        -e gate104 "m720r$round" -e source checkedB -e height 720 \
        -e startUs 0 -e durationMs 423299 -e audioCopy yes \
        -e hold yes -e singlePending yes
    echo "round=$round $(adb logcat -d -s Gate104 | grep -o 'elapsedMs=[0-9]*' | tail -1)"
    sleep 30
done
```

耗时口径只有一处：`CompositionGateTest` 在编码完成后打印 `Log.i("Gate104", "elapsedMs=… state=…")`，取最后一条即为本轮耗时。`sleep 30` 用于让设备回落到热平衡，缩短不足以让 SoC 降温，取到的中位数会偏低。

判读口径：

- 实时倍率 = 423.299989s ÷ 5 轮中位数，四舍五入到两位小数。
- 极差 ÷ 中位数 > 5% 时视为运行状态不稳（后台同步、温度降频），该组需整组重跑，不能挑最快的一轮。
- 中位数只覆盖本机本夹具，不外推到其他机型、其他分辨率或其他弹幕密度。

### 1080p 联合组逐帧复查

```sh
adb logcat -c
run_gate_test CompositionGateTest#measureComposition \
    -e gate104 joint1080 -e source checkedB -e height 1080 \
    -e startUs 0 -e durationMs 423299 -e audioCopy yes \
    -e hold yes -e singlePending yes
adb exec-out run-as "$pkg" cat files/g104/joint1080-result.mp4 >joint1080.mp4
python3 verify_aac.py checkedB.mp4 joint1080.mp4 0 423299
python3 compare_b.py checkedB.mp4 joint1080.mp4 --full
python3 verify.py joint1080.mp4 1080 423299 --audio
python3 verify_full_b.py checkedB.mp4 joint1080.mp4 1080
```

判读口径与 720p 联合组一致：

- `verify_aac.py` 与 `compare_b.py --full` 必须 0 差异，出现差异即为音频直通失效，不能用视频结果掩盖。
- `verify_full_b.py` 的 `over_3` 应与 720p 联合组同量级；非零时按 C 节的三帧表逐帧比对，确认是否仍为预期前驱，否则视为取帧回归。
- 1080p 成片约 414MB，导出前先确认 `/sdcard` 与私有目录剩余空间，空间不足会得到 `ENOSPC` 而不是取帧问题。

补录时同时记下 5 轮各自耗时、中位数、极差占比，以及 1080p 的 `frames / max_MAE / over_3` 三个数，替换本节占位说明。

### 实测补录（NOH-AN00 / Android 12 / API 31，2026-12-12）

720p 联合组，同一配置连续 5 轮，每轮之间 `sleep 30`：

| 轮次 | elapsedMs |
|---|---:|
| 1 | 137,924 |
| 2 | 138,027 |
| 3 | 138,078 |
| 4 | 138,457 |
| 5 | 138,257 |

- 中位数 **138,078ms**，实时倍率 423.299989 ÷ 138.078 = **3.07 倍**。
- 极差 533ms，极差 ÷ 中位数 = **0.386%**，远低于 5% 重跑线，该组有效，未重跑也未挑轮。
- 中位数与前次单次 137.849s 相差 229ms（0.17%），说明 C 节的单次墙钟值可作量级参考，但仍不能替代中位数。

1080p 联合组单轮：

| 指标 | 实测 |
|---|---|
| 墙钟耗时 | **224,815ms**（1.88 倍实时，比 720p 联合组长 62.7%） |
| 文件大小 | 419,030,636 B |
| 帧数与 PTS | 12,699 帧，0 → 423,266,656µs，最大网格误差 **22µs** |
| AAC 逐包 | 18,169/18,169 全等，`max_pts_delta_us = 0`，`start_us = 0` |
| 轨道终点 | `end_minus_target_us = -197,685`（源固有尾缺音，与 720p 完全相同） |
| 逐帧复查 | `frames 12699  max_MAE 3.168  over_3 3` |

1080p 联合组超限帧与 720p **完全相同的三帧**，次优误差也一致：

| 帧号 | 项目时间 µs | 最近源帧 µs | 平均亮度误差 | 次优误差 |
|---|---:|---:|---:|---:|
| 5900 | 196,666,666 | 196,638,000 | 3.040 | 11.675 |
| 5901 | 196,700,000 | 196,688,000 | 3.168 | 4.208 |
| 5902 | 196,733,333 | 196,688,000 | 3.163 | 5.987 |

结论：1080p 联合组与 720p 行为同构，`over_3` 由空洞内取前驱帧引起，与输出分辨率无关。两组 `over_3` 非零仍按原阈值判为失败，但已定位到预期前驱，不构成取帧回归。`verify.py` 与 `verify_aac.py` 的非零退出全部来自源时间轴尾部缺音（−197.685ms），按 10.5 的「源固有缺音豁免」单独列示，不计为导出引入的偏差。

### 1080p 直通组（`audioCopy=yes`，不开 hold/singlePending）

同一夹具的直通组参考数据，用于解释联合组引入的额外开销：

| 指标 | 720p 直通组 | 1080p 直通组 |
|---|---:|---:|
| 墙钟耗时 | 103.598s | 179.234s |
| `over_3` | 6,528 | 6,533 |
| `max_MAE` | — | 54.978 |

直通组两档 `over_3` 同量级（6,528 / 6,533），联合组两档同为 3，进一步说明取帧差异来自 `hold` + `singlePending`，不是分辨率或编码档位。

