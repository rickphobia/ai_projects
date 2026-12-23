#!/usr/bin/env bash
# Tests the one outside file auto-merge.sh accepts, scripts/lint-baseline.json: a ticket PR may
# lower or remove its own project's limits there and nothing else. gh is a stub that serves canned
# answers and logs merges, so nothing reaches GitHub. auto-merge.test.sh covers every other rule.
# Run: scripts/tests/auto-merge-baseline.test.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/auto-merge.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0
fork=ffffffffffffffffffffffffffffffffffffffff
head=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa

mkdir -p "$work/bin"
export PATH="$work/bin:$PATH" WORK="$work" ALLOWED_PR_AUTHORS=owner-login AUTO_MERGE_ALERTS="$work/bin/alerts"
printf '#!/usr/bin/env bash\n' >"$work/bin/alerts"

# Each commit has a tree file and a baseline file in $WORK/<commit>/; a missing one is a failed read.
cat >"$work/bin/gh" <<'STUB'
#!/usr/bin/env bash
path=''
for arg in "$@"; do [[ $arg != repos/* ]] || path=${arg#'repos/{owner}/{repo}/'}; done
case "$1 $2 $path" in
  "pr list "*) cat "$WORK/prs.json" ;;
  "repo view "*) echo owner/repo ;;
  "pr merge "*) [[ $* =~ ^pr\ merge\ 1\ -R\ owner/repo\ --merge\ --match-head-commit\ [0-9a-f]{40}$ ]] && echo "$*" >>"$WORK/merges" ;;
  *" commits/"*/check-suites*) echo '{"check_suites":[{"created_at":"2026-01-02T00:00:00Z"}]}' ;;
  *" issues/"*) echo '[{"event":"labeled","label":{"name":"app-tested"},"created_at":"2026-01-03T00:00:00Z"}]' ;;
  *" pulls/"*) cat "$WORK/rows.json" ;;
  *" compare/main..."*) echo "$path" >>"$WORK/compared"; cat "$WORK/compare.json" ;;
  *" git/trees/"*:scripts) commit=${path#git/trees/}; cat "$WORK/${commit%:scripts}/tree.json" ;;
  *" git/blobs/"*) cat "$WORK/${path#git/blobs/blob-}/baseline.json" ;;
  *) echo "unexpected: gh $*" >&2; exit 1 ;;
esac
STUB
chmod +x "$work/bin/"*

old='{"long_files": {"projects/alpha/a.kt": 500, "projects/alpha/b.kt": 400, "projects/beta/c.kt": 600},
      "long_markdown_lines": {"projects/alpha/notes.md": 3, "AGENTS.md": 2}, "switch_offs": {}}'

# commit_files <commit> <baseline text>
commit_files() {
  mkdir -p "$work/$1"
  printf '%s\n' "$2" >"$work/$1/baseline.json"
  jq -n --arg sha "blob-$1" '{truncated: false, tree: [
    {path: "auto-merge.sh", mode: "100755", type: "blob", sha: "other"},
    {path: "lint-baseline.json", mode: "100644", type: "blob", sha: $sha}]}' >"$work/$1/tree.json"
}

# prepare <jq change to the old baseline>: a PR that edits one alpha file and changes the baseline so.
prepare() {
  commit_files "$fork" "$old"
  commit_files "$head" "$(jq "$1" <<<"$old")"
  echo "{\"merge_base_commit\": {\"sha\": \"$fork\"}}" >"$work/compare.json"
  echo '[{"filename": "projects/alpha/a.kt", "status": "modified"},
         {"filename": "scripts/lint-baseline.json", "status": "modified"}]' >"$work/rows.json"
  echo '[{"number": 1, "title": "Shorten a.kt", "url": "https://example/pr/1", "headRefName": "alpha/03-short",
    "headRefOid": "'"$head"'", "baseRefName": "main", "isDraft": false, "labels": [{"name": "app-tested"}],
    "mergeable": "MERGEABLE", "isCrossRepository": false, "author": {"login": "owner-login"},
    "files": [{"path": "projects/alpha/a.kt"}, {"path": "scripts/lint-baseline.json"}], "changedFiles": 2,
    "statusCheckRollup": [{"name": "ci-gate", "status": "COMPLETED", "conclusion": "SUCCESS"}]}]' >"$work/prs.json"
}
edit() { # edit <file under $work> <jq change>
  jq "$2" "$work/$1" >"$work/edited"
  mv "$work/edited" "$work/$1"
}

