"""Generate a long continuous clip carrying uniquely identifiable sync markers.

Each marker plants three independent signals so any of them can be located in an
export: a full-frame red flash (visual), a short sine burst at a marker-specific
frequency (audio), and one LRC line (danmu). The audio is written as PCM first and
only then encoded, so the waveform is the ground truth rather than an AAC packet PTS.

This clip is a synthesised stress fixture: it proves encoder throughput and drift over
time, and must never be reported as a real live replay run.
"""
import argparse
import json
import math
import struct
import subprocess
import wave
from pathlib import Path

BACKGROUND = "0x0000fb"
FLASH = "0xfc0000"


def marker_times(duration, step, tail_lead):
    """Markers every `step` seconds from 0, plus one near the tail."""
    times = []
    value = 0.0
    while value < duration - step:
        times.append(round(value, 3))
        value += step
    times.append(round(duration - tail_lead, 3))
    return times


def pulse_hz(index):
    """Distinct frequency per marker so a decoded burst identifies its own marker."""
    return 600.0 + 40.0 * index


def write_wav(path, duration, sample_rate, times):
    """Stream the PCM out: silence is written in reusable chunks, bursts in place."""
    total = int(round(duration * sample_rate))
    pulse_seconds = 0.1
    length = int(round(pulse_seconds * sample_rate))
    silence = b"\x00\x00" * sample_rate
    written = 0
    with wave.open(str(path), "wb") as out:
        out.setnchannels(1)
        out.setsampwidth(2)
        out.setframerate(sample_rate)
        for index, marker in enumerate(times):
            start = int(round(marker * sample_rate))
            gap = start - written
            while gap > 0:
                chunk = min(gap, sample_rate)
                out.writeframes(silence[:chunk * 2])
                gap -= chunk
                written += chunk
            omega = 2.0 * math.pi * pulse_hz(index) / sample_rate
            burst = bytearray()
            for offset in range(length):
                # Hann window: the burst has no click edges, so correlation peaks exactly.
                window = 0.5 - 0.5 * math.cos(2.0 * math.pi * offset / length)
                burst += struct.pack("<h", int(round(0.7 * window * math.sin(omega * offset) * 32767)))
            out.writeframes(bytes(burst))
            written += length
        remaining = total - written
        while remaining > 0:
            chunk = min(remaining, sample_rate)
            out.writeframes(silence[:chunk * 2])
            remaining -= chunk


def flash_filter(times, fps, frames):
    """Full-frame flash for `frames` frames at every marker, expressed on the time grid."""
    windows = []
    for marker in times:
        start = marker
        stop = marker + frames / fps
        windows.append(f"between(t,{start:.4f},{stop:.4f})")
    return "drawbox=x=0:y=0:w=iw:h=ih:color=" + FLASH + ":t=fill:enable='" + "+".join(windows) + "'"


def lrc_timestamp(seconds):
    minutes = int(seconds // 60)
    remainder = seconds - minutes * 60
    return f"[{minutes:02d}:{remainder:05.2f}]"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path,
                        default=Path(__file__).resolve().parent / "fixtures" / "long_30m.mp4")
    parser.add_argument("--duration", type=float, default=1800.0)
    parser.add_argument("--width", type=int, default=540)
    parser.add_argument("--height", type=int, default=960)
    parser.add_argument("--fps", type=int, default=30)
    parser.add_argument("--step", type=float, default=150.0)
    parser.add_argument("--tail-lead", type=float, default=5.0)
    parser.add_argument("--flash-frames", type=int, default=3)
    parser.add_argument("--sample-rate", type=int, default=44100)
    args = parser.parse_args()

    out = args.out.resolve()
    out.parent.mkdir(parents=True, exist_ok=True)
    times = marker_times(args.duration, args.step, args.tail_lead)
    wav_path = out.with_suffix(".wav")
    write_wav(wav_path, args.duration, args.sample_rate, times)

    command = [
        "ffmpeg", "-hide_banner", "-v", "error", "-y",
        "-f", "lavfi", "-i",
        f"color=c={BACKGROUND}:s={args.width}x{args.height}:r={args.fps}:d={args.duration}",
        "-i", str(wav_path),
        "-vf", flash_filter(times, args.fps, args.flash_frames),
        # No B-frames and a one-second GOP keep packet order equal to display order.
        "-c:v", "libx264", "-preset", "veryfast", "-bf", "0", "-g", str(args.fps),
        "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "128k", "-ac", "2",
        "-shortest", "-movflags", "+faststart", str(out),
    ]
    subprocess.run(command, check=True)
    wav_path.unlink()

    probes = json.loads(subprocess.check_output([
        "ffprobe", "-v", "error", "-show_entries", "stream=codec_name,width,height,r_frame_rate,nb_frames",
        "-show_entries", "format=duration", "-of", "json", str(out),
    ]))
    manifest = {
        "source": "make_long_fixture.py",
        "kind": "synthesised stress fixture, not a real live replay",
        "width": args.width,
        "height": args.height,
        "fps": args.fps,
        "sample_rate": args.sample_rate,
        "duration_s": args.duration,
        "flash_frames": args.flash_frames,
        "background": BACKGROUND,
        "flash": FLASH,
        "probe": probes,
        "markers": [
            {
                "index": index,
                "time_ms": int(round(marker * 1000)),
                "frame": int(round(marker * args.fps)),
                "pulse_hz": pulse_hz(index),
                "lrc": lrc_timestamp(marker) + f"长片标记{index:02d}",
            }
            for index, marker in enumerate(times)
        ],
    }
    out.with_suffix(".markers.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2))
    out.with_suffix(".lrc").write_text(
        "".join(marker["lrc"] + "\n" for marker in manifest["markers"]), encoding="utf-8")
    print(f"{out} markers={len(manifest['markers'])} duration={probes['format']['duration']}")


if __name__ == "__main__":
    main()
