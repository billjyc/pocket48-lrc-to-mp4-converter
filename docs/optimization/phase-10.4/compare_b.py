"""Decode sample B and a 720p gate file for measurement only. Requires NumPy, FFmpeg."""
import argparse
import json
import subprocess

import numpy as np


def decode(path, start, duration, options):
    return subprocess.check_output([
        "ffmpeg", "-v", "error", "-ss", str(start), "-i", path, "-t", str(duration),
        *options, "-",
    ])


def audio(path, start, seconds):
    # Expand discontinuities to the packet clock only in the measurement buffer.
    pcm = decode(path, start, seconds, [
        "-vn", "-af", "aresample=async=1:first_pts=0", "-ac", "1", "-ar", "8000", "-f", "f32le",
    ])
    return np.frombuffer(pcm, np.float32)


def measure_audio(source, result, start, seconds):
    reference = audio(source, start - 1, seconds + 3)
    actual = audio(result, 0, seconds)
    for second in range(seconds):
        base = second * 8000
        x = actual[base:base + 5600]
        y = reference[base:base + 24000]
        if len(x) < 5600 or np.linalg.norm(x) < .001:
            print(second, "silent or incomplete")
            continue
        corr = np.correlate(y, x, "valid")
        peak = corr.argmax()
        score = corr[peak] / (np.linalg.norm(x) * np.linalg.norm(y[peak:peak + len(x)]))
        print(second, "lag_ms", (8000 - peak) / 8, "correlation", round(float(score), 3))


def measure_full(source, result):
    for second in [30, 136, 144, 155, 180, 240, 299, 400, 420]:
        original = audio(source, second - 2, 5)
        window = audio(result, second, 1)[:5600]
        if np.linalg.norm(window) < .01:
            print(second, "silent")
            continue
        scores = np.correlate(original, window, "valid")
        peak = scores.argmax()
        score = scores[peak] / np.linalg.norm(window) / np.linalg.norm(original[peak:peak + len(window)])
        print(second, "lag_ms", (16000 - peak) / 8, "correlation", round(float(score), 4))


def video(path, start, seconds, crop):
    raw = decode(path, start, seconds, [
        "-an", "-vf", "crop=" + crop + ",scale=96:64", "-fps_mode", "passthrough",
        "-enc_time_base", "1:1000000", "-pix_fmt", "gray", "-f", "rawvideo",
    ])
    return np.frombuffer(raw, np.uint8).reshape(-1, 64, 96)[:, :, 20:].astype(float)


def measure_video(source, result, first, seconds, indices):
    reference = video(source, first, seconds, "540:456:0:252")
    actual = video(result, 0, seconds, "640:540:0:90")
    packets = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "packet=pts_time",
        "-of", "json", source,
    ]))["packets"]
    pts = sorted(float(p["pts_time"]) for p in packets if float(p["pts_time"]) >= first)
    for index in indices:
        error = abs(reference - actual[index]).mean((1, 2))
        print("output", index, "best source PTS and luma MAE",
              [(pts[j], round(float(error[j]), 2)) for j in error.argsort()[:2]])


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source")
    parser.add_argument("result")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--gap", action="store_true")
    mode.add_argument("--full", action="store_true")
    args = parser.parse_args()
    if args.full:
        measure_full(args.source, args.result)
    elif args.gap:
        measure_video(args.source, args.result, 135, 10, [60, 66, 75, 81, 84, 90, 105, 165, 180, 210, 270])
        measure_audio(args.source, args.result, 135, 10)
    else:
        measure_video(args.source, args.result, 1, .3, [0, 1, 2])
        measure_audio(args.source, args.result, 1.012345, 3)
