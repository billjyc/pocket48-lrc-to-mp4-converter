"""Read-only checks for an exported gate file. Requires ffprobe and ffmpeg."""
import argparse
import json
import subprocess
from pathlib import Path


def probe(path, *options):
    raw = subprocess.check_output(["ffprobe", "-v", "error", *options, "-of", "json", path])
    return json.loads(raw)


def verify(path, height, duration_ms, audio, layout):
    streams = probe(path, "-show_streams")["streams"]
    packets = probe(path, "-select_streams", "v", "-show_entries", "packet=pts_time")["packets"]
    pts = sorted(round(float(packet["pts_time"]) * 1_000_000) for packet in packets)
    width = height * 16 // 9
    video = next(track for track in streams if track["codec_type"] == "video")
    error_us = max(abs(t - i * 1_000_000 // 30) for i, t in enumerate(pts))
    problems = []

    def check(ok, message):
        if not ok:
            problems.append(message)

    check(sorted(t["codec_name"] for t in streams) == (["aac", "h264"] if audio else ["h264"]), "tracks")
    check((video["width"], video["height"]) == (width, height), "size")
    check(len(pts) == (duration_ms * 30 + 999) // 1000, "frame count")
    check(pts[0] == 0 and error_us <= 100, "PTS")
    for track in streams:
        limit = 1024 / int(track["sample_rate"]) if track["codec_type"] == "audio" else 1 / 30
        check(abs(float(track["start_time"])) <= limit, track["codec_name"] + " start")
        duration = float(track["duration"])
        end = float(track["start_time"]) + duration
        check(abs(duration - duration_ms / 1000) <= limit, track["codec_name"] + " duration")
        check(abs(end - duration_ms / 1000) <= limit, track["codec_name"] + " end")

    command = ["ffmpeg", "-v", "error", "-xerror", "-i", path]
    subprocess.run(command + ["-f", "null", "-"], check=True)
    frame = subprocess.check_output(command + ["-frames:v", "1", "-pix_fmt", "rgb24", "-f", "rawvideo", "-"])

    def near(x, y, color):
        index = 3 * (y * width + x)
        return max(abs(a - b) for a, b in zip(frame[index:index + 3], color)) <= 24

    def blue(x, y):
        return near(x, y, (0, 0, 255))

    check(near(60, 220, (255, 0, 0)), "overlay")
    check(not blue(width // (8 if layout == "narrow" else 4), height // 2), "video covered")
    right = width // (4 if layout == "narrow" else 2)
    check(blue(right + 6, height // 2), "right overflow")
    if layout == "fit":
        check(blue(6, height // 2), "fit margin")
    else:
        check(not blue(right - 6, height // 2), "crop underfill")
    if layout != "narrow":
        check(blue(width // 4, height // 8 - 6), "top overflow")
        check(blue(width // 4, height * 7 // 8 + 6), "bottom overflow")
    print(path, len(pts), pts[0], pts[-1], error_us,
          [(t["codec_name"], t["duration"]) for t in streams], problems)
    return not problems


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("path", type=Path)
    parser.add_argument("height", type=int, choices=[720, 1080])
    parser.add_argument("duration_ms", type=int)
    parser.add_argument("--audio", action="store_true")
    parser.add_argument("--layout", choices=["crop", "fit", "narrow"], default="crop")
    raise SystemExit(0 if verify(**vars(parser.parse_args())) else 1)
