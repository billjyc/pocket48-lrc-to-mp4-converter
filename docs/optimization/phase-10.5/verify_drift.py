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


def locate_flashes(path, pts):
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
        is_flash = red_fraction(row) > 0.5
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


def verify(result, manifest_path, max_frame_error_ms, max_pulse_error_ms, max_av_error_ms):
    manifest = json.loads(manifest_path.read_text())
    fps = manifest["fps"]
    pts = probe_pts(result)
    flashes = locate_flashes(result, pts)
    audio = decode_audio(result)
    if len(flashes) != len(manifest["markers"]):
        raise SystemExit(f"期望 {len(manifest['markers'])} 个闪光段，实测 {len(flashes)} 个")

    failures = []
    for marker, flash_us in zip(manifest["markers"], flashes):
        flash_ms = flash_us / 1000
        pulse_ms = locate_pulse(audio, marker["time_ms"])
        flash_err = flash_ms - marker["frame_time_ms"]
        pulse_err = None if pulse_ms is None else pulse_ms - marker["sample_time_ms"]
        av_err = None if pulse_ms is None else flash_ms - pulse_ms
        ok = (
            abs(flash_err) <= max_frame_error_ms
            and pulse_err is not None
            and abs(pulse_err) <= max_pulse_error_ms
            and abs(av_err) <= max_av_error_ms
        )
        if not ok:
            failures.append(marker["time_ms"])
        print(
            f"marker {marker['time_ms'] / 1000:.3f}s "
            f"flash_expected={marker['frame_time_ms']:.3f} flash_actual={flash_ms:.3f} flash_err={flash_err:+.3f} "
            f"pulse_expected={marker['sample_time_ms']:.3f} pulse_actual={pulse_ms if pulse_ms is None else f'{pulse_ms:.3f}'} "
            f"pulse_err={pulse_err if pulse_err is None else f'{pulse_err:+.3f}'} av_err={av_err if av_err is None else f'{av_err:+.3f}'}"
        )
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
    args = parser.parse_args()
    manifest = args.markers or Path(args.result).with_suffix(".markers.json")
    raise SystemExit(0 if verify(args.result, manifest,
                                 args.max_frame_error_ms, args.max_pulse_error_ms,
                                 args.max_av_error_ms) else 1)
