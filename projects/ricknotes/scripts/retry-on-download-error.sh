#!/usr/bin/env bash
# Runs a command, and runs it again only if it failed with a download error (Gradle itself, a plugin,
# a dependency or a part of the Android SDK that a server failed to serve for a moment). It waits
# before each retry, because a retry straight away meets the same failure. Any other failure, such
# as a lint, test or compile error or a download the server refuses (403, 404), exits at once with
# the command's own exit code. The output still streams.
# Maven Central can refuse one machine for longer than these waits, so a retried Gradle build may
# also ask Google's copy of it (settings.gradle.kts reads MAVEN_CENTRAL_COPY). Every file's checksum
# is still checked.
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

# HTTP answers that pass by themselves: too many requests, and the server's own errors.
passing='(429|5[0-9][0-9])'
# One line per program: Gradle's build, Gradle's wrapper, the Android SDK installer, and curl (only
# its network exit codes: a full disk, 23, is no download error).
download_error='was not found in any of the following sources|Could not resolve|Could not GET'
download_error+="|Downloading from .* failed: timeout|Server returned HTTP response code: $passing "
download_error+='|Failed to connect to remote repository'
download_error+='|curl: \((5|6|7|16|18|28|35|52|55|56|92)\)'
download_error+="|curl: \(22\) The requested URL returned error: $passing"
# Gradle's build says "Could not GET" for any answer. One of these stays the same on a retry.
refused='Received status code 4([013-9][0-9]|2[0-8]) from server'
central_copy='https://maven-central.storage-download.googleapis.com/maven2/'
log="$(mktemp)"
trap 'rm -f "$log"' EXIT

run() { # run the command, show its output and keep a copy in $log; returns its exit code
  local status=0
  "$@" 2>&1 | tee "$log" || status=${PIPESTATUS[0]}
  return "$status"
}
is_download_error() { grep -qE "$download_error" "$log" && ! grep -qE "$refused" "$log"; }
answer() { # the HTTP code a server gives for a file it has; 000 = no answer
  curl -sIL --max-time 10 -o /dev/null -w '%{http_code}' "$1" || true
}
# Gradle says "was not found" for a refusal and a server fault alike, so ask the servers themselves.
say_servers_answers() {
  local central portal
  central="$(answer https://repo.maven.apache.org/maven2/junit/junit/maven-metadata.xml)"
  portal="$(answer https://plugins.gradle.org/m2/org/jlleitschuh/gradle/ktlint/org.jlleitschuh.gradle.ktlint.gradle.plugin/maven-metadata.xml)"
  echo "::warning::Download error (exit $status): Maven Central answers $central, Gradle Plugin Portal answers $portal" >&2
}

status=0
run "$@" || status=$?
for wait in "${waits[@]}"; do
  if [[ $status -eq 0 ]] || ! is_download_error; then break; fi
  say_servers_answers
  echo "::warning::Retrying in $wait s: $*" >&2
  sleep "$wait"
  export MAVEN_CENTRAL_COPY="$central_copy"
  status=0
  run "$@" || status=$?
done
if [[ $status -ne 0 ]] && is_download_error; then say_servers_answers; fi
exit "$status"
