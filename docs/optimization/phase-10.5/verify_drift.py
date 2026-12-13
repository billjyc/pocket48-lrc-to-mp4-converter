#!/usr/bin/env python3
"""Verify the flash-frame and audio-pulse timing of an exported drift fixture.

Consumes the ``.markers.json`` written by ``make_drift_fixture.py`` and an
exported composition (``result``). For every marker it locates the first flash
frame (by full-frame redness) and the sine pulse (by cross-correlation with a
1 kHz reference), then reports how far each drifted from the source's quantized
marker time.

Danmaku timing is intentionally out of scope: text layout is checked by the
androidTest overlay cases, not by decoding pixels here.
"""
import argparse
import json
import subprocess
from pathlib import Path

import numpy as np


def probe_pts(path):
    # Packet order is not display order once the encoder emits B-frames, so sort
    # before indexing: with -fps_mode passthrough the decoder yields display order.
    raw = subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v:0",
        "-show_entries", "packet=pts_time", "-of", "json", path,
    ])
    return sorted(round(float(p["pts_time"]) * 1_000_000) for p in json.loads(raw)["packets"])


def red_fraction(frame):
    red = frame[0::3].astype(np.int16)
    green = frame[1::3].astype(np.int16)
    blue = frame[2::3].astype(np.int16)
    return float((red - np.maximum(green, blue) > 80).mean())


def locate_flashes(path, pts, threshold=0.5):
    command = [
        "ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", path, "-an",
        "-vf", "scale=32:18", "-fps_mode", "passthrough",
        "-pix_fmt", "rgb24", "-f", "rawvideo", "-",
    ]
    flashes = []
    current = None
    frame = np.frombuffer(subprocess.check_output(command), np.uint8)
    frame = frame.reshape(-1, 18 * 32 * 3)
    if len(frame) != len(pts):
        raise SystemExit(f"帧数不一致：解码 {len(frame)} 帧，PTS {len(pts)} 条")
    for index, row in enumerate(frame):
        # 生产合成会把视频缩放进画面区域，红色只占画面一部分，
        # 因此阈值可调；判据仍是「红占比在整段内显著高于背景」。
        is_flash = red_fraction(row) > threshold
        if is_flash and current is None:
            current = pts[index]
        elif not is_flash and current is not None:
            flashes.append(current)
            current = None
    if current is not None:
        flashes.append(current)
    return flashes


def decode_audio(path):
    raw = subprocess.check_output([
        "ffmpeg", "-v", "error", "-xerror", "-i", path, "-vn",
        "-ac", "1", "-ar", "8000", "-f", "f32le", "-",
    ])
    return np.frombuffer(raw, np.float32)


def locate_pulse(audio, marker_ms, sample_rate=8000, pulse_hz=1000.0, pulse_ms=100.0):
    reference_len = int(round(pulse_ms / 1000 * sample_rate))
    reference = np.sin(2 * np.pi * pulse_hz * np.arange(reference_len) / sample_rate)
    start = int(round((marker_ms / 1000 - 0.5) * sample_rate))
    start = max(0, start)
    stop = start + sample_rate
    window = audio[start:stop]
    if len(window) < reference_len:
        return None
    correlation = np.correlate(window, reference, "valid")
    peak = int(correlation.argmax())
    return (start + peak) * 1000 / sample_rate


def summarize(rows, fps):
    """按 A 类阈值汇总：T4 单帧网格误差、T5 音画偏差、T7 累计漂移。"""
    frame_ms = 1000 / fps
    flash = [r["flash_err"] for r in rows]
    pulse = [r["pulse_err"] for r in rows if r["pulse_err"] is not None]
    av = [r["av_err"] for r in rows if r["av_err"] is not None]
    span_s = (rows[-1]["time_ms"] - rows[0]["time_ms"]) / 1000
    change = flash[-1] - flash[0]
    return {
        "markers": len(rows),
        "frame_ms": round(frame_ms, 3),
        "flash_max_abs_ms": round(max(abs(v) for v in flash), 3),
        "flash_max_abs_frames": round(max(abs(v) for v in flash) / frame_ms, 3),
        "pulse_max_abs_ms": round(max(abs(v) for v in pulse), 3) if pulse else None,
        "av_max_abs_ms": round(max(abs(v) for v in av), 3) if av else None,
        "flash_first_ms": round(flash[0], 3),
        "flash_last_ms": round(flash[-1], 3),
        "flash_change_ms": round(change, 3),
        "flash_change_frames": round(change / frame_ms, 3),
        "drift_ms_per_hour": round(change / span_s * 3600, 3) if span_s > 0 else 0.0,
        "span_s": round(span_s, 3),
    }


