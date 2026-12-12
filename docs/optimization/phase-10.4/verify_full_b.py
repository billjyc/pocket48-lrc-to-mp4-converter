"""Screen all 12,699 frames against sample B's prior-frame clock, with bounded image memory."""
import argparse
import bisect
import json
import subprocess
from contextlib import contextmanager
from decimal import Decimal

import numpy as np

from compare_b import video


@contextmanager
def decode(path, crop):
    command = [
        "ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", path, "-an",
        "-vf", "crop=" + crop + ",scale=96:64", "-fps_mode", "passthrough",
        "-enc_time_base", "1:1000000", "-pix_fmt", "gray", "-f", "rawvideo", "-",
    ]
    with subprocess.Popen(command, stdout=subprocess.PIPE) as decoder:
        try:
            yield decoder.stdout
        finally:
            decoder.stdout.close()
        if decoder.wait():
            raise ValueError("Decode failed")


def read_frame(stream):
    data = stream.read(96 * 64)
    if len(data) != 96 * 64:
        raise ValueError("Unexpected end of video")
    return np.frombuffer(data, np.uint8).reshape(64, 96)[:, 20:].astype(np.int16)


def closest_candidates(source, pts, index, frame):
    # Diagnostic only. Never change the pass threshold from the observed nearest match.
    first = max(0, index - 6)
    origin = max(0, pts[first] - 100)
    stop = pts[min(len(pts) - 1, index + 6)] + 1000
    reference = video(source, origin / 1e6, (stop - origin) / 1e6, "540:456:0:252")
    errors = abs(reference - frame).mean((1, 2))
    return [(pts[first + i], round(float(errors[i]), 3)) for i in errors.argsort()[:3]]


def compare(source, result, height):
    packets = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "packet=pts_time",
        "-of", "json", source,
    ]))["packets"]
    pts = sorted(int(Decimal(p["pts_time"]) * 1_000_000) for p in packets)
    if len(pts) != 8388 or pts[0] != 0 or pts[-1] != 423249000:
        raise ValueError("Expected the complete B fixture")
    crop = "640:540:0:90" if height == 720 else "960:810:0:135:exact=1"
    worst = 0
    suspect = 0
    position = -1
    with decode(source, "540:456:0:252") as original, decode(result, crop) as output:
        for n in range(12699):
            time_us = n * 1_000_000 // 30
            index = bisect.bisect_right(pts, time_us) - 1
            while position < index:
                reference = read_frame(original)
                position += 1
            frame = read_frame(output)
            mae = abs(reference - frame).mean()
            worst = max(worst, mae)
            if mae > 3:
                suspect += 1
                if suspect <= 15:
                    print("review", n, time_us, pts[index], round(float(mae), 3),
                          closest_candidates(source, pts, index, frame))
        if original.read(1) or output.read(1):
            raise ValueError("Extra frames")
    print(result, "frames", n + 1, "max_MAE", round(float(worst), 3), "over_3", suspect)
    return not suspect


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("source")
    parser.add_argument("result")
    parser.add_argument("height", type=int, choices=[720, 1080])
    raise SystemExit(0 if compare(**vars(parser.parse_args())) else 1)
