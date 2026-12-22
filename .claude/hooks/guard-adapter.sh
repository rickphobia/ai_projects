#!/usr/bin/env bash
# PreToolUse hook adapter for Codex and Antigravity (agy).
# Usage: bash .claude/hooks/guard-adapter.sh <codex|agy>
#
# Reads a Codex or agy PreToolUse JSON payload on stdin, translates guarded tool calls into
# Claude Code's PreToolUse JSON shape, runs .claude/hooks/guard.sh with CLAUDE_PROJECT_DIR set
# from the payload (never inherited from the environment), and converts the result back:
# - codex: allow = exit 0; block = reason on stderr, exit 2.
#   Guarded tools: Bash (tool_input.command) and apply_patch (every file path named by
#   `*** Add File: `, `*** Update File: `, `*** Delete File: `, `*** Move to: `).
# - agy: allow = `{"decision":"allow"}` on stdout, exit 0;
#   block = `{"decision":"deny","reason":"..."}` on stdout, exit 0.
#   Guarded tools: run_command (toolCall.args.CommandLine), edit_file and write_file
#   (toolCall.args.Path). Reads only toolCall and workspacePaths (never lastUserInput).
#   Every adapter failure (jq missing, bad JSON, missing guard.sh, unexpected exit) prints
#   deny JSON and exits 0 so agy never fails open.
# - Any other tool name passes.

