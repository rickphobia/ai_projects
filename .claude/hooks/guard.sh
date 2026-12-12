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
# - Edit, Write, MultiEdit, NotebookEdit: blocked when the path lands under
#   $CLAUDE_PROJECT_DIR/scripts/ or $CLAUDE_PROJECT_DIR/.github/. A relative path is taken from
#   $CLAUDE_PROJECT_DIR; `.` and `..` are resolved as text, without following symlinks. A path
#   outside the project dir passes. AI_PROJECTS_ALLOW_INFRA_EDITS=1 turns this rule off (for
#   sessions whose task is the tooling); it never turns off the .env rule.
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
tool="$(field .tool_name)" || block "the tool call on stdin is not JSON with a string tool_name."

# normalise <absolute path>: resolves `.`, `..` and repeated slashes as text.
normalise() {
  local part parts out=()
  IFS=/ read -ra parts <<<"$1"
  for part in "${parts[@]}"; do
    case $part in
      '' | .) ;;
      ..) ((${#out[@]})) && unset 'out[-1]' ;;
      *) out+=("$part") ;;
    esac
  done
  local IFS=/
  echo "/${out[*]}"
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
    path="$(field "$key")" || block "$tool call without a string $key."
    [[ ${AI_PROJECTS_ALLOW_INFRA_EDITS:-} == 1 ]] && exit 0
    [[ -n ${CLAUDE_PROJECT_DIR:-} ]] || block "CLAUDE_PROJECT_DIR is not set, so $path can't be checked."
    project="$(normalise "$CLAUDE_PROJECT_DIR")"
    [[ $path == /* ]] || path="$project/$path"
    path="$(normalise "$path")"
    for dir in scripts .github; do
      if [[ $path == "$project/$dir/"* ]]; then
        block "$path is under $dir/, the repo's own tooling. Only a session whose task is that tooling edits it: start it with AI_PROJECTS_ALLOW_INFRA_EDITS=1."
      fi
    done
    ;;
esac
exit 0
