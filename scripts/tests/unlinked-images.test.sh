#!/usr/bin/env bash
# Tests scripts/unlinked-images.sh on a small throwaway git repo, then checks this repo has no
# unused images and no broken image links. Run: scripts/tests/unlinked-images.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/unlinked-images.sh"
repo="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() { # check <description> <expected exit> <actual exit> <expected output> <actual output>
  if [[ $2 == "$3" && $4 == "$5" ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected exit %s and:\n%s\n     got exit %s and:\n%s\n' "$1" "$2" "$4" "$3" "$5"
    failures=$((failures + 1))
  fi
}

# Fixture: one image linked from Markdown, one loaded by code, one used by nothing; a doc with
# one good link, one broken link and one URL.
git -C "$work" init -q
mkdir -p "$work/docs/shots" "$work/src"
printf 'png' >"$work/docs/shots/linked.png"
printf 'png' >"$work/docs/shots/orphan.png"
printf 'png' >"$work/src/sprite.png"
printf 'load("sprite.png")\n' >"$work/src/game.js"
cat >"$work/docs/notes.md" <<'MD'
![ok](shots/linked.png)
![gone](shots/missing.png "title")
<img alt="also gone" src="../img/away.png">
![web](https://example.com/x.png)
MD
git -C "$work" add -A

status=0
out="$("$script" "$work")" || status=$?
check "lists only the image nothing names" 1 "$status" "docs/shots/orphan.png" "$out"

status=0
out="$("$script" --check-links "$work")" || status=$?
check "lists only the missing link targets" 1 "$status" "docs/notes.md: shots/missing.png
docs/notes.md: ../img/away.png" "$out"

git -C "$work" rm -qf docs/shots/orphan.png
status=0
out="$("$script" "$work")" || status=$?
check "prints nothing once every image is used" 0 "$status" "" "$out"

status=0
out="$("$script" "$repo")" || status=$?
check "this repo has no unused images" 0 "$status" "" "$out"

status=0
out="$("$script" --check-links "$repo")" || status=$?
check "every image link in this repo resolves" 0 "$status" "" "$out"

((failures == 0)) || {
  echo "$failures failed"
  exit 1
}
echo "all passed"
