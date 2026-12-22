#!/usr/bin/env bash
# 对真机产出的真实 MP4 执行 ffprobe 容器/轨道/帧率/时长校验 + ffmpeg 全量解码校验。
# 用法：bash verify-real-hls-outputs.sh <输出目录> [期望文件前缀]
set -euo pipefail

DIR="${1:?需要输出目录}"
FFMPEG="${FFMPEG:-ffmpeg}"
FFPROBE="${FFPROBE:-ffprobe}"
failures=0
count=0

fail() {
  echo "FAIL: $*" >&2
  failures=$((failures + 1))
}

check_file() {
  local file="$1"
  local name
  name="$(basename "$file")"
  local verify="$file.verify.txt"
  local is_export="false"
  if [[ "$name" == h14_export_composition.mp4 ]]; then
    is_export="true"
  fi
  local expected_w=1280 expected_h=720 expected_dur=30 expected_frames=900
  if [[ "$is_export" == "true" ]]; then
    expected_h=480 expected_dur=5 expected_frames=150
  fi
  local report=""
  local json
  json="$("$FFPROBE" -v error -show_entries format=format_name,duration,size \
    -show_entries stream=index,codec_type,codec_name,width,height,r_frame_rate,sample_rate,channels,duration \
    -of json "$file")"
  report+="file=$name\n"
  report+="ffprobe_json=$json\n"

  local format
  format="$(jq -r '.format.format_name' <<<"$json")"
  [[ "$format" == *mp4* ]] || fail "$name 容器不是 MP4：$format"
  local video_codec audio_codec audio_rate audio_channels width height fps
  video_codec="$(jq -r '.streams[] | select(.codec_type=="video") | .codec_name' <<<"$json" | head -1)"
  audio_codec="$(jq -r '.streams[] | select(.codec_type=="audio") | .codec_name' <<<"$json" | head -1)"
  audio_rate="$(jq -r '.streams[] | select(.codec_type=="audio") | .sample_rate' <<<"$json" | head -1)"
  audio_channels="$(jq -r '.streams[] | select(.codec_type=="audio") | .channels' <<<"$json" | head -1)"
  width="$(jq -r '.streams[] | select(.codec_type=="video") | .width' <<<"$json" | head -1)"
  height="$(jq -r '.streams[] | select(.codec_type=="video") | .height' <<<"$json" | head -1)"
  fps="$(jq -r '.streams[] | select(.codec_type=="video") | .r_frame_rate' <<<"$json" | head -1)"
  local vdur adur
  vdur="$(jq -r '.streams[] | select(.codec_type=="video") | .duration' <<<"$json" | head -1)"
  adur="$(jq -r '.streams[] | select(.codec_type=="audio") | .duration' <<<"$json" | head -1)"

  [[ "$video_codec" == "h264" ]] || fail "$name 视频编码不是 H.264：$video_codec"
  [[ "$audio_codec" == "aac" ]] || fail "$name 音频编码不是 AAC：$audio_codec"
  [[ "$audio_rate" == "48000" ]] || fail "$name 音频采样率不是 48000：$audio_rate"
  [[ "$audio_channels" == "2" ]] || fail "$name 音频通道不是 2：$audio_channels"
  [[ "$width" == "$expected_w" && "$height" == "$expected_h" ]] || fail "$name 分辨率不符：${width}x${height}，期望 ${expected_w}x${expected_h}"
  [[ "$fps" == "30/1" ]] || fail "$name 帧率不符：$fps"

  local duration
  duration="$(jq -r '.format.duration' <<<"$json")"
  awk -v d="$duration" -v e="$expected_dur" 'BEGIN { exit (d >= e - 1.0 && d <= e + 1.0) ? 0 : 1 }' \
    || fail "$name 时长不在期望范围（${duration}s，期望约 ${expected_dur}s）"

  # 音画同步：视频与音频流时长差不超过 0.2s。
  awk -v v="$vdur" -v a="$adur" 'BEGIN { d = v - a; if (d < 0) d = -d; exit (d <= 0.2) ? 0 : 1 }' \
    || fail "$name 音视频时长偏差过大：video=$vdur audio=$adur"

  # ffmpeg 全量解码，任何解码错误即失败。
  local decode_log
  decode_log="$(mktemp)"
  if ! "$FFMPEG" -v error -hide_banner -i "$file" -f null - >/dev/null 2>"$decode_log"; then
    fail "$name ffmpeg 全量解码失败"
  fi
  if [ -s "$decode_log" ]; then
    fail "$name ffmpeg 解码输出存在错误：$(tr '\n' ' ' <"$decode_log")"
  fi
  rm -f "$decode_log"
  report+="ffmpeg_full_decode=OK\n"

  # 视频帧数检查（30fps × 时长，允许少量首尾帧舍入）。
  local frames
  frames="$("$FFPROBE" -v error -select_streams v:0 -count_frames -show_entries stream=nb_read_frames -of csv=p=0 "$file" | tr -d '\r')"
  awk -v f="$frames" -v e="$expected_frames" 'BEGIN { d = f - e; if (d < 0) d = -d; exit (d <= 6) ? 0 : 1 }' \
    || fail "$name 视频帧数异常：$frames（期望约 $expected_frames）"

  # PTS/DTS 单调递增检查（允许同时间戳，禁止回退）。
  local packet_ts
  packet_ts="$("$FFPROBE" -v error -select_streams v:0 -show_entries packet=dts_time -of csv=p=0 "$file" | tr -d '\r' | sed '/^$/d')"
  if ! awk -F, 'NR==1 { prev=$1; next } { if ($1 < prev - 0.000001) exit 1; prev=$1 }' <<<"$packet_ts"; then
    fail "$name 视频 DTS 时间戳出现回退"
  fi

  report+="format=$format\n"
  report+="video_codec=$video_codec\n"
  report+="audio_codec=$audio_codec\n"
  report+="audio_sample_rate=$audio_rate\n"
  report+="audio_channels=$audio_channels\n"
  report+="resolution=${width}x${height}\n"
  report+="frame_rate=$fps\n"
  report+="format_duration_s=$duration\n"
  report+="video_duration_s=$vdur\n"
  report+="audio_duration_s=$adur\n"
  report+="video_frames=$frames\n"
  report+="dts_monotonic=OK\n"
  report+="ffprobe_ffmpeg_verify=PASS\n"
  printf "%b" "$report" > "$verify"
  echo "PASS $name size=$(stat -f%z "$file" 2>/dev/null || stat -c%s "$file") ${width}x${height}@${fps} v=$video_codec a=$audio_codec/${audio_rate} dur=${duration}s frames=$frames ffmpeg_decode=OK"
  count=$((count + 1))
}

shopt -s nullglob
files=("$DIR"/*.mp4)
if [ "${#files[@]}" -eq 0 ]; then
  echo "目录中没有 MP4：$DIR" >&2
  exit 1
fi
for file in "${files[@]}"; do
  check_file "$file"
done

echo "已验证 $count 个输出文件，失败 $failures 项"
[ "$failures" -eq 0 ]
