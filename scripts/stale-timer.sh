#!/usr/bin/env bash
# Tell the owner when the installed timer is out of date. A pass takes its other scripts from the
# server-scripts tag, but after-merge.sh and the files installed beside it change only when someone
# runs `scripts/after-merge.sh install`. after-merge.sh runs this on every pass.
#
# When an installed file differs from the one at the tag, it logs one warning and sends one phone
# alert per tag commit. The installed copy keeps running. An alert that can't be sent is tried
# again on the next pass, without a second warning.
#
# Usage: stale-timer.sh <checkout> <state folder> <tag name> <folder holding pr-alerts.sh>
set -euo pipefail

[[ $# -eq 4 ]] || { echo "Usage: stale-timer.sh <checkout> <state folder> <tag name> <pr-alerts.sh folder>" >&2; exit 1; }
repo=$1 state=$2 tag=$3 scripts=$4
warned_file="$state/stale-timer-warned" alerted_file="$state/stale-timer-alerted"

# The commit whose scripts this pass runs. When the tag can't be read there is no newer copy to
# compare with, and after-merge.sh has already said so.
commit=$(cat "$state/scripts-commit" 2>/dev/null) || exit 0
[[ $(cat "$alerted_file" 2>/dev/null) != "$commit" ]] || exit 0

changed=()
for file in after-merge.sh ci-jobs.py stale-timer.sh; do
  [[ -f $state/$file ]] || continue
  # A tag from before the file existed has nothing to compare it with.
  tagged=$(git -C "$repo" rev-parse -q --verify "$commit:scripts/$file") || continue
  [[ $(git hash-object --no-filters "$state/$file") == "$tagged" ]] || changed+=("$file")
done
((${#changed[@]} > 0)) || exit 0

message="${changed[*]} changed at $tag (${commit:0:7}): run scripts/after-merge.sh install"
if [[ $(cat "$warned_file" 2>/dev/null) != "$commit" ]]; then
  echo "after-merge: warning: $message" >&2
  echo "$commit" >"$warned_file"
fi
"$scripts/pr-alerts.sh" send "The after-merge timer is out of date" "$message" "https://github.com"
echo "$commit" >"$alerted_file"
