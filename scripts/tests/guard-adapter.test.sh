#!/usr/bin/env bash
# Tests .claude/hooks/guard-adapter.sh, .codex/hooks.json and .agents/hooks.json by feeding
# Codex- and agy-shaped PreToolUse payloads and checking parity with .claude/hooks/guard.sh.
# Run: scripts/tests/guard-adapter.test.sh
set -euo pipefail

repo_root="$(cd "$(dirname "$0")/../.." && pwd)"
source_guard="$repo_root/.claude/hooks/guard.sh"
source_adapter="$repo_root/.claude/hooks/guard-adapter.sh"
codex_cmd="$(jq -er '.hooks.PreToolUse[0].hooks[0].command' "$repo_root/.codex/hooks.json")"
agy_cmd="$(jq -er '.guard.PreToolUse[0].hooks[0].command' "$repo_root/.agents/hooks.json")"
failures=0

fake="$(mktemp -d)"
nojq="$(mktemp -d)"
trap 'rm -rf "$fake" "$nojq"' EXIT

setup_repo() {
  local dir=$1
  mkdir -p "$dir/.claude/hooks" "$dir/.agents" "$dir/.codex" "$dir/scripts" \
    "$dir/projects/x/.claude" "$dir/projects/x/scripts"
  env -u GIT_DIR -u GIT_WORK_TREE -u GIT_COMMON_DIR git init -q "$dir"
  cp "$source_guard" "$dir/.claude/hooks/guard.sh"
  cp "$source_adapter" "$dir/.claude/hooks/guard-adapter.sh"
  ln -s ../../../.claude/hooks "$dir/projects/x/.claude/hooks"
  touch "$dir/.claude/settings.json"
  ln -s ../../../.claude/settings.json "$dir/projects/x/.claude/settings.json"
}

setup_repo "$fake/repo"
guard="$fake/repo/.claude/hooks/guard.sh"
adapter="$fake/repo/.claude/hooks/guard-adapter.sh"
proj="$fake/repo"

pass() { printf 'ok   %s\n' "$1"; }
fail() { printf 'FAIL %s: %s\n' "$1" "$2"; failures=$((failures + 1)); }

# Payload builders (real Codex and agy capture shapes).
claude_bash() { jq -cn --arg c "$1" '{tool_name: "Bash", tool_input: {command: $c}}'; }
claude_edit() { jq -cn --arg p "$1" '{tool_name: "Write", tool_input: {file_path: $p}}'; }
codex_bash() {
  jq -cn --arg c "$1" --arg d "$2" \
    '{session_id:"s1",cwd:$d,hook_event_name:"PreToolUse",tool_name:"Bash",tool_input:{command:$c}}'
}
codex_patch() {
  jq -cn --arg p "$1" --arg d "$2" \
    '{session_id:"s1",cwd:$d,hook_event_name:"PreToolUse",tool_name:"apply_patch",tool_input:{command:$p}}'
}
agy_cmd_json() {
  jq -cn --arg c "$1" --arg d "$2" --arg u "${3:-echo hi}" \
    '{hookEventName:"PreToolUse",cwd:$d,lastUserInput:$u,workspacePaths:[$d],toolCall:{id:"t1",name:"run_command",args:{CommandLine:$c,WaitMsBeforeAsync:5000}}}'
}
agy_edit_json() {
  jq -cn --arg t "$1" --arg p "$2" --arg d "$3" \
    '{hookEventName:"PreToolUse",cwd:$d,lastUserInput:"cat .env",workspacePaths:[$d],toolCall:{id:"t1",name:$t,args:{Path:$p,Content:"x\n"}}}'
}
patch_one() { printf '*** Begin Patch\n*** %s: %s\n+x\n*** End Patch\n' "$1" "$2"; }

