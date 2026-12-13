#!/usr/bin/env python3
"""Phase 10.5.1：T6 弹幕首见时间的像素级取证。

思路：合成夹具 `long_30m` 的背景是单一蓝色（`0x0000fb`），闪光段是红色；弹幕文字是浅色。
因此在画面中统计「近白」像素数量即可判定弹幕是否已经出现，而不需要 OCR 或人工看片。

时间模型（关键）：门禁 `CompositionGateTest` 把弹幕按**绝对时间轴**绘制，
`CommentRenderer` 收到的是 `startUs + presentationTimeUs`；`startUs` 缺省为 `1012345` µs，
而导出成片的第一帧对应输出时间 0。因此某条 LRC 弹幕在成片中的期望时间戳为

    expected_ms = lrc_first_ms + offset_ms - start_us / 1000

这与 `Documented 10.4` 语义一致：成片是源素材 `[startUs, startUs + durationMs]` 的裁剪，
弹幕沿用源时间轴。忽略 `startUs` 会把裁剪起点误判成「弹幕提前」。

另一层：弹幕行在时间戳当帧才开始从裁剪区下沿上浮（`style.animationMs` 默认 250 ms），
前若干帧仍被裁剪区挡住，所以「首次可见」必然晚于时间戳。判据因此是：

    不得提前（early_frames ≤ 1 帧），且不晚于 时间戳 + 上浮时长 + 1 帧。

用法：
  verify_danmu_first_seen.py result.mp4 --lrc-first-ms 21583 --offset-ms 250 --start-us 1012345
"""

import argparse
import json
import subprocess
import sys
from pathlib import Path


def probe(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "v:0",
         "-show_entries", "stream=width,height,r_frame_rate,nb_frames",
         "-show_entries", "format=duration", "-of", "json", str(path)],
        check=True, capture_output=True, text=True,
    ).stdout
    data = json.loads(out)
    stream = data["streams"][0]
    num, den = stream["r_frame_rate"].split("/")
    return {
        "width": int(stream["width"]),
        "height": int(stream["height"]),
        "fps": float(num) / float(den),
        "nb_frames": int(stream.get("nb_frames") or 0),
        "duration_s": float(data["format"]["duration"]),
    }


def near_white_counts(path, first_frame, frame_count, width, height, threshold=200):
    """按绝对帧号解码（select=n），逐帧统计灰度值 > threshold 的像素数量。

    用帧号而不是 `-ss` 输入定位，避免关键帧对齐带来的 ±1 帧时间基误差。
    """
    last_frame = first_frame + frame_count - 1
    cmd = [
        "ffmpeg", "-v", "error", "-i", str(path),
        "-vf", f"select='between(n,{first_frame},{last_frame})'", "-vsync", "0",
        "-an", "-f", "rawvideo", "-pix_fmt", "gray", "-s", f"{width}x{height}", "-",
    ]
    frame_bytes = width * height
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE)
    counts = []
    while True:
        frame = proc.stdout.read(frame_bytes)
        if len(frame) < frame_bytes:
            break
        # bytes.count 比逐字节循环快一个量级，且无需 numpy。
        counts.append(sum(frame.count(bytes([v])) for v in range(threshold + 1, 256)))
    proc.stdout.close()
    proc.wait()
    return counts


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("result")
    parser.add_argument("--lrc-first-ms", type=float, required=True, help="LRC 首条弹幕时间")
    parser.add_argument("--offset-ms", type=float, default=250.0, help="门禁 offsetMs（样式偏移）")
    parser.add_argument("--start-us", type=float, default=1012345.0,
                        help="门禁 startUs 缺省值（弹幕绝对时间轴起点）")
    parser.add_argument("--rise-ms", type=float, default=250.0, help="弹幕上浮动画时长（style.animationMs）")
    parser.add_argument("--window-ms", type=float, default=4000.0, help="在期望值前后各取多长窗口")
    parser.add_argument("--min-pixels", type=int, default=200, help="判为「有文字」的近白像素下限")
    parser.add_argument("--max-early-frames", type=float, default=1.0, help="允许的提前帧数上限")
    parser.add_argument("--json-out", type=Path, default=None)
    args = parser.parse_args()

    info = probe(args.result)
    fps = info["fps"]
    frame_ms = 1000.0 / fps
    expected_ms = args.lrc_first_ms + args.offset_ms - args.start_us / 1000.0
    expected_frame = expected_ms / frame_ms

    start_frame = max(0, int((expected_ms - args.window_ms) / frame_ms))
    frame_count = int(args.window_ms * 2 / frame_ms)
    counts = near_white_counts(
        args.result, start_frame, frame_count, info["width"], info["height"], args.min_pixels,
    )
    # 首见判定：连续两帧超阈值，避免把单帧噪点当成文字。
    first_index = None
    for index in range(len(counts) - 1):
        if counts[index] > args.min_pixels and counts[index + 1] > args.min_pixels:
            first_index = index
            break
    if first_index is None:
        print("FAIL 未在窗口内检测到弹幕文字", file=sys.stderr)
        print("counts_head", counts[:10], file=sys.stderr)
        return 1

    observed_frame = start_frame + first_index
    observed_ms = observed_frame * frame_ms
    early_frames = expected_frame - observed_frame
    late_ms = observed_ms - expected_ms
    allow_late_ms = args.rise_ms + frame_ms
    summary = {
        "result": Path(args.result).name,
        "fps": fps,
        "frame_ms": round(frame_ms, 4),
        "lrc_first_ms": args.lrc_first_ms,
        "offset_ms": args.offset_ms,
        "start_us": args.start_us,
        "expected_ms": round(expected_ms, 4),
        "expected_frame": round(expected_frame, 2),
        "observed_ms": round(observed_ms, 4),
        "observed_frame": observed_frame,
        "early_frames": round(early_frames, 2),
        "late_ms": round(late_ms, 4),
        "allow_late_ms": round(allow_late_ms, 4),
        "window_start_frame": start_frame,
        "counts_head": counts[:8],
        "pass": early_frames <= args.max_early_frames and late_ms <= allow_late_ms,
    }
    print("SUMMARY", json.dumps(summary, ensure_ascii=False))
    if args.json_out:
        args.json_out.write_text(json.dumps(summary, ensure_ascii=False, indent=2))
    print("PASS" if summary["pass"] else "FAIL", "T6 弹幕首见时间")
    return 0 if summary["pass"] else 1


if __name__ == "__main__":
    sys.exit(main())
