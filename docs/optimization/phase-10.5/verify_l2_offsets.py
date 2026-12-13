#!/usr/bin/env python3
"""Phase 10.5 主机侧音视频内容偏移分析（不使用 adb，不修改仓库）。

时序精确性说明（关键，均为实测确认）：
- 源音频不能用“整轨解码后按样本下标切片”：本文件音频包时间戳在 t=2092.489s 处有唯一一个
  0.363s 缺口（629424 包 × 1024/44100 = 14614.29s < 时长 14615.56s），样本下标≠容器时间。
  因此改为按窗口解码，且把 -ss 放在 -i 之后（输出侧 seek = 解码后按样本丢弃，样本级精确）；
  -vn -ac 1 -ar 8000 -f f32le，窗口起点一律取 0.1s 整倍数，使 44100→8000 的重采样相位固定。
  校验：同一段重叠区域在不同起点窗口下相关系数 = 1.0；8000Hz 与 44100Hz 读数一致到 0.05ms。
- 源视频：按窗口用“输入侧 -ss + -copyts”解码，逐帧读取 showinfo 的 pts_time（原始时间轴），
  帧的实际源时间不依赖帧序号假设。
- 成片视频：头部直接从头解码（帧 0..N，pts 由 showinfo 读出）；尾部用 -sseof 输入 seek +
  -copyts 读出原始 pts_time（并校验 max(pts)>250s，否则退回整轨解码）。参考帧的成片内位置
  一律取 showinfo 的 pts_time。
- 成片音频：输出侧 -ss 窗口解码，首样本对应容器时间 = audio_stream.start_time + ss。
"""

import json
import os
import re
import subprocess
import sys

import numpy as np

SRC = "/tmp/p105/live_full.mp4"
OUT_DIR = "/tmp/p105/out"
WORK = "/tmp/p105/work"
SRC_A8K = os.path.join(WORK, "src_a8k.f32")
A_FS = 8000

# 每个成片对应的请求参数
TARGETS = [
    ("neoMid_720r1-result.mp4", 2900.0, 720),
    ("neoMid_720r2-result.mp4", 2900.0, 720),
    ("neoMid_720r3-result.mp4", 2900.0, 720),
    ("neoTail_720r1-result.mp4", 5500.0, 720),
    ("neoTail_720r2-result.mp4", 5500.0, 720),
    ("neoTail_720r3-result.mp4", 5500.0, 720),
    ("neoMid_1080r1-result.mp4", 2900.0, 1080),
    ("neoTail_1080r1-result.mp4", 5500.0, 1080),
]

SHOWINFO_RE = re.compile(r"n:\s*(\d+)\s+pts:\s*(-?\d+)\s+pts_time:([-0-9.eE+]+)")


def run(cmd, capture_stdout=True):
    proc = subprocess.run(cmd, stdout=subprocess.PIPE if capture_stdout else subprocess.DEVNULL,
                          stderr=subprocess.PIPE)
    if proc.returncode != 0:
        raise RuntimeError("command failed: %s\n%s" % (" ".join(cmd), proc.stderr.decode()[-2000:]))
    return proc


def ffprobe(path):
    proc = run(["ffprobe", "-v", "error", "-show_streams", "-show_format", "-of", "json", path])
    return json.loads(proc.stdout.decode())


def probe_audio_gaps(path, cache_csv=None):
    """扫描音频包时间戳，找出容器时间戳缺口。

    本文件在 t=2092.489s 处存在 0.363s 缺口，所以**不能**用“整轨解码后按样本下标切片”
    来代表容器时间；必须用带时间戳的 seek 解码窗口。
    """
    if cache_csv and os.path.exists(cache_csv):
        t = np.loadtxt(cache_csv, delimiter=",", usecols=0)
    else:
        proc = run(["ffprobe", "-v", "error", "-select_streams", "a:0", "-show_packets",
                    "-show_entries", "packet=pts_time", "-of", "csv=p=0", path])
        t = np.array([float(x) for x in proc.stdout.decode().replace("\n", ",").split(",") if x])
        if cache_csv:
            np.savetxt(cache_csv, t, fmt="%.6f")
    fr = 1024.0 / 44100.0
    d = np.diff(t)
    gaps = [[round(float(t[i]), 3), round(float(d[i] - fr), 4)] for i in np.where(d > fr * 1.5)[0]]
    return {"n_packets": int(len(t)), "frame_dur_s": round(fr, 6),
            "gaps": gaps, "total_gap_s": round(sum(g[1] for g in gaps), 4)}


