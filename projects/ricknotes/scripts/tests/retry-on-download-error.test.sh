#!/usr/bin/env bash
# Tests scripts/retry-on-download-error.sh with a fake command that replays a saved Gradle log.
# Run: scripts/tests/retry-on-download-error.test.sh
set -euo pipefail

here="$(cd "$(dirname "$0")" && pwd)"
script="$here/../retry-on-download-error.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

# fake <log> <exit code of first run>: prints the log and fails on its first run, then succeeds.
# Each run appends a line to $work/runs.
cat >"$work/fake" <<'FAKE'
#!/usr/bin/env bash
echo run >>"$RUNS"
if [[ $(wc -l <"$RUNS") -eq 1 ]]; then cat "$1"; exit "$2"; fi
echo "BUILD SUCCESSFUL"
FAKE
chmod +x "$work/fake"

check() { # check <description> <log> <first exit> <expected exit> <expected runs>
  local status=0 runs
  : >"$work/runs"
  RUNS="$work/runs" "$script" "$work/fake" "$here/logs/$2" "$3" >/dev/null 2>&1 || status=$?
  runs=$(wc -l <"$work/runs")
  if [[ $status -eq $4 && $runs -eq $5 ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s: exit %s (want %s), runs %s (want %s)\n' "$1" "$status" "$4" "$runs" "$5"
    failures=$((failures + 1))
  fi
}

check "download error: one retry, then success" download-error.log 1 0 2
check "test failure: no retry, its own exit code" test-failure.log 7 7 1

# A command that succeeds runs once.
: >"$work/runs"
# shellcheck disable=SC2016 # $RUNS expands in the child shell
RUNS="$work/runs" "$script" bash -c 'echo run >>"$RUNS"' >/dev/null
if [[ $(wc -l <"$work/runs") -eq 1 ]]; then echo "ok   success: runs once"; else echo "FAIL success: runs once"; failures=$((failures + 1)); fi

exit $((failures > 0))
