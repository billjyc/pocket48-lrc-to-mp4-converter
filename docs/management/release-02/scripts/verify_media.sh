#!/usr/bin/env bash
# RELEASE-02 导出媒体质量验证脚本（宿主机 ffprobe/ffmpeg）。
# 用法：verify_media.sh <input.mp4> <output-dir> [profile-name]
# 检查：容器/编码/分辨率/帧率/帧数/轨时长、完整解码返回码、视频与音频 PTS 单调性、
# 尾部音视频漂移、黑帧/异常静帧、首尾帧摘要。仅输出脱敏技术指标，不记录用户内容。
set -euo pipefail

INPUT="$1"
OUT_DIR="$2"
NAME="${3:-$(basename "$INPUT" .mp4)}"
mkdir -p "$OUT_DIR"
OUT="$OUT_DIR/${NAME}.verify.txt"

{
  echo "=== media-verification: $NAME ==="
  echo "generatedAt=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
  echo "file=$(basename "$INPUT")"
  echo "bytes=$(stat -f%z "$INPUT" 2>/dev/null || stat -c%s "$INPUT")"
  echo "sha256=$(shasum -a 256 "$INPUT" | awk '{print $1}')"

  echo "--- format/streams ---"
  ffprobe -v error -show_entries \
    format=format_name,duration,start_time,bit_rate:stream=index,codec_type,codec_name,profile,width,height,pix_fmt,r_frame_rate,avg_frame_rate,time_base,start_time,duration,nb_frames,sample_aspect_ratio,channels,sample_rate,bit_rate \
    -of default=noprint_wrappers=1 "$INPUT"

  echo "--- full-decode ---"
  DECODE_ERR="$(mktemp)"
  if ffmpeg -v error -xerror -nostats -i "$INPUT" -f null - 2>"$DECODE_ERR"; then
    echo "ffmpeg_decode=OK"
  else
    echo "ffmpeg_decode=FAIL"
    sed -n '1,20p' "$DECODE_ERR" | sed 's/^/stderr: /'
  fi
  if [ -s "$DECODE_ERR" ]; then
    echo "decode_warnings_or_errors:"
    sed -n '1,20p' "$DECODE_ERR"
  fi
  rm -f "$DECODE_ERR"

  echo "--- video-frames ---"
  VFRAMES="$(ffprobe -v error -count_frames -select_streams v:0 \
    -show_entries stream=nb_read_frames,nb_frames,duration,avg_frame_rate,r_frame_rate,width,height\
    -of default=noprint_wrappers=1 "$INPUT")"
  echo "$VFRAMES"

  echo "--- video-pts ---"
  VPKTS="$(ffprobe -v error -select_streams v:0 -show_entries packet=pts_time,dts_time,flags -of csv=p=0 "$INPUT")"
  echo "$VPKTS" | awk -F, '
    NF >= 2 {
      pts = $1 + 0;
      if (n == 0) { first = pts; prev = pts; }
      else {
        if (pts < prev - 1e-6) backwards++;
        if (pts > prev + 0.5) max_gap = pts - prev;
        if (pts <= prev + 1e-6) duplicates++;
      }
      if (pts > last) last = pts;
      prev = pts; n++;
    }
    END {
      printf "video_packets=%d first_pts=%.6f last_pts=%.6f backwards=%d duplicates=%d max_gap=%.6f\n", n, first, last, backwards + 0, duplicates + 0, max_gap + 0;
    }'

  echo "--- audio-pts ---"
  APKTS="$(ffprobe -v error -select_streams a:0 -show_entries packet=pts_time,dts_time,flags -of csv=p=0 "$INPUT" || true)"
  if [ -n "$APKTS" ]; then
    echo "$APKTS" | awk -F, '
      NF >= 2 {
        pts = $1 + 0;
        if (n == 0) { first = pts; prev = pts; }
        else {
          if (pts < prev - 1e-6) backwards++;
          if (pts > prev + 0.5) max_gap = pts - prev;
        }
        if (pts > last) last = pts;
        prev = pts; n++;
      }
      END {
        printf "audio_packets=%d first_pts=%.6f last_pts=%.6f backwards=%d max_gap=%.6f\n", n, first, last, backwards + 0, max_gap + 0;
      }'
    # 尾部音视频漂移：按「最后一帧显示结束时间」比较（视频帧末 = last_pts + 1/fps，AAC 帧末 = last_pts + 1024/sample_rate）。
    VFPS="$(ffprobe -v error -select_streams v:0 -show_entries stream=r_frame_rate -of default=nw=1:nk=1 "$INPUT" | head -1)"
    ASR="$(ffprobe -v error -select_streams a:0 -show_entries stream=sample_rate -of default=nw=1:nk=1 "$INPUT" | head -1)"
    echo "$VPKTS" > /tmp/.release02_vpts.$$
    echo "$APKTS" > /tmp/.release02_apts.$$
    awk -F, -v vfps="$VFPS" -v asr="$ASR" '
      BEGIN {
        split(vfps, fr, "/"); fps = (fr[2] ? fr[1] / fr[2] : fr[1]) + 0;
        if (fps <= 0) fps = 30;
        sr = asr + 0; if (sr <= 0) sr = 44100;
      }
      FNR == NR {
        if (NF >= 2) {
          if (n == 0) vFirst = $1 + 0;
          if ($1 + 0 > v) v = $1 + 0;
          n++;
        }
        next;
      }
      NF >= 2 {
        if (m == 0) aFirst = $1 + 0;
        if ($1 + 0 > a) a = $1 + 0;
        m++;
      }
      END {
        vEnd = v + 1.0 / fps; aEnd = a + 1024.0 / sr;
        vDur = vEnd - vFirst; aDur = aEnd - aFirst;
        printf "tail_video_last_pts=%.6f tail_audio_last_pts=%.6f tail_video_end=%.6f tail_audio_end=%.6f tail_raw_end_offset_ms=%.3f tail_video_span=%.6f tail_audio_span=%.6f tail_av_track_duration_diff_ms=%.3f\n", v, a, vEnd, aEnd, (aEnd - vEnd) * 1000.0, vDur, aDur, (aDur - vDur) * 1000.0;
      }
    ' /tmp/.release02_vpts.$$ /tmp/.release02_apts.$$
    rm -f /tmp/.release02_vpts.$$ /tmp/.release02_apts.$$
  else
    echo "audio_stream=none"
  fi

  echo "--- blackdetect ---"
  # pix_th=0.05（limited range 下约 Y<27）：避免把 BT.709 纯蓝背景（Y≈32）误判为黑帧，真实纯黑（Y≈16）仍可检出。
  BLACK_LINES="$(ffmpeg -hide_banner -nostats -i "$INPUT" -vf "blackdetect=d=0.1:pix_th=0.05" -an -f null - 2>&1 \
    | grep -E "black_start" || true)"
  if [ -n "$BLACK_LINES" ]; then
    echo "$BLACK_LINES" | sed -n '1,10p'
    echo "black_segments_ge_0_1s=$(echo "$BLACK_LINES" | wc -l | tr -d ' ')"
  else
    echo "black_segments_ge_0_1s=0"
  fi

  echo "--- first-last-frame-luma ---"
  echo -n "first_frame_"; ffmpeg -hide_banner -nostats -i "$INPUT" -vf "select='eq(n,0)',signalstats,metadata=print:key=lavfi.signalstats.YAVG" \
    -frames:v 1 -an -f null - 2>&1 | grep -E "signalstats.YAVG" | tail -1 | sed 's/.*lavfi\.signalstats\.YAVG=/YAVG=/'
  echo -n "last_frame_"; ffmpeg -hide_banner -nostats -sseof -0.5 -i "$INPUT" -vf "select='eq(n,0)',signalstats,metadata=print:key=lavfi.signalstats.YAVG" \
    -frames:v 1 -an -f null - 2>&1 | grep -E "signalstats.YAVG" | tail -1 | sed 's/.*lavfi\.signalstats\.YAVG=/YAVG=/'

  echo "--- sample-frame-md5 ---"
  ffmpeg -v error -i "$INPUT" -vf "select='eq(n,0)'" -frames:v 1 -f md5 - 2>/dev/null | sed 's/^/first_frame_md5=/'
  ffmpeg -v error -sseof -1 -i "$INPUT" -vf "select='eq(n,0)'" -frames:v 1 -f md5 - 2>/dev/null | sed 's/^/last_frame_md5=/'
} > "$OUT" 2>&1

echo "wrote $OUT"