def verify(result, manifest_path, max_frame_error_ms, max_pulse_error_ms, max_av_error_ms,
           drift_frames=2.0, flash_threshold=0.5):
    manifest = json.loads(manifest_path.read_text())
    fps = manifest["fps"]
    pts = probe_pts(result)
    flashes = locate_flashes(result, pts, flash_threshold)
    audio = decode_audio(result)
    if len(flashes) != len(manifest["markers"]):
        raise SystemExit(f"期望 {len(manifest['markers'])} 个闪光段，实测 {len(flashes)} 个")

    failures = []
    rows = []
    for marker, flash_us in zip(manifest["markers"], flashes):
        # 长夹具的标记时刻正好落在帧/采样网格上，缺省即取 time_ms。
        frame_time_ms = marker.get("frame_time_ms", marker["time_ms"])
        sample_time_ms = marker.get("sample_time_ms", marker["time_ms"])
        flash_ms = flash_us / 1000
        pulse_ms = locate_pulse(audio, marker["time_ms"], pulse_hz=marker.get("pulse_hz", 1000.0))
        flash_err = flash_ms - frame_time_ms
        pulse_err = None if pulse_ms is None else pulse_ms - sample_time_ms
        av_err = None if pulse_ms is None else flash_ms - pulse_ms
        ok = (
            abs(flash_err) <= max_frame_error_ms
            and pulse_err is not None
            and abs(pulse_err) <= max_pulse_error_ms
            and abs(av_err) <= max_av_error_ms
        )
        if not ok:
            failures.append(marker["time_ms"])
        rows.append({
            "time_ms": marker["time_ms"],
            "flash_err": flash_err,
            "pulse_err": pulse_err,
            "av_err": av_err,
        })
        print(
            f"marker {marker['time_ms'] / 1000:.3f}s "
            f"flash_expected={frame_time_ms:.3f} flash_actual={flash_ms:.3f} flash_err={flash_err:+.3f} "
            f"pulse_expected={sample_time_ms:.3f} pulse_actual={pulse_ms if pulse_ms is None else f'{pulse_ms:.3f}'} "
            f"pulse_err={pulse_err if pulse_err is None else f'{pulse_err:+.3f}'} av_err={av_err if av_err is None else f'{av_err:+.3f}'}"
        )
    summary = summarize(rows, fps)
    print("SUMMARY", json.dumps(summary, ensure_ascii=False))
    if abs(summary["flash_change_frames"]) > drift_frames:
        failures.append(f"drift {summary['flash_change_frames']:+} frames")
    if failures:
        print("FAIL markers(ms)", failures)
    else:
        print("PASS", len(manifest["markers"]), "markers")
    return not failures


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("result")
    parser.add_argument("--markers", type=Path, default=None)
    parser.add_argument("--max-frame-error-ms", type=float, default=1000 / 30)
    parser.add_argument("--max-pulse-error-ms", type=float, default=100)
    parser.add_argument("--max-av-error-ms", type=float, default=100)
    parser.add_argument("--drift-frames", type=float, default=2.0)
    parser.add_argument("--flash-threshold", type=float, default=0.5,
                        help="红色像素占比阈值；生产合成把视频缩放进画面区域时取 0.2 左右")
    args = parser.parse_args()
    manifest = args.markers or Path(args.result).with_suffix(".markers.json")
    raise SystemExit(0 if verify(args.result, manifest,
                                 args.max_frame_error_ms, args.max_pulse_error_ms,
                                 args.max_av_error_ms, args.drift_frames,
                                 args.flash_threshold) else 1)
