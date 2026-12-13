"""Drive the gate test over a matrix, keeping every round's raw record.

Failed or slow rounds are appended too, never filtered: the report has to show the
median, min, max and success rate over exactly the rounds that ran.
"""
import argparse
import csv
import hashlib
import json
import re
import subprocess
import sys
import time
from pathlib import Path

PACKAGE = "com.pockt48.lrc_to_cc_video.debug"
RUNNER = f"{PACKAGE}.test/androidx.test.runner.AndroidJUnitRunner"
GATE_CLASS = "com.pockt48.lrc_to_cc_video.experiment.CompositionGateTest#measureComposition"
LAUNCHER = f"{PACKAGE}/com.pockt48.lrc_to_cc_video.MainActivity"

COLUMNS = [
    "batch", "device", "source", "height", "start_us", "duration_ms", "round",
    "elapsed_ms", "state", "realtime_multiple", "instr_ok", "thermal", "battery_pct",
    "battery_temp_c", "codec_video", "codec_audio", "stage_log", "resource_log",
    "out_bytes", "out_sha256", "frames", "process_fps", "out_duration_ms", "bitrate_bps",
]


def adb(serial, *args, timeout=7200):
    return subprocess.run(["adb", "-s", serial, *args], capture_output=True, text=True, timeout=timeout)


def harden(serial):
    """屏幕熄灭后系统会冻结无前台界面的仪表进程，冻结期间编码停摆。

    这不是引擎缺陷，但会污染耗时数据，所以开跑前固定电源策略：
    保持常亮、放宽熄屏超时、关闭 cached_apps_freezer。
    """
    adb(serial, "shell",
        "svc power stayon true; "
        "settings put system screen_off_timeout 2147483647; "
        "settings put global cached_apps_freezer disabled; "
        "input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    print("harden: stayon=true screen_off_timeout=2147483647 cached_apps_freezer=disabled", flush=True)


def snapshot(serial, name):
    """卡死时抓取判据：journal 内容、pid、主线程阻塞点与冻结标记，用于区分引擎阻塞与系统冻结。"""
    def run(cmd):
        return adb(serial, "shell", "run-as", PACKAGE, "sh", "-c", cmd).stdout.strip()

    state = run(f"cat files/g104/{name}.state")
    pid = run(f"cat files/g104/{name}.pid")
    wchan = run(f"cat /proc/{pid}/task/{pid}/wchan") if pid.isdigit() else ""
    frozen = ""
    if pid.isdigit():
        processes = adb(serial, "shell", "dumpsys", "activity", "processes").stdout
        match = re.search(rf"^{pid}:", processes, re.MULTILINE) or re.search(rf"ProcessRecord\{{\w+ {pid}:", processes)
        if match:
            block = processes[match.start():match.start() + 20000]
            flag = re.search(r"isFrozen=(\w+)", block)
            frozen = flag.group(1) if flag else ""
    partial = run(f"ls -l files/g104/{name}.partial 2>/dev/null | tr -s ' ' | cut -d' ' -f5")
    return f"state={state} wchan={wchan or 'n/a'} frozen={frozen or 'n/a'} partial={partial or '0'}"


def device_meta(serial):
    battery = adb(serial, "shell", "dumpsys", "battery").stdout
    meta = {"battery_pct": "", "battery_temp_c": ""}
    for line in battery.splitlines():
        if "level:" in line:
            meta["battery_pct"] = line.split(":")[1].strip()
        if "temperature:" in line:
            raw = line.split(":")[1].strip()
            meta["battery_temp_c"] = f"{int(raw) / 10:.1f}" if raw.isdigit() else raw
    status = adb(serial, "shell", "dumpsys", "thermalservice").stdout
    match = re.search(r"Thermal Status: (\d+)", status)
    meta["thermal"] = match.group(1) if match else "n/a"
    return meta


def codecs(logcat):
    # MediaCodec/CCodec 在创建时打印实际选中的组件名；枚举 MediaCodecList 不能证明本次导出用了哪个。
    names = re.findall(r"\b(?:c2|OMX)\.[\w.]+", logcat)
    video = sorted({n for n in names if re.search(r"avc|hevc|vp9|vp8|av01", n)})
    audio = sorted({n for n in names if re.search(r"aac|mp4a|opus|flac|vorbis", n)})
    return ";".join(video), ";".join(audio)


def pull_artifact(serial, name, staging):
    """取回本轮成片并记 SHA-256、帧数、码率；失败轮没有产物属正常情况，不中断矩阵。"""
    staging.mkdir(parents=True, exist_ok=True)
    empty = {"out_bytes": "", "out_sha256": "", "frames": "", "process_fps": "",
             "out_duration_ms": "", "bitrate_bps": ""}
    remote = f"files/g104/{name}-result.mp4"
    expected = adb(serial, "shell", "run-as", PACKAGE, "stat", "-c", "%s", remote).stdout.strip()
    if not expected.isdigit():
        # 失败或取消轮次不会产出成片，留空并在 stage_log 说明，不当作异常终止整个矩阵。
        return dict(empty)
    target = staging / f"{name}-result.mp4"
    for attempt in range(2):
        with target.open("wb") as handle:
            subprocess.run(
                ["adb", "-s", serial, "exec-out", "run-as", PACKAGE, "cat", remote],
                stdout=handle, check=False, timeout=7200,
            )
        # 大文件（30 分钟以上）偶发传输截断，长度与设备侧不一致就重下一次。
        if target.is_file() and target.stat().st_size == int(expected):
            break
    if not target.is_file() or target.stat().st_size == 0:
        return dict(empty)
    digest = hashlib.sha256()
    with target.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1 << 20), b""):
            digest.update(chunk)
    try:
        probe = json.loads(subprocess.check_output([
            "ffprobe", "-v", "error", "-select_streams", "v:0", "-count_packets",
            "-show_entries", "stream=nb_read_packets,bit_rate", "-show_entries", "format=duration",
            "-of", "json", str(target),
        ], stderr=subprocess.DEVNULL))
    except (subprocess.CalledProcessError, ValueError, KeyError, IndexError):
        # 产物损坏时保留文件本体供人工诊断，但不让取证失败连带中断矩阵。
        return {"out_bytes": target.stat().st_size, "out_sha256": digest.hexdigest(),
                "frames": "", "process_fps": "", "out_duration_ms": "", "bitrate_bps": ""}
    stream = probe["streams"][0]
    return {
        "out_bytes": target.stat().st_size,
        "out_sha256": digest.hexdigest(),
        "frames": stream.get("nb_read_packets", ""),
        "out_duration_ms": round(float(probe["format"]["duration"]) * 1000, 1),
        "bitrate_bps": stream.get("bit_rate", ""),
    }


