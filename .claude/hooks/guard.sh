#!/usr/bin/env bash
# PreToolUse hook: stops a tool call by accident from reading a real .env file through Bash, or
# from editing the repo's own tooling (scripts/ and .github/). Exit 2 blocks the call and shows
# stderr to Claude; exit 0 lets it run.
#
# This is a tripwire against accidents, not a sandbox. It matches text and doesn't parse shell,
# so a command that builds the name at run time (".e""nv", a variable, base64) gets past it.
#
# Rules:
# - Bash: blocked when the command names a secret env file as a whole word: `.env`, `.env.local`
#   or `.env.<mode>.local` (the Read deny rules in settings.json cover only `.env` and
#   `.env.local`; this rule adds `.env.<mode>.local`). A word
#   starts at the beginning of the command or after whitespace / ' " = < > ; | & ( ` : and ends
#   at the end or before the same characters (or ) * ? [). So `.env.example`, `.env.test`,
#   `.venv`, `.envrc`, `printenv` and `environment.yml` pass. A commit message that names `.env`
#   is blocked too: write it to a file and use `git commit -F`.
# - Edit, Write, MultiEdit, NotebookEdit: the guard finds the repo's physical root from its own
#   location (two folders above this file) and checks $CLAUDE_PROJECT_DIR against it: the session
#   must be at the repo root or in one project folder (projects/<name>), or edits are blocked. A
#   relative path is taken from $CLAUDE_PROJECT_DIR, and `.` and `..` are resolved as text. An
#   edit is blocked when the result is under scripts/ or .github/ (or is either folder itself)
#   relative to either the session's logical root or the physical root, so a session started
#   through a symlinked repo path or in a project folder still protects the repo's tooling while
#   a project's own scripts/ stays editable. When the normalised path is under either root, the
#   guard also walks the path as given (before `..` is resolved) and blocks if any existing part
#   is a symlink, skipping the logical root and its ancestors; that blocks edits to each
#   project's .claude/settings.json link itself and through projects/<name>/.claude/hooks. A path
#   outside both roots passes. AI_PROJECTS_ALLOW_INFRA_EDITS=1 turns off the edit rules only; it
#   never turns off the .env rule.
# - Any other tool passes. Input the hook can't read (not one JSON value, NaN or Infinity in it,
#   missing or wrong-typed fields) is blocked, so a change in the input format fails closed.
# - Without jq the hook can't check anything: it warns on stderr and lets the call run, as
#   having no hook would, rather than blocking every call (git push included).

block() {
  echo "Blocked by .claude/hooks/guard.sh: $1" >&2
  exit 2
}

if ! command -v jq >/dev/null; then
  echo "Warning from .claude/hooks/guard.sh: the guard is off because jq is not installed." >&2
  exit 0
fi
input="$(cat)" || block "could not read the tool call from stdin."
# field <jq path>: prints a string field. Fails unless stdin is exactly one JSON value with no
# NaN or Infinity (jq accepts those literals; real tool calls never contain them).
field() {
  jq -ser '
    if length != 1 then error("not one value") else .[0] end
    | if any(.. | numbers; isnan or isinfinite) then error("NaN or Infinity") else . end
    | '"$1"' | if type == "string" then . else error("not a string") end' <<<"$input" 2>/dev/null
}
# raw_field <jq path>: sets REPLY to the exact string field, keeping any trailing newlines.
raw_field() {
  local out
  out="$(field "$1" && printf x)" || return 1
  REPLY="${out%$'\n'x}"
}
tool="$(field .tool_name)" || block "the tool call on stdin is not JSON with a string tool_name."

