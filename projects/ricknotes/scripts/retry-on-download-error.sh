#!/usr/bin/env bash
# Runs a command, and runs it again only if it failed with a download error (a Gradle plugin or
# dependency that a repository failed to serve for a moment). It waits before each retry, because a
# retry straight away meets the same failure. Any other failure, such as a lint, test or compile
# error, exits at once with the command's own exit code. The output still streams.
# Usage: scripts/retry-on-download-error.sh <command> [args...]
#
# Settings (environment variables):
#   RETRY_WAITS  seconds to wait before each retry, one number per retry (default: "60 180", so two
#                retries and at most 4 minutes of waiting)
set -euo pipefail

if [[ $# -eq 0 ]]; then
  echo "usage: $0 <command> [args...]" >&2
  exit 2
fi

waits="${RETRY_WAITS:-60 180}"
if [[ ! $waits =~ ^[0-9]+(\ [0-9]+)*$ ]]; then
  echo "$0: RETRY_WAITS must be whole seconds separated by single spaces, not '$waits'" >&2
  exit 2
fi
read -ra waits <<<"$waits"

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
for wait in "${waits[@]}"; do
  if [[ $status -eq 0 ]] || ! grep -qE "$download_error" "$log"; then break; fi
  echo "::warning::Download error (exit $status); retrying in $wait s: $*" >&2
  sleep "$wait"
  status=0
  run "$@" || status=$?
done
exit "$status"
