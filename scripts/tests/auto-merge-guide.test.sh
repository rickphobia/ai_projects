#!/usr/bin/env bash
# shellcheck disable=SC2016 # Single-quoted jq filters use jq variables.
# Run: scripts/tests/auto-merge-guide.test.sh. Stub gh and the phone alert for one pass per case.
set -euo pipefail
script="$(cd "$(dirname "$0")/.." && pwd)/auto-merge.sh"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
export PATH="$work:$PATH" WORK="$work" ALLOWED_PR_AUTHORS=owner AUTO_MERGE_ALERTS=true
failures=0
skill=.agents/skills/verify-ricknotes
guide=$skill/features
pen=$guide/pen-writing-and-tools.md
cat >"$work/gh" <<'STUB'
#!/usr/bin/env bash
case "$*" in
  "repo view "*) echo owner/repo ;;
  "pr list "*) cat "$WORK/pr" ;;
  "pr merge "*) echo "$*" >>"$WORK/merges" ;;
  *check-suites*) echo '{"check_suites":[{"created_at":"2026-01-02T00:00:00Z"}]}' ;;
  */issues/*) echo '[{"event":"labeled","label":{"name":"app-tested"},"created_at":"2026-01-03T00:00:00Z"}]' ;;
  */pulls/*) cat "$WORK/rows"; exit "${REST_EXIT:-0}" ;;
  */compare/*) echo '{"merge_base_commit":{"sha":"ffffffffffffffffffffffffffffffffffffffff"}}' ;;
  */git/trees/*)
    blob=before
    [[ $* != */trees/aaaa* ]] || blob=after
    echo '{"tree":[{"path":"lint-baseline.json","mode":"100644","type":"blob","sha":"'"$blob"'"}]}' ;;
  */git/blobs/*)
    limit=500
    [[ $* != */after ]] || limit=450
    jq -n --arg file "${LIMIT_FILE:-projects/ricknotes/README.md}" --argjson n "$limit" \
      '{long_files:{($file):$n},long_markdown_lines:{},switch_offs:{}}' ;;
  *) echo "unexpected gh $*" >&2; exit 1 ;;
esac
STUB
chmod +x "$work/gh"

# Representative rows from #510, including the tablet guide. Derive gh's shorter view from REST.
prepare() { # jq edits to REST rows, then optional edits to the PR
  jq -n --arg guide "$guide" --arg pen "$pen" --arg path "${path:-}" '[
    {filename:$pen,status:"modified"},
    {filename:"projects/ricknotes/README.md",status:"modified"},
    {filename:"projects/ricknotes/app/src/main/kotlin/com/rickphobia/ricknotes/ink/LassoCorner.kt",status:"added"}
  ] | '"$1" >"$work/rows"
  jq '[{number:1,title:"Lasso",url:"https://example/pr/1",headRefName:"ricknotes/124-lasso",
    headRefOid:"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",baseRefName:"main",isDraft:false,
    labels:[{name:"app-tested"}],mergeable:"MERGEABLE",isCrossRepository:false,author:{login:"owner"},
    files:map({path:.filename}),changedFiles:length,
    statusCheckRollup:[{name:"ci-gate",status:"COMPLETED",conclusion:"SUCCESS"}]}
    | '"${2:-.}"']' "$work/rows" >"$work/pr"
}

expect() { # description, optional reason and second path for a PR that waits
  local out
  : >"$work/merges"
  out=$("$script" ricknotes alpha 2>&1) || out="failed: $out"
  if [[ $# == 1 && -s $work/merges && $out == "auto-merge: merged #1 (Lasso)" ]] ||
    [[ $# -gt 1 && ! -s $work/merges && $out != *$'\n'* &&
       $out == "auto-merge: left #1 (Lasso): "*"$2"* && $out == *"${3:-}"* ]]; then
    echo "ok   $1"
  else
    echo "FAIL $1: $out $(<"$work/merges")"
    failures=$((failures + 1))
  fi
}

prepare '.'
expect "the guide and code from #510 merge"
prepare '. += [{filename:($guide+"/sub/a.png"),status:"added"},{filename:($guide+"/b"),status:"removed"},
  {filename:($guide+"/c"),status:"renamed",previous_filename:($guide+"/old")}]'
expect "guide additions, removals and internal renames merge"
baseline='. += [{filename:"scripts/lint-baseline.json",status:"modified"}]'
prepare "$baseline"
expect "a guide and a lower project limit merge"
LIMIT_FILE=$pen expect "a guide cannot have a baseline entry" "outside projects/ricknotes/" "$pen"
prepare "$baseline" '.baseRefName="dev"'
expect "the baseline requires main" "main"

for path in "$skill/SKILL.md" "$skill/helpers/x.sh" "$skill/features-old/x.md" "$guide/../x" \
  "$guide/./x" "$guide//x" scripts/x.sh projects/alpha/x; do
  prepare '. += [{filename:$path,status:"modified"}]'
  expect "$path waits" "it also changes \"$path\", outside projects/ricknotes/"
done
prepare '.[0:1]' '.headRefName="alpha/01-guide"'
expect "alpha cannot edit the guide" "it also changes \"$pen\", outside projects/alpha/"
prepare '. += [{filename:"scripts/a\nb",status:"added"},{filename:"scripts/y",status:"added"}]'
expect "the first outside path is quoted and the rest counted" 'it also changes "scripts/a\nb", outside projects/ricknotes/ and 1 more'
for status in renamed copied; do
  prepare '.[0] += {status:"'"$status"'",previous_filename:"scripts/x.sh"}'
  expect "$status from outside" scripts/x.sh "$pen"
done
prepare '.[0] = {filename:"scripts/out",status:"renamed",previous_filename:$pen}'
expect "renamed out of the guide" scripts/out
prepare '.[0].filename="scripts/rest"' '.files[0].path="projects/ricknotes/x"'
expect "outside only in REST" scripts/rest
prepare '.'
REST_EXIT=1 expect "gh fails after printing valid rows" "file list"
echo invalid >"$work/rows"
expect "unreadable REST JSON" "file list"
prepare '.' '.isCrossRepository=true'
expect "fork" fork
prepare '.' 'del(.isCrossRepository)'
expect "unknown fork status" fork
prepare '.' 'del(.author)'
expect "missing author" author
prepare '.' '.author.login="other"'
expect "untrusted author" author
prepare '.' '.changedFiles=4'
expect "cut short" "file list"
prepare '.' 'del(.files,.changedFiles)'
expect "missing file data" "file list"
prepare '[]'
expect "empty file list" "file list"
prepare '[range(100) | {filename:($guide+"/f"+tostring),status:"added"}]'
expect "file cap" 100

if ((failures)); then echo "$failures failed"; exit 1; fi
echo "all passed"