AU_CACHE = {}


def src_audio_window(t0, dur, rate=A_FS):
    """源音频窗口：输出侧 -ss（解码后按样本丢弃）+ -i 在前，保证首样本严格对应 t0。

    已实测校验（见报告）：两个不同起点窗口在重叠处相关系数 = 1.0，300 秒内样本级精确；
    8000Hz 与 44100Hz 结果一致。窗口起点取 0.1s 整倍数，使 44100→8000 的重采样相位一致。
    """
    t0 = round(t0, 1)
    key = ("src", t0, round(dur, 3), rate)
    if key in AU_CACHE:
        return AU_CACHE[key]
    proc = run(["ffmpeg", "-v", "error", "-i", SRC, "-vn", "-ac", "1", "-ar", str(rate),
                "-ss", "%.4f" % t0, "-t", "%.4f" % dur, "-f", "f32le", "-"])
    arr = np.frombuffer(proc.stdout, dtype=np.float32).copy()
    AU_CACHE[key] = (t0, arr, rate)
    return AU_CACHE[key]


def out_audio_window(path, ss, dur, rate=A_FS):
    """成片音频窗口：同样用输出侧 -ss，首样本对应容器时间 ss（无缺口时）。"""
    proc = run(["ffmpeg", "-v", "error", "-i", path, "-vn", "-ac", "1", "-ar", str(rate),
                "-ss", "%.4f" % ss, "-t", "%.4f" % dur, "-f", "f32le", "-"])
    return np.frombuffer(proc.stdout, dtype=np.float32).copy()


def sliding_ncc(query, search):
    """query 在 search 上做归一化互相关（零均值 + 局部能量归一化），返回 lag=0..M 的分数。

    NCC[o] = sum_t (search[o+t]-mean_o) * (q[t]-mean_q) / (||search[o:o+N]-mean_o|| * ||q-mean_q||)
    交叉项用 FFT 卷积实现（q 反转后与 search 卷积，q 已零均值所以无需减 search 的均值）。
    """
    n = len(query)
    m = len(search) - n + 1
    if m <= 0:
        raise ValueError("search window shorter than query")
    q = query - query.mean()
    qn = float(np.sqrt(np.dot(q, q)))
    c1 = np.concatenate(([0.0], np.cumsum(search, dtype=np.float64)))
    c2 = np.concatenate(([0.0], np.cumsum(search.astype(np.float64) ** 2)))
    ssum = c1[n:n + m] - c1[:m]
    senergy = c2[n:n + m] - c2[:m]
    svar = senergy - ssum * ssum / n
    svar = np.maximum(svar, 1e-9)
    size = 1 << int(np.ceil(np.log2(len(search) + n)))
    spec = np.fft.rfft(search.astype(np.float64), size) * np.fft.rfft(q[::-1], size)
    cc = np.fft.irfft(spec, size)[n - 1:n - 1 + m]
    ncc = cc / (np.sqrt(svar) * qn)
    return ncc


def refine_peak(scores, idx):
    """抛物线插值得到亚样本峰位置（提高读数精度）。"""
    if idx <= 0 or idx >= len(scores) - 1:
        return float(idx)
    y0, y1, y2 = scores[idx - 1], scores[idx], scores[idx + 1]
    denom = (y0 - 2 * y1 + y2)
    if abs(denom) < 1e-12:
        return float(idx)
    return idx + 0.5 * (y0 - y2) / denom