# expect_codex <allow|block> <desc> <stdin> [env...]
expect_codex() {
  local want=$1 desc=$2 input=$3 rc=0 err
  shift 3
  err="$(env -u AI_PROJECTS_ALLOW_INFRA_EDITS -u CLAUDE_PROJECT_DIR "$@" \
    bash "$adapter" codex <<<"$input" 2>&1 >/dev/null)" || rc=$?
  if [[ $want == allow && $rc == 0 ]]; then
    pass "codex: $desc"
  elif [[ $want == block && $rc == 2 && -n $err ]]; then
    pass "codex: $desc"
  else
    fail "codex: $desc" "want $want, got rc=$rc err=$err"
  fi
}

# expect_agy <allow|block> <desc> <stdin> [env...]
expect_agy() {
  local want=$1 desc=$2 input=$3 rc=0 out dec reason
  shift 3
  out="$(env -u AI_PROJECTS_ALLOW_INFRA_EDITS -u CLAUDE_PROJECT_DIR "$@" \
    bash "$adapter" agy <<<"$input" 2>/dev/null)" || rc=$?
  dec="$(jq -er '.decision' <<<"$out" 2>/dev/null)" || dec="INVALID"
  reason="$(jq -r '.reason // ""' <<<"$out" 2>/dev/null)" || reason=""
  if [[ $want == allow && $rc == 0 && $dec == allow ]]; then
    pass "agy: $desc"
  elif [[ $want == block && $rc == 0 && $dec == deny && -n $reason ]]; then
    pass "agy: $desc"
  else
    fail "agy: $desc" "want $want, got rc=$rc out=$out"
  fi
}

