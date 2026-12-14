#!/usr/bin/env bash
# Tests scripts/set-pr-try-link.sh with a fake gh: the body gets the link, and a failed read, a
# failed pr-try-link.sh or an empty result leaves it untouched (no `gh pr edit` at all).
# Run: scripts/tests/set-pr-try-link.test.sh
set -euo pipefail

scripts="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

# A fake gh on PATH: `pr view` prints $FAKE_BODY (or fails when FAKE_VIEW_FAILS is set), and
# `pr edit` saves the body it was given to $work/edited.
mkdir "$work/bin"
cat >"$work/bin/gh" <<'GH'
#!/usr/bin/env bash
case "$1 $2" in
  "pr view") [[ -z ${FAKE_VIEW_FAILS:-} ]] || exit 1; printf '%s\n' "$FAKE_BODY" ;;
  "pr edit") cat >"$WORK/edited" ;;
  *) echo "fake gh: unexpected $*" >&2; exit 1 ;;
esac
GH
chmod +x "$work/bin/gh"
export PATH="$work/bin:$PATH" WORK="$work"

check() { # check <description> <expected edited body, or "untouched"> <expected exit code> <script dir>
  rm -f "$work/edited"
  local code=0 actual
  "$4/set-pr-try-link.sh" 7 "Build 7" "https://example.com/7.apk" >/dev/null 2>&1 || code=$?
  actual="$(if [[ -f $work/edited ]]; then cat "$work/edited"; else echo untouched; fi)"
  if [[ $actual == "$2" && $code == "$3" ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected exit %s and: %s\n     got exit %s and: %s\n' "$1" "$3" "$2" "$code" "$actual"
    failures=$((failures + 1))
  fi
}

# A copy of the script beside a pr-try-link.sh that does what each case needs.
with_link_script() { # with_link_script <name> <body of the fake pr-try-link.sh>
  mkdir "$work/$1"
  cp "$scripts/set-pr-try-link.sh" "$work/$1/"
  printf '#!/usr/bin/env bash\n%s\n' "$2" >"$work/$1/pr-try-link.sh"
  chmod +x "$work/$1/pr-try-link.sh"
  echo "$work/$1"
}

link="▶ Try this version: [Build 7](https://example.com/7.apk)"

FAKE_BODY=$'Adds a thing.\n\nMore.' check "the link goes in the body" \
  $'Adds a thing.\n'"$link"$'\n\nMore.' 0 "$scripts"

FAKE_BODY="" check "an empty body gets just the link" "$link" 0 "$scripts"

FAKE_BODY="Adds a thing." FAKE_VIEW_FAILS=1 check "a failed read leaves the body" untouched 1 "$scripts"

failing="$(with_link_script failing 'cat >/dev/null; exit 3')"
FAKE_BODY="Adds a thing." check "a failing pr-try-link.sh leaves the body" untouched 1 "$failing"

silent="$(with_link_script silent 'cat >/dev/null')"
FAKE_BODY="Adds a thing." check "an empty result leaves the body" untouched 1 "$silent"

if "$scripts/set-pr-try-link.sh" 7 only-two </dev/null >/dev/null 2>&1; then
  printf 'FAIL %s\n' "wrong arguments fail"
  failures=$((failures + 1))
else
  printf 'ok   %s\n' "wrong arguments fail"
fi

if ((failures > 0)); then
  echo "$failures failed"
  exit 1
fi
echo "all passed"
