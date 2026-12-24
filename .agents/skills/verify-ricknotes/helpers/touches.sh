#!/usr/bin/env bash
# Put several touches on the emulator's screen at once and move each in a straight line: pinch,
# two-finger scroll, taps with two or three fingers, or a pen beside a resting palm.
# `adb shell input` sends one touch at a time, so this writes to the touchscreen itself (as root).
# Usage: bash helpers/touches.sh MS [KIND:]X,Y[-TO_X,TO_Y] ...
#   MS       how long the touches stay down (about; each step takes at least 12 ms)
#   KIND     finger (default), palm (a wide contact) or pen
#   X,Y      where it lands, in screen pixels as in dump-ui.sh, whichever way the screen is turned
# They land in the order given, one step apart, and lift together.
set -euo pipefail

if (($# < 2 || $# > 6)); then
  printf 'usage: bash helpers/touches.sh MS [finger:|palm:|pen:]X,Y[-TO_X,TO_Y] ... (1 to 5 touches)\n' >&2
  exit 1
fi

helpers="$(CDPATH='' cd -- "$(dirname -- "$(readlink -f -- "${BASH_SOURCE[0]}")")" && pwd -P)"
# shellcheck source=/dev/null
source "$helpers/emulator-serial.sh"
# shellcheck source=/dev/null
source "$helpers/emulator-lock.sh"
require_emulator_lock

adb_bin="$(resolve_adb_bin)"
serial="$(require_single_emulator "$adb_bin")"

if [[ $("$adb_bin" -s "$serial" shell id -u | tr -d '\r') != 0 ]]; then
  "$adb_bin" -s "$serial" root >/dev/null
  sleep 1
  "$adb_bin" -s "$serial" wait-for-device
fi

# The panel, its size and how the picture on it is turned (0 to 3 quarter turns).
device="$("$adb_bin" -s "$serial" shell getevent -p 2>/dev/null | tr -d '\r' |
  awk '/^add device/ {path = $NF} /name:.*"virtio_input_multi_touch_1"/ {print path; exit}')"
size="$("$adb_bin" -s "$serial" shell wm size | tr -d '\r' | sed -n 's/^Physical size: //p')"
turn="$("$adb_bin" -s "$serial" shell dumpsys window displays | tr -d '\r' |
  sed -n 's/.*mCurrentRotation=ROTATION_\([0-9]*\).*/\1/p' | head -n 1)"
if [[ -z $device || ! $size =~ ^[0-9]+x[0-9]+$ || -z $turn ]]; then
  printf 'error: touchscreen not found (device "%s", size "%s", rotation "%s")\n' "$device" "$size" "$turn" >&2
  exit 1
fi

script="$(python3 - "$device" "$size" "$turn" "$@" <<'PY'
import re
import struct
import sys

device, size, turn, ms, *specs = sys.argv[1:]
width, height = map(int, size.split("x"))
PANEL_MAX = 32767
KINDS = {"finger": (0, 60), "palm": (0, 4000), "pen": (1, 5)}  # tool type, contact width
SPEC = re.compile(r"(?:(finger|palm|pen):)?(\d+),(\d+)(?:-(\d+),(\d+))?")


def panel(x: float, y: float) -> tuple[int, int]:
    x, y = {"0": (x, y), "90": (width - y, x), "180": (width - x, height - y), "270": (y, height - x)}[turn]
    if not (0 <= x <= width and 0 <= y <= height):
        sys.exit("error: a touch is off the screen")
    return int(x * PANEL_MAX / width), int(y * PANEL_MAX / height)


def event(kind: int, code: int, value: int) -> bytes:
    return struct.pack("<qqHHi", 0, 0, kind, code, value)


if not ms.isdigit():
    sys.exit(f"error: MS must be a number, got {ms!r}")
touches = []
for spec in specs:
    match = SPEC.fullmatch(spec)
    if not match:
        sys.exit(f"error: not a touch: {spec!r}")
    kind, x, y, to_x, to_y = match.groups()
    start = (int(x), int(y))
    touches.append((*KINDS[kind or "finger"], start, (int(to_x), int(to_y)) if to_x else start))

SYNC, BUTTON = event(0, 0, 0), 0x14A
frames = []
for slot, (tool, contact, start, _) in enumerate(touches):
    x, y = panel(*start)
    frame = event(3, 0x2F, slot) + event(3, 0x39, 100 + slot) + event(3, 0x37, tool)
    frame += event(3, 0x35, x) + event(3, 0x36, y) + event(3, 0x30, contact) + event(3, 0x3A, 400)
    frames.append(frame + (event(1, BUTTON, 1) if slot == 0 else b"") + SYNC)
steps = max(int(ms) // 16, 2)
for step in range(1, steps + 1):
    frame = b""
    for slot, (_, _, start, end) in enumerate(touches):
        x, y = panel(*(a + (b - a) * step / steps for a, b in zip(start, end)))
        frame += event(3, 0x2F, slot) + event(3, 0x35, x) + event(3, 0x36, y)
    frames.append(frame + SYNC)
lift = b"".join(event(3, 0x2F, slot) + event(3, 0x39, -1) for slot in range(len(touches)))
frames.append(lift + event(1, BUTTON, 0) + SYNC)

print(f"exec 3>{device}")
for frame in frames:
    print("echo -ne '" + "".join(f"\\x{byte:02x}" for byte in frame) + "' >&3\nsleep 0.012")
PY
)"
"$adb_bin" -s "$serial" shell sh <<<"$script"
printf 'Sent %d touches over %s ms on %s.\n' "$(($# - 1))" "$1" "$serial"