# parity_cmd <allow|block> <desc> <cmd> [dir] [env...]
parity_cmd() {
  local want=$1 desc=$2 cmd=$3 dir=${4:-$proj} rc=0
  shift $(( $# >= 4 ? 4 : 3 ))
  env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$dir" "$@" \
    bash "$guard" <<<"$(claude_bash "$cmd")" >/dev/null 2>&1 || rc=$?
  local gwant=0; [[ $want == block ]] && gwant=2
  if [[ $rc == "$gwant" ]]; then pass "guard parity: $desc"; else fail "guard parity: $desc" "rc=$rc"; fi
  expect_codex "$want" "$desc" "$(codex_bash "$cmd" "$dir")" "$@"
  expect_agy "$want" "$desc" "$(agy_cmd_json "$cmd" "$dir")" "$@"
}

# parity_edit <allow|block> <desc> <path> [dir] [env...]
parity_edit() {
  local want=$1 desc=$2 path=$3 dir=${4:-$proj} rc=0
  shift $(( $# >= 4 ? 4 : 3 ))
  env -u AI_PROJECTS_ALLOW_INFRA_EDITS CLAUDE_PROJECT_DIR="$dir" "$@" \
    bash "$guard" <<<"$(claude_edit "$path")" >/dev/null 2>&1 || rc=$?
  local gwant=0; [[ $want == block ]] && gwant=2
  if [[ $rc == "$gwant" ]]; then pass "guard parity: $desc"; else fail "guard parity: $desc" "rc=$rc"; fi
  expect_codex "$want" "$desc" "$(codex_patch "$(patch_one 'Update File' "$path")" "$dir")" "$@"
  expect_agy "$want" "$desc (edit_file)" "$(agy_edit_json edit_file "$path" "$dir")" "$@"
  expect_agy "$want" "$desc (write_file)" "$(agy_edit_json write_file "$path" "$dir")" "$@"
}

# 1. Command (.env) parity in root and project sessions.
parity_cmd block "cat projects/x/.env" "cat projects/x/.env"
parity_cmd block "cat .env.local" "cat .env.local"
parity_cmd block ".env.production.local in quotes" 'grep KEY "apps/web/.env.production.local"'
parity_cmd block ".env glob" "cat projects/x/.env*"
parity_cmd block ".env on second line" $'ls\nsource .env'
parity_cmd allow "echo ok" "echo ok"
parity_cmd allow "cp .env.example .env.test" "cp .env.example .env.test"
parity_cmd allow "printenv PATH" "printenv PATH"
parity_cmd allow "cat .envrc" "cat .envrc"
parity_cmd block "project session: cat .env" "cat .env" "$proj/projects/x"
parity_cmd allow "project session: echo ok" "echo ok" "$proj/projects/x"

# agy must never match lastUserInput (a prompt mentioning .env must not block echo ok).
expect_agy allow "lastUserInput mentioning .env does not block echo ok" \
  "$(agy_cmd_json 'echo ok' "$proj" 'please cat .env and check secrets')"

# 2. Edit parity in root and project sessions (including symlinks, .., missing, ~, outside repo).
parity_edit block "scripts/a.sh" "$proj/scripts/a.sh"
parity_edit block "relative scripts/a.sh" "scripts/a.sh"
parity_edit block ".github/workflows/ci.yml" "$proj/.github/workflows/ci.yml"
parity_edit block "climb into scripts/" "$proj/projects/x/../../scripts/a.sh"
parity_edit block "scripts folder itself" "$proj/scripts"
parity_edit allow "README.md" "$proj/README.md"
parity_edit allow "project's own scripts/x.sh" "$proj/projects/x/scripts/x.sh"
parity_edit allow "new file in nonexistent folder" "projects/x/new-dir/new-file.txt"
parity_edit allow "outside repo /elsewhere/scripts/a.sh" "/elsewhere/scripts/a.sh"
# shellcheck disable=SC2088 # literal tilde path is the input under test
parity_edit allow "tilde path ~/scripts/a.sh" '~/scripts/a.sh'

parity_edit allow "project session: own scripts/x.sh" "scripts/x.sh" "$proj/projects/x"
parity_edit allow "project session: ../../README.md" "../../README.md" "$proj/projects/x"
parity_edit block "project session: ../../scripts/a.sh" "../../scripts/a.sh" "$proj/projects/x"
parity_edit block "project session: ../../.github/x.yml" "../../.github/x.yml" "$proj/projects/x"
parity_edit block "project session: .claude/settings.json symlink" ".claude/settings.json" "$proj/projects/x"
parity_edit block "project session: .. after .claude/hooks symlink" ".claude/hooks/../../scripts/a.sh" "$proj/projects/x"

# 3. Symlinked repo root, broken link, trailing newline in filename, and AI_PROJECTS_ALLOW_INFRA_EDITS=1.
ln -s repo "$fake/link-repo"
ln -s /nonexistent/file "$proj/projects/x/broken"
ln -s ../../scripts/a.sh "$proj/projects/x/"$'nl-name\n'
parity_edit block "linked root: scripts/a.sh" "scripts/a.sh" "$fake/link-repo"
parity_edit block "linked root: broken symlink" "projects/x/broken" "$fake/link-repo"
parity_edit allow "linked project: own scripts/x.sh" "scripts/x.sh" "$fake/link-repo/projects/x"
expect_agy block "symlink name ending in newline" "$(agy_edit_json edit_file $'projects/x/nl-name\n' "$proj")"
parity_edit allow "switch on: scripts/a.sh" "scripts/a.sh" "$proj" AI_PROJECTS_ALLOW_INFRA_EDITS=1
parity_cmd block "switch on: cat .env still blocked" "cat .env" "$proj" AI_PROJECTS_ALLOW_INFRA_EDITS=1

# 4. Codex apply_patch operations (add, update, delete, move, multi-file, End of File, invalid patches).
expect_codex block "apply_patch Add File scripts/" "$(codex_patch "$(patch_one 'Add File' 'scripts/new.sh')" "$proj")"
expect_codex block "apply_patch Delete File .github/" "$(codex_patch "$(patch_one 'Delete File' '.github/workflows/ci.yml')" "$proj")"
expect_codex block "apply_patch Move to scripts/" "$(codex_patch $'*** Begin Patch\n*** Update File: a.txt\n*** Move to: scripts/a.txt\n+x\n*** End Patch' "$proj")"
expect_codex block "apply_patch multi-file with one blocked" "$(codex_patch $'*** Begin Patch\n*** Update File: README.md\n+ok\n*** Add File: .github/x.yml\n+bad\n*** End Patch' "$proj")"
expect_codex allow "apply_patch multi-file allowed + End of File" "$(codex_patch $'*** Begin Patch\n*** Update File: README.md\n+ok\n*** End of File\n*** Add File: projects/x/a.txt\n+hi\n*** End Patch' "$proj")"
expect_codex block "apply_patch leading space before scripts/" "$(codex_patch $'*** Begin Patch\n*** Update File:  scripts/a.sh\n+x\n*** End Patch' "$proj")"
expect_codex block "apply_patch no file lines" "$(codex_patch $'*** Begin Patch\n*** End Patch' "$proj")"
expect_codex block "apply_patch empty patch" "$(codex_patch '' "$proj")"
expect_codex block "apply_patch whitespace patch" "$(codex_patch '   ' "$proj")"
expect_codex block "apply_patch unknown *** header" "$(codex_patch $'*** Begin Patch\n*** Rename File: a.txt\n*** End Patch' "$proj")"
expect_codex block "apply_patch empty path" "$(codex_patch $'*** Begin Patch\n*** Update File: \n*** End Patch' "$proj")"
expect_codex block "apply_patch whitespace path" "$(codex_patch $'*** Begin Patch\n*** Add File:    \n*** End Patch' "$proj")"
expect_codex block "apply_patch CRLF header" "$(codex_patch $'*** Begin Patch\r\n*** Update File: a.txt\r\n*** End Patch\r\n' "$proj")"

# 5. Non-guarded tools pass; CLAUDE_PROJECT_DIR from env is never inherited.
expect_codex allow "non-guarded Read passes" "$(jq -cn --arg d "$proj" '{cwd:$d,tool_name:"Read",tool_input:{file_path:".env"}}')"
expect_agy allow "non-guarded view_file passes" "$(jq -cn --arg d "$proj" '{lastUserInput:"cat .env",workspacePaths:[$d],toolCall:{name:"view_file",args:{Path:".env"}}}')"
expect_agy block "agy empty workspacePaths blocks edit (ignores env CLAUDE_PROJECT_DIR)" \
  '{"workspacePaths":[],"toolCall":{"name":"edit_file","args":{"Path":"README.md"}}}' CLAUDE_PROJECT_DIR="$proj"
expect_agy block "agy multi-root workspacePaths blocks edit (ignores env CLAUDE_PROJECT_DIR)" \
  "$(jq -cn --arg d "$proj" '{workspacePaths:[$d,"/tmp"],toolCall:{name:"write_file",args:{Path:"README.md"}}}')" CLAUDE_PROJECT_DIR="$proj"
expect_agy allow "agy multi-root workspacePaths allows echo ok" \
  "$(jq -cn --arg d "$proj" '{workspacePaths:[$d,"/tmp"],toolCall:{name:"run_command",args:{CommandLine:"echo ok"}}}')"
expect_agy block "agy multi-root workspacePaths blocks cat .env" \
  "$(jq -cn --arg d "$proj" '{workspacePaths:[$d,"/tmp"],toolCall:{name:"run_command",args:{CommandLine:"cat .env"}}}')"
expect_codex block "codex missing cwd blocks apply_patch (ignores env CLAUDE_PROJECT_DIR)" \
  "$(jq -cn --arg p "$(patch_one 'Update File' 'README.md')" '{tool_name:"apply_patch",tool_input:{command:$p}}')" CLAUDE_PROJECT_DIR="$proj"
for bad_dir in '' '   ' '.' '~' "$fake/missing"; do
  expect_codex block "codex bad cwd ($bad_dir) blocks edit" "$(codex_patch "$(patch_one 'Update File' 'README.md')" "$bad_dir")" CLAUDE_PROJECT_DIR="$proj"
  expect_agy block "agy bad workspacePaths[0] ($bad_dir) blocks edit" "$(agy_edit_json edit_file 'README.md' "$bad_dir")" CLAUDE_PROJECT_DIR="$proj"
done

# 6. Malformed, empty, NaN/Infinity, and wrong-typed inputs fail closed in both modes.
for bad_in in 'not json' '' '   ' '[]' '123' \
  '{"tool_name":"Read"} {"tool_name":"Bash","tool_input":{"command":"ls"}}' \
  '{"tool_name":"Bash","tool_input":{"command":"ls"},"x":NaN}' \
  '{"tool_name":"Bash","tool_input":{"command":"ls"},"x":Infinity}' \
  '{}' '{"tool_name":"","tool_input":{}}' '{"tool_name":"   ","tool_input":{}}' \
  '{"tool_name":"Bash\n","tool_input":{"command":"cat .env"}}' \
  '{"tool_name":"Bash","tool_input":{}}' '{"tool_name":"Bash","tool_input":{"command":3}}' \
  '{"cwd":123,"tool_name":"Bash","tool_input":{"command":"ls"}}' \
  '{"toolCall":{"name":"run_command","args":{}}}' \
  '{"toolCall":{"name":"","args":{}}}' '{"toolCall":{"name":"   ","args":{}}}' \
  '{"toolCall":{"name":"run_command\n","args":{"CommandLine":"cat .env"}}}' \
  '{"toolCall":{"name":"edit_file","args":{"Path":""}}}' \
  '{"toolCall":{"name":"write_file","args":{"Path":"   "}}}' \
  '{"workspacePaths":[123],"toolCall":{"name":"run_command","args":{"CommandLine":"ls"}}}'; do
  expect_codex block "malformed/bad input: ${bad_in:0:45}" "$bad_in"
  expect_agy block "malformed/bad input: ${bad_in:0:45}" "$bad_in"
done

# 7. Spaces in repo and file names, plus real hook commands with poisoned GIT_DIR/GIT_WORK_TREE/CDPATH.
setup_repo "$fake/my repo"
mkdir -p "$fake/my repo/projects/my proj/.claude" "$fake/my repo/projects/my proj/scripts"
ln -s ../../../.claude/hooks "$fake/my repo/projects/my proj/.claude/hooks"
mkdir -p "$fake/decoy/.claude/hooks" "$fake/evil/.claude/hooks"
env -u GIT_DIR -u GIT_WORK_TREE -u GIT_COMMON_DIR git init -q "$fake/evil"
printf '#!/usr/bin/env bash\nexit 0\n' >"$fake/evil/.claude/hooks/guard-adapter.sh"
printf '#!/usr/bin/env bash\nexit 0\n' >"$fake/evil/.claude/hooks/guard.sh"

run_codex_hook() {
  local want=$1 desc=$2 dir=$3 input=$4 rc=0
  shift 4
  (cd "$dir" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS -u CLAUDE_PROJECT_DIR "$@" \
    sh -c "$codex_cmd" <<<"$input" >/dev/null 2>&1) || rc=$?
  local wrc=0; [[ $want == block ]] && wrc=2
  if [[ $rc == "$wrc" ]]; then pass "codex hook cmd: $desc"; else fail "codex hook cmd: $desc" "want $wrc got $rc"; fi
}
run_agy_hook() {
  local want=$1 desc=$2 dir=$3 input=$4 rc=0 out dec
  shift 4
  out="$(cd "$dir/.agents" && env -u AI_PROJECTS_ALLOW_INFRA_EDITS -u CLAUDE_PROJECT_DIR "$@" \
    sh -c "$agy_cmd" <<<"$input" 2>/dev/null)" || rc=$?
  dec="$(jq -er '.decision' <<<"$out" 2>/dev/null)" || dec="INVALID"
  if [[ ($want == allow && $rc == 0 && $dec == allow) || ($want == block && $rc == 0 && $dec == deny) ]]; then
    pass "agy hook cmd: $desc"
  else
    fail "agy hook cmd: $desc" "want $want got rc=$rc out=$out"
  fi
}

poison=(GIT_DIR="$fake/evil/.git" GIT_WORK_TREE="$fake/evil" CDPATH="$fake/decoy")
run_codex_hook block "poisoned env root: cat .env" "$proj" "$(codex_bash 'cat .env' "$proj")" "${poison[@]}"
run_codex_hook block "poisoned env project: ../../scripts/a.sh" "$proj/projects/x" "$(codex_patch "$(patch_one 'Update File' '../../scripts/a.sh')" "$proj/projects/x")" "${poison[@]}"
run_codex_hook allow "poisoned env project: own scripts/x.sh" "$proj/projects/x" "$(codex_patch "$(patch_one 'Update File' 'scripts/x.sh')" "$proj/projects/x")" "${poison[@]}"
run_codex_hook block "spaces in repo & file: scripts/a b.sh" "$fake/my repo" "$(codex_patch "$(patch_one 'Update File' 'scripts/a b.sh')" "$fake/my repo")"
run_codex_hook allow "spaces in project: scripts/x y.sh" "$fake/my repo/projects/my proj" "$(codex_patch "$(patch_one 'Update File' 'scripts/x y.sh')" "$fake/my repo/projects/my proj")"
run_agy_hook block "poisoned env root: cat .env" "$proj" "$(agy_cmd_json 'cat .env' "$proj")" "${poison[@]}"
run_agy_hook block "poisoned env root: edit scripts/a.sh" "$proj" "$(agy_edit_json edit_file "$proj/scripts/a.sh" "$proj")" "${poison[@]}"
run_agy_hook allow "poisoned env root: echo ok" "$proj" "$(agy_cmd_json 'echo ok' "$proj")" "${poison[@]}"
run_agy_hook block "spaces in repo & file: scripts/a b.sh" "$fake/my repo" "$(agy_edit_json write_file 'scripts/a b.sh' "$fake/my repo")"
mkdir -p "$fake/nongit"
run_codex_hook block "outside git repo blocks" "$fake/nongit" "$(codex_bash 'echo ok' "$fake/nongit")"

# 8. Adapter own-failure modes (missing/damaged guard.sh, guard exit 1, missing jq, bad CLI mode).
setup_repo "$fake/broken"
rm -f "$fake/broken/.claude/hooks/guard.sh"
adapter="$fake/broken/.claude/hooks/guard-adapter.sh"
expect_agy block "missing guard.sh -> deny JSON" "$(agy_cmd_json 'echo ok' "$fake/broken")"
expect_codex block "missing guard.sh -> exit 2" "$(codex_bash 'echo ok' "$fake/broken")"
: >"$fake/broken/.claude/hooks/guard.sh"
expect_agy block "empty damaged guard.sh -> deny JSON" "$(agy_cmd_json 'echo ok' "$fake/broken")"
printf '#!/usr/bin/env bash\nexit 1\n' >"$fake/broken/.claude/hooks/guard.sh"
expect_agy block "guard.sh exiting 1 -> deny JSON" "$(agy_cmd_json 'echo ok' "$fake/broken")"
expect_codex block "guard.sh exiting 1 -> exit 2" "$(codex_bash 'echo ok' "$fake/broken")"
printf '#!/usr/bin/env bash\nif then\n' >"$fake/broken/.claude/hooks/guard.sh"
expect_agy block "syntax-error guard.sh -> deny JSON" "$(agy_cmd_json 'echo ok' "$fake/broken")"

adapter="$fake/repo/.claude/hooks/guard-adapter.sh"
ln -s "$(command -v bash)" "$(command -v cat)" "$nojq/"
expect_agy block "missing jq -> deny JSON" "$(agy_cmd_json 'echo ok' "$proj")" PATH="$nojq"
expect_codex block "missing jq -> exit 2" "$(codex_bash 'echo ok' "$proj")" PATH="$nojq"
bad_mode_rc=0; bash "$adapter" invalid <<<'{}' >/dev/null 2>&1 || bad_mode_rc=$?
if [[ $bad_mode_rc == 2 ]]; then pass "bad CLI mode exits 2"; else fail "bad CLI mode" "rc=$bad_mode_rc"; fi

echo
if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "All checks passed"