mode="${1:-}"
if (($# != 1)) || [[ $mode != codex && $mode != agy ]]; then
  printf 'Blocked by .claude/hooks/guard-adapter.sh: expected one argument (codex or agy).\n' >&2
  exit 2
fi

allow() {
  if [[ $mode == agy ]]; then
    printf '%s\n' '{"decision":"allow"}'
  fi
  exit 0
}

block_raw() {
  local msg=$1 json
  if [[ $mode == agy ]]; then
    if command -v jq >/dev/null 2>&1 &&
      json="$(jq -cn --arg r "$msg" '{decision: "deny", reason: $r}' 2>/dev/null)"; then
      printf '%s\n' "$json"
    else
      printf '%s\n' '{"decision":"deny","reason":"Blocked by .claude/hooks/guard-adapter.sh: guard failed."}'
    fi
    exit 0
  fi
  printf '%s\n' "$msg" >&2
  exit 2
}

block() {
  block_raw "Blocked by .claude/hooks/guard-adapter.sh: $1"
}

if ! command -v jq >/dev/null 2>&1; then
  if [[ $mode == agy ]]; then
    printf '%s\n' '{"decision":"deny","reason":"Blocked by .claude/hooks/guard-adapter.sh: jq is not installed."}'
    exit 0
  fi
  block "jq is not installed."
fi

script_path="${BASH_SOURCE[0]}"
if [[ $script_path == */* ]]; then
  script_dir="${script_path%/*}"
  [[ -z $script_dir ]] && script_dir=/
else
  script_dir=.
fi
hooks_dir="$(CDPATH='' cd -P -- "$script_dir" 2>/dev/null && pwd -P)" ||
  block "can't find the hooks directory from $0."
guard="$hooks_dir/guard.sh"
[[ -f $guard && -r $guard && -s $guard ]] ||
  block "guard.sh is missing or unreadable."

input="$(cat)" || block "could not read the tool call from stdin."

# Single JSON value, object root, no NaN or Infinity literals (same contract as guard.sh).
jq_preamble='
  if length != 1 then error("not one value") else .[0] end
  | if type != "object" then error("not an object") else . end
  | if any(.. | numbers; isnan or isinfinite) then error("NaN or Infinity") else . end
'

# field <jq expr>: prints a string field from $input.
field() {
  jq -ser "$jq_preamble"'
    | '"$1"'
    | if type == "string" then . else error("not a string") end' <<<"$input" 2>/dev/null
}

# raw_field <jq expr>: sets REPLY to the exact string field, keeping any trailing newlines.
raw_field() {
  local out
  out="$(field "$1" && printf x)" || return 1
  REPLY="${out%$'\n'x}"
}

# trim_ws <text>: sets REPLY with leading and trailing whitespace removed.
trim_ws() {
  local s=$1
  s="${s#"${s%%[![:space:]]*}"}"
  s="${s%"${s##*[![:space:]]}"}"
  REPLY="$s"
}

has_proj=0
proj_dir=''

# run_guard <claude_json>: runs guard.sh with CLAUDE_PROJECT_DIR from the input only (never from
# the caller's environment) and blocks on exit 2 or any unexpected non-zero status.
run_guard() {
  local payload=$1 out rc=0
  if ((has_proj)); then
    out="$(CLAUDE_PROJECT_DIR="$proj_dir" "$BASH" "$guard" <<<"$payload" 2>&1 >/dev/null)" || rc=$?
  else
    out="$(unset CLAUDE_PROJECT_DIR; "$BASH" "$guard" <<<"$payload" 2>&1 >/dev/null)" || rc=$?
  fi
  case $rc in
    0) return 0 ;;
    2)
      if [[ -n $out ]]; then
        block_raw "$out"
      else
        block "blocked by guard.sh."
      fi
      ;;
    *)
      block "guard.sh exited with unexpected status $rc."
      ;;
  esac
}

# check_apply_patch <patch_text>: extracts every file path from `*** ` header lines, rejects
# unknown `*** ` headers, empty paths, or patches with no file lines, and checks each path.
check_apply_patch() {
  local patch=$1 line path trimmed payload
  local paths=()
  while IFS= read -r line || [[ -n $line ]]; do
    case $line in
      '*** Begin Patch' | '*** End Patch' | '*** End of File')
        ;;
      '*** Add File: '* | '*** Update File: '* | '*** Delete File: '* | '*** Move to: '*)
        path="${line#*: }"
        trim_ws "$path"
        trimmed="$REPLY"
        [[ -n $trimmed ]] || block "apply_patch has an empty file path."
        paths+=("$path")
        if [[ $trimmed != "$path" ]]; then
          paths+=("$trimmed")
        fi
        ;;
      '*** '*)
        block "apply_patch contains an unrecognized header line."
        ;;
    esac
  done <<<"$patch"
  ((${#paths[@]} > 0)) || block "apply_patch contains no file lines."
  for path in "${paths[@]}"; do
    payload="$(jq -cn --arg p "$path" '{tool_name: "Write", tool_input: {file_path: $p}}')" ||
      block "could not encode Write payload."
    run_guard "$payload"
  done
}

case $mode in
  codex)
    cwd_state="$(jq -ser "$jq_preamble"'
      | if has("cwd") then
          if (.cwd | type) == "string" then "set" else error("cwd not string") end
        else "unset"
        end' <<<"$input" 2>/dev/null)" || block "stdin is not valid JSON or cwd is not a string."
    if [[ $cwd_state == set ]]; then
      raw_field '.cwd' || block "could not read cwd."
      has_proj=1
      proj_dir="$REPLY"
    fi
    raw_field '.tool_name' || block "the tool call on stdin is not JSON with a string tool_name."
    tool="$REPLY"
    if [[ -z ${tool//[[:space:]]/} || $tool == *$'\n'* || $tool == *$'\r'* ]]; then
      block "tool_name is empty or contains a newline."
    fi
    case $tool in
      Bash)
        raw_field '.tool_input | if type == "object" then .command else error("bad tool_input") end' ||
          block "Bash call without a string tool_input.command."
        payload="$(jq -cn --arg c "$REPLY" '{tool_name: "Bash", tool_input: {command: $c}}')" ||
          block "could not encode Bash payload."
        run_guard "$payload"
        allow
        ;;
      apply_patch)
        raw_field '.tool_input | if type == "object" then .command else error("bad tool_input") end' ||
          block "apply_patch call without a string tool_input.command."
        check_apply_patch "$REPLY"
        allow
        ;;
      *)
        allow
        ;;
    esac
    ;;
  agy)
    ws_state="$(jq -ser "$jq_preamble"'
      | if has("workspacePaths") then
          if (.workspacePaths | type) == "array" and (.workspacePaths | all(type == "string")) then
            if (.workspacePaths | length) == 1 then "one" else "none" end
          else error("bad workspacePaths")
          end
        else "none"
        end' <<<"$input" 2>/dev/null)" || block "stdin is not valid JSON or workspacePaths is invalid."
    if [[ $ws_state == one ]]; then
      raw_field '.workspacePaths[0]' || block "could not read workspacePaths[0]."
      has_proj=1
      proj_dir="$REPLY"
    fi
    raw_field '.toolCall | if type == "object" then .name else error("bad toolCall") end' ||
      block "the tool call on stdin is not JSON with a string toolCall.name."
    tool="$REPLY"
    if [[ -z ${tool//[[:space:]]/} || $tool == *$'\n'* || $tool == *$'\r'* ]]; then
      block "toolCall.name is empty or contains a newline."
    fi
    case $tool in
      run_command)
        raw_field '.toolCall.args | if type == "object" then .CommandLine else error("bad args") end' ||
          block "run_command call without a string toolCall.args.CommandLine."
        payload="$(jq -cn --arg c "$REPLY" '{tool_name: "Bash", tool_input: {command: $c}}')" ||
          block "could not encode Bash payload."
        run_guard "$payload"
        allow
        ;;
      edit_file | write_file)
        raw_field '.toolCall.args | if type == "object" then .Path else error("bad args") end' ||
          block "$tool call without a string toolCall.args.Path."
        path="$REPLY"
        [[ -n ${path//[[:space:]]/} ]] || block "$tool call with an empty Path."
        payload="$(jq -cn --arg p "$path" '{tool_name: "Write", tool_input: {file_path: $p}}')" ||
          block "could not encode Write payload."
        run_guard "$payload"
        allow
        ;;
      *)
        allow
        ;;
    esac
    ;;
esac