def read_result_file(serial, name):
    """logcat 丢失时的兜底：测试进程把同一份 elapsedMs/state 写进 files/g104/<id>.result。"""
    out = adb(serial, "shell", "run-as", PACKAGE, "cat", f"files/g104/{name}.result").stdout.strip()
    elapsed = re.search(r"elapsedMs=(\d+)", out)
    state = re.search(r"state=(\w+)", out)
    if not elapsed:
        return None
    return {"elapsed": int(elapsed.group(1)), "state": state.group(1) if state else ""}


def run_round(serial, batch, source, height, start_us, duration_ms, index, sample, staging, round_timeout):
    adb(serial, "logcat", "-c")
    name = f"{batch}r{index}"
    command = [
        "shell", "am", "instrument", "-w",
        "-e", "class", GATE_CLASS,
        "-e", "gate104", name,
        "-e", "source", source,
        "-e", "height", str(height),
        "-e", "startUs", str(start_us),
        "-e", "durationMs", str(duration_ms),
        "-e", "audioCopy", "yes",
        "-e", "hold", "yes",
        "-e", "singlePending", "yes",
        "-e", "freshJournal", "yes",
    ]
    if sample:
        command += ["-e", "sample105", "yes"]
    command.append(RUNNER)
    started = time.time()
    timed_out = False
    process = subprocess.Popen(
        ["adb", "-s", serial, *command],
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True,
    )
    # 仪表进程没有可见界面时会被系统冻结（实测 isFrozen=true、全线程 do_freezer_trap、
    # 编码停摆且 am unfreeze 不恢复），由 shell 拉起主界面可稳定规避，不影响导出逻辑。
    time.sleep(3)
    adb(serial, "shell", "am", "start", "-n", LAUNCHER)
    try:
        stdout, stderr = process.communicate(timeout=round_timeout)
        result = subprocess.CompletedProcess([], process.returncode, stdout=stdout, stderr=stderr)
    except subprocess.TimeoutExpired:
        # 超时不重跑筛选数据：先留判据，再强制结束，按失败轮记录。
        timed_out = True
        evidence = snapshot(serial, name)
        print(f"{batch} r{index} TIMEOUT evidence: {evidence}", flush=True)
        process.kill()
        adb(serial, "shell", "am", "force-stop", PACKAGE)
        result = subprocess.CompletedProcess([], 1, stdout="", stderr="timeout")
    wall = time.time() - started
    staging.mkdir(parents=True, exist_ok=True)
    (staging / f"{name}-instrument.txt").write_text(
        f"returncode={process.returncode}\n--- stdout ---\n{result.stdout}\n--- stderr ---\n{result.stderr}\n",
        encoding="utf-8",
    )
    # `logcat -d` 偶发整段返回空（实测 neo1080_5m r2/r3：instrument 报 OK (1 test)，
    # 但 logcat 为空导致耗时、编码器与产物证据全丢）。空结果重试并记录尝试次数。
    logcat = ""
    for attempt in range(3):
        logcat = adb(serial, "logcat", "-d").stdout
        if "elapsedMs=" in logcat:
            break
        time.sleep(2)
    elapsed = re.findall(r"elapsedMs=(\d+)", logcat)
    state = re.findall(r"elapsedMs=\d+ state=(\w+)", logcat)
    if not elapsed:
        fallback = read_result_file(serial, name)
        if fallback:
            elapsed = [str(fallback["elapsed"])]
            state = [fallback["state"]]
            logcat_note = f"logcat_empty_used_result_file logcat_len={len(logcat)}"
            stages = [logcat_note]
        else:
            stages = []
    else:
        stages = [line.strip() for line in logcat.splitlines() if "stage=" in line]
    resources = [line.strip() for line in logcat.splitlines() if "Gate105" in line]
    video_codec, audio_codec = codecs(logcat)
    meta = device_meta(serial)
    measured = int(elapsed[-1]) if elapsed else ""
    instrument_ok = (not timed_out) and "OK (1 test)" in result.stdout
    artifact = pull_artifact(serial, name, staging) if measured and not timed_out else {}
    row = {
        "batch": batch,
        "device": adb(serial, "shell", "getprop", "ro.product.model").stdout.strip(),
        "source": source,
        "height": height,
        "start_us": start_us,
        "duration_ms": duration_ms,
        "round": index,
        "elapsed_ms": measured,
        "state": "timeout" if timed_out else (state[-1] if state else ("no_log" if instrument_ok else "instr_failed")),
        "realtime_multiple": round(duration_ms / measured, 3) if measured and not timed_out else "",
        "instr_ok": instrument_ok,
        "thermal": meta["thermal"],
        "battery_pct": meta["battery_pct"],
        "battery_temp_c": meta["battery_temp_c"],
        "codec_video": video_codec,
        "codec_audio": audio_codec,
        "stage_log": evidence if timed_out else (
            " | ".join(stages) if measured else
            f"instrument_ok={instrument_ok} logcat_len={len(logcat)} instrument_file={name}-instrument.txt"
        ),
        "resource_log": " | ".join(resources),
    }
    row.update(artifact)
    if artifact.get("frames") and measured:
        row["process_fps"] = round(float(artifact["frames"]) / (measured / 1000), 2)
    print(f"{batch} r{index} elapsed={measured} state={row['state']} wall={wall:.0f}s", flush=True)
    return row


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--matrix", type=Path, required=True)
    parser.add_argument("--cooldown", type=int, default=30)
    parser.add_argument("--staging", type=Path, default=Path("/tmp/p105/out"))
    parser.add_argument("--append", action="store_true")
    parser.add_argument("--skip-done", action="store_true",
                        help="跳过 CSV 中已 state=done 的轮次，续跑中断的矩阵")
    parser.add_argument("--round-timeout", type=int, default=0,
                        help="单轮超时（秒），0 表示按素材时长 4 倍且不少于 300 秒")
    args = parser.parse_args()

    matrix = json.loads(args.matrix.read_text())
    rows = []
    if args.append and args.out.is_file():
        with args.out.open(newline="", encoding="utf-8") as handle:
            rows = list(csv.DictReader(handle))
    done = {(row["batch"], row["round"]) for row in rows if row.get("state") == "done"}
    harden(args.serial)
    for job in matrix:
        for index in range(1, job["rounds"] + 1):
            if args.skip_done and (job["batch"], str(index)) in done:
                print(f"{job['batch']} r{index} skip=done", flush=True)
                continue
            timeout = args.round_timeout or max(300, int(job["durationMs"] / 1000 * 4))
            rows.append(run_round(
                args.serial, job["batch"], job["source"], job["height"],
                job.get("startUs", 0), job["durationMs"], index, job.get("sample", False),
                args.staging, timeout,
            ))
            write(args.out, rows)
            if index < job["rounds"]:
                time.sleep(args.cooldown)
    write(args.out, rows)


def write(path, rows):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8") as handle:
        writer = csv.DictWriter(handle, fieldnames=COLUMNS)
        writer.writeheader()
        writer.writerows(rows)


if __name__ == "__main__":
    sys.exit(main())
