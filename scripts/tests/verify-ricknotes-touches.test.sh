#!/usr/bin/env bash
# Tests verify-ricknotes' touches.sh against a stub adb: what it writes to the touchscreen, and what it refuses.
# Run: bash scripts/tests/verify-ricknotes-touches.test.sh
set -euo pipefail

repo="$(CDPATH='' cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../.." && pwd -P)"
touches="$repo/.agents/skills/verify-ricknotes/helpers/touches.sh"
work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
export HOME="$work/home" ANDROID_HOME="$work/sdk" SENT="$work/sent" ADB_LOG="$work/adb.log"
mkdir -p "$HOME" "$ANDROID_HOME/platform-tools"
failures=0

assert_eq() {
  if [[ $3 == "$2" ]]; then printf 'ok   %s\n' "$1"; return; fi
  printf "FAIL %s\n     expected '%s', got '%s'\n" "$1" "$2" "$3"
  failures=$((failures + 1))
}

cat >"$ANDROID_HOME/platform-tools/adb" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$*" >>"$ADB_LOG"
if [[ $1 == devices ]]; then printf 'List of devices attached\nemulator-5654\tdevice\n'; exit 0; fi
[[ $1 == -s && $2 == emulator-5654 ]] || exit 1
case "${*:3}" in
  "shell id -u") echo "${FAKE_UID:-0}" ;;
  "shell getevent -p")
    printf 'add device 1: /dev/input/event1\n  name:     "virtio_input_multi_touch_2"\n'
    [[ -n ${FAKE_NO_SCREEN:-} ]] || printf 'add device 2: /dev/input/event7\n  name:     "virtio_input_multi_touch_1"\n' ;;
  "shell wm size") echo "Physical size: 2560x1600" ;;
  "shell dumpsys window displays") echo "  mCurrentRotation=ROTATION_${FAKE_TURN:-0}" ;;
  "shell sh") cat >"$SENT" ;;
esac
STUB
chmod +x "$ANDROID_HOME/platform-tools/adb"

# Prints each frame's events as "code=value", without the timestamps.
frames() {
  python3 - "$SENT" <<'PY'
import re
import struct
import sys

for line in open(sys.argv[1], encoding="ascii"):
    if line.startswith("echo"):
        data = bytes(int(h, 16) for h in re.findall(r"\\x(..)", line))
        events = [struct.unpack("<qqHHi", data[i : i + 24])[2:] for i in range(0, len(data), 24)]
        print(" ".join(f"{code:x}={value}" for kind, code, value in events if kind))
PY
}

bash "$touches" 60 palm:0,0 pen:1280,800-2560,1600 >/dev/null
sent="$(frames)"
assert_eq "writes to the main touchscreen" "exec 3>/dev/input/event7" "$(head -n 1 "$SENT")"
assert_eq "the first touch lands first, as a wide finger" "2f=0 39=100 37=0 35=0 36=0 30=4000 3a=400 14a=1" "$(sed -n 1p <<<"$sent")"
assert_eq "the pen lands next, as a pen" "2f=1 39=101 37=1 35=16383 36=16383 30=5 3a=400" "$(sed -n 2p <<<"$sent")"
assert_eq "each touch ends where it was sent" "2f=0 35=0 36=0 2f=1 35=32767 36=32767" "$(tail -n 2 <<<"$sent" | head -n 1)"
assert_eq "all lift together" "2f=0 39=-1 2f=1 39=-1 14a=0" "$(tail -n 1 <<<"$sent")"

# Upright, the screen's top left corner is the panel's top right one.
FAKE_TURN=90 bash "$touches" 60 0,0 >/dev/null
assert_eq "follows a turned screen" "35=32767 36=0" "$(frames | head -n 1 | grep -o '35=[0-9]* 36=[0-9]*')"

: >"$ADB_LOG"
FAKE_UID=2000 bash "$touches" 60 5,5 >/dev/null
assert_eq "asks for root when it has none" 1 "$(grep -c -- '-s emulator-5654 root' "$ADB_LOG")"

refuses() {
  local label=$1 status=0
  shift
  rm -f "$SENT"
  "$@" >/dev/null 2>&1 || status=$?
  assert_eq "refuses $label" "1 nothing sent" "$status $([[ -s $SENT ]] && echo sent || echo nothing sent)"
}
refuses "no touch" bash "$touches" 60
refuses "six touches" bash "$touches" 60 1,1 2,2 3,3 4,4 5,5 6,6
refuses "a time that is no number" bash "$touches" fast 1,1
refuses "a malformed touch" bash "$touches" 60 1,1-2
refuses "a touch off the screen" bash "$touches" 60 1,1-2561,1
refuses "a tablet without that touchscreen" env FAKE_NO_SCREEN=1 bash "$touches" 60 1,1

if ((failures > 0)); then printf '%d check(s) failed\n' "$failures"; exit 1; fi
printf 'all checks passed\n'
