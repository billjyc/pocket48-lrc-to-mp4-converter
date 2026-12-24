"""检查 drift_30s 样片及导出成片的时间戳、红闪帧和音频脉冲。仅输出测量值。"""

from array import array
from itertools import groupby
import json
from pathlib import Path
import subprocess
import sys


def probe(path, stream, fields):
    return json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", stream,
        "-show_entries", fields, "-of", "json", str(path),
    ]))


def intervals(indices):
    for _, group in groupby(enumerate(indices), lambda pair: pair[1] - pair[0]):
        values = [value for _, value in group]
        yield values[0], values[-1]


def measure(path):
    frames = probe(path, "v:0", "frame=best_effort_timestamp_time")["frames"]
    pts = [round(float(frame["best_effort_timestamp_time"]) * 1e6) for frame in frames]
    steps = [right - left for left, right in zip(pts, pts[1:])]
    if not steps or min(steps) <= 0:
        raise ValueError(f"{path.name} 缺少连续递增的视频帧")
    stream_fields = "stream=start_time,duration"
    video = probe(path, "v:0", stream_fields)["streams"][0]
    audio = probe(path, "a:0", stream_fields)["streams"][0]
    command = ["ffmpeg", "-v", "error", "-xerror", "-i", str(path)]
    pixels = subprocess.check_output(command + [
        "-an", "-vf", "scale=64:36", "-fps_mode", "passthrough",
        "-pix_fmt", "rgb24", "-f", "rawvideo", "-",
    ])
    stride = 64 * 36 * 3
    if len(pixels) != len(pts) * stride:
        raise ValueError(f"{path.name} 解码帧数与时间戳数量不符")
    red = [
        i for i in range(len(pts))
        if sum(pixels[i * stride:(i + 1) * stride:3]) > 150 * 64 * 36
    ]
    # 解码到 48 kHz 后以 1 ms 为窗。计入 MP4 编辑列表生效后的音频起点。
    pcm = array("h", subprocess.check_output(command + [
        "-vn", "-ar", "48000", "-ac", "1", "-f", "s16le", "-",
    ]))
    if sys.byteorder != "little":
        pcm.byteswap()
    start_ms = 1000 * float(audio["start_time"])
    pulses = [
        i // 48 for i in range(0, len(pcm), 48)
        if max(map(abs, pcm[i:i + 48])) > 3000
    ]
    return {
        "file": path.name,
        "frames": len(pts),
        "frame_interval_us": [min(steps), max(steps)],
        "video_s": video,
        "audio_s": audio,
        "red_frames_inclusive": list(intervals(red)),
        "red_start_ms": [pts[i] / 1000 for i, _ in intervals(red)],
        "pulse_ms_half_open": [
            [round(start_ms + i, 3), round(start_ms + j + 1, 3)]
            for i, j in intervals(pulses)
        ],
    }


if __name__ == "__main__":
    if len(sys.argv) < 2:
        raise SystemExit("python3 probe_markers.py FILE.mp4 [FILE.mp4 ...]")
    for argument in sys.argv[1:]:
        print(json.dumps(measure(Path(argument)), ensure_ascii=False))
