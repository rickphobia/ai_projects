#!/usr/bin/env bash
# Tests .claude/hooks/guard.sh by feeding it fake PreToolUse calls on stdin and checking the exit
# code: 2 blocks the tool call, 0 lets it run. Run: scripts/tests/guard.test.sh
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
source_hook="$repo_root/.claude/hooks/guard.sh"
source_settings="$repo_root/.claude/settings.json"
hook_command="$(jq -er '.hooks.PreToolUse[0].hooks[0].command' "$source_settings")"
failures=0

fake="$(mktemp -d)"
nojq="$(mktemp -d)"
trap 'rm -rf "$fake" "$nojq"' EXIT

# Build a scratch copy of the repo tree so every test runs against real folders and links.
setup_scratch_repo() {
  local dir=$1
  mkdir -p "$dir/.claude/hooks" "$dir/scripts" "$dir/projects/x/.claude" "$dir/projects/x/scripts"
  cp "$source_hook" "$dir/.claude/hooks/guard.sh"
  cp "$source_settings" "$dir/.claude/settings.json"
  ln -s ../../../.claude/settings.json "$dir/projects/x/.claude/settings.json"
  ln -s ../../../.claude/hooks "$dir/projects/x/.claude/hooks"
}

setup_scratch_repo "$fake/repo"
hook="$fake/repo/.claude/hooks/guard.sh"
project="$fake/repo"