# expect <description> merges|waits [text the log must hold]
expect() {
  local got=waits out
  : >"$work/merges"
  : >"$work/compared"
  out=$("$script" alpha 2>&1) || true
  [[ ! -s $work/merges ]] || got=merges
  if [[ $got == "$2" && $out == *"${3:-}"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     wanted: %s, saying: %s\n     got: %s, saying: %s\n' "$1" "$2" "${3:-}" "$got" "$out"
    failures=$((failures + 1))
  fi
}

prepare '.long_files["projects/alpha/a.kt"] = 450'
expect "a lowered own limit merges" merges "merged #1"
if [[ $(<"$work/merges") == "pr merge 1 -R owner/repo --merge --match-head-commit $head" &&
  $(<"$work/compared") == "compare/main...$head"* ]]; then
  echo "ok   the commit compared is the commit merged"
else
  echo "FAIL the commit compared is the commit merged: $(<"$work/compared"), $(<"$work/merges")"
  failures=$((failures + 1))
fi
prepare 'del(.long_files["projects/alpha/a.kt"])'
expect "a removed own limit merges" merges "merged #1"
prepare '.long_files["projects/alpha/a.kt"] = 0'
expect "an own limit that drops to 0 merges" merges "merged #1"
prepare 'del(.long_files["projects/alpha/a.kt"]) | .long_markdown_lines["projects/alpha/notes.md"] = 1'
expect "own limits lowered in two sections merge" merges "merged #1"

prepare '.long_files["projects/alpha/a.kt"] = 501'
expect "a raised limit waits" waits 'raises "projects/alpha/a.kt"'
prepare '.long_files["projects/alpha/a.kt"] = 450 | .long_files["projects/alpha/b.kt"] = 401'
expect "one raised limit among lowered ones waits" waits 'raises "projects/alpha/b.kt"'
prepare '.long_files["projects/alpha/new.kt"] = 301'
expect "an added limit waits" waits 'adds "projects/alpha/new.kt"'
prepare '.long_files["projects/alpha/new.kt"] = 0'
expect "an added limit of 0 waits: the ratchet never writes one" waits 'adds "projects/alpha/new.kt"'
prepare '.long_files["projects/beta/c.kt"] = 0'
expect "another project's limit dropped to 0 waits" waits 'changes "projects/beta/c.kt", outside projects/alpha/'
prepare '.long_files["projects/alpha/a.kt"] = 1'
jq '.long_files["projects/alpha/a.kt"] = 0' <<<"$old" >"$work/$fork/baseline.json"
expect "a limit raised from 0 to 1 waits" waits 'raises "projects/alpha/a.kt"'
prepare 'del(.long_files["projects/alpha/a.kt"])'
jq '.long_files["projects/alpha/a.kt"] = 0' <<<"$old" >"$work/$fork/baseline.json"
expect "a deleted limit of 0 waits: nothing was lowered" waits 'deletes "projects/alpha/a.kt", already at 0'
prepare '.switch_offs["projects/alpha/a.kt"] = 1 | del(.long_files["projects/alpha/a.kt"])'
expect "a limit moved to another section waits" waits 'adds "projects/alpha/a.kt"'
prepare '.long_files["projects/beta/c.kt"] = 500'
expect "another project's lowered limit waits" waits 'changes "projects/beta/c.kt", outside projects/alpha/'
prepare 'del(.long_markdown_lines["AGENTS.md"])'
expect "a removed limit of the repo's own files waits" waits 'changes "AGENTS.md"'
prepare '.long_files["projects/alpha/../beta/x.kt"] = 1'
expect "a path that leads out of the project waits" waits 'changes "projects/alpha/../beta/x.kt"'
prepare '.'
expect "a change to no limit, such as the layout, waits" waits "changes no entry"
prepare '.allowed = {}'
expect "a new section waits" waits "isn't valid"
prepare 'del(.switch_offs)'
expect "a missing section waits" waits "isn't valid"

lower='.long_files["projects/alpha/a.kt"] = 450'
for bad in '"450"' 450.5 -1 null '[]'; do
  prepare ".long_files[\"projects/alpha/a.kt\"] = $bad"
  expect "a limit of $bad waits" waits "isn't valid"
done
for commit in "$head" "$fork"; do
  side="its head"
  [[ $commit == "$head" ]] || side="the fork point"
  prepare "$lower"
  echo '{"long_files": {' >"$work/$commit/baseline.json"
  expect "invalid JSON at $side waits" waits "couldn't be read"
  prepare "$lower"
  : >"$work/$commit/baseline.json"
  expect "an empty baseline at $side waits" waits "couldn't be read"
  prepare "$lower"
  echo "$old" >>"$work/$commit/baseline.json"
  expect "two JSON values at $side wait" waits "couldn't be read"
  prepare "$lower"
  mv "$work/$commit/baseline.json" "$work/$commit/gone"
  expect "a baseline GitHub can't give at $side waits" waits "couldn't be read"
  prepare "$lower"
  mv "$work/$commit/tree.json" "$work/$commit/gone"
  expect "a folder GitHub can't list at $side waits" waits "couldn't be read"
  prepare "$lower"
  edit "$commit/tree.json" '.tree[1].mode = "120000"'
  expect "a symlink in its place at $side waits" waits "couldn't be read"
done
prepare "$lower"
edit compare.json 'del(.merge_base_commit)'
expect "an unknown fork point waits" waits "where it branched off main"

for row in '.status = "added"' '.status = "removed"' '.status = "changed"' 'del(.status)' \
  '.status = "renamed" | .previous_filename = "projects/alpha/x.json"' '.previous_filename = "scripts/x"'; do
  prepare "$lower"
  edit rows.json ".[1] |= ($row)"
  expect "a baseline row with $row waits" waits "left #1"
done
prepare "$lower"
edit rows.json '.[1] = {filename: "projects/alpha/x.json", status: "renamed", previous_filename: "scripts/lint-baseline.json"}'
edit prs.json '.[0].files[1].path = "projects/alpha/x.json"'
expect "a baseline moved into the project waits" waits "left #1"
prepare "$lower"
edit prs.json '.[0].files[1].path = "projects/alpha/b.kt"'
expect "a baseline only one of GitHub's two file lists shows waits" waits "left #1"
prepare "$lower"
edit prs.json '.[0].baseRefName = "other"'
expect "a PR into another branch waits" waits
prepare "$lower"
edit prs.json '.[0].files += [{path: "scripts/auto-merge.sh"}] | .[0].changedFiles = 3'
edit rows.json '. += [{filename: "scripts/auto-merge.sh", status: "modified"}]'
expect "any other scripts/ file beside it waits" waits
prepare "$lower"
edit rows.json '.[0].filename = "scripts/auto-merge.sh"'
expect "any other scripts/ file in the full list waits" waits "left #1"

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
