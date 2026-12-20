#!/usr/bin/env bash
# Tests that scripts/try-pr.sh builds nothing: the server never fetches or builds pull request code.
# It stays only because the previews timer installed before that change copies it from main once.
# Its one use left is `--projects`, which must print no project. git, gh and the build tools are
# stubs that log any call, which must never come.
# Run: scripts/tests/try-pr.test.sh
set -euo pipefail

scripts="$(cd "$(dirname "$0")/.." && pwd)"
script="$scripts/try-pr.sh"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
failures=0

check() { # check <description> <expected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'ok   %s\n' "$1"
  else
    printf 'FAIL %s\n     expected to find: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  fi
}

mkdir -p "$work/bin"
for tool in git gh npm uv godot python3 curl tailscale; do
  # shellcheck disable=SC2016 # the stub's own $* stays unexpanded here
  printf '#!/usr/bin/env bash\necho "%s $*" >>"%s/forbidden.log"\nexit 1\n' "$tool" "$work" >"$work/bin/$tool"
done
chmod +x "$work/bin/"*
run() { # run <args>: try-pr.sh with the stubs first on PATH
  : >"$work/forbidden.log"
  PATH="$work/bin:$PATH" "$script" "$@" 2>&1
}

status=0
out=$(TRY_PR_WEB_PROJECTS="alpha beta" run --projects) || status=$?
check "--projects runs clean, as the old previews timer calls it" "0" "$status"
check "--projects names no project, even when the old setting lists some" "0" "${#out}"

status=0
out=$(run 41) || status=$?
check "a PR number is refused" "1" "$status"
check "it says previews on the server are off" "previews on the server are off" "$out"
check "it points at the Preview APK from CI" "Preview APK" "$out"
check "it fetches, builds and asks GitHub nothing" "0" "$(wc -l <"$work/forbidden.log")"

status=0
out=$(run 41 --commit 0123456789012345678901234567890123456789 --project alpha --port 9041) || status=$?
check "the old timer's way in is refused too" "1" "$status"
check "the old timer's way in calls nothing outside" "0" "$(wc -l <"$work/forbidden.log")"

# The done-when of the change: no build command is left in the server's preview scripts.
count_build_commands() { # count_build_commands <file>...
  grep -hcE "npm (ci|run)|uv (sync|run)|godot" "$@" | awk '{n += $1} END {print n}'
}
check "no build command is left in try-pr.sh or previews.sh" "0" \
  "$(count_build_commands "$scripts/try-pr.sh" "$scripts/previews.sh")"

colon_scripts="$work/a:b/scripts"
mkdir -p "$colon_scripts"
printf '%s\n' 'npm run build' >"$colon_scripts/try-pr.sh"
printf '%s\n' '#!/usr/bin/env bash' >"$colon_scripts/previews.sh"
colon_count="$(count_build_commands "$colon_scripts/try-pr.sh" "$colon_scripts/previews.sh")"
if [[ $colon_count == "1" ]]; then
  printf 'ok   %s\n' "build command check still counts matches under a path with a colon"
else
  printf 'FAIL %s\n     expected: 1\n     got: %s\n' "build command check still counts matches under a path with a colon" "$colon_count"
  failures=$((failures + 1))
fi

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
