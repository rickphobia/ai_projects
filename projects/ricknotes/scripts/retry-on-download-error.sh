#!/usr/bin/env bash
# Runs a command, and runs it once more only if it failed with a download error (a Gradle plugin or
# dependency that a repository failed to serve for a moment). Any other failure, such as a lint,
# test or compile error, exits at once with the command's own exit code. The output still streams.
# Usage: scripts/retry-on-download-error.sh <command> [args...]
set -euo pipefail

if [[ $# -eq 0 ]]; then
  echo "usage: $0 <command> [args...]" >&2
  exit 2
fi

download_error='was not found in any of the following sources|Could not resolve|Could not GET'
log="$(mktemp)"
trap 'rm -f "$log"' EXIT

run() { # run the command, show its output and keep a copy in $log; returns its exit code
  local status=0
  "$@" 2>&1 | tee "$log" || status=${PIPESTATUS[0]}
  return "$status"
}

status=0
run "$@" || status=$?
if [[ $status -eq 0 ]]; then exit 0; fi
if ! grep -qE "$download_error" "$log"; then exit "$status"; fi

echo "::warning::Download error (exit $status); retrying once: $*" >&2
status=0
run "$@" || status=$?
exit "$status"
