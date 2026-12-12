"""Check packet identity and timing of a local AAC passthrough export using ffprobe."""
import argparse
import json
import subprocess
from decimal import Decimal
from pathlib import Path


def microseconds(value):
    return int(Decimal(value) * 1_000_000)


def read_track(path):
    result = subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "a:0",
        "-show_packets", "-show_data_hash", "sha256", "-show_streams",
        "-show_entries", "stream=codec_name,sample_rate,channels:packet=pts_time,data_hash",
        "-of", "json", path,
    ])
    data = json.loads(result)
    track, = data["streams"]
    if track["codec_name"] != "aac":
        raise ValueError("Expected AAC")
    packets = [(microseconds(p["pts_time"]), p["data_hash"]) for p in data["packets"]]
    if not packets or any(b[0] <= a[0] for a, b in zip(packets, packets[1:])):
        raise ValueError("Empty or non-monotonic audio")
    return track, packets


def verify(source, result, start_us, duration_ms):
    track, original = read_track(source)
    output, audio = read_track(result)
    if any(output[k] != track[k] for k in ("sample_rate", "channels")):
        raise ValueError("Audio format changed")
    rate = int(track["sample_rate"])
    packet_us = (1024_000_000 + rate - 1) // rate
    end_us = start_us + duration_ms * 1000
    expected = [(pts - start_us, digest) for pts, digest in original if start_us <= pts < end_us]
    if not expected:
        raise ValueError("No source packets in interval")
    same = [p[1] for p in audio] == [p[1] for p in expected]
    drift = max(abs(a[0] - b[0]) for a, b in zip(audio, expected)) if same else None
    head = audio[0][0]
    tail = audio[-1][0] + packet_us - duration_ms * 1000
    print(result.name, "packets", len(audio), "expected", len(expected), "identical", same,
          "max_pts_delta_us", drift, "start_us", head, "end_minus_target_us", tail)
    # Check media continuity separately from missing audio at source boundaries.
    return same and drift <= 100 and abs(head) <= packet_us and abs(tail) <= packet_us


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("result", type=Path)
    parser.add_argument("start_us", type=int)
    parser.add_argument("duration_ms", type=int)
    raise SystemExit(0 if verify(**vars(parser.parse_args())) else 1)