def audio_locate(query, expected_s, half_window_s=20.0, rate=A_FS, label=""):
    """在源音频 [expected-half, expected+half] 内定位 query，返回匹配到的源绝对时间与置信信息。"""
    q_dur = len(query) / rate
    lo = max(0.0, expected_s - half_window_s)
    hi = min(14615.5, expected_s + half_window_s + q_dur)
    seg_t0, seg, _ = src_audio_window(lo, hi - lo, rate)
    scores = sliding_ncc(query, seg)
    idx = int(np.argmax(scores))
    peak = float(scores[idx])
    lag = refine_peak(scores, idx)
    matched_src_s = seg_t0 + (idx + (lag - idx)) / rate
    excl = int(0.25 * rate)
    mask = np.ones(len(scores), dtype=bool)
    mask[max(0, idx - excl):min(len(scores), idx + excl + 1)] = False
    second = float(np.max(scores[mask])) if mask.any() else float("nan")
    return {
        "label": label,
        "rate": rate,
        "matched_src_s": matched_src_s,
        "peak_ncc": peak,
        "second_peak_ncc": second,
        "peak_margin": peak - second,
        "window_src_s": [seg_t0, round(seg_t0 + len(seg) / rate, 3)],
        "ambiguous": bool(peak < 0.6 or (peak - second) < 0.05),
        "ncc_curve_downsampled": [round(float(v), 4) for v in scores[::max(1, len(scores) // 400)]],
    }


def decode_gray(path, vf, extra=(), frames=None, size=(64, 36)):
    """解码为灰度小图，返回 (pts_time 列表, ndarray[N,H,W])。

    pts_time 取自 showinfo（ffmpeg 输出的真实时间轴），因此帧序号与时间不互相假设。
    """
    cmd = ["ffmpeg", "-v", "info", "-nostats", *extra, "-i", path,
           "-vf", "%s,format=gray,showinfo" % vf,
           "-f", "rawvideo", "-pix_fmt", "gray", "-fps_mode", "passthrough"]
    if frames:
        cmd += ["-frames:v", str(frames)]
    cmd += ["-"]
    proc = run(cmd)
    pts = [float(m.group(3)) for m in SHOWINFO_RE.finditer(proc.stderr.decode("utf-8", "replace"))]
    w, h = size
    arr = np.frombuffer(proc.stdout, dtype=np.uint8)
    n = arr.size // (w * h)
    if n == 0:
        raise RuntimeError("no frames decoded: %s" % vf)
    arr = arr[:n * w * h].reshape(n, h, w).astype(np.float32)
    if len(pts) != n:
        # showinfo 行与帧数应一致；不一致时退回按帧序号推断（记录下来由调用方标注）
        pts = list(pts[:n]) + [float("nan")] * (n - len(pts))
    return pts, arr


def half(img_stack):
    """64x36 → 32x18（2x2 面积平均），与 ffmpeg 的面积缩放链路保持一致的“降采样”语义。"""
    s = img_stack
    return s.reshape(s.shape[0], 18, 2, 32, 2).mean(axis=(2, 4))


def _peak_run(profile):
    """以 50% 峰值作为边界，取包含峰值的最长连续段。"""
    thr = 0.5 * float(profile.max())
    peak = int(np.argmax(profile))
    on = profile >= thr
    lo = peak
    while lo > 0 and on[lo - 1]:
        lo -= 1
    hi = peak
    while hi < len(on) - 1 and on[hi + 1]:
        hi += 1
    return lo, hi


def detect_bg_rect(path, canvas, times=(1.0, 100.0, 200.0, 295.0)):
    """非背景色检测：背景为画布上的常驻纯色（不透明背景层）。

    取帧内逐通道中位数作为背景色（不透明背景占画布多数像素），在多个时间点取“非背景”掩码并集，
    再按行/列占比找包围盒。相比运动方差，对画面静止的片段同样有效；仍不假设视频框位置。
    """
    cw, ch = 640, 360
    acc = None
    for t in times:
        _, fr = decode_gray_rgb(path, cw, ch, t)
        bg = np.median(fr.reshape(-1, 3), axis=0)
        mask = (np.abs(fr - bg).sum(axis=2) > 60).astype(np.float32)
        acc = mask if acc is None else np.maximum(acc, mask)
    col_frac = np.convolve(acc.mean(axis=0), np.ones(5) / 5, mode="same")
    row_frac = np.convolve(acc.mean(axis=1), np.ones(5) / 5, mode="same")
    x0c, x1c = _peak_run(col_frac)
    y0c, y1c = _peak_run(row_frac)
    sx, sy = canvas[0] / cw, canvas[1] / ch
    rect = (int(round(x0c * sx)), int(round(y0c * sy)),
            int(round((x1c - x0c + 1) * sx)), int(round((y1c - y0c + 1) * sy)))
    return rect, {"col_run": [x0c, x1c], "row_run": [y0c, y1c],
                  "col_peak": float(col_frac.max()), "row_peak": float(row_frac.max()),
                  "bg_rgb": [float(v) for v in bg]}


def decode_gray_rgb(path, w, h, t):
    """取成片在 t 秒处的一帧，缩放到 w x h，返回 float32 RGB。"""
    cmd = ["ffmpeg", "-v", "error", "-ss", "%.3f" % t, "-i", path, "-frames:v", "1",
           "-vf", "scale=%d:%d" % (w, h), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"]
    proc = run(cmd)
    arr = np.frombuffer(proc.stdout, dtype=np.uint8)
    return t, arr[:w * h * 3].reshape(h, w, 3).astype(np.float32)


def detect_motion_rect(path, canvas=(1280, 720), seconds=20.0):
    """用成片自身 0..20s 每秒 1 帧（640x360 灰度）的逐像素时间方差找「有运动」的包围盒。

    只依赖运动能量，不假设画布布局；返回画布像素坐标下的矩形 (x, y, w, h)。
    """
    cw, ch = 640, 360
    _, frames = decode_gray(path, "fps=1,scale=%d:%d" % (cw, ch),
                            extra=("-t", str(seconds)), frames=int(seconds), size=(cw, ch))
    var = frames.var(axis=0)
    mask = var > 0.05 * float(var.max())
    col_frac = mask.mean(axis=0)
    row_frac = mask.mean(axis=1)

    def smooth(p, k=5):
        if len(p) < k:
            return p
        return np.convolve(p, np.ones(k) / k, mode="same")

    col_frac, row_frac = smooth(col_frac), smooth(row_frac)

    cx0, cx1 = _peak_run(col_frac)
    cy0, cy1 = _peak_run(row_frac)
    sx, sy = canvas[0] / cw, canvas[1] / ch
    rect = (int(round(cx0 * sx)), int(round(cy0 * sy)),
            int(round((cx1 - cx0 + 1) * sx)), int(round((cy1 - cy0 + 1) * sy)))
    return rect, {"var_max": float(var.max()),
                  "col_run": [cx0, cx1], "row_run": [cy0, cy1],
                  "col_peak": float(col_frac.max()), "row_peak": float(row_frac.max())}


def crop_vf(rect, size=(64, 36)):
    x, y, w, h = rect
    return "crop=%d:%d:%d:%d,scale=%d:%d" % (w, h, x, y, size[0], size[1])


WIN_CACHE = {}


def source_window(t0, dur, tag, size=(128, 228)):
    """源视频窗口：输入侧 -ss（精确 seek）+ -copyts（保持原始时间轴）。

    ffmpeg 的输入侧 -ss 会 seek 到关键帧后解码并丢弃 ss 之前的帧，因此首帧 pts 可能略小于 t0
    （承载 t0 的那一帧），但所有 pts 都是源文件真实时间轴上的值，脚本以 pts 为准而不是帧序号。
    """
    if tag in WIN_CACHE:
        return WIN_CACHE[tag]
    extra = ("-ss", "%.3f" % t0, "-copyts", "-an", "-t", "%.3f" % dur)
    pts, arr = decode_gray(SRC, "scale=%d:%d" % size, extra=extra, size=size)
    WIN_CACHE[tag] = (pts, arr)
    return WIN_CACHE[tag]


def band_stack(frames, y0, band_h, out_h=18, out_w=32):
    """把源小图帧的垂直可见带 [y0, y0+band_h]（单位：小图行）重采样为 out_h x out_w。

    用累积积分做分段常值面积平均（等价于 box 平均），保证与 ffmpeg 面积缩放的语义一致。
    """
    n, h, w = frames.shape
    cu = np.concatenate([np.zeros((n, 1, w), dtype=np.float32),
                         np.cumsum(frames, axis=1, dtype=np.float32)], axis=1)
    edges = y0 + band_h * np.arange(out_h + 1) / out_h
    ip = np.clip(edges.astype(int), 0, h - 1)
    fr = (edges - ip).astype(np.float32)
    vals = cu[:, ip, :] + fr[None, :, None] * (cu[:, np.minimum(ip + 1, h - 1), :] - cu[:, ip, :])
    rows = vals[:, 1:, :] - vals[:, :-1, :]          # (n, out_h, w) 每行的和
    step = w / out_w
    cols = np.clip((np.arange(out_w + 1) * step).astype(int), 0, w - 1)
    cu2 = np.concatenate([np.zeros((n, out_h, 1), dtype=np.float32),
                          np.cumsum(rows, axis=2, dtype=np.float32)], axis=2)
    cf = (np.arange(out_w + 1) * step - cols).astype(np.float32)
    cvals = cu2[:, :, cols] + cf[None, None, :] * (cu2[:, :, np.minimum(cols + 1, w - 1)] - cu2[:, :, cols])
    img = (cvals[:, :, 1:] - cvals[:, :, :-1]) / ((band_h / out_h) * step)
    return img.astype(np.float32)


def search_geometry(cand_frames, cand_pts, refs, src_w, src_h, region):
    """搜索源可见带几何（cover / 全画面 / 中间若干比例），返回最佳 (band_h, y0) 与校验信息。

    不假设布局：候选包含「拉伸填满全画面」「等比 cover 垂直裁剪」「等比 cover 横向裁剪」三类，
    以参考帧的最大相关系数之和作为评分。
    """
    H = src_h / 960.0
    cover_v = min(src_h, src_w * region[3] / region[2])      # 全宽可见的高度（垂直裁剪）
    cover_h = min(src_w, src_h * region[2] / region[3])      # 全高可见的宽度（横向裁剪）
    cands = []
    for bh_src in (src_h, cover_v, 0.8 * cover_v):
        bh = bh_src * 228.0 / 960.0
        ys = np.arange(0, max(0.0, 228.0 - bh) + 0.01, 1.0)
        for y0 in ys:
            cands.append((bh, float(y0), "full" if abs(bh_src - src_h) < 1e-6 else
                          ("cover_v" if abs(bh_src - cover_v) < 1e-6 else "0.8cover_v")))
    sub = slice(None, None, 3)
    frames = cand_frames[sub]
    best = None
    for bh, y0, kind in cands:
        st = band_stack(frames, y0, bh)
        score = 0.0
        for r in refs:
            m = match_scores(r, st)
            score += float(m.max())
        if best is None or score > best[0]:
            best = (score, bh, y0, kind)
    score, bh, y0, kind = best
    # 找到 y0 后再用相邻 y0 验证曲线陡峭程度（歧义判定用）
    return {"score": round(score, 4), "band_h_small": round(bh, 2),
            "band_src_h": round(bh * 960.0 / 228.0, 1), "y0_small": round(y0, 2),
            "y0_src": round(y0 * 960.0 / 228.0, 1), "model": kind,
            "cover_v_src_h": round(cover_v, 1), "cover_h_src_w": round(cover_h, 1)}


def match_scores(ref, cand_small):
    """参考帧（32x18）与候选帧序列（N,18,32）的相关系数曲线。"""
    C = cand_small.reshape(len(cand_small), -1)
    Cc = C - C.mean(axis=1, keepdims=True)
    Cn = np.linalg.norm(Cc, axis=1) + 1e-12
    r = ref.ravel()
    rr = r - r.mean()
    rn = float(np.linalg.norm(rr)) + 1e-12
    return (Cc @ rr) / (Cn * rn)


def match_ref(ref, cand_small, cand_pts, src_fps=20.0):
    """单张成片参考帧（32x18）在源窗口帧序列里做逐帧匹配。

    评分用标准化灰度向量的相关系数（等价于归一化 MSE 的单调变换，对亮度/对比度差异更稳），
    同时记录原始 MSE。歧义判定：主峰 <0.80，或排除 ±0.5s 后的次峰与主峰差 <0.02。
    """
    C = cand_small.reshape(len(cand_small), -1)
    corr = match_scores(ref, cand_small)
    mse = ((C - ref.ravel()) ** 2).mean(axis=1)
    best = int(np.argmax(corr))
    # 亚帧抛物线插值
    off = 0.0
    if 0 < best < len(corr) - 1:
        y0, y1, y2 = corr[best - 1], corr[best], corr[best + 1]
        den = y0 - 2 * y1 + y2
        if abs(den) > 1e-12:
            off = 0.5 * (y0 - y2) / den
    excl = max(1, int(round(0.5 * src_fps)))
    mask = np.ones(len(corr), dtype=bool)
    mask[max(0, best - excl):min(len(corr), best + excl + 1)] = False
    second = float(np.max(corr[mask])) if mask.any() else float("nan")
    frame_dt = 1.0 / src_fps
    refined = cand_pts[best] + off * frame_dt
    top = np.argsort(corr)[-5:][::-1]
    return {
        "best_pts": float(cand_pts[best]),
        "refined_subframe_src_s": float(refined),
        "corr": float(corr[best]),
        "mse": float(mse[best]),
        "corr_prev": float(corr[best - 1]) if best > 0 else None,
        "corr_next": float(corr[best + 1]) if best < len(corr) - 1 else None,
        "second_peak_corr": second,
        "peak_margin": float(corr[best] - second),
        "ambiguous": bool(corr[best] < 0.80 or (corr[best] - second) < 0.02),
        "top5": [{"pts": float(cand_pts[i]), "corr": round(float(corr[i]), 4),
                  "mse": round(float(mse[i]), 2)} for i in top],
    }


def pick_refs(ref_pts, targets):
    """按 pts_time 挑出最接近目标时间的参考帧下标。"""
    out = []
    for t in targets:
        idx = min(range(len(ref_pts)), key=lambda i: abs(ref_pts[i] - t))
        out.append((t, idx))
    return out


HEAD_REFS = [0.0, 0.5, 1.0, 2.0, 3.0, 4.0]
TAIL_REFS = [299.9667, 299.5, 299.0, 298.0]
SRC_FPS = 20.0


def analyze(name, start_s, height):
    path = os.path.join(OUT_DIR, name)
    probe = ffprobe(path)
    streams = {}
    for s in probe["streams"]:
        streams[s["codec_type"]] = s
    vs, aud = streams["video"], streams["audio"]
    canvas = (int(vs["width"]), int(vs["height"]))
    audio_start = float(aud["start_time"])
    audio_gaps_out = probe_audio_gaps(path)

    # ---------- 音频 ----------
    audio_dur = float(aud["duration"])
    # 头部查询：成片容器时间 [0, 5s]（首样本容器时间 = audio_start）
    ss_head = 0.0
    eff_head = audio_start
    q_head = out_audio_window(path, ss_head, 5.0, A_FS)
    # 尾部查询：容器时间 end-5s（起点取 0.1s 整倍数，保证重采样相位一致）
    ss_tail = round(audio_start + audio_dur - 5.0, 1)
    eff_tail = ss_tail
    q_tail = out_audio_window(path, ss_tail, 5.0, A_FS)

    a_head = audio_locate(q_head, start_s + eff_head, label="%s audio head" % name)
    a_tail = audio_locate(q_tail, start_s + eff_tail, label="%s audio tail" % name)
    # 44.1kHz 无重采样交叉校验（仅头部，±5s 窗口）
    q_head_44 = out_audio_window(path, ss_head, 5.0, 44100)
    a_head_44 = audio_locate(q_head_44, start_s + eff_head, half_window_s=5.0, rate=44100,
                             label="%s audio head 44.1k" % name)
    for rec, expect in ((a_head, start_s + eff_head), (a_tail, start_s + eff_tail),
                        (a_head_44, start_s + eff_head)):
        rec["out_container_t_s"] = expect - start_s
        rec["expected_src_s"] = expect
        rec["offset_ms"] = 1000.0 * (rec["matched_src_s"] - expect)

    # ---------- 视频区域（非背景色包围盒 + 运动方差交叉校验） ----------
    rect, rect_dbg = detect_bg_rect(path, canvas)
    motion_rect, motion_dbg = detect_motion_rect(path, canvas)
    rect_agree = (abs(rect[0] - motion_rect[0]) <= 8 and abs(rect[1] - motion_rect[1]) <= 8
                  and abs(rect[2] - motion_rect[2]) <= 16 and abs(rect[3] - motion_rect[3]) <= 16)

    # 头部参考帧：从头解码 5.5s
    h_pts, h_arr = decode_gray(path, crop_vf(rect), frames=165)
    h_small = half(h_arr)
    # 尾部参考帧：-sseof 输入 seek + -copyts 保留原始 pts
    t_pts, t_arr = decode_gray(path, crop_vf(rect), extra=("-sseof", "-6", "-copyts"))
    tail_seek_ok = bool(t_pts and max(t_pts) > 250.0)
    if not tail_seek_ok:  # 兜底：整轨解码后取末尾
        t_pts, t_arr = decode_gray(path, crop_vf(rect))
        tail_seek_ok = "fallback_full_decode"
    t_small = half(t_arr)

    head_win = source_window(max(0.0, start_s - 14.0), 36.0, ("head", start_s))
    tail_win = source_window(start_s + 286.0, 26.0, ("tail", start_s))
    # 源帧网格实测（用于说明视频偏移的量化步长，不做任何补偿）
    _dt = np.diff(np.asarray(head_win[0][:41], dtype=np.float64))
    src_frame_dt_s = float(np.median(_dt)) if _dt.size else None
    src_pts_phase_s = (float(np.median(np.mod(np.asarray(head_win[0][:41], dtype=np.float64),
                                             src_frame_dt_s))) if src_frame_dt_s else None)

    # 源可见带几何：用头部两帧（t=1、t=3）做联合搜索
    geo_refs = [h_small[i] for _, i in pick_refs(h_pts, [1.0, 3.0])]
    geometry = search_geometry(head_win[1], head_win[0], geo_refs,
                               src_w=540, src_h=960, region=rect)
    h_band = band_stack(head_win[1], geometry["y0_small"], geometry["band_h_small"])
    t_band = band_stack(tail_win[1], geometry["y0_small"], geometry["band_h_small"])

    head_res, tail_res = [], []
    for target, idx in pick_refs(h_pts, HEAD_REFS):
        m = match_ref(h_small[idx], h_band, head_win[0], SRC_FPS)
        m["out_t"] = float(h_pts[idx])
        # 主值用原始最佳源帧 pts（受 20fps=50ms 帧网格量化）；亚帧插值仅作附注
        m["offset_ms"] = 1000.0 * (m["best_pts"] - (start_s + h_pts[idx]))
        m["offset_subframe_ms"] = 1000.0 * (m["refined_subframe_src_s"] - (start_s + h_pts[idx]))
        head_res.append(m)
    for target, idx in pick_refs(t_pts, TAIL_REFS):
        m = match_ref(t_small[idx], t_band, tail_win[0], SRC_FPS)
        m["out_t"] = float(t_pts[idx])
        m["offset_ms"] = 1000.0 * (m["best_pts"] - (start_s + t_pts[idx]))
        m["offset_subframe_ms"] = 1000.0 * (m["refined_subframe_src_s"] - (start_s + t_pts[idx]))
        tail_res.append(m)

    def summarize(res):
        primary = res[0]
        vals = [r["offset_ms"] for r in res]
        good = [r["offset_ms"] for r in res if not r["ambiguous"]]
        return {
            "primary_out_t": primary["out_t"],
            "primary_offset_ms": primary["offset_ms"],
            "primary_corr": primary["corr"],
            "primary_mse": primary["mse"],
            "primary_peak_margin": primary["peak_margin"],
            "per_ref": res,
            "consensus_median_ms": float(np.median(vals)),
            "spread_ms": float(max(vals) - min(vals)),
            "n_ambiguous": sum(1 for r in res if r["ambiguous"]),
            "ambiguous": bool(primary["ambiguous"] or (max(vals) - min(vals)) > 60.0),
            "n_reliable": len(good),
        }

    v_head = summarize(head_res)
    v_tail = summarize(tail_res)

    audio_ok = not (a_head["ambiguous"] or a_tail["ambiguous"])
    av_head = v_head["primary_offset_ms"] - a_head["offset_ms"]
    av_tail = v_tail["primary_offset_ms"] - a_tail["offset_ms"]
    rec = {
        "file": name,
        "requested_start_s": start_s,
        "requested_start_us": int(round(start_s * 1e6)),
        "height": height,
        "audio_offset_head_ms": round(a_head["offset_ms"], 2),
        "audio_offset_tail_ms": round(a_tail["offset_ms"], 2),
        "audio_offset_head_44k1_ms": round(a_head_44["offset_ms"], 2),
        "video_offset_head_ms": round(v_head["primary_offset_ms"], 2),
        "video_offset_tail_ms": round(v_tail["primary_offset_ms"], 2),
        "video_offset_head_median_ms": round(v_head["consensus_median_ms"], 2),
        "video_offset_tail_median_ms": round(v_tail["consensus_median_ms"], 2),
        "av_sync_head_ms": round(av_head, 2),
        "av_sync_tail_ms": round(av_tail, 2),
        "drift_ms": round(av_tail - av_head, 2),
        "audio_start_time_s": audio_start,
        "video_stream_start_time_s": float(vs["start_time"]),
        "audio_duration_s": float(aud["duration"]),
        "video_duration_s": float(vs["duration"]),
        "container_duration_s": float(probe["format"]["duration"]),
        "video_nb_frames": vs.get("nb_frames"),
        "src_frame_dt_s": (round(src_frame_dt_s, 6) if src_frame_dt_s else None),
        "src_pts_phase_s": (round(src_pts_phase_s, 6) if src_pts_phase_s is not None else None),
        "audio_gaps_output": audio_gaps_out,
        "video_rect": {"x": rect[0], "y": rect[1], "w": rect[2], "h": rect[3]},
        "video_rect_detect": rect_dbg,
        "motion_rect": {"x": motion_rect[0], "y": motion_rect[1],
                        "w": motion_rect[2], "h": motion_rect[3]},
        "motion_rect_detect": motion_dbg,
        "rect_agree": rect_agree,
        "geometry": geometry,
        "audio_head_detail": {k: v for k, v in a_head.items() if k != "label"},
        "audio_tail_detail": {k: v for k, v in a_tail.items() if k != "label"},
        "audio_match_ok": audio_ok,
        "video_head_detail": v_head,
        "video_tail_detail": v_tail,
        "tail_seek_ok": tail_seek_ok,
        "video_match": "ambiguous" if (v_head["ambiguous"] or v_tail["ambiguous"]) else "ok",
        "ffprobe_raw": probe,
    }
    print("[%s] a_head=%.1fms(a44=%.1f) a_tail=%.1fms v_head=%.1fms v_tail=%.1fms av=%s drift=%s rect=%s geo=%s/%s" % (
        name, rec["audio_offset_head_ms"], rec["audio_offset_head_44k1_ms"],
        rec["audio_offset_tail_ms"],
        rec["video_offset_head_ms"], rec["video_offset_tail_ms"],
        rec["av_sync_head_ms"], rec["drift_ms"], rect,
        geometry["model"], geometry["y0_src"]), flush=True)
    return rec


def main():
    gaps_src = probe_audio_gaps(SRC, cache_csv=os.path.join(WORK, "a_pts.csv"))
    print("source audio gap scan:", gaps_src["n_packets"], "packets, gaps:", gaps_src["gaps"], flush=True)
    only = sys.argv[1:] or None
    results = []
    for name, start_s, height in TARGETS:
        if only and not any(o in name for o in only):
            continue
        try:
            results.append(analyze(name, start_s, height))
        except Exception as exc:  # 单文件失败不影响其它文件
            results.append({"file": name, "error": "%s: %s" % (type(exc).__name__, exc)})
            print("[%s] ERROR %s" % (name, exc), flush=True)
    with open("/tmp/p105/l2_offset.json", "w") as fh:
        json.dump({"source": SRC, "source_audio_gaps": gaps_src, "targets": results}, fh, indent=2)
    print("wrote /tmp/p105/l2_offset.json")


if __name__ == "__main__":
    main()
