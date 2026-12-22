#!/usr/bin/env bash
# Keeps the owner's merge rule of 22 Dec 2026 in place: finished work lands without the owner's yes.
# It fails when AGENTS.md, CLAUDE.md, README.md, a file in docs/ or a skill says again that the owner
# merges a PR or must approve one, and when the lines stating the rule are gone. history.md records
# the old wording, so it isn't read. It checks the repo, then proves the check on single lines.
# Run: scripts/tests/merge-rule.test.sh (--list-files prints the files it reads, for ci-workflow.test.sh)
set -euo pipefail
export LC_ALL=C.UTF-8

repo="$(cd "$(dirname "$0")/../.." && pwd)"
failures=0

cd "$repo"
shopt -s globstar nullglob
files=(AGENTS.md CLAUDE.md README.md docs/**/*.md .agents/skills/**/*.md)
if [[ ${1:-} == --list-files ]]; then
  printf '%s\n' "${files[@]}"
  exit 0
fi

who="(?:the owner|the user|you)"
# Each pattern is one way of handing a merge back to the owner. [^.;:|] keeps a match inside one
# sentence or table cell, since a paragraph is one line.
forbidden=(
  # "The owner reviews and merges the rest", "until you merge"
  "\b$who (?:(?!never\b|not\b|don't\b)[\w,'\`-]+ ){0,6}merges?\b(?! conflict)"
  # "Leave merges to the owner"
  "\bmerg\w+ (?:is |are )?(?:up )?to $who\b"
  # "PRs always wait for you", but not "wait for you to run the deploy script"
  "\b(?:PRs?|pull requests?|merges?|changes?|limit|file)\b[^.;:|]*\bwait(?:s|ing)? (?:for|on) $who\b(?! to (?!merge|approve|review))"
  "\bwaits? on $who\b"
  "\bwait(?:s|ing)? for $who(?:'s \w+)? before merg"
  # "is left for the owner", but not "a step is left for the owner"
  "(?<!step )(?<!step is )(?<!steps are )\bleft (?:for|to) $who\b(?! to (?!merge|approve|review))"
  # "leaves incomplete information for you to review"
  "\bfor $who to (?:review|approve|merge)\b"
  # "merge only after the owner's approval", but not "No merge needs the owner's yes"
  "(?<!No merge )\b(?:needs?|requires?|after|until|once|without) (?:the owner's|the user's|your) (?:yes|ok|okay|approval)\b"
  "\b$who (?:must |has to |have to |first )?(?:approves?|says? yes to|signs? off on) (?:[\w-]+ ){0,4}(?:PRs?|pull requests?|merges?)\b"
  "\bask $who (?:before|to) merg"
  # "never auto-merged, so the owner sees it"
  "\bso $who sees? it\b"
  # The loop's old step 8: "skim the diff, check its Review: line, then merge"
  ", then merge\b"
)

pattern=$(IFS='|'; echo "${forbidden[*]}")

# handed_back <file>...: prints "<file>:<line>:<matched text>" for each forbidden phrase.
handed_back() {
  local status=0
  grep -HnoiP -- "$pattern" "$@" || status=$?
  # 1 means no match; anything higher means grep couldn't check.
  if ((status > 1)); then
    echo "merge-rule: grep failed ($status)" >&2
    exit "$status"
  fi
}

fail() {
  printf 'FAIL %s\n' "$1"
  failures=$((failures + 1))
}

# The rule files.
if ((${#files[@]} < 10)); then fail "found only ${#files[@]} rule files"; fi
found=$(handed_back "${files[@]}")
if [[ -z $found ]]; then
  echo "ok   no rule file gives merging back to the owner"
else
  fail "these lines give merging back to the owner; finished work lands without the owner's yes:"$'\n'"$found"
fi

# must_say <file> <text>
must_say() {
  if grep -qF -- "$2" "$1"; then
    echo "ok   $1 says: ${2:0:60}..."
  else
    fail "$1 no longer says: $2"
  fi
}
must_say AGENTS.md "**No merge needs the owner's yes.** The timer merges tested ticket PRs; the lead session merges the rest once checked, as \`docs/workflow.md\` says. Never merge your own build."
must_say docs/workflow.md "The session that leads the work merges every other PR without asking you, never the one that built it."
must_say docs/workflow.md "- Scripts, CI and anything else outside a project: \`ci-gate\` is green and a model from another company than the builder's agreed to the final commit."
must_say docs/workflow.md "- Docs only: \`ci-gate\` is green and there is no conflict."
must_say docs/workflow.md "- Rule files (\`AGENTS.md\`, \`CLAUDE.md\`, skills): you first said yes to the exact words."
must_say docs/workflow.md "- Specs and tickets: you first said yes to what they say."
must_say docs/workflow.md "This repo is public, so its checks run on GitHub's machines, never on the owner's own test machines."

# Lines the check must catch: the old rules, then other ways to say the same.
while IFS= read -r line; do
  hit=$(handed_back - <<<"$line")
  if [[ -n $hit ]]; then echo "ok   caught: $line"; else fail "not caught: $line"; fi
done <<'OLD'
The owner merges the rest. See `docs/workflow.md`.
The owner reviews and merges the rest.
Spec, docs and repo PRs always wait for you.
try the PR, skim the diff, check its `Review:` line, then merge.
so a PR only waits on you once it is green.
You review and merge PRs the timer leaves for you.
Leave merges to the owner and disable automatic conflict fixes.
The timer leaves incomplete information for you to review.
A raised or added limit, another project's, or a file it can't read waits for you, and the log says why.
The owner handles the missing check and merge.
a repo PR, which is never auto-merged, so the owner sees it.
Build one ticket end to end, open a PR and keep it green until you merge
The owner merges the PR adding CI and all spec, docs and repo PRs.
so they start once the owner merges that PR
Never merge it yourself: the user merges.
A repo PR needs the owner's yes.
Merge it only after the owner's approval.
The owner approves every PR.
Ask the owner before merging.
Repo PRs wait for the owner to merge.
The owner approves repo PRs.
The owner must approve every docs PR.
The owner says yes to every repo PR.
Changes to CI wait for the owner.
A docs change waits for you.
Wait for the owner before merging.
A PR it can't read is left for the owner, never guessed at.
OLD

# True lines it must leave alone.
while IFS= read -r line; do
  hit=$(handed_back - <<<"$line")
  if [[ -z $hit ]]; then echo "ok   allowed: $line"; else fail "wrongly caught: $line"$'\n'"$hit"; fi
done <<'TRUE'
**No merge needs the owner's yes.** The timer merges tested ticket PRs.
A green, mergeable PR with `needs-owner` names the missing step and reason, even in draft.
The owner does the missing step; then the lead session merges.
Deployments still wait for you to run `deploy/update-site.sh`.
When the owner says a PR is merged, first run `scripts/stop-merged.sh <project>`.
Rule files: you first said yes to the exact words.
Specs and tickets: you first said yes to what they say.
A step only the owner can do is left for the owner to do.
A PR with `needs-owner` waits for the owner to do the missing step.
A PR it can't read is left for the lead session, never guessed at.
Iterate until the user approves the breakdown.
The session merges every other PR without asking you, never the one that built it.
so the user can try it before merging.
A file it can't read waits for the lead session, and the log says why.
TRUE

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
