#!/usr/bin/env bash
# Tests .github/scripts/ricknotes-format-check.sh with a stubbed gh and a small git repo whose tags are the
# versions, read through a shallow clone as CI has it. Needs jq.
# Run: scripts/tests/ricknotes-format-check.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
script="$root/.github/scripts/ricknotes-format-check.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n     %s\n' "$1" "$2"
  failures=$((failures + 1))
}

mkdir "$work/bin"
cat >"$work/bin/gh" <<'GH'
#!/usr/bin/env bash
set -euo pipefail
[[ -z ${FAKE_LIST_FAILS:-} ]] || { echo "fake gh: HTTP 500" >&2; exit 1; }
while (($# > 0)) && [[ $1 != --jq ]]; do shift; done
jq -r "$2" "$RELEASES"
GH
chmod +x "$work/bin/gh"
export RELEASES="$work/releases.json"

repo="$work/repo"
core=projects/ricknotes/core/src/main/kotlin/com/rickphobia/ricknotes/core
git init -q -b main "$repo"
write() { # write FILE WRITES [READS]
  mkdir -p "$(dirname "$repo/$core/$1")"
  echo "    const val FORMAT_VERSION = $2" >"$repo/$core/$1"
  if [[ -n ${3:-} ]]; then echo "    const val READS_UP_TO = $3" >>"$repo/$core/$1"; fi
}
commit() {
  git -C "$repo" add .
  git -C "$repo" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m "$1"
}
version() { # version NUMBER INK_WRITES [INK_READS]
  write inkfile/InkFileCodec.kt "$2" "${3:-}"
  commit "$1"
  git -C "$repo" tag "ricknotes-v$1"
}
version 9 3 # from before the Revision log
write revisionlog/RevisionLogCodec.kt 1
version 1001 3
version 1002 3 4 # reads 4, still writes 3
version 1003 4 4
git -C "$repo" tag ricknotes-v1010 ricknotes-v1001 # 1001 built again
write revisionlog/RevisionLogCodec.kt 1 2 # reads 2, still writes 1
version 1004 4 4

releases() { # releases TAG[:pre]...
  local one
  for one in "$@"; do
    jq -n --arg tag "${one%:pre}" --argjson pre "$([[ $one == *:pre ]] && echo true || echo false)" \
      '{tagName: $tag, isPrerelease: $pre}'
  done | jq -s . >"$RELEASES"
}

check() { # check DESCRIPTION INK_WRITES REVISION_WRITES WANTED_EXIT WANTED_WORDS
  local code=0 output
  write inkfile/InkFileCodec.kt "$2" 9
  write revisionlog/RevisionLogCodec.kt "$3" 9
  commit "$1"
  rm -rf "$work/clone"
  git clone -q --depth=1 --no-tags "file://$repo" "$work/clone"
  output="$(cd "$work/clone" && PATH="$work/bin:$PATH" bash "$script" 2>&1)" || code=$?
  if [[ $code == "$4" && $output == *"$5"* ]]; then
    pass "$1"
  else
    fail "$1" "exit $code; said: $output"
  fi
}

releases ricknotes-v1001 ricknotes-v9
check "the same formats pass" 3 1 0 "InkFileCodec writes format 3, and version 1001"
check "a format the tablet's version can't open fails" 4 1 1 "InkFileCodec writes format 4, but version 1001"
check "so does one of the Revision log" 3 2 1 "RevisionLogCodec writes format 2, but version 1001"
releases ricknotes-v1002:pre ricknotes-v1001
check "a version that reads it but was never on the tablet doesn't count" 4 1 1 "but version 1001"
releases ricknotes-v1002 ricknotes-v1001
check "it passes once the tablet's version reads it" 4 1 0 "version 1002 on the tablet opens up to 4"
check "a format beyond the one it reads fails" 5 1 1 "opens only up to 4"
releases ricknotes-v1004 ricknotes-v1001
check "the Revision log passes too once the tablet's version reads it" 4 2 0 "RevisionLogCodec writes format 2, and version 1004 on the tablet opens up to 2"
releases ricknotes-v1010 ricknotes-v1002 ricknotes-v1001
check "it fails again when he went back to one that can't read it" 4 1 1 "but version 1010"
releases ricknotes-v1010 ricknotes-v1003 ricknotes-v1002 ricknotes-v1001
check "a format the tablet already had written passes after going back" 4 1 0 "as version 1003"
releases ricknotes-v9
check "a file the tablet's version never had fails" 3 1 1 "opens only up to 0"
releases gloss-v5 ricknotes-v1001:pre
check "no version was ever on the tablet" 4 1 0 "none to go back to"
releases ricknotes-v1777
check "a version whose tag can't be fetched fails" 3 1 128 "ricknotes-v1777"
releases ricknotes-v1001
check "a codec without its number fails" NEW 1 1 "has no line"
FAKE_LIST_FAILS=1 check "a failed release list fails" 3 1 1 "HTTP 500"

git clone -q --no-tags "file://$repo" "$work/full"
if (cd "$work/full" && PATH="$work/bin:$PATH" bash "$script" >/dev/null) &&
  [[ $(git -C "$work/full" rev-parse --is-shallow-repository) == false ]]; then
  pass "a full clone stays full"
else
  fail "a full clone stays full" "it failed or became shallow"
fi

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
