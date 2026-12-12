"""Compare short B clips against the last source frame at or before each 30 Hz tick."""
import argparse
import bisect
import json
import subprocess
from decimal import Decimal

import numpy as np

from compare_b import video


def verify(source, result, start_us, duration_ms, height):
    if not (0 < duration_ms <= 30_000):
        raise ValueError("Short gate clips only")
    packets = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time",
        "-of", "json", source,
    ]))["packets"]
    pts = sorted(int(Decimal(p["pts_time"]) * 1_000_000) for p in packets)
    first = bisect.bisect_right(pts, start_us) - 1
    if first < 0:
        raise ValueError("No predecessor")
    # Seek slightly before the selected frame to avoid rounding up at the demuxer.
    origin = max(0, pts[first] - 100)
    stop = start_us + duration_ms * 1000
    reference = video(source, origin / 1e6, (stop - origin) / 1e6 + .1, "540:456:0:252")
    crop = "640:540:0:90" if height == 720 else "960:810:0:135:exact=1"
    actual = video(result, 0, duration_ms / 1000, crop)
    expected_count = (duration_ms * 30 + 999) // 1000
    if len(actual) != expected_count:
        raise ValueError(f"{len(actual)} frames, expected {expected_count}")
    differences = []
    for n, frame in enumerate(actual):
        project_us = start_us + n * 1_000_000 // 30
        pos = bisect.bisect_right(pts, project_us) - 1
        i = pos - first
        mae = abs(reference[i] - frame).mean()
        differences.append(mae)
        if n == 0 or mae > 3 or n in (81, 84):
            print(n, project_us, "expected", pts[pos], "luma_MAE", round(float(mae), 3))
    print("frames", len(actual), "max_MAE", round(float(max(differences)), 3),
          "over_3", sum(x > 3 for x in differences))
    return max(differences) <= 3


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source")
    parser.add_argument("result")
    parser.add_argument("start_us", type=int)
    parser.add_argument("duration_ms", type=int)
    parser.add_argument("--height", type=int, choices=[720, 1080], default=720)
    raise SystemExit(0 if verify(**vars(parser.parse_args())) else 1)
