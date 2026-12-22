#!/usr/bin/env bash
# Tests .githooks/pre-push with real pushes from a throwaway repo to a local bare one. uvx is a
# stub that logs its arguments, so nothing is downloaded.
# Run: scripts/tests/pre-push.test.sh
set -euo pipefail

root="$(CDPATH='' cd -- "$(dirname "$0")/../.." && pwd)"
hook="$root/.githooks/pre-push"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export HOME="$work/home" UVX_LOG="$work/uvx.log"
mkdir -p "$HOME" "$work/bin"
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n     %s\n' "$1" "$2"
  failures=$((failures + 1))
}

# The stub finds a fault in any script holding the word BAD.
cat >"$work/bin/uvx" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$UVX_LOG"
if grep -Hn BAD "${@: -1}"; then exit 1; fi
STUB
chmod +x "$work/bin/uvx"
export PATH="$work/bin:$PATH"

git init -q --bare -b main "$work/origin.git"
git init -q -b main "$work/repo"
cd "$work/repo"
git config user.name Test
git config user.email test@example.invalid
git config core.hooksPath .githooks
git remote add origin "$work/origin.git"
mkdir -p .githooks scripts
cp "$hook" .githooks/
cp "$root/scripts/lint-ratchet.py" scripts/
long_line="$(printf 'x%.0s' {1..401})"
echo '# Notes' >notes.md
echo "$long_line" >old.md
git add -A
python3 scripts/lint-ratchet.py --write-baseline >/dev/null
git add -A
git commit -qm seed

# expect_push <description> passes|refused <expected output> <git push arguments>...
expect_push() {
  local description=$1 want=$2 text=$3 out got=passes
  shift 3
  : >"$UVX_LOG"
  out="$(git push "$@" 2>&1)" || got=refused
  if [[ $got == "$want" && $out == *"$text"* ]]; then
    pass "$description"
  else
    fail "$description" "wanted: $want with '$text'; got: $got with: $out"
  fi
}
expect_log() { # expect_log <description> <expected text, or nothing for an empty log>
  local log
  log="$(<"$UVX_LOG")"
  if [[ (-n $2 && $log == *"$2"*) || (-z $2 && -z $log) ]]; then
    pass "$1"
  else
    fail "$1" "wanted '$2'; uvx ran with: $log"
  fi
}
commit() { # commit <file> <content>
  mkdir -p "$(dirname "$1")"
  printf '%s\n' "$2" >"$1"
  git add "$1"
  git commit -qm "Change $1"
}

expect_push "a clean commit is pushed" passes "lint-ratchet: ok" origin main

git switch -qc long-line
commit notes.md "$long_line"
expect_push "a 401-character Markdown line is refused, naming the file" refused \
  "FAIL long_markdown_lines notes.md" origin long-line
expect_log "a push that changes no script runs no shellcheck" ""
echo '# Notes' >notes.md
expect_push "a fix left uncommitted doesn't hide the pushed fault" refused \
  "FAIL long_markdown_lines notes.md" origin long-line
git commit -qam "Shorten the line"
echo "$long_line" >notes.md
expect_push "the committed fix is pushed, whatever the working folder holds" passes \
  "lint-ratchet: ok" origin long-line
git checkout -q notes.md
commit old.md "short now"
expect_push "a baseline that could be tighter is refused, as in CI" refused \
  "Baseline can be tightened" origin long-line

git switch -qc shell main
commit scripts/tool.sh "BAD"
expect_push "a script shellcheck faults is refused" refused "scripts/tool.sh:1:BAD" origin shell
expect_log "shellcheck runs at a pinned version" "--from shellcheck-py=="
commit scripts/tool.sh "echo good"
expect_push "a script shellcheck passes is pushed" passes "lint-ratchet: ok" origin shell
expect_log "shellcheck reads the changed script" "scripts/tool.sh"
commit projects/game/run.sh "BAD"
expect_push "a project's script, which CI doesn't shellcheck, is pushed" passes \
  "lint-ratchet: ok" origin shell
git rm -q scripts/tool.sh
git commit -qm "Drop the script"
expect_push "a deleted script is not checked" passes "lint-ratchet: ok" origin shell
expect_log "nothing is left to shellcheck" ""

git worktree add -q "$work/tree" -b from-worktree main
cd "$work/tree"
commit notes.md "$long_line"
expect_push "a push from a worktree is checked too" refused "FAIL long_markdown_lines" \
  origin from-worktree
expect_push "one bad branch refuses a push of several" refused "refused from-worktree" \
  origin main:refs/heads/copy from-worktree
expect_push "a tag is not checked, as CI doesn't run on one" passes "some-tag" \
  origin HEAD:refs/tags/some-tag
cd "$work/repo"
expect_push "deleting a branch is not checked" passes "[deleted]" origin --delete shell

git switch -q --orphan before-ratchet
commit notes.md "$long_line"
mkdir -p .githooks
cp "$hook" .githooks/
expect_push "a branch from before the ratchet is pushed" passes "before-ratchet" origin before-ratchet

# The hook has its own copy of CI's shellcheck version and scripts. Read CI's from every job, each
# script relative to the job's folder. Needs python3 with PyYAML, as ci-workflow.test.sh does.
ci="$(python3 -I - "$root/.github/workflows/ci.yml" <<'PY'
import re, sys, yaml
versions, scripts = set(), []
for job in yaml.safe_load(open(sys.argv[1]))["jobs"].values():
    folder = job.get("defaults", {}).get("run", {}).get("working-directory")
    for step in job.get("steps", []):
        for spec, globs in re.findall(r"(shellcheck-py==\S+) shellcheck (.+)", step.get("run", "")):
            versions.add(spec)
            scripts += [f"{folder}/{glob}" if folder else glob for glob in globs.split()]
print(" ".join(versions), " ".join(scripts), sep="\n")
PY
)"
hook_copy="$(
  eval "$(grep -E '^(shellcheck_spec|ci_scripts)' "$hook")"
  # shellcheck disable=SC2154 # both set by the eval
  printf '%s\n%s' "$shellcheck_spec" "$ci_scripts"
)"
if [[ $hook_copy == "$ci" ]]; then
  pass "the hook has CI's shellcheck version and scripts"
else
  fail "the hook has CI's shellcheck version and scripts" "CI: $ci; hook: $hook_copy"
fi

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
