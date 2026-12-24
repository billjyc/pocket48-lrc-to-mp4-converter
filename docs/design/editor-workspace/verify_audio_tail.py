"""ISSUE-01 离线验收。仅分析仓库标记片及 Ue07ProjectExportDeviceTest 的固定成片。

python3 docs/design/editor-workspace/verify_audio_tail.py DIR [--tail-only] [--require-before] [--review-edits]
结果写 stdout。0 表示检查通过，1 表示内容不符，2 表示证据缺失或工具错误。
"""

import argparse
from array import array
import json
import math
from pathlib import Path
import subprocess
import sys

sys.dont_write_bytecode = True
from probe_markers import intervals, measure


SOURCE = Path(__file__).resolve().parents[3] / "app/src/androidTest/assets/video/drift_30s.mp4"
SHORT = "06-non-frame-aligned-concat-720p30.mp4"
LONG = "07-long-tail-concat-720p30.mp4"
BEFORE = "08-before-pulse-concat-720p30.mp4"
TWO_TRACKS = "10-two-audio-tracks.mp4"
SOURCE_EDITS = ("09-trimmed-audio.mp4", "11-empty-edit.mp4", "12-long-trim.mp4")
# 半开区间，单位 ms。先按原片选区求交，再累加逻辑时长，音频不按视频帧取整。
RANGES = {
    "01-concat-composition-720p30.mp4": [(19000, 22000), (9000, 12000), (11000, 13000), (28500, 30000)],
    "02-separate-1-m1.mp4": [(19500, 21000)],
    "02-separate-2-a1.mp4": [(9500, 11000)],
    SHORT: [(2010, 3015), (9990, 11000), (19010, 20015)],
    LONG: [(2010, 3015), (9990, 11000), (19010, 20215)],
    BEFORE: [(2010, 3015), (9990, 11000), (19010, 19995)],
}
SAMPLES_PER_MS = 48  # 与 probe_markers.py 的 48 kHz 单声道、1ms 窗一致。
ENERGY_MIN, ENERGY_MAX = 0.5, 2  # 有损转码前后，允许约 ±3 dB 的脉冲能量差。
EXCESS_LIMIT = 0.01
AV_TARGET_MS, AV_MAX_MS = 50, 100


def decode(path, ignore_edits=False):
    command = ["ffmpeg", "-nostdin", "-v", "error", "-xerror"]
    if ignore_edits:
        command += ["-ignore_editlist", "1"]
    pcm = array("h", subprocess.check_output(command + [
        "-i", str(path), "-map", "0:a:0", "-ar", "48000", "-ac", "1", "-f", "s16le", "-",
    ], stderr=subprocess.PIPE))
    if sys.byteorder != "little":
        pcm.byteswap()
    return pcm


def energy(pcm, start_ms, duration_ms):
    a = start_ms * SAMPLES_PER_MS
    b = (start_ms + duration_ms) * SAMPLES_PER_MS
    return sum(value * value for value in pcm[a:b])


def expected_pulses(source_pulses, ranges):
    offset = 0
    for left, right in ranges:
        for start, end in source_pulses:
            a, b = max(start, left), min(end, right)
            if b > a:
                yield offset + a - left, b - a, a
        offset += right - left


def check_tail(pcm, start, source_pcm, source_start, keep, failures, label):
    # 将检测到的脉冲前沿对齐原片。幅度误差与整体起点延迟分别判定。
    # 允许 1ms 量化边界，余下本应剪掉的脉冲能量不得达到原片相应区间的 1%。
    omitted = 100 - keep
    retained = energy(pcm, start, keep) / energy(source_pcm, source_start, keep)
    excess = energy(pcm, start + keep + 1, omitted - 1)
    ratio = excess / energy(source_pcm, source_start + keep + 1, omitted - 1)
    if not ENERGY_MIN <= retained <= ENERGY_MAX:
        failures.append(label + "_retained_energy")
    if ratio >= EXCESS_LIMIT:
        failures.append(label + "_out_of_range_energy")
    return {"retained_energy_ratio": round(retained, 6), "omitted_ms": omitted,
            "excess_energy_ratio_after_1ms_guard": round(ratio, 8)}


