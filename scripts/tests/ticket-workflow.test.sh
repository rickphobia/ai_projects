#!/usr/bin/env bash
# Keep the operator instructions aligned with the timer's switches and alert text.
set -euo pipefail
cd "$(dirname "$0")/../.."
failures=0
expect() {
  if [[ $1 == *"$2"* ]]; then echo "ok   $2"
  else echo "FAIL missing $2"; ((++failures)); fi
}
alerts=$(sed -n '/^\*\*Hearing when a PR needs you/,/^\*\*Which scripts/p' docs/workflow.md)
for phrase in needs-owner 'needs a step from you' 'tested, lands without you' 'not tested yet' \
  'stuck as a draft' 'CI failed' 'has a merge conflict'; do
  expect "$alerts" "$phrase"
done
before_install=$(sed -n '/^\*\*Doing it without being told/,/^scripts\/after-merge.sh install$/p' docs/workflow.md)
expect "$before_install" 'scripts/after-merge.sh off ricknotes'
expect "$before_install" 'scripts/after-merge.sh automerge off ricknotes'
expect "$(grep '^#' scripts/tests/after-merge.test.sh)" 'auto-merge.test.sh'
expect "$(cat .agents/skills/implement/SKILL.md)" 'app-tested'
for file in docs/workflow.md .agents/skills/implement/SKILL.md; do
  echo "Checking $file"
  expect "$(cat "$file")" 'earliest check suite'
  expect "$(cat "$file")" 'push time'
  expect "$(cat "$file")" 'cannot see the app run'
done
expect "$(cat docs/workflow.md)" 'Conflict sessions run only for projects with auto-merge on'
((failures == 0))
