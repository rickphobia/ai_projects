#!/usr/bin/env bash
# Tests that two branches which each lower or drop limits of different files merge without a conflict
# in scripts/lint-baseline.json. The two cases are the real merges that conflicted on 22 Dec 2026
# (7c404e4c and 3ebc1be5), cut down to the limits around the clash; the ratchet itself edits the file.
# Run: scripts/tests/lint-ratchet-merge.test.sh
set -euo pipefail
unset CI

script="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)/scripts/lint-ratchet.py"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

lengths() { # lengths <file>=<lines>...: write each file, let the ratchet follow, commit
  local pair
  for pair in "$@"; do yes 'val x = 1' | head -n "${pair#*=}" >"${pair%=*}" || true; done
  git add -A
  python3 "$script" "${mode[@]}" >/dev/null
  git add -A
  git commit -qm "$*"
}

# merges <description> <one side's lengths> <the other side's lengths>
merges() {
  local description=$1 out
  git init -q -b main "$work/repo-$2"
  cd "$work/repo-$2"
  git config user.name t
  git config user.email t@t
  mkdir scripts
  mode=(--write-baseline)
  lengths StudyFolderTree.kt=326 TreeEditDialogs.kt=326 aDocumentInk.kt=353 aPaneScreen.kt=306 \
    bRevisionLogAdder.kt=316 cPageList.kt=307 dRevisionLogSession.kt=375 eDocumentSession.kt=386
  mode=()
  local -a one two
  read -ra one <<<"$2"
  read -ra two <<<"$3"
  git switch -qc one
  lengths "${one[@]}"
  git switch -qc two main
  lengths "${two[@]}"
  if out=$(git merge -q --no-edit one 2>&1) && out=$(CI=true python3 "$script" 2>&1); then
    printf 'ok   %s\n' "$description"
  else
    printf 'FAIL %s\n     %s\n' "$description" "$out"
    failures=$((failures + 1))
  fi
}

merges "7c404e4c: one neighbour dropped, against two dropped and one lowered" \
  "TreeEditDialogs.kt=290" "aDocumentInk.kt=280 cPageList.kt=300 eDocumentSession.kt=379"
merges "3ebc1be5: two neighbours dropped" "TreeEditDialogs.kt=291" "aDocumentInk.kt=300"
merges "two neighbours lowered" "TreeEditDialogs.kt=320" "aDocumentInk.kt=340"
merges "the first and last limits dropped" "StudyFolderTree.kt=10" "eDocumentSession.kt=10"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