def check_silence(pcm, source_pcm, failures, label):
    # 08 在第二段同步标记后应为静音。监控最后一秒及可能未被编辑列表公开的 AAC 填充。
    ratio = energy(pcm, 2000, len(pcm) // SAMPLES_PER_MS) / energy(source_pcm, 20000, 100)
    if ratio >= EXCESS_LIMIT:
        failures.append(label + "_unexpected_tail_energy")
    return round(ratio, 8)


def check_output(path, source_pulses, source_pcm):
    info = measure(path)
    pcm = decode(path)
    ranges = RANGES[BEFORE if path.name == TWO_TRACKS else path.name]
    expected = list(expected_pulses(source_pulses, ranges))
    logical_ms = sum(end - start for start, end in ranges)
    audio_start = float(info["audio_s"]["start_time"]) * 1000
    audio_end = audio_start + float(info["audio_s"]["duration"]) * 1000
    video_end = (float(info["video_s"]["start_time"]) + float(info["video_s"]["duration"])) * 1000
    pulses = info["pulse_ms_half_open"]
    red = info["red_start_ms"]
    failures, warnings, markers = [], [], []
    if info["frames"] != math.ceil(logical_ms * 30 / 1000) or info["frame_interval_us"] != [33333, 33334]:
        failures.append("video_frames_or_timestamps")
    if len(red) != len(expected):
        failures.append("red_marker_count")
    if len(pulses) != len(expected):
        failures.append("pulse_count")
    for i, (start, length, source_start) in enumerate(expected):
        marker = {"expected_ms": [start, start + length]}
        markers.append(marker)
        if i >= len(pulses):
            failures.append(f"missing_pulse_{start}ms")
            continue
        a, b = pulses[i]
        width = round(b - a)
        local = round(a - audio_start)
        ratio = energy(pcm, local, length) / energy(source_pcm, source_start, length)
        marker.update(observed_ms=[a, b], duration_ms=width, delay_ms=round(a - start, 3),
                      energy_ratio=round(ratio, 6))
        if abs(width - length) > 1 or not ENERGY_MIN <= ratio <= ENERGY_MAX:
            failures.append(f"pulse_duration_or_energy_{start}ms")
        if abs(a - start) > AV_MAX_MS:
            failures.append(f"pulse_position_{start}ms")
        if i < len(red):
            delta = round(a - red[i], 3)
            marker.update(red_ms=red[i], audio_minus_red_ms=delta)
            # 既有 T5 目标 50ms，最大 100ms。单列偏差，不掩盖丢音。
            if abs(delta) > AV_MAX_MS:
                failures.append(f"av_sync_{start}ms")
            elif abs(delta) > AV_TARGET_MS:
                warnings.append(f"av_sync_over_target_{start}ms")
        if b > video_end + 1:
            failures.append(f"pulse_after_video_{start}ms")
        if b > audio_end + 1:
            failures.append(f"pulse_after_audio_track_{start}ms")
        if path.name == SHORT and i == len(expected) - 1:
            marker["tail"] = check_tail(pcm, local, source_pcm, source_start, length, failures, "playable")

    if path.name in (BEFORE, TWO_TRACKS):
        info["unexpected_tail_energy_ratio"] = check_silence(pcm, source_pcm, failures, "playable")
    if path.name in (SHORT, BEFORE, TWO_TRACKS):
        # 只在播放时间线上裁掉越界音频，仍可能在 AAC 包中留下可提取的下一段声音。
        raw = decode(path, ignore_edits=True)
        active = (i // SAMPLES_PER_MS for i in range(0, len(raw), SAMPLES_PER_MS)
                  if max(map(abs, raw[i:i + SAMPLES_PER_MS])) > 3000)
        windows = [(a, b + 1) for a, b in intervals(active)]
        detail = {"pulse_ms": windows}
        info["ignoring_edit_list"] = detail
        if len(windows) != len(expected):
            failures.append("raw_pulse_count")
        elif path.name in (BEFORE, TWO_TRACKS):
            detail["unexpected_tail_energy_ratio"] = check_silence(raw, source_pcm, failures, "raw")
        else:
            _, length, source_start = expected[-1]
            a, b = windows[-1]
            if abs(b - a - length) > 1:
                failures.append("raw_tail_duration")
            detail.update(check_tail(raw, a, source_pcm, source_start, length, failures, "raw"))
    info.update(logical_duration_ms=logical_ms, markers=markers, failures=failures, warnings=warnings)
    return info


def check_source_edit(path):
    """两段有声区间夹 25ms 静音。用两侧较低的功率作参考，避免误把整段静音判为通过。"""
    failures = []
    info = {"file": path.name, "failures": failures}
    for label, ignore in (("playable", False), ("ignoring_edit_list", True)):
        pcm = decode(path, ignore)
        first = next((i for i, value in enumerate(pcm) if abs(value) > 2000), None)
        if first is None or len(pcm) - first < 1950 * SAMPLES_PER_MS:
            failures.append(label + "_missing_audio")
            continue
        if first >= (100 if ignore else 5) * SAMPLES_PER_MS:
            failures.append(label + "_late_start")
        aligned = pcm[first:]
        before = energy(aligned, 975, 22) / (22 * SAMPLES_PER_MS)
        after = energy(aligned, 1028, 22) / (22 * SAMPLES_PER_MS)
        gap = energy(aligned, 1005, 15) / (15 * SAMPLES_PER_MS)
        reference = min(before, after)
        if reference <= 1_000_000 or gap >= reference * EXCESS_LIMIT:
            failures.append(label + "_invalid_gap_or_missing_sound")
        info[label] = dict(start_sample=first, before_power=round(before), after_power=round(after),
                           gap_power=round(gap), gap_ratio=round(gap / reference, 8) if reference else None)
    return info


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path, help="存有 Ue07 合成样片的本地目录")
    parser.add_argument("--tail-only", action="store_true", help="省略 01 和两份 02")
    parser.add_argument("--require-before", action="store_true", help="要求提供 08，旧批次可省略")
    parser.add_argument("--review-edits", action="store_true", help="同时验证 09–12 源音轨编辑和双轨对照")
    args = parser.parse_args()
    names = [SHORT, LONG, BEFORE] if args.tail_only else list(RANGES)
    if not args.require_before and not (args.directory / BEFORE).exists():
        names.remove(BEFORE)
    if args.review_edits:
        names.extend([TWO_TRACKS, *SOURCE_EDITS])
    paths = [SOURCE] + [args.directory.resolve() / name for name in names]
    report = {
        "passed": False,
        "limits": {
            "pulse_duration_tolerance_ms": 1,
            "pulse_energy_ratio": [ENERGY_MIN, ENERGY_MAX],
            "excess_energy_ratio_after_1ms_guard_below": EXCESS_LIMIT,
            "av_target_ms": AV_TARGET_MS,
            "av_max_ms": AV_MAX_MS,
        },
        "outputs": [],
    }
    try:
        for path in paths:
            if not path.is_file():
                raise FileNotFoundError
        path = SOURCE
        info = measure(path)
        report["source"] = info
        if info["pulse_ms_half_open"] != [[0, 100], [10000, 10100], [20000, 20100], [29500, 29600]]:
            raise ValueError("invalid drift fixture")
        source_pcm = decode(path)
        source_pulses = [(int(a), int(b)) for a, b in info["pulse_ms_half_open"]]
        for path in paths[1:]:
            if path.name in SOURCE_EDITS:
                report["outputs"].append(check_source_edit(path))
            else:
                report["outputs"].append(check_output(path, source_pulses, source_pcm))
        report["passed"] = not any(item["failures"] for item in report["outputs"])
    except (OSError, subprocess.CalledProcessError, ValueError, IndexError, KeyError, ZeroDivisionError) as exc:
        report["error"] = {"file": path.name, "type": type(exc).__name__}
    print(json.dumps(report, indent=2))
    return 2 if "error" in report else int(not report["passed"])


if __name__ == "__main__":
    sys.exit(main())