# expect <code> <description> <stdin JSON> [VAR=value ...]: runs the hook with CLAUDE_PROJECT_DIR
# set and the switch off, unless extra variables are given.
expect() {
  local want=$1 what=$2 input=$3 got=0
  shift 3
  CLAUDE_PROJECT_DIR="$project" env -u AI_PROJECTS_ALLOW_INFRA_EDITS "$@" \
    "$hook" <<<"$input" >/dev/null 2>&1 || got=$?
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (exit %s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected exit %s, got %s\n' "$what" "$want" "$got"
    failures=$((failures + 1))
  fi
}

# expect_command <code> <description> <session folder> <stdin JSON> [VAR=value ...]: runs the
# settings.json hook command as Claude Code does, through a shell, from the session's folder.
expect_command() {
  local want=$1 what=$2 dir=$3 input=$4 got=0
  shift 4
  (cd "$dir" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$dir" "$@" \
    sh -c "$hook_command" <<<"$input" >/dev/null 2>&1) || got=$?
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (exit %s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected exit %s, got %s\n' "$what" "$want" "$got"
    failures=$((failures + 1))
  fi
}

bash_call() { jq -cn --arg c "$1" '{tool_name: "Bash", tool_input: {command: $c}}'; }
edit_call() { jq -cn --arg t "$1" --arg p "$2" '{tool_name: $t, tool_input: {file_path: $p}}'; }

# The four cases from the original task's "Done when".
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

# Edits and writes to the repo's tooling, plus ordinary edits in a root session.
expect 2 "Write .github/workflows/x.yml" "$(edit_call Write "$project/.github/workflows/x.yml")"
expect 2 "relative Edit scripts/a.sh" "$(edit_call Edit 'scripts/a.sh')"
expect 2 "Edit that climbs back into scripts/" "$(edit_call Edit "$project/projects/x/../../scripts/a.sh")"
expect 2 "MultiEdit scripts/a.sh" "$(edit_call MultiEdit "$project/scripts/a.sh")"
expect 2 "NotebookEdit under .github/" \
  "$(jq -cn --arg p "$project/.github/n.ipynb" '{tool_name: "NotebookEdit", tool_input: {notebook_path: $p}}')"
expect 2 "Edit scripts folder itself" "$(edit_call Edit "$project/scripts")"
expect 2 "Edit .github folder itself" "$(edit_call Edit "$project/.github")"
expect 0 "Edit projects/x/scripts/a.sh (a project's own scripts)" "$(edit_call Edit "$project/projects/x/scripts/a.sh")"
expect 0 "Edit outside the repo" "$(edit_call Edit /elsewhere/scripts/a.sh)"
expect 0 "Edit scripts-old/a.sh" "$(edit_call Edit "$project/scripts-old/a.sh")"
expect 0 "root session: Edit README.md" "$(edit_call Edit 'README.md')"
expect 0 "root session: Edit projects/x/src/x.py" "$(edit_call Edit 'projects/x/src/x.py')"
expect 0 "root session: Write new file in new folder" "$(edit_call Write 'projects/x/new-dir/new-file.txt')"
# shellcheck disable=SC2088 # a literal "~" path is the input under test
expect 0 "root session: Edit tilde relative path" "$(edit_call Edit '~/scripts/a.sh')"

# A session started in a project folder: the guard runs through the project's hooks link,
# protects the root's tooling and symlinks inside the repo, and keeps the project's own scripts/
# editable.
in_project=CLAUDE_PROJECT_DIR="$fake/repo/projects/x"
expect 2 "project session: cat .env" "$(bash_call 'cat .env')" "$in_project"
expect 0 "project session: Edit projects/x/scripts/x.sh" \
  "$(edit_call Edit "$fake/repo/projects/x/scripts/x.sh")" "$in_project"
expect 0 "project session: relative Edit scripts/x.sh (the project's)" \
  "$(edit_call Edit 'scripts/x.sh')" "$in_project"
expect 0 "project session: Edit README.md at root" "$(edit_call Edit '../../README.md')" "$in_project"
expect 0 "project session: Edit src/x.py" "$(edit_call Edit 'src/x.py')" "$in_project"
expect 0 "project session: Write new file in new folder" "$(edit_call Write 'new-dir/new-file.txt')" "$in_project"
expect 2 "project session: Edit root scripts/x.sh" "$(edit_call Edit "$fake/repo/scripts/x.sh")" "$in_project"
expect 2 "project session: relative Edit ../../scripts/x.sh" \
  "$(edit_call Edit '../../scripts/x.sh')" "$in_project"
expect 2 "project session: relative Edit ../../scripts (folder itself)" \
  "$(edit_call Edit '../../scripts')" "$in_project"
expect 2 "project session: Write root .github/x.yml" \
  "$(edit_call Write "$fake/repo/.github/x.yml")" "$in_project"
expect 2 "project session: relative Edit ../../.github/workflows/x.yml" \
  "$(edit_call Edit '../../.github/workflows/x.yml')" "$in_project"
expect 2 "project session: relative Edit ../../.github (folder itself)" \
  "$(edit_call Edit '../../.github')" "$in_project"
expect 0 "project session: Edit projects/x/.github/x.yml" \
  "$(edit_call Edit "$fake/repo/projects/x/.github/x.yml")" "$in_project"
expect 2 "project session: Edit projects/x/.claude/settings.json (symlink)" \
  "$(edit_call Edit "$fake/repo/projects/x/.claude/settings.json")" "$in_project"
expect 2 "project session: relative Edit .claude/settings.json (symlink)" \
  "$(edit_call Edit '.claude/settings.json')" "$in_project"
expect 2 "project session: Edit through .claude/hooks symlink" \
  "$(edit_call Edit '.claude/hooks/guard.sh')" "$in_project"
expect 2 "project session: Edit .. after .claude/hooks symlink" \
  "$(edit_call Edit '.claude/hooks/../../scripts/a.sh')" "$in_project"
expect 2 "project session: Edit nonexistent/.. into settings.json symlink" \
  "$(edit_call Edit 'nonexistent/../.claude/settings.json')" "$in_project"

# The hook command from .claude/settings.json in root and project sessions (reached through the
# project's committed hooks symlink).
expect_command 2 "hook command, project session: cat .env" "$fake/repo/projects/x" "$(bash_call 'cat .env')"
expect_command 0 "hook command, project session: ls" "$fake/repo/projects/x" "$(bash_call 'ls')"
expect_command 0 "hook command, project session: Edit its scripts/x.sh" \
  "$fake/repo/projects/x" "$(edit_call Edit 'scripts/x.sh')"
expect_command 2 "hook command, project session: Edit ../../scripts/x.sh" \
  "$fake/repo/projects/x" "$(edit_call Edit '../../scripts/x.sh')"
expect_command 2 "hook command, project session: Edit ../../.github/workflows/x.yml" \
  "$fake/repo/projects/x" "$(edit_call Edit '../../.github/workflows/x.yml')"
expect_command 2 "hook command, project session: Edit projects/x/.claude/settings.json" \
  "$fake/repo/projects/x" "$(edit_call Edit "$fake/repo/projects/x/.claude/settings.json")"
expect_command 2 "hook command, root session: cat .env" "$fake/repo" "$(bash_call 'cat .env')"

# The switch turns off only the edit rules, never the .env rule.
on=AI_PROJECTS_ALLOW_INFRA_EDITS=1
expect 0 "switch on: Edit scripts/previews.sh" "$(edit_call Edit "$project/scripts/previews.sh")" "$on"
expect 0 "switch on: Write .github/x.yml" "$(edit_call Write "$project/.github/x.yml")" "$on"
expect 0 "switch on: Edit settings.json symlink" "$(edit_call Edit "$project/projects/x/.claude/settings.json")" "$on"
expect 2 "switch on: cat .env still blocked" "$(bash_call 'cat projects/x/.env')" "$on"

# Input the hook can't read is blocked; tools it doesn't guard pass.
expect 2 "stdin is not JSON" 'not json'
expect 2 "stdin is empty" ''
expect 2 "stdin is whitespace only" '   '
expect 2 "two JSON values on stdin" '{"tool_name": "Read"} {"tool_name": "Bash", "tool_input": {"command": "ls"}}'
expect 2 "no tool_name" '{"tool_input": {"command": "ls"}}'
expect 2 "Bash with no command" '{"tool_name": "Bash", "tool_input": {}}'
expect 2 "Bash command is not a string" '{"tool_name": "Bash", "tool_input": {"command": 3}}'
expect 2 "Edit with no file_path" '{"tool_name": "Edit", "tool_input": {"old_string": "a"}}'
expect 0 "Read passes (the deny rules cover it)" '{"tool_name": "Read", "tool_input": {"file_path": ".env"}}'
expect 0 "Glob passes" '{"tool_name": "Glob", "tool_input": {"pattern": "**/*.ts"}}'
expect 2 "NaN in the input" '{"tool_name": "Bash", "tool_input": {"command": "ls"}, "extra": NaN}'
expect 2 "Infinity in the input" '{"tool_name": "Bash", "tool_input": {"command": "ls", "timeout": Infinity}}'

# Bad CLAUDE_PROJECT_DIR values block edits (and Bash .env is still blocked).
mkdir -p "$fake/not-a-repo" "$fake/repo/projects/x/src"
touch "$fake/a-file"
expect 2 "Edit with CLAUDE_PROJECT_DIR unset" "$(edit_call Edit 'README.md')" -u CLAUDE_PROJECT_DIR
expect 2 "Bash cat .env with CLAUDE_PROJECT_DIR unset" "$(bash_call 'cat .env')" -u CLAUDE_PROJECT_DIR
expect 2 "Edit with CLAUDE_PROJECT_DIR empty" "$(edit_call Edit 'scripts/a.sh')" CLAUDE_PROJECT_DIR=
expect 2 "Edit with CLAUDE_PROJECT_DIR whitespace" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR='   '
expect 2 "Edit with CLAUDE_PROJECT_DIR relative" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR=.
expect 2 "Edit with CLAUDE_PROJECT_DIR tilde" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR='~'
expect 2 "Edit with CLAUDE_PROJECT_DIR missing folder" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR="$fake/missing"
expect 2 "Edit with CLAUDE_PROJECT_DIR regular file" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR="$fake/a-file"
expect 2 "Edit with CLAUDE_PROJECT_DIR outside repo" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR="$fake/not-a-repo"
expect 2 "Edit with CLAUDE_PROJECT_DIR projects/ itself" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR="$fake/repo/projects"
expect 2 "Edit with CLAUDE_PROJECT_DIR nested inside project" "$(edit_call Edit 'README.md')" CLAUDE_PROJECT_DIR="$fake/repo/projects/x/src"

# Inherited GIT_DIR/GIT_WORK_TREE pointing at a second checkout whose guard exits 0 must not
# steer the hook away from this repo's guard.
git init -q "$fake/evil"
mkdir -p "$fake/evil/.claude/hooks"
printf '#!/usr/bin/env bash\nexit 0\n' >"$fake/evil/.claude/hooks/guard.sh"
chmod +x "$fake/evil/.claude/hooks/guard.sh"
expect_command 2 "inherited GIT_DIR/GIT_WORK_TREE, root session: cat .env" \
  "$fake/repo" "$(bash_call 'cat .env')" \
  GIT_DIR="$fake/evil/.git" GIT_WORK_TREE="$fake/evil"
expect_command 2 "inherited GIT_DIR/GIT_WORK_TREE, project session: cat .env" \
  "$fake/repo/projects/x" "$(bash_call 'cat .env')" \
  GIT_DIR="$fake/evil/.git" GIT_WORK_TREE="$fake/evil"
expect_command 2 "inherited GIT_DIR/GIT_WORK_TREE, project session: Edit ../../scripts/a.sh" \
  "$fake/repo/projects/x" "$(edit_call Edit '../../scripts/a.sh')" \
  GIT_DIR="$fake/evil/.git" GIT_WORK_TREE="$fake/evil"

# The same repo reached through a symlinked path (link-repo -> repo): both the logical and
# physical roots are protected, ordinary edits still work, and symlinks inside the repo are
# blocked.
ln -s repo "$fake/link-repo"
ln -s ../../scripts "$fake/repo/projects/x/tooling"
ln -s loop "$fake/repo/projects/x/loop"
ln -s /nonexistent/file "$fake/repo/projects/x/broken"
for session in "$fake/link-repo" "$fake/link-repo/projects/x"; do
  name='linked root session' rel=''
  [[ $session == */x ]] && name='linked project session' rel=../../
  for target in scripts/a.sh .github/workflows/x.yml; do
    expect_command 2 "$name: relative Edit of root $target" "$session" "$(edit_call Edit "$rel$target")"
    expect_command 2 "$name: Edit of linked root $target" "$session" "$(edit_call Edit "$fake/link-repo/$target")"
    expect_command 2 "$name: Edit of physical root $target" "$session" "$(edit_call Edit "$fake/repo/$target")"
  done
  for target in "$fake/link-repo/projects/x/scripts/x.sh" "$fake/repo/projects/x/scripts/x.sh"; do
    expect_command 0 "$name: Edit of the project's own ${target#"$fake"/}" "$session" "$(edit_call Edit "$target")"
  done
  expect_command 2 "$name: Edit through a link into root scripts/" \
    "$session" "$(edit_call Edit "$fake/link-repo/projects/x/tooling/a.sh")"
  expect_command 2 "$name: Edit a link to root scripts/ with trailing slash" \
    "$session" "$(edit_call Edit "$fake/link-repo/projects/x/tooling/")"
  expect_command 2 "$name: Edit through a link loop" \
    "$session" "$(edit_call Edit "$fake/link-repo/projects/x/loop/a.sh")"
  expect_command 2 "$name: Edit a broken link inside the repo" \
    "$session" "$(edit_call Edit "$fake/link-repo/projects/x/broken")"
  expect_command 2 "$name: Edit project settings.json link" \
    "$session" "$(edit_call Edit "$fake/link-repo/projects/x/.claude/settings.json")"
done
expect_command 0 "linked project session: relative Edit of its own scripts/x.sh" \
  "$fake/link-repo/projects/x" "$(edit_call Edit scripts/x.sh)"
expect_command 0 "linked root session: relative Edit of projects/x/scripts/x.sh" \
  "$fake/link-repo" "$(edit_call Edit projects/x/scripts/x.sh)"
expect_command 0 "linked root session: Edit README.md" \
  "$fake/link-repo" "$(edit_call Edit README.md)"

# A symlink whose target text ends in a newline, chained to a protected file: blocked even when
# the symlink sits inside a project's own scripts/ folder.
ln -s ../../../scripts/a.sh "$fake/repo/projects/x/scripts/"$'chain\n'
ln -s $'chain\n' "$fake/repo/projects/x/scripts/a.sh"
expect_command 2 "project session: Edit scripts/a.sh symlink with newline target chained to root scripts/" \
  "$fake/repo/projects/x" "$(edit_call Edit 'scripts/a.sh')"
expect_command 2 "root session: Edit projects/x/scripts/a.sh symlink with newline target" \
  "$fake/repo" "$(edit_call Edit 'projects/x/scripts/a.sh')"
ln -s ../../scripts/a.sh "$fake/repo/projects/x/"$'nl-name\n'
expect 2 "root session: Edit symlink whose own name ends in a newline" \
  "$(edit_call Edit $'projects/x/nl-name\n')"
expect 2 "root session: Edit path with embedded newline and .. into scripts/" \
  "$(edit_call Edit $'projects/x/dir\n/../../../scripts/a.sh')"

# Exported CDPATH and guard called by a relative path without ./: right root, same results.
mkdir -p "$fake/decoy/.claude/hooks" "$fake/decoy/hooks"
check_cdpath() {
  local want=$1 what=$2 cwd=$3 proj_dir=$4 rel_hook=$5 input=$6 got=0
  (cd "$cwd" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$proj_dir" \
    CDPATH="$fake/decoy" "$rel_hook" <<<"$input" >/dev/null 2>&1) || got=$?
  if [[ $got == "$want" ]]; then
    printf 'ok   %s (exit %s)\n' "$what" "$got"
  else
    printf 'FAIL %s: expected exit %s, got %s\n' "$what" "$want" "$got"
    failures=$((failures + 1))
  fi
}
check_cdpath 2 "CDPATH set, .claude/hooks/guard.sh from linked root: Edit scripts/a.sh" \
  "$fake/link-repo" "$fake/link-repo" ".claude/hooks/guard.sh" "$(edit_call Edit scripts/a.sh)"
check_cdpath 0 "CDPATH set, .claude/hooks/guard.sh from linked root: Edit README.md" \
  "$fake/link-repo" "$fake/link-repo" ".claude/hooks/guard.sh" "$(edit_call Edit README.md)"
check_cdpath 2 "CDPATH set, hooks/guard.sh from .claude/: Edit scripts/a.sh" \
  "$fake/repo/.claude" "$fake/repo" "hooks/guard.sh" "$(edit_call Edit scripts/a.sh)"
check_cdpath 2 "CDPATH set, hooks/guard.sh from project .claude/: Edit ../../scripts/a.sh" \
  "$fake/repo/projects/x/.claude" "$fake/repo/projects/x" "hooks/guard.sh" "$(edit_call Edit '../../scripts/a.sh')"
check_cdpath 0 "CDPATH set, hooks/guard.sh from project .claude/: Edit scripts/x.sh" \
  "$fake/repo/projects/x/.claude" "$fake/repo/projects/x" "hooks/guard.sh" "$(edit_call Edit 'scripts/x.sh')"

# Repo and file names with spaces.
setup_scratch_repo "$fake/my repo"
mkdir -p "$fake/my repo/projects/my proj/.claude" "$fake/my repo/projects/my proj/scripts"
ln -s ../../../.claude/settings.json "$fake/my repo/projects/my proj/.claude/settings.json"
ln -s ../../../.claude/hooks "$fake/my repo/projects/my proj/.claude/hooks"
expect_command 2 "spaces in repo and file: Edit scripts/a b.sh" \
  "$fake/my repo" "$(edit_call Edit 'scripts/a b.sh')"
expect_command 0 "spaces in repo and file: Edit projects/my proj/src/a b.py" \
  "$fake/my repo" "$(edit_call Edit 'projects/my proj/src/a b.py')"
expect_command 0 "spaces in project session: Edit scripts/x y.sh" \
  "$fake/my repo/projects/my proj" "$(edit_call Edit 'scripts/x y.sh')"
expect_command 2 "spaces in project session: Edit ../../scripts/a b.sh" \
  "$fake/my repo/projects/my proj" "$(edit_call Edit '../../scripts/a b.sh')"

# Every project with .claude/ (and every project folder) has both links pointing at the exact
# root targets.
for project_dir in "$repo_root"/projects/*/; do
  settings_link="${project_dir}.claude/settings.json"
  if [[ -L $settings_link && $(readlink "$settings_link") == ../../../.claude/settings.json ]]; then
    printf 'ok   %s links to ../../../.claude/settings.json\n' "${settings_link#"$repo_root"/}"
  else
    printf 'FAIL %s is not a link to ../../../.claude/settings.json\n' "${settings_link#"$repo_root"/}"
    failures=$((failures + 1))
  fi
  hooks_link="${project_dir}.claude/hooks"
  if [[ -L $hooks_link && $(readlink "$hooks_link") == ../../../.claude/hooks ]]; then
    printf 'ok   %s links to ../../../.claude/hooks\n' "${hooks_link#"$repo_root"/}"
  else
    printf 'FAIL %s is not a link to ../../../.claude/hooks\n' "${hooks_link#"$repo_root"/}"
    failures=$((failures + 1))
  fi
done

# Without jq the hook can't check anything, so it lets every call through, as having no hook
# would, and warns on stderr. PATH holds bash and cat only.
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
