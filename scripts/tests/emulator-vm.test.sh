#!/usr/bin/env bash
# Run the public helpers against a disposable SDK, home, tunnel and Gradle wrapper.
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" PATH="$work/bin:$PATH" TMPDIR="$work" LOG="$work/log"
export ANDROID_HOME="$work/sdk" RICKNOTES_BOOT_TIMEOUT=3 RICKNOTES_POST_BOOT_WAIT=0 RICKNOTES_POLL_INTERVAL=1
export AFTER_MERGE_STATE="$work/state"
config="$HOME/.config/ai-projects/emulator-vm.env"
helpers="$root/.agents/skills/verify-ricknotes/helpers"
mkdir -p "${config%/*}" "$work/bin" "$ANDROID_HOME"/{platforms,emulator} "$AFTER_MERGE_STATE"

cat >"$work/bin/gcloud" <<'STUB'
#!/usr/bin/env bash
echo "gcloud $*" >>"$LOG"
if [[ $* == *boot-emu.sh* && -e $HOME/starting ]]; then rm "$HOME/starting"; exit 255; fi
if [[ $* == *boot-emu.sh* ]]; then echo booted; fi
STUB
cat >"$work/bin/tmux" <<'STUB'
#!/usr/bin/env bash
case $1 in
  has-session) [[ $3 == =emu-tunnel && -f $HOME/tunnel ]] ;;
  new-session)
    [[ $2 == -d && $3 == -s && $4 == emu-tunnel && ! -f $HOME/tunnel ]] || exit 1
    echo "tunnel ${*:5}" >>"$LOG"
    touch "$HOME/tunnel" ;;
  kill-session) [[ $3 == =emu-tunnel ]] && rm "$HOME/tunnel" ;;
  *) exit 1 ;;
esac
STUB
cat >"$work/bin/adb" <<'STUB'
#!/usr/bin/env bash
echo "adb $*" >>"$LOG"
if [[ $* == "connect emu:5554,5555" ]]; then touch "$HOME/connected"; fi
case "$*" in
  devices)
    echo "List of devices attached"
    if [[ -f $HOME/local || ( -f $HOME/tunnel && -f $HOME/connected ) ]]; then printf 'emulator-5554\tdevice\n'; fi ;;
  '-s emulator-5554 shell getprop sys.boot_completed') echo 1 ;;
esac
STUB
cat >"$ANDROID_HOME/emulator/emulator" <<'STUB'
#!/usr/bin/env bash
if [[ $1 == -list-avds ]]; then echo ricknotes-tablet; exit; fi
echo "local $*" >>"$LOG"
touch "$HOME/local"
while [[ -f $HOME/local ]]; do sleep 0.1; done
STUB
cat >"$work/bin/ss" <<'STUB'
#!/usr/bin/env bash
if [[ -f $HOME/tunnel && ! -f $HOME/local ]]; then echo 'LISTEN 0 128 localhost:5555 *:* users:(("ssh",pid=1,fd=4))'; fi
STUB
chmod +x "$work/bin/"* "$ANDROID_HOME/emulator/emulator"

bash "$helpers/boot-emulator.sh"
grep -q '^local -avd ricknotes-tablet -no-window' "$LOG"
grep -q '^adb -s emulator-5554 shell settings put global animator_duration_scale 0' "$LOG"
if grep -Eq '^(gcloud|tunnel)' "$LOG"; then exit 1; fi
rm "$HOME/local"
echo 'ok   no config boots locally and disables animations'

cat >"$config" <<'CONFIG'
EMULATOR_VM_INSTANCE=fixture
EMULATOR_VM_ZONE='test-zone'
EMULATOR_VM_PROJECT="test-project"
CONFIG
: >"$LOG"
bash "$helpers/emulator-lock.sh" acquire
bash "$helpers/boot-emulator.sh"
args='fixture --zone=test-zone --project=test-project -q'
grep -E '^(gcloud|local|tunnel|adb .*wait-for-device)' "$LOG" >"$work/steps"
[[ $(sed -n 1p "$work/steps") == "gcloud compute instances start $args" ]]
[[ $(sed -n 2p "$work/steps") == "gcloud compute ssh $args --command=bash ~/boot-emu.sh" ]]
[[ $(sed -n 3p "$work/steps") == tunnel*"gcloud compute ssh $args -- -N"*'-L 5554:localhost:5554 -L 5555:localhost:5555'* ]]
[[ $(sed -n 4p "$work/steps") == "adb -s emulator-5554 wait-for-device" ]]
[[ -f $HOME/tunnel && $(bash "$helpers/emulator-serial.sh") == emulator-5554 ]]
echo 'ok   start, remote boot, detached tunnel, targeted wait and subsequent adb'