# normalise <absolute path>: sets REPLY to the path with `.`, `..` and repeated slashes resolved
# as text.
normalise() {
  local rest=$1 part out=()
  while [[ -n $rest ]]; do
    rest="${rest#/}"
    part="${rest%%/*}"
    if [[ $rest == */* ]]; then rest="${rest#*/}"; else rest=''; fi
    case $part in
      '' | .) ;;
      ..) ((${#out[@]})) && unset 'out[-1]' ;;
      *) out+=("$part") ;;
    esac
  done
  local IFS=/
  REPLY="/${out[*]}"
}

# check_symlinks <absolute path> <logical root> <display path>: walks the path before `..` is
# resolved and blocks if any existing part is a symlink, skipping prefixes whose normalised text
# is the logical root or one of its ancestors.
check_symlinks() {
  local rest=$1 logical=$2 raw=$3
  local part prefix='' norm_prefix norm_parts=()
  local IFS=/
  while [[ -n $rest ]]; do
    rest="${rest#/}"
    part="${rest%%/*}"
    if [[ $rest == */* ]]; then rest="${rest#*/}"; else rest=''; fi
    [[ -z $part ]] && continue
    prefix="$prefix/$part"
    case $part in
      .) ;;
      ..) ((${#norm_parts[@]})) && unset 'norm_parts[-1]' ;;
      *) norm_parts+=("$part") ;;
    esac
    norm_prefix="/${norm_parts[*]}"
    if [[ $norm_prefix == "$logical" || $norm_prefix == / || $logical == "$norm_prefix/"* ]]; then
      continue
    fi
    if [[ -L $prefix || -L $norm_prefix ]]; then
      block "$raw goes through a symlink, which is not allowed inside the repo."
    fi
  done
}

case $tool in
  Bash)
    command="$(field .tool_input.command)" || block "Bash call without a string tool_input.command."
    start='(^|[[:space:]/"'\''=<>;|&(`:])'
    name='\.env(\.[A-Za-z0-9_-]+)?\.local|\.env'
    end='($|[[:space:]/"'\''=<>;|&()`:*?[])'
    if [[ $command =~ $start($name)$end ]]; then
      block "the command names ${BASH_REMATCH[2]}, a file that holds real secrets. Use .env.example to see which variables exist; ask the owner if you need a value."
    fi
    ;;
  Edit | Write | MultiEdit | NotebookEdit)
    key=.tool_input.file_path
    [[ $tool == NotebookEdit ]] && key=.tool_input.notebook_path
    raw_field "$key" || block "$tool call without a string $key."
    path="$REPLY"
    [[ ${AI_PROJECTS_ALLOW_INFRA_EDITS:-} == 1 ]] && exit 0
    hooks_dir="$(CDPATH='' cd -P -- "$(dirname -- "${BASH_SOURCE[0]}")" 2>/dev/null && pwd -P)" ||
      block "can't find the repo root from $0, so $path can't be checked."
    root="$(CDPATH='' cd -P -- "$hooks_dir/../.." 2>/dev/null && pwd -P)" ||
      block "can't find the repo root from $0, so $path can't be checked."
    [[ ${CLAUDE_PROJECT_DIR:-} == /* && -d $CLAUDE_PROJECT_DIR ]] ||
      block "CLAUDE_PROJECT_DIR is not an existing absolute folder, so $path can't be checked."
    proj="$(CDPATH='' cd -P -- "$CLAUDE_PROJECT_DIR" 2>/dev/null && pwd -P)" ||
      block "can't resolve CLAUDE_PROJECT_DIR, so $path can't be checked."
    root_prefix="${root%/}"
    if [[ $proj == "$root" ]]; then
      normalise "$CLAUDE_PROJECT_DIR"
      logical_root="$REPLY"
    elif [[ $proj == "$root_prefix/projects/"* ]]; then
      sub="${proj#"$root_prefix/projects/"}"
      [[ -n $sub && $sub != */* ]] ||
        block "CLAUDE_PROJECT_DIR ($CLAUDE_PROJECT_DIR) is neither the repo root nor a project folder, so $path can't be checked."
      normalise "$CLAUDE_PROJECT_DIR/../.."
      logical_root="$REPLY"
    else
      block "CLAUDE_PROJECT_DIR ($CLAUDE_PROJECT_DIR) is neither the repo root nor a project folder, so $path can't be checked."
    fi
    raw_path="$path"
    [[ $raw_path == /* ]] || raw_path="$CLAUDE_PROJECT_DIR/$raw_path"
    normalise "$raw_path"
    norm_path="$REPLY"
    for check_root in "$logical_root" "$root"; do
      check_prefix="${check_root%/}"
      for dir in scripts .github; do
        if [[ $norm_path == "$check_prefix/$dir" || $norm_path == "$check_prefix/$dir/"* ]]; then
          block "$path is under $dir/, the repo's own tooling. Only a session whose task is that tooling edits it: start it with AI_PROJECTS_ALLOW_INFRA_EDITS=1."
        fi
      done
    done
    in_repo=0
    for check_root in "$logical_root" "$root"; do
      check_prefix="${check_root%/}"
      if [[ $norm_path == "$check_root" || $norm_path == "$check_prefix/"* ]]; then
        in_repo=1
        break
      fi
    done
    if ((in_repo)); then
      check_symlinks "$raw_path" "$logical_root" "$path"
    fi
    ;;
esac
exit 0
