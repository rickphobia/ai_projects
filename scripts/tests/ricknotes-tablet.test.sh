#!/usr/bin/env bash
# Tests .github/scripts/ricknotes-tablet.sh, the owner's button that puts a RickNotes version on the tablet,
# with a stubbed gh and a small git repo whose tags are the versions. Also: its workflow runs only by hand,
# only on main, and passes what he typed through the environment. Needs python3 with PyYAML, and jq.
# Run: scripts/tests/ricknotes-tablet.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
script="$root/.github/scripts/ricknotes-tablet.sh"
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
if [[ "$1 $2" == "release list" ]]; then
  [[ -z ${FAKE_LIST_FAILS:-} ]] || { echo "fake gh: HTTP 500" >&2; exit 1; }
  while (($# > 0)) && [[ $1 != --jq ]]; do shift; done
  jq -r "$2" "$RELEASES"
elif [[ "$1 $2" == "run list" && "$*" == *"--workflow ci.yml --event workflow_dispatch"* ]]; then
  while (($# > 0)) && [[ $1 != --jq ]]; do shift; done
  jq -r "$2" <<<"[{\"status\": \"completed\"}${FAKE_BUILDING:+, {\"status\": \"$FAKE_BUILDING\"\}}]"
else
  printf 'gh %s\n' "$*" >>"$LOG"
fi
GH
chmod +x "$work/bin/gh"
export RELEASES="$work/releases.json" LOG="$work/log"

repo="$work/repo"
core=projects/ricknotes/core/src/main/kotlin/com/rickphobia/ricknotes/core
git init -q -b main "$repo"
version() { # version NUMBER INK_FORMAT [REVISION_FORMAT] [INK_READS] [REVISION_READS]: a commit with these format numbers, tagged
  mkdir -p "$repo/$core/inkfile" "$repo/$core/revisionlog"
  echo "    const val FORMAT_VERSION = $2" >"$repo/$core/inkfile/InkFileCodec.kt"
  if [[ -n ${3:-} ]]; then echo "    const val FORMAT_VERSION = $3" >"$repo/$core/revisionlog/RevisionLogCodec.kt"; fi
  if [[ -n ${4:-} ]]; then echo "    const val READS_UP_TO = $4" >>"$repo/$core/inkfile/InkFileCodec.kt"; fi
  if [[ -n ${5:-} ]]; then echo "    const val READS_UP_TO = $5" >>"$repo/$core/revisionlog/RevisionLogCodec.kt"; fi
  git -C "$repo" add .
  git -C "$repo" -c user.name=test -c user.email=test@example.invalid commit -q --allow-empty -m "$1"
  git -C "$repo" tag "ricknotes-v$1"
}
version 9 2
version 1001 3
version 1002 3 1
version 1003 3 1
version 1005 3 1
version 1006 3 1
git -C "$repo" tag ricknotes-v1010 ricknotes-v1002 # 1002 built again

releases() { # releases TAG[:pre]...: what gh lists, newest first
  local one
  for one in "$@"; do
    jq -n --arg tag "${one%:pre}" --argjson pre "$([[ $one == *:pre ]] && echo true || echo false)" \
      '{tagName: $tag, isPrerelease: $pre}'
  done | jq -s . >"$RELEASES"
}

press() { # press DESCRIPTION VERSION ANYWAY WANTED_EXIT WANTED_GH_CALL WANTED_WORDS
  local code=0 output calls
  : >"$LOG"
  : >"$work/summary"
  output="$(cd "$repo" && PATH="$work/bin:$PATH" GITHUB_STEP_SUMMARY="$work/summary" VERSION="$2" ANYWAY="$3" bash "$script" 2>&1)" || code=$?
  calls="$(cat "$LOG")"
  if [[ $code == "$4" && $calls == "$5" && $output == *"$6"* && $(cat "$work/summary") == *"$6"* ]]; then
    pass "$1"
  else
    fail "$1" "exit $code; gh calls: ${calls:-none}; said: $output"
  fi
}
offer() { echo "gh release edit ricknotes-v$1 --prerelease=false --latest"; }
rebuild() { echo "gh workflow run ci.yml --ref main -f version=$1"; }

releases ricknotes-v1006:pre ricknotes-pr-7:pre ricknotes-v1005:pre gloss-v9999 ricknotes-v1003 ricknotes-v1002 ricknotes-v1001 ricknotes-v9 ricknotes-vbeta
press "nothing typed offers the newest" "" false 0 "$(offer 1006)" "Version 1006 is ready"
press "a waiting version is offered by its number" 1005 false 0 "$(offer 1005)" "Version 1005 is ready"
press "a whole tag with spaces round it works" " ricknotes-v1005 " false 0 "$(offer 1005)" "Version 1005 is ready"
press "the version the tablet has changes nothing" 1003 false 1 "" "already has version 1003"
press "an older version is built again" 1002 false 0 "$(rebuild 1002)" "Version 1002 is being built again"
press "one that can't read the Revision log is refused" 1001 false 1 "" "can't open notes"
press "one that can't read the ink is refused, though 9 is above 1003 as text" 9 false 1 "" "can't open notes"
press "the ticked box goes back anyway" 9 true 0 "$(rebuild 9)" "Version 9 is being built again"
for status in queued in_progress; do
  FAKE_BUILDING=$status press "a press while an older version is $status changes nothing" 1002 false 1 "" "still being built"
done
press "a version that doesn't exist is refused and the newest named" 1004 false 1 "" "The newest ones are 1006 1005 1003 1002 1001."
# shellcheck disable=SC2016 # the words he typed, not a command
for typed in newest ricknotes-v -1 0 1.0 '$(touch x)' '1003;x' 99999999999999999999; do
  press "refused as no version number: $typed" "$typed" false 1 "" "is no version number"
done

releases ricknotes-v1010 ricknotes-v1006:pre ricknotes-v1005 ricknotes-v1003 ricknotes-v1002
press "after going back, nothing typed builds the newest code again" "" false 0 "$(rebuild 1006)" "Version 1006 is being built again"
press "the old version he is on, by its old number, changes nothing" 1002 false 1 "" "already has version 1002"
releases ricknotes-v1006 ricknotes-v1005:pre
press "the newest is on the tablet and an older one never was" "" false 1 "" "already has version 1006"
releases ricknotes-v1005:pre
press "the first version ever offered" "" false 0 "$(offer 1005)" "Version 1005 is ready"
version 1020 3 1 4 # reads format 4, still writes 3
version 1021 4 1 4
releases ricknotes-v1021 ricknotes-v1020 ricknotes-v1006
press "a version that reads the newer format is built again" 1020 false 0 "$(rebuild 1020)" "Version 1020 is being built again"
press "one from before it could read the newer format is refused" 1006 false 1 "" "can't open notes"
releases ricknotes-v1020 ricknotes-v1006
press "reading a format doesn't count as having written it" 1006 false 0 "$(rebuild 1006)" "Version 1006 is being built again"

# He went back to 1006 (built again as 1030) after 1021 passed CI, and 1021 was never on the tablet.
git -C "$repo" tag ricknotes-v1030 ricknotes-v1006
releases ricknotes-v1030 ricknotes-v1021:pre ricknotes-v1020 ricknotes-v1006
press "a version whose notes the one on the tablet can't open is refused, and the step between named" 1021 false 1 "" "Put version 1020 on the tablet first, then version 1021."
press "so is the newest, with nothing typed" "" false 1 "" "Put version 1020 on the tablet first"
press "the ticked box puts it there anyway" 1021 true 0 "$(rebuild 1021)" "Version 1021 is being built again"
releases ricknotes-v1030 ricknotes-v1021 ricknotes-v1020 ricknotes-v1006
press "once the tablet had that format, updating again after going back is not refused" 1021 false 0 "$(rebuild 1021)" "Version 1021 is being built again"
releases ricknotes-v1021:pre ricknotes-v1006
press "a waiting version is refused too, without a step between if there is none" 1021 false 1 "" "couldn't go back to it. Or run this again"
releases ricknotes-v1021:pre ricknotes-v1020
press "it is offered when the version on the tablet opens its notes" 1021 false 0 "$(offer 1021)" "Version 1021 is ready"
version 1040 4 1 4 2 # reads Revision log 2, still writes 1
version 1041 4 2 4 2
releases ricknotes-v1041 ricknotes-v1040 ricknotes-v1021
press "a version that reads the newer Revision log is built again" 1040 false 0 "$(rebuild 1040)" "Version 1040 is being built again"
press "one that can't read the newer Revision log is refused" 1021 false 1 "" "can't open notes"
releases ricknotes-v1041:pre ricknotes-v1040:pre ricknotes-v1021
press "one whose Revision log the version on the tablet can't open is refused, and the step between named" 1041 false 1 "" "Put version 1040 on the tablet first, then version 1041."
releases gloss-v1
press "no version at all" "" false 1 "" "There is no RickNotes version yet"

releases ricknotes-v1006:pre ricknotes-v1005
code=0
: >"$LOG"
(cd "$repo" && FAKE_LIST_FAILS=1 PATH="$work/bin:$PATH" VERSION="" ANYWAY=false bash "$script") >/dev/null 2>&1 || code=$?
if [[ $code != 0 && ! -s $LOG ]]; then
  pass "a failed release list stops it with nothing changed"
else
  fail "a failed release list stops it with nothing changed" "exit $code; gh calls: $(cat "$LOG")"
fi

# A number that can't be read must stop the button, not count as 0.
# shellcheck disable=SC2016 # expanded by the inner bash
if (cd "$repo" && bash -c 'set -euo pipefail; source "$1"; constant() { return 2; }
    ! writes 1006 "${formats[0]}" && ! reads 1006 "${formats[0]}"' _ "$root/.github/scripts/ricknotes-formats.sh") >/dev/null; then
  pass "a format number that can't be read is a failure"
else
  fail "a format number that can't be read is a failure" "writes or reads succeeded"
fi

# The two files must exist under these names, or every version would count as able to read everything.
for file in inkfile/InkFileCodec.kt revisionlog/RevisionLogCodec.kt; do
  if grep -qE 'const val FORMAT_VERSION = [0-9]+' "$root/$core/$file" &&
    grep -qE 'const val READS_UP_TO = [0-9]+' "$root/$core/$file" &&
    grep -qF "$file" "$root/.github/scripts/ricknotes-formats.sh"; then
    pass "$file still holds its format number"
  else
    fail "$file still holds its format number" "ricknotes-formats.sh reads FORMAT_VERSION and READS_UP_TO there"
  fi
done

# The release job builds a version's own old commit, so it can call only what every version has, or main's copy.
missing="$(python3 -I - "$root/.github/workflows/ci.yml" <<'PY'
import re, sys, yaml
steps = yaml.safe_load(open(sys.argv[1]))["jobs"]["ricknotes-sign"]["steps"]
runs = "\n".join(step.get("run", "") for step in steps)
print(" ".join(sorted(set(re.findall(r"(?<![\w/])scripts/[\w-]+\.sh", runs)) - {"scripts/setup-android-sdk.sh"})))
PY
)"
if [[ -z $missing ]]; then
  pass "building an older version calls no script that it may not have"
else
  fail "building an older version calls no script that it may not have" "$missing"
fi

problems="$(python3 -I - "$root/.github/workflows/ricknotes-tablet.yml" <<'PY'
import sys, yaml
workflow = yaml.safe_load(open(sys.argv[1]))
job = workflow["jobs"]["tablet"]
checkout, run = job["steps"]
checks = {
    "starts only by hand": list(workflow[True]) == ["workflow_dispatch"],
    "runs only on main": job.get("if") == "github.ref == 'refs/heads/main'",
    "has the versions' tags": checkout["with"].get("fetch-depth") == 0,
    "never puts his words in the script": "${{" not in run["run"],
    "passes both answers": {"VERSION", "ANYWAY"} <= set(run["env"]),
}
print(", ".join(name for name, holds in checks.items() if not holds))
PY
)"
if [[ -z $problems ]]; then
  pass "the workflow starts by hand, on main, and passes his words safely"
else
  fail "the workflow starts by hand, on main, and passes his words safely" "not true: $problems"
fi

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
