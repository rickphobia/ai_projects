#!/usr/bin/env bash
# Runs gitleaks over only the commits brought by a GitHub pull_request or push event.
# Reads EVENT_NAME, BASE_REF, BEFORE_SHA and HEAD_SHA from the environment (passed via
# workflow `env:`, never interpolated into `run:`). Fails loudly if any input is malformed
# or a required git ref/commit is missing, so it never silently scans nothing and passes.
# Usage: .github/scripts/gitleaks-scan.sh <gitleaks-binary>
set -euo pipefail

unset CDPATH GIT_DIR GIT_WORK_TREE

if [[ $# -ne 1 ]]; then
  echo "usage: $0 <gitleaks-binary>" >&2
  exit 2
fi

gitleaks_bin=$1

if [[ -z $gitleaks_bin || $gitleaks_bin == *$'\n'* || ! -f $gitleaks_bin || ! -x $gitleaks_bin || ! -s $gitleaks_bin ]]; then
  echo "gitleaks-scan: gitleaks binary not found or not executable: $gitleaks_bin" >&2
  exit 2
fi

# Run a bare relative filename from the current directory instead of PATH, and guard a leading '-'.
if [[ $gitleaks_bin != */* ]]; then
  gitleaks_bin="./$gitleaks_bin"
fi

is_valid_sha() {
  local sha=$1
  [[ $sha != *$'\n'* && $sha =~ ^[0-9a-fA-F]{40}([0-9a-fA-F]{24})?$ ]]
}

is_valid_branch() {
  local ref=$1
  [[ -n $ref && $ref != *$'\n'* && $ref != *..* && $ref != *. && $ref != *.lock && $ref != *.lock/* \
    && $ref =~ ^[A-Za-z0-9_][A-Za-z0-9._-]*(/[A-Za-z0-9_][A-Za-z0-9._-]*)*$ ]]
}

event_name="${EVENT_NAME:-}"
base_ref="${BASE_REF:-}"
before_sha="${BEFORE_SHA:-}"
head_sha="${HEAD_SHA:-}"

case "$event_name" in
  pull_request)
    if ! is_valid_branch "$base_ref"; then
      echo "gitleaks-scan: invalid or missing BASE_REF for pull_request: $base_ref" >&2
      exit 2
    fi
    if ! git rev-parse --verify --quiet "refs/remotes/origin/${base_ref}^{commit}" >/dev/null; then
      echo "gitleaks-scan: base ref origin/$base_ref not found (checkout needs fetch-depth: 0)" >&2
      exit 1
    fi
    if ! git rev-parse --verify --quiet "HEAD^{commit}" >/dev/null; then
      echo "gitleaks-scan: HEAD commit not found" >&2
      exit 1
    fi
    log_opts="origin/${base_ref}..HEAD"
    ;;
  push)
    if ! is_valid_sha "$head_sha" || [[ $head_sha =~ ^0+$ ]]; then
      echo "gitleaks-scan: invalid or missing HEAD_SHA for push: $head_sha" >&2
      exit 2
    fi
    if ! is_valid_sha "$before_sha" || ((${#before_sha} != ${#head_sha})); then
      echo "gitleaks-scan: invalid or missing BEFORE_SHA for push: $before_sha" >&2
      exit 2
    fi
    if ! git rev-parse --verify --quiet "${head_sha}^{commit}" >/dev/null; then
      echo "gitleaks-scan: head commit $head_sha not found" >&2
      exit 1
    fi
    if [[ $before_sha =~ ^0+$ ]]; then
      log_opts="-n 1 ${head_sha}"
    else
      if ! git rev-parse --verify --quiet "${before_sha}^{commit}" >/dev/null; then
        echo "gitleaks-scan: before commit $before_sha not found (checkout needs fetch-depth: 0)" >&2
        exit 1
      fi
      log_opts="${before_sha}..${head_sha}"
    fi
    ;;
  *)
    echo "gitleaks-scan: unsupported or missing EVENT_NAME: $event_name" >&2
    exit 2
    ;;
esac

exec "$gitleaks_bin" git --redact --no-banner --log-opts="$log_opts" .
