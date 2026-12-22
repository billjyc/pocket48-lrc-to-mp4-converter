#!/usr/bin/env bash
# 生成 D3-04 Review Fix 01 真实可解码 HLS 测试素材（无版权、无隐私）。
# 产物默认写入 /tmp/pocket48-d3-04-real-hls，不随仓库提交大体积媒体。
# 用法：
#   bash generate-real-hls-fixtures.sh [输出目录]
#   PUSH_DEVICE=1 PACKAGE=com.pockt48.lrc_to_cc_video.debug bash generate-real-hls-fixtures.sh
set -euo pipefail

OUT_DIR="${1:-/tmp/pocket48-d3-04-real-hls}"
FFMPEG="${FFMPEG:-ffmpeg}"
FFPROBE="${FFPROBE:-ffprobe}"

mkdir -p "$OUT_DIR"

ffmpeg_ok() {
  command -v "$FFMPEG" >/dev/null 2>&1 || { echo "缺少 ffmpeg" >&2; exit 1; }
  "$FFMPEG" -hide_banner -encoders 2>/dev/null | grep -q "libx264" || {
    echo "当前 ffmpeg 不含 libx264 编码器" >&2; exit 1;
  }
}

generate_hls() {
  local name="$1" width="$2" height="$3" fps="$4" duration="$5" hls_time="$6"
  local pattern="$7" audio_freq="$8" extra_vf="${9:-}"
  local dir="$OUT_DIR/$name"
  rm -rf "$dir"
  mkdir -p "$dir"
  local vf="hue=${extra_vf:-h=0}"
  echo "== 生成 ${name}：${width}x${height}@${fps} ${duration}s hls_time=${hls_time}s"
  "$FFMPEG" -hide_banner -y \
    -f lavfi -i "testsrc2=size=${width}x${height}:rate=${fps}:duration=${duration}" \
    -f lavfi -i "sine=frequency=${audio_freq}:sample_rate=48000:duration=${duration}" \
    -vf "$vf" \
    -c:v libx264 -preset veryfast -profile:v main -pix_fmt yuv420p \
    -g "$((fps * 2))" -keyint_min "$((fps * 2))" -sc_threshold 0 -b:v "$((width * height / 640))k" \
    -c:a aac -b:a 128k -ar 48000 -ac 2 \
    -f hls -hls_time "$hls_time" -hls_list_size 0 -hls_playlist_type vod \
    -hls_flags independent_segments \
    -hls_segment_filename "$dir/seg_%03d.ts" "$dir/index.m3u8" >/dev/null 2>&1
  local segments
  segments="$(find "$dir" -maxdepth 1 -name 'seg_*.ts' | wc -l | tr -d ' ')"
  local total_bytes
  total_bytes="$(find "$dir" -maxdepth 1 -name 'seg_*.ts' -exec stat -f%z {} \; 2>/dev/null | awk '{s+=$1} END {print s+0}')"
  if [ "${total_bytes:-0}" = "0" ]; then
    total_bytes="$(find "$dir" -maxdepth 1 -name 'seg_*.ts' -printf '%s\n' 2>/dev/null | awk '{s+=$1} END {print s+0}')"
  fi
  # 用 ffprobe 读取首分片真实参数回填，避免脚本硬编码与产物不一致。
  local probe_width probe_height probe_fps probe_duration probe_vcodec probe_acodec probe_sample_rate
  probe_width="$("$FFPROBE" -v error -select_streams v:0 -show_entries stream=width -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_height="$("$FFPROBE" -v error -select_streams v:0 -show_entries stream=height -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_fps="$("$FFPROBE" -v error -select_streams v:0 -show_entries stream=r_frame_rate -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_vcodec="$("$FFPROBE" -v error -select_streams v:0 -show_entries stream=codec_name -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_acodec="$("$FFPROBE" -v error -select_streams a:0 -show_entries stream=codec_name -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_sample_rate="$("$FFPROBE" -v error -select_streams a:0 -show_entries stream=sample_rate -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  probe_duration="$("$FFPROBE" -v error -show_entries format=duration -of csv=p=0 "$dir/seg_000.ts" | head -1 | tr -d '\r')"
  cat > "$dir/info.properties" <<EOF
name=$name
source=ffmpeg-lavfi-testsrc2-sine
width=$width
height=$height
fps=$fps
duration_seconds=$duration
hls_time_seconds=$hls_time
segments=$segments
total_segment_bytes=$total_bytes
video_codec=$probe_vcodec
audio_codec=$probe_acodec
audio_sample_rate=$probe_sample_rate
first_segment_probe_width=$probe_width
first_segment_probe_height=$probe_height
first_segment_probe_frame_rate=$probe_fps
first_segment_probe_duration=$probe_duration
audio_frequency=$audio_freq
EOF
  echo "   segments=$segments bytes=$total_bytes probe=${probe_width}x${probe_height}@${probe_fps} v=$probe_vcodec a=$probe_acodec/${probe_sample_rate}"
}

ffmpeg_ok

# 1) 30 秒 720p30 H.264 + AAC，3 秒分片（10 段）。
generate_hls "a_720p30_30s" 1280 720 30 30 3 "h=0" 440 ""
# 2) 60 秒 1080p30 H.264 + AAC，4 秒分片（15 段）。
generate_hls "b_1080p30_60s" 1920 1080 30 60 4 "h=0" 440 ""
# 3) 与 A 同时长、同分片数、同索引但画面色调与音调不同的第二组内容（用于 H09 契约边界）。
generate_hls "c_720p30_30s_variant" 1280 720 30 30 3 "h=120" 880 ""

cat > "$OUT_DIR/fixtures.properties" <<EOF
generated_by=generate-real-hls-fixtures.sh
ffmpeg_version=$("$FFMPEG" -version | head -1)
sets=a_720p30_30s,b_1080p30_60s,c_720p30_30s_variant
EOF

echo "真实 HLS 夹具已生成：$OUT_DIR"
ls -1 "$OUT_DIR"

if [ "${PUSH_DEVICE:-0}" = "1" ]; then
  PACKAGE="${PACKAGE:-com.pockt48.lrc_to_cc_video.debug}"
  DEVICE_DIR="/sdcard/Android/data/${PACKAGE}/files/d304-real-hls"
  adb shell "rm -rf '$DEVICE_DIR' && mkdir -p '$DEVICE_DIR'"
  adb push "$OUT_DIR/." "$DEVICE_DIR/" >/dev/null
  echo "已推送到设备：$DEVICE_DIR"
fi