fake="$work/repo"
project="$fake/projects/ricknotes"
build="$fake/.agents/skills/verify-ricknotes/helpers"
mkdir -p "$build" "$project" "$fake/scripts"
cp "$helpers/"*.sh "$build/"
cp "$root/scripts/emulator-vm.sh" "$fake/scripts/"
cat >"$project/gradlew" <<'STUB'
#!/usr/bin/env bash
echo "gradlew $*" >>"$LOG"
mkdir -p app/build/outputs/apk/debug
touch app/build/outputs/apk/debug/app-debug.apk
STUB
chmod +x "$project/gradlew"
bash "$build/build-debug.sh"
grep -qx 'gradlew --stop' "$LOG"
doctor=$(bash "$helpers/doctor.sh")
[[ $doctor == *'VM emulator'* && $doctor != *'shut it down'* ]]
echo 'ok   builder and doctor accept the tunnel'
touch "$HOME/local"
: >"$LOG"
if bash "$build/build-debug.sh"; then exit 1; fi
if grep -q gradlew "$LOG"; then exit 1; fi
doctor=$(bash "$helpers/doctor.sh")
[[ $doctor == *'shut it down'* ]]
if bash "$helpers/boot-emulator.sh"; then exit 1; fi
if grep -q gcloud "$LOG"; then exit 1; fi
rm "$HOME/local"
echo 'ok   a local emulator on the same port blocks build and VM boot, even with stale tmux'
mv "$ANDROID_HOME/emulator" "$work/unused"
bash "$helpers/doctor.sh"
touch "$HOME/starting"
bash "$helpers/boot-emulator.sh"
bash "$helpers/shutdown.sh"
[[ ! -e $HOME/tunnel ]]
if grep -Eq 'emu kill|instances stop' "$LOG"; then exit 1; fi
echo 'ok   no local AVD needed, resume reuses the tunnel and shutdown only disconnects'
# Google took 140 s to stop a real VM. Giving up earlier left the tunnel open and failed the pass.
# This `timeout` ends a stop as the real one would if it took 140 s.
mkdir "$work/slow"
cat >"$work/slow/timeout" <<'STUB'
#!/usr/bin/env bash
if (($1 < 140)); then exit 124; fi
"${@:2}"
STUB
chmod +x "$work/slow/timeout"
touch "$HOME/tunnel"
# shellcheck disable=SC2016 # expanded by the inner bash
PATH="$work/slow:$PATH" bash -c 'source "$1/scripts/emulator-vm.sh" && load_emulator_vm && stop_emulator_vm' _ "$root"
[[ ! -e $HOME/tunnel ]]
echo 'ok   a stop that takes 140 s counts as done and closes the tunnel'
: >"$LOG"
echo 'EMULATOR_VM_INSTANCE=fixture' >"$config"
if bash "$helpers/boot-emulator.sh"; then exit 1; fi
[[ ! -s $LOG ]]
echo 'ok   incomplete VM settings fail before any launch'

# On the dedicated VM, a second boot releases adb for the home server again.
mkdir -p "$ANDROID_HOME/platform-tools"
cp "$work/bin/adb" "$ANDROID_HOME/platform-tools/"
# A script given to `run` gets the SDK's adb, as the helpers do, not another one on PATH.
[[ $(bash "$helpers/emulator-lock.sh" run bash -c 'command -v adb') == "$ANDROID_HOME/platform-tools/adb" ]]
echo 'ok   run puts the SDK adb first'
mkdir -p "$HOME/Android"
ln -s "$ANDROID_HOME" "$HOME/Android/Sdk"
bash "$root/.agents/skills/verify-ricknotes/boot-emu.sh" >"$work/result"
grep -qx already-booted "$work/result"
grep -qx 'adb kill-server' "$LOG"
echo 'ok   VM boot script hands an already booted emulator back to the tunnel'
