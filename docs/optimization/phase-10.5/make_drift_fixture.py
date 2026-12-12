#!/usr/bin/env python3
"""Generate a three-way-synchronized drift fixture for Phase 10.5.

At each marker time the fixture carries three aligned signals:
  1. a full-frame flash (background color -> flash color) for a few frames,
  2. a short sine pulse in both audio channels,
  3. an LRC line, written to a sibling ``.lrc`` file.

The exported composition keeps the first two signals measurable by
``verify_drift.py`` (flash frame PTS vs audio pulse position). The LRC line is
for the danmaku-side check, which is not covered by this script.

Colors match the Phase 10.4 fixtures: background ``#0000fb``, flash ``#fc0000``.
"""
import argparse
import json
import subprocess
import tempfile
from pathlib import Path

import numpy as np

BACKGROUND = (0, 0, 251)   # 蓝，对齐 10.4 蓝底 #0000fb
FLASH = (252, 0, 0)        # 红，对齐 10.4 红标 #fc0000


def frame_times(markers_s, fps):
    return [int(round(m * fps)) for m in markers_s]


def lrc_timestamp(seconds):
    minutes = int(seconds // 60)
    sec = seconds - minutes * 60
    return f"{minutes:02d}:{int(sec):02d}.{int(round((sec - int(sec)) * 100)):02d}"


def build_video(frame_count, width, height, flash_frames, markers_s, fps):
    frames = np.full((frame_count, height, width, 3), BACKGROUND, dtype=np.uint8)
    for frame in frame_times(markers_s, fps):
        for offset in range(flash_frames):
            index = frame + offset
            if index < frame_count:
                frames[index] = FLASH
    return frames


def build_audio(total_samples, sample_rate, pulse_hz, pulse_ms, markers_s):
    pulse_len = int(round(pulse_ms / 1000 * sample_rate))
    time = np.arange(pulse_len) / sample_rate
    pulse = np.sin(2 * np.pi * pulse_hz * time) * 32000
    fade = max(1, int(sample_rate * 0.005))
    envelope = np.ones(pulse_len, dtype=np.float64)
    envelope[:fade] = np.linspace(0, 1, fade)
    envelope[-fade:] = np.linspace(1, 0, fade)
    pulse = (pulse * envelope).astype(np.int16)
    audio = np.zeros((total_samples, 2), dtype=np.int16)
    for marker in markers_s:
        start = int(round(marker * sample_rate))
        end = start + pulse_len
        if end <= total_samples:
            audio[start:end, 0] = pulse
            audio[start:end, 1] = pulse
    return audio


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--out", type=Path,
        default=Path(__file__).resolve().parent / "fixtures" / "drift_30s.mp4",
    )
    parser.add_argument("--width", type=int, default=640)
    parser.add_argument("--height", type=int, default=360)
    parser.add_argument("--fps", type=int, default=30)
    parser.add_argument("--duration", type=float, default=30.0)
    parser.add_argument("--markers", type=float, nargs="+", default=[0.0, 10.0, 20.0, 29.5])
    parser.add_argument("--flash-frames", type=int, default=3)
    parser.add_argument("--pulse-hz", type=float, default=1000.0)
    parser.add_argument("--pulse-ms", type=float, default=100.0)
    parser.add_argument("--sample-rate", type=int, default=44100)
    args = parser.parse_args()

    frame_count = int(round(args.duration * args.fps))
    duration_s = frame_count / args.fps
    total_samples = int(round(duration_s * args.sample_rate))

    video = build_video(frame_count, args.width, args.height, args.flash_frames, args.markers, args.fps)
    audio = build_audio(total_samples, args.sample_rate, args.pulse_hz, args.pulse_ms, args.markers)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        video_raw = tmp / "video.rgb"
        audio_raw = tmp / "audio.s16le"
        video_raw.write_bytes(video.tobytes())
        audio_raw.write_bytes(audio.tobytes())
        subprocess.run([
            "ffmpeg", "-y", "-v", "error",
            "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{args.width}x{args.height}",
            "-r", str(args.fps), "-i", str(video_raw),
            "-f", "s16le", "-ar", str(args.sample_rate), "-ac", "2", "-i", str(audio_raw),
            "-c:v", "libx264", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "128k",
            "-shortest", "-movflags", "+faststart", str(args.out),
        ], check=True)

    markers = [
        {
            "time_ms": marker * 1000,
            "frame": frame,
            "frame_time_ms": frame * 1000 / args.fps,
            "sample": int(round(marker * args.sample_rate)),
            "sample_time_ms": int(round(marker * args.sample_rate)) * 1000 / args.sample_rate,
        }
        for marker, frame in zip(args.markers, frame_times(args.markers, args.fps))
    ]
    manifest = {
        "width": args.width,
        "height": args.height,
        "fps": args.fps,
        "sample_rate": args.sample_rate,
        "duration_s": duration_s,
        "frame_count": frame_count,
        "background": list(BACKGROUND),
        "flash": list(FLASH),
        "flash_frames": args.flash_frames,
        "pulse_hz": args.pulse_hz,
        "pulse_ms": args.pulse_ms,
        "markers": markers,
    }
    manifest_path = args.out.with_suffix(".markers.json")
    lrc_path = args.out.with_suffix(".lrc")
    manifest_path.write_text(json.dumps(manifest, indent=2) + "\n")
    lrc_path.write_text("".join(
        f"[{lrc_timestamp(m)}]标记{index}\n" for index, m in enumerate(args.markers)
    ))
    print(args.out, manifest_path, lrc_path, "frames", frame_count)


if __name__ == "__main__":
    main()
