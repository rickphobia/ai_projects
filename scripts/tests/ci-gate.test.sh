#!/usr/bin/env bash
# Tests which workflows .github/scripts/ci-gate.sh waits for. It may skip a project's workflow
# only when its `on:` block is exactly one of the parked forms (run by hand, plus at most the
# Preview cleanup on a closed PR); every other form, odd or unreadable, must be waited for. gh is
# replaced by a stub that lists the PR's changed files and no workflow runs, so a waited-for
# workflow never starts and the gate names it. Run: scripts/tests/ci-gate.test.sh
set -euo pipefail

root="$(cd "$(dirname "$0")/../.." && pwd)"
script="$root/.github/scripts/ci-gate.sh"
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

refute() { # refute <description> <unexpected substring> <actual text>
  if [[ $3 == *"$2"* ]]; then
    printf 'FAIL %s\n     did not expect: %s\n     got: %s\n' "$1" "$2" "$3"
    failures=$((failures + 1))
  else
    printf 'ok   %s\n' "$1"
  fi
}

mkdir -p "$work/bin"
# The PR's files come from $CHANGED_FILES; the run list is always empty.
cat >"$work/bin/gh" <<'EOF'
#!/usr/bin/env bash
if [[ $* == *"/pulls/"*"/files"* ]]; then
  printf '%s\n' "$CHANGED_FILES"
fi
EOF
chmod +x "$work/bin/gh"

# gate <checkout> <changed file>...: runs the gate in <checkout> without waiting; prints its output.
gate() {
  local checkout=$1
  shift
  (cd "$checkout" && CHANGED_FILES="$(printf '%s\n' "$@")" PATH="$work/bin:$PATH" \
    GH_TOKEN=x REPO=o/r PR_NUMBER=1 HEAD_SHA=0123456789abcdef \
    GATE_SETTLE_SECONDS=0 GATE_POLL_SECONDS=0 GATE_TIMEOUT_SECONDS=0 "$script" 2>&1) || true
}

# form <case name> <`on:` text>: a checkout whose project alpha's workflow starts with that text.
form() {
  local dir="$work/$1"
  mkdir -p "$dir/.github/workflows"
  printf 'name: alpha\n\n%s\n\npermissions:\n  contents: read\n\njobs:\n  check:\n    runs-on: ubuntu-24.04\n    steps:\n      - run: "true"\n' \
    "$2" >"$dir/.github/workflows/alpha.yml"
  echo "$dir"
}

required() { # required <description> <`on:` text>
  local out
  out="$(gate "$(form "case$RANDOM$RANDOM" "$2")" projects/alpha/main.py)"
  check "required: $1" "must run: .github/workflows/alpha.yml" "$out"
}

parked() { # parked <description> <`on:` text>
  local out
  out="$(gate "$(form "case$RANDOM$RANDOM" "$2")" projects/alpha/main.py)"
  check "parked: $1" "must run: nothing" "$out"
}

dispatch_only='on:
  # Parked: runs only by hand.
  workflow_dispatch:'
dispatch_and_cleanup='on:
  # Parked: runs only by hand.
  workflow_dispatch:
  # "closed" only deletes the PR'"'"'s Preview prerelease.
  pull_request:
    types: [closed]
    paths:
      - "projects/alpha/**"
      - ".github/workflows/alpha.yml"'

parked "dispatch only" "$dispatch_only"
parked "dispatch plus the closed-PR cleanup" "$dispatch_and_cleanup"

required "push and pull_request blocks" 'on:
  push:
    paths:
      - "projects/alpha/**"
  pull_request:
    paths:
      - "projects/alpha/**"'
required "inline list" 'on: [push, pull_request]'
required "inline scalar" 'on: pull_request'
required "inline mapping" 'on: {workflow_dispatch: {}, pull_request: {}}'
required "deeper indentation" 'on:
    workflow_dispatch:
    pull_request:'
required "quoted on key" '"on":
  pull_request:'
required "quoted on key, dispatch only" '"on":
  workflow_dispatch:'
required "quoted trigger key" 'on:
  workflow_dispatch:
  "pull_request":'
required "pull_request_target" 'on:
  workflow_dispatch:
  pull_request_target:'
required "trailing comment" 'on:
  workflow_dispatch: # by hand
  pull_request:'
required "trailing comment on the parked form" 'on:
  workflow_dispatch: # by hand'
required "comment after on:" 'on: # triggers
  workflow_dispatch:'
required "comment at column 0 in the block" 'on:
# by hand
  workflow_dispatch:'
required "comment indented oddly in the block" 'on:
  workflow_dispatch:
      # odd
  pull_request:'
required "tab indentation" "$(printf 'on:\n\tworkflow_dispatch:')"
required "CRLF line ends" "$(printf 'on:\r\n  workflow_dispatch:\r')"
required "closed plus other types" 'on:
  workflow_dispatch:
  pull_request:
    types: [opened, closed]
    paths:
      - "projects/alpha/**"
      - ".github/workflows/alpha.yml"'
required "closed with no paths filter" 'on:
  workflow_dispatch:
  pull_request:
    types: [closed]'
required "closed with another project's paths" 'on:
  workflow_dispatch:
  pull_request:
    types: [closed]
    paths:
      - "projects/beta/**"
      - ".github/workflows/beta.yml"'
required "parked form then a second on key" "$dispatch_only
\"on\":
  pull_request:"
required "no on key at all" 'true:
  pull_request:'

out="$(gate "$(form "self" "$dispatch_only")" .github/workflows/alpha.yml)"
check "a change to a parked workflow file alone is not waited for" "must run: nothing" "$out"

# The real workflows: ricknotes is kept, every other project is parked.
for workflow in "$root"/.github/workflows/*.yml; do
  name="$(basename "$workflow" .yml)"
  [[ -d $root/projects/$name ]] || continue
  out="$(gate "$root" "projects/$name/README.md")"
  if [[ $name == ricknotes ]]; then
    check "real $name.yml is required" "must run: .github/workflows/$name.yml" "$out"
  else
    check "real $name.yml is parked" "must run: nothing" "$out"
  fi
done
out="$(gate "$root" projects/ricknotes/README.md projects/gloss/README.md)"
refute "ricknotes and gloss together: gloss not waited for" "gloss.yml" "$out"
check "ricknotes and gloss together: ricknotes waited for" "ricknotes.yml" "$out"

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
