#!/usr/bin/env bash
# Puts the "▶ Try this version" line (scripts/pr-try-link.sh) in a pull request's body on GitHub.
# It reads the body, builds the new one in full, and writes it only when every step succeeded and
# the new body is not empty, so a failed read or script never blanks the description.
# Usage: scripts/set-pr-try-link.sh <PR number> <link text> <url>   (gh must be signed in)
set -euo pipefail

if [[ $# -ne 3 ]]; then
  echo "usage: $0 <PR number> <link text> <url>" >&2
  exit 2
fi
pr=$1 text=$2 url=$3
here="$(cd "$(dirname "$0")" && pwd)"

if ! body="$(gh pr view "$pr" --json body --jq .body)"; then
  echo "set-pr-try-link: could not read PR #$pr's body; left it unchanged" >&2
  exit 1
fi
if ! new_body="$(printf '%s' "$body" | "$here/pr-try-link.sh" "$text" "$url")"; then
  echo "set-pr-try-link: pr-try-link.sh failed; left PR #$pr's body unchanged" >&2
  exit 1
fi
if [[ -z $new_body ]]; then
  echo "set-pr-try-link: pr-try-link.sh printed nothing; left PR #$pr's body unchanged" >&2
  exit 1
fi
printf '%s\n' "$new_body" | gh pr edit "$pr" --body-file -
