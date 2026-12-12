#!/usr/bin/env bash
# Tests .claude/hooks/guard.sh by feeding it fake PreToolUse calls on stdin and checking the exit
# code: 2 blocks the tool call, 0 lets it run. Run: scripts/tests/guard.test.sh
set -euo pipefail

hook="$(cd "$(dirname "$0")/../.." && pwd)/.claude/hooks/guard.sh"
project=/work/repo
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
expect 0 "Edit outside the project dir" "$(edit_call Edit /elsewhere/scripts/a.sh)"
expect 0 "Edit scripts-old/a.sh" "$(edit_call Edit "$project/scripts-old/a.sh")"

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

# Without jq the hook can't check anything, so it lets every call through, as having no hook
# would, and warns on stderr. PATH holds bash and cat only.
nojq="$(mktemp -d)"
trap 'rm -rf "$nojq"' EXIT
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
