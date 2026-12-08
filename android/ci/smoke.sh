#!/usr/bin/env bash
# 에뮬레이터에서 실제로 앱을 써 보는 테스트
#  1) 설치·실행, 엔진 준비
#  2) 테스트 영상(이 컴퓨터의 임시 서버) 다운로드 → 자르기 (빠르게 / 정확하게 / MP3)
#  3) 유튜브 링크 구간 다운로드 (CI 서버는 유튜브가 막는 경우가 많아서 실패해도 전체 실패로 치지 않음)
#  4) 설정 화면, 다크 테마
# 결과: out/result.txt, 스크린샷, 로그
set -u
PKG=io.github.ggang910.ytcutter
OUT=out
mkdir -p "$OUT"
RESULT="$OUT/result.txt"
LOG="$OUT/logcat-full.txt"
: > "$RESULT"
FAILED=0

say() { echo "[$(date -u +%T)] $*" | tee -a "$RESULT"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png" 2> /dev/null || true; }
mark() { wc -l < "$LOG" | tr -d ' '; }

# wait_log <정규식> <최대 초> <이 줄 다음부터 찾음>
wait_log() {
  local pat="$1" limit="$2" from="$3" t=0
  while [ "$t" -lt "$limit" ]; do
    if tail -n +"$((from + 1))" "$LOG" | grep -qE "$pat"; then
      tail -n +"$((from + 1))" "$LOG" | grep -E "$pat" | head -n 1
      return 0
    fi
    sleep 2
    t=$((t + 2))
  done
  return 1
}

# 화면에서 test tag(=resource-id)로 찾아 가운데 좌표의 bounds를 돌려줌
find_tag() {
  local tag="$1"
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || return 1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1 || return 1
  grep -oE "resource-id=\"$tag\"[^>]*bounds=\"\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]\"" "$OUT/ui.xml" \
    | grep -oE 'bounds="[^"]+"' | head -n 1 \
    | sed -E 's/bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]"/\1 \2 \3 \4/'
}

# 찾아서 누름. 안 보이면 화면을 위로 밀어서 다시 찾음
tap_tag() {
  local tag="$1" try b x1 y1 x2 y2
  for try in 1 2 3 4 5 6; do
    b=$(find_tag "$tag")
    if [ -n "$b" ]; then
      read -r x1 y1 x2 y2 <<< "$b"
      adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
      sleep 1
      return 0
    fi
    if [ $((try % 2)) -eq 1 ]; then adb shell input swipe 540 1750 540 950 300; fi
    sleep 1
  done
  say "  (화면에서 못 찾음: $tag)"
  return 1
}

scroll_top() {
  adb shell input swipe 540 900 540 1900 150
  adb shell input swipe 540 900 540 1900 150
  sleep 1
}

say "기기: $(adb shell getprop ro.product.model | tr -d '\r') / Android $(adb shell getprop ro.build.version.release | tr -d '\r') / $(adb shell getprop ro.product.cpu.abi | tr -d '\r')"

# 테스트 영상 서버 (에뮬레이터에서는 10.0.2.2가 이 컴퓨터)
python3 -m http.server 8000 --directory ci-www > /dev/null 2>&1 &
SERVER=$!
adb logcat -c
adb logcat -v time > "$LOG" 2>&1 &
LOGCAT=$!
cleanup() { kill "$SERVER" "$LOGCAT" 2> /dev/null; }
trap cleanup EXIT

APK=$(ls apk/*.apk | head -n 1)
say "설치: $APK ($(du -h "$APK" | cut -f1))"
if ! adb install -r -g "$APK" >> "$RESULT" 2>&1; then
  say "FAIL 설치"
  exit 1
fi
adb shell dumpsys package "$PKG" | grep -iE "primaryCpuAbi|versionName" | tee -a "$RESULT"

# ── 1. 실행 + 엔진 준비 (처음 실행: 압축 풀기 + yt-dlp 업데이트)
m=$(mark)
adb shell am start -W -n "$PKG/.MainActivity" > /dev/null
sleep 4
shot 01-first-run
r=$(wait_log "engine ready|engine init failed|FATAL EXCEPTION" 360 "$m")
say "  $r"
if echo "$r" | grep -q "engine ready"; then
  say "OK 엔진 준비"
else
  say "FAIL 엔진 준비"
  FAILED=1
fi
sleep 2
shot 02-ready

# ── 2. 테스트 영상 받기 (일반 링크)
DL_OK=0
m=$(mark)
adb shell am start -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "http://10.0.2.2:8000/test.mp4" -n "$PKG/.MainActivity" > /dev/null
sleep 2
shot 03-link
tap_tag download
r=$(wait_log "download done|download failed|FATAL EXCEPTION" 240 "$m")
say "  $r"
sleep 4
shot 04-after-download
if echo "$r" | grep -q "download done"; then
  say "OK 다운로드 (테스트 영상)"
  DL_OK=1
else
  say "FAIL 다운로드 (테스트 영상)"
  FAILED=1
fi

# ── 3. 자르기 (다운로드가 끝나면 자르기 화면이 자동으로 열림)
if [ "$DL_OK" = 1 ]; then
  sleep 2
  shot 05-cut-screen
  for mode in 0 1 2; do
    scroll_top
    tap_tag "cut_mode_$mode" || true
    m=$(mark)
    tap_tag cut_save || true
    r=$(wait_log "cut done|cut failed|FATAL EXCEPTION" 300 "$m")
    say "  $r"
    sleep 2
    shot "06-cut-mode$mode"
    if echo "$r" | grep -q "cut done"; then
      say "OK 자르기 mode=$mode"
    else
      say "FAIL 자르기 mode=$mode"
      FAILED=1
    fi
  done
  scroll_top
  tap_tag play || true
  sleep 3
  shot 07-playing
  tap_tag play || true
fi

# ── 4. 유튜브 구간 받기 (720p, 0:10~0:20). 실패해도 전체 결과에는 안 넣음
m=$(mark)
adb shell am start -a android.intent.action.SEND -t text/plain \
  --es android.intent.extra.TEXT "https://www.youtube.com/watch?v=aqz-KE-bpKQ" -n "$PKG/.MainActivity" > /dev/null
sleep 10
scroll_top
shot 08-youtube-preview
tap_tag fmt_2 || true
tap_tag section || true
# 시간 칸은 누르면 전체 선택 → 지우지 않고 바로 입력하면 바뀌어야 함
if tap_tag sec_start; then
  adb shell input text "0.10"
  adb shell input keyevent KEYCODE_ENTER
  sleep 1
fi
if tap_tag sec_end; then
  adb shell input text "0.20"
  adb shell input keyevent KEYCODE_ENTER
  sleep 1
fi
sleep 1
shot 09-youtube-section
adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
s_txt=$(grep -oE 'text="[^"]*" resource-id="sec_start"' "$OUT/ui.xml" | sed -E 's/text="([^"]*)".*/\1/')
e_txt=$(grep -oE 'text="[^"]*" resource-id="sec_end"' "$OUT/ui.xml" | sed -E 's/text="([^"]*)".*/\1/')
if [ "$s_txt" = "0:10" ] && [ "$e_txt" = "0:20" ]; then
  say "OK 구간 시간 입력 ($s_txt ~ $e_txt)"
else
  say "FAIL 구간 시간 입력 (시작='$s_txt' 끝='$e_txt', 기대값 0:10 ~ 0:20)"
  FAILED=1
fi
tap_tag download || true
r=$(wait_log "download done|download failed|FATAL EXCEPTION" 300 "$m")
say "  $r"
sleep 3
shot 10-youtube-result
if echo "$r" | grep -q "download done"; then
  say "OK 유튜브 구간 다운로드"
else
  say "INFO 유튜브 구간 다운로드 실패 (CI 환경 문제일 수 있음)"
  grep -E "YTC-dl|YTC" "$LOG" | grep -iE "error|warning" | tail -n 15 | tee -a "$RESULT"
fi

# ── 5. 설정 화면, 다크 테마
tap_tag tab_settings || true
sleep 6
shot 11-settings
tap_tag theme_dark || true
sleep 2
shot 12-settings-dark
tap_tag tab_download || true
sleep 2
shot 13-download-dark
tap_tag tab_cut || true
sleep 2
shot 14-cut-dark
tap_tag tab_settings || true
tap_tag theme_light || true

# ── 저장된 파일
say "저장된 파일:"
adb shell 'ls -la "/sdcard/Download/YT Cutter/"' 2>&1 | tee -a "$RESULT"

if grep -q "FATAL EXCEPTION" "$LOG"; then
  say "FAIL 앱이 죽은 적 있음"
  grep -A 30 "FATAL EXCEPTION" "$LOG" | head -n 60 | tee -a "$RESULT"
  FAILED=1
fi

adb logcat -d -v time -s YTC:V YTC-dl:V AndroidRuntime:E > "$OUT/logcat.txt" 2>&1
tail -n 6000 "$LOG" > "$OUT/logcat-tail.txt"
cleanup
rm -f "$LOG" "$OUT/ui.xml"
say "결과: $([ "$FAILED" = 0 ] && echo PASS || echo FAIL)"
exit "$FAILED"
