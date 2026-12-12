#!/usr/bin/env bash
# Tests .claude/hooks/guard.sh by feeding it fake PreToolUse calls on stdin and checking the exit
# code: 2 blocks the tool call, 0 lets it run. Run: scripts/tests/guard.test.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
hook="$root/.claude/hooks/guard.sh"
# Paths are compared as text, so the root session's paths needn't exist.
project="$root"
failures=0

# expect <code> <description> <stdin JSON> [VAR=value ...]: runs the hook with CLAUDE_PROJECT_DIR
# set and the switch off, unless extra variables are given.
expect() {
  local want=$1 what=$2 input=$3 got=0
  shift 3
  env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$project" "$@" \
    "$hook" <<<"$input" >/dev/null 2>&1 || got=$?
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (exit %s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected exit %s, got %s\n' "$what" "$want" "$got"
    failures=$((failures + 1))
  fi
}
bash_call() { jq -cn --arg c "$1" '{tool_name: "Bash", tool_input: {command: $c}}'; }
edit_call() { jq -cn --arg t "$1" --arg p "$2" '{tool_name: $t, tool_input: {file_path: $p}}'; }

# The four cases from the task's "Done when".
expect 2 "cat projects/x/.env" "$(bash_call 'cat projects/x/.env')"
expect 0 "cp .env.example .env.test" "$(bash_call 'cp .env.example .env.test')"
expect 2 "Edit scripts/previews.sh" "$(edit_call Edit "$project/scripts/previews.sh")"
expect 0 "Edit projects/x/src/a.ts" "$(edit_call Edit "$project/projects/x/src/a.ts")"

# Secret names: .env and .env.local (and .env.<mode>.local), wherever they sit in the command.
expect 2 "cat .env.local" "$(bash_call 'cat .env.local')"
expect 2 ".env.production.local in quotes" "$(bash_call 'grep KEY "apps/web/.env.production.local"')"
expect 2 "redirect from .env" "$(bash_call 'wc -l <.env')"
expect 2 "a glob that matches .env" "$(bash_call 'cat projects/x/.env*')"
expect 2 ".env on a later line" "$(bash_call $'ls\nsource .env')"
expect 0 "cat .env.example" "$(bash_call 'cat projects/x/.env.example')"

# Ordinary commands that only contain the letters "env".
expect 0 "git push" "$(bash_call 'git push -u origin repo/x')"
expect 0 "printenv" "$(bash_call 'printenv PATH')"
expect 0 "env" "$(bash_call 'env | sort')"
expect 0 ".venv/bin/python" "$(bash_call '.venv/bin/python -m pytest')"
expect 0 "uv venv" "$(bash_call 'uv venv')"
expect 0 "environment.yml" "$(bash_call 'cat environment.yml')"
expect 0 ".envrc" "$(bash_call 'cat .envrc')"

# Edits and writes to the repo's tooling.
expect 2 "Write .github/workflows/x.yml" "$(edit_call Write "$project/.github/workflows/x.yml")"
expect 2 "relative Edit scripts/a.sh" "$(edit_call Edit 'scripts/a.sh')"
expect 2 "Edit that climbs back into scripts/" "$(edit_call Edit "$project/projects/x/../../scripts/a.sh")"
expect 2 "MultiEdit scripts/a.sh" "$(edit_call MultiEdit "$project/scripts/a.sh")"
expect 2 "NotebookEdit under .github/" \
  "$(jq -cn --arg p "$project/.github/n.ipynb" '{tool_name: "NotebookEdit", tool_input: {notebook_path: $p}}')"
expect 0 "Edit projects/x/scripts/a.sh (a project's own scripts)" "$(edit_call Edit "$project/projects/x/scripts/a.sh")"
expect 0 "Edit outside the repo" "$(edit_call Edit /elsewhere/scripts/a.sh)"
expect 0 "Edit scripts-old/a.sh" "$(edit_call Edit "$project/scripts-old/a.sh")"

# A session started in a project folder: the guard still protects the root's tooling, and the
# project's own scripts/ stays editable.
in_project=CLAUDE_PROJECT_DIR="$root/projects/x"
expect 2 "project session: cat .env" "$(bash_call 'cat .env')" "$in_project"
expect 0 "project session: Edit projects/x/scripts/x.sh" \
  "$(edit_call Edit "$root/projects/x/scripts/x.sh")" "$in_project"
expect 0 "project session: relative Edit scripts/x.sh (the project's)" \
  "$(edit_call Edit 'scripts/x.sh')" "$in_project"
expect 2 "project session: Edit root scripts/x.sh" "$(edit_call Edit "$root/scripts/x.sh")" "$in_project"
expect 2 "project session: relative Edit ../../scripts/x.sh" \
  "$(edit_call Edit '../../scripts/x.sh')" "$in_project"
expect 2 "project session: Write root .github/x.yml" \
  "$(edit_call Write "$root/.github/x.yml")" "$in_project"
expect 0 "project session: Edit projects/x/.github/x.yml" \
  "$(edit_call Edit "$root/projects/x/.github/x.yml")" "$in_project"

# The switch turns off only the tooling block.
on=AI_PROJECTS_ALLOW_INFRA_EDITS=1
expect 0 "switch on: Edit scripts/previews.sh" "$(edit_call Edit "$project/scripts/previews.sh")" "$on"
expect 0 "switch on: Write .github/x.yml" "$(edit_call Write "$project/.github/x.yml")" "$on"
expect 2 "switch on: cat .env still blocked" "$(bash_call 'cat projects/x/.env')" "$on"

# Input the hook can't read is blocked; tools it doesn't guard pass.
expect 2 "stdin is not JSON" 'not json'
expect 2 "stdin is empty" ''
expect 2 "two JSON values on stdin" '{"tool_name": "Read"} {"tool_name": "Bash", "tool_input": {"command": "ls"}}'
expect 2 "no tool_name" '{"tool_input": {"command": "ls"}}'
expect 2 "Bash with no command" '{"tool_name": "Bash", "tool_input": {}}'
expect 2 "Bash command is not a string" '{"tool_name": "Bash", "tool_input": {"command": 3}}'
expect 2 "Edit with no file_path" '{"tool_name": "Edit", "tool_input": {"old_string": "a"}}'
expect 0 "Read passes (the deny rules cover it)" '{"tool_name": "Read", "tool_input": {"file_path": ".env"}}'
expect 0 "Glob passes" '{"tool_name": "Glob", "tool_input": {"pattern": "**/*.ts"}}'
expect 2 "Edit with CLAUDE_PROJECT_DIR empty" "$(edit_call Edit 'scripts/a.sh')" CLAUDE_PROJECT_DIR=
expect 2 "NaN in the input" '{"tool_name": "Bash", "tool_input": {"command": "ls"}, "extra": NaN}'
expect 2 "Infinity in the input" '{"tool_name": "Bash", "tool_input": {"command": "ls", "timeout": Infinity}}'

# The hook command in .claude/settings.json finds the repo root from the session's folder, so the
# same file works when a project's settings.json links to it. It runs in a throwaway git repo
# holding a copy of the hook. If it can't find the root, it blocks the call: no check is unsafe.
hook_command="$(jq -er '.hooks.PreToolUse[0].hooks[0].command' "$root/.claude/settings.json")"
fake="$(mktemp -d)"
trap 'rm -rf "$fake"' EXIT
git init -q "$fake/repo"
mkdir -p "$fake/repo/.claude/hooks" "$fake/repo/projects/x" "$fake/not-a-repo"
cp "$hook" "$fake/repo/.claude/hooks/guard.sh"
# expect_command <code> <description> <session folder> <stdin JSON>: runs the settings.json hook
# command as Claude Code does, through a shell, from the session's folder.
expect_command() {
  local want=$1 what=$2 dir=$3 input=$4 got=0
  (cd "$dir" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$dir" \
    sh -c "$hook_command" <<<"$input" >/dev/null 2>&1) || got=$?
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (exit %s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected exit %s, got %s\n' "$what" "$want" "$got"
    failures=$((failures + 1))
  fi
}
expect_command 2 "hook command, project session: cat .env" "$fake/repo/projects/x" "$(bash_call 'cat .env')"
expect_command 0 "hook command, project session: ls" "$fake/repo/projects/x" "$(bash_call 'ls')"
expect_command 0 "hook command, project session: Edit its scripts/x.sh" \
  "$fake/repo/projects/x" "$(edit_call Edit "$fake/repo/projects/x/scripts/x.sh")"
expect_command 2 "hook command, project session: Edit root scripts/x.sh" \
  "$fake/repo/projects/x" "$(edit_call Edit "$fake/repo/scripts/x.sh")"
expect_command 2 "hook command, root session: cat .env" "$fake/repo" "$(bash_call 'cat .env')"
expect_command 2 "hook command, root not found: cat .env" "$fake/not-a-repo" "$(bash_call 'cat .env')"

# The same repo reached through a symlinked path (as when a home folder or checkout is linked).
# git gives the hook the physical root while Claude Code gives the linked $CLAUDE_PROJECT_DIR, so
# the guard must resolve both sides the same way before comparing them. The root's scripts/
# exists here and .github/ doesn't, so a target under a missing folder is covered too.
ln -s repo "$fake/link"
mkdir -p "$fake/repo/scripts"
ln -s ../../scripts "$fake/repo/projects/x/tooling"
ln -s loop "$fake/repo/projects/x/loop"
for session in "$fake/link" "$fake/link/projects/x"; do
  name='linked root session' rel=''
  [[ $session == */x ]] && name='linked project session' rel=../../
  for target in scripts/a.sh .github/workflows/x.yml; do
    expect_command 2 "$name: relative Edit of root $target" "$session" "$(edit_call Edit "$rel$target")"
    expect_command 2 "$name: Edit of linked root $target" "$session" "$(edit_call Edit "$fake/link/$target")"
    expect_command 2 "$name: Edit of physical root $target" "$session" "$(edit_call Edit "$fake/repo/$target")"
  done
  for target in "$fake/link/projects/x/scripts/x.sh" "$fake/repo/projects/x/scripts/x.sh"; do
    expect_command 0 "$name: Edit of the project's own ${target#"$fake"/}" "$session" "$(edit_call Edit "$target")"
  done
  expect_command 2 "$name: Edit through a link into root scripts/" \
    "$session" "$(edit_call Edit "$fake/link/projects/x/tooling/a.sh")"
  expect_command 2 "$name: Edit through a link loop (can't be resolved)" \
    "$session" "$(edit_call Edit "$fake/link/projects/x/loop/a.sh")"
done
expect_command 0 "linked project session: relative Edit of its own scripts/x.sh" \
  "$fake/link/projects/x" "$(edit_call Edit scripts/x.sh)"
expect_command 0 "linked root session: relative Edit of projects/x/scripts/x.sh" \
  "$fake/link" "$(edit_call Edit projects/x/scripts/x.sh)"
# guard.sh run by its linked relative path (not through git) finds the same root, even with a
# CDPATH that holds another folder with a .claude/hooks/ in it.
mkdir -p "$fake/decoy/.claude/hooks"
got=0
(cd "$fake/link" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$fake/link" \
  CDPATH="$fake/decoy" .claude/hooks/guard.sh <<<"$(edit_call Edit scripts/a.sh)" >/dev/null 2>&1) || got=$?
if [[ $got == 2 ]]; then
  echo "ok   guard.sh by its linked relative path, CDPATH set: relative Edit scripts/a.sh (exit 2)"
else
  echo "FAIL guard.sh by its linked relative path, CDPATH set: expected exit 2, got $got"
  failures=$((failures + 1))
fi

# Each project's settings.json is a link to the root file, so a session started in a project
# folder gets the same rules and hook.
for project_dir in "$root"/projects/*/; do
  link="${project_dir}.claude/settings.json"
  if [[ -L $link && $(readlink "$link") == ../../../.claude/settings.json ]]; then
    printf 'ok   %s links to the root settings\n' "${link#"$root"/}"
  else
    printf 'FAIL %s is not a link to ../../../.claude/settings.json\n' "${link#"$root"/}"
    failures=$((failures + 1))
  fi
done

# Without jq the hook can't check anything, so it lets every call through, as having no hook
# would, and warns on stderr. PATH holds bash and cat only.
nojq="$(mktemp -d)"
trap 'rm -rf "$fake" "$nojq"' EXIT
ln -s "$(command -v bash)" "$(command -v cat)" "$nojq/"
for call in 'git push -u origin repo/x' 'cat .env'; do
  got=0
  warning="$(env PATH="$nojq" CLAUDE_PROJECT_DIR="$project" "$hook" <<<"$(bash_call "$call")" 2>&1 >/dev/null)" || got=$?
  if [[ $got == 0 && $warning == *"guard is off"*"jq"* ]]; then
    printf 'ok   no jq: %s passes with a warning\n' "$call"
  else
    printf 'FAIL no jq: %s: expected exit 0 and a warning, got %s and "%s"\n' "$call" "$got" "$warning"
    failures=$((failures + 1))
  fi
done

echo
if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "All checks passed"
