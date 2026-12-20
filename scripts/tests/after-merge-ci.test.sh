#!/usr/bin/env bash
# Read broken CI data from a local origin and observe every step of the timer pass.
set -euo pipefail
script=$(cd "$(dirname "$0")/.." && pwd)/after-merge.sh
work=$(mktemp -d)
export HOME="$work/home"
trap 'rm -rf "$work"' EXIT
export AFTER_MERGE_STATE="$work/state" AFTER_MERGE_REPO="$work" AFTER_MERGE_SCRIPTS="$work/stubs"
cd "$work"
mkdir -p stubs .github/workflows projects/{manual,automatic}
touch projects/{manual,automatic}/README.md
for stub in auto-merge fix-conflicts stop-merged next-tickets pr-alerts; do
  # shellcheck disable=SC2016
  printf '#!/usr/bin/env bash\necho "%s $*"\n' "$stub" >"stubs/$stub.sh"
done
cp "${script%/*}/ticket-checks.sh" stubs/
grep '^# after-merge:' "${script%/*}/auto-merge.sh" >>stubs/auto-merge.sh
chmod +x stubs/*.sh
git init -q -b main
git remote add origin "$work"
workflow=.github/workflows/ci.yml
publish() {
  git add -A projects .github
  git -c user.name=t -c user.email=t@t commit -qm "$1"
}
echo 'jobs: {automatic: {}}' >"$workflow"
publish initial
"$script" on manual
"$script" automerge on manual

failures=0
check_pass() {
  publish "$1"
  status=0
  out=$("$script" run 2>warnings) || status=$?
  if [[ $status == 0 && $(wc -l <warnings) == 1 && $(cat warnings) == *warning*ci.yml*"$2"* &&
    $out == $'auto-merge manual\nfix-conflicts manual\nstop-merged \nnext-tickets manual --yes\npr-alerts ' ]]; then
    echo "ok   $1 workflow warns once, runs only manual projects and keeps cleanup and alerts"
  else
    echo "FAIL $1 workflow (exit $status): $out"
    cat warnings
    ((++failures))
  fi
}
echo 'jobs: {automatic: [' >"$workflow"
check_pass malformed "invalid YAML"
printf 'jobs: {}\njobs: {automatic: {}}\n' >"$workflow"
check_pass duplicate "duplicate key"
printf '%s\n' 'jobs: {"other\nautomatic": {}}' >"$workflow"
check_pass multiline "invalid job"
echo 'jobs: {}' >"$workflow"
check_pass empty "no jobs"
echo 'name: CI' >"$workflow"
check_pass jobless "no jobs"
rm "$workflow"
check_pass missing "cannot read"
((failures == 0))
