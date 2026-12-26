#!/usr/bin/env bash
# The owner's button (.github/workflows/ricknotes-tablet.yml): puts one RickNotes version on the tablet.
# A version above every one the tablet was offered becomes a full release, which Obtainium then offers.
# Android refuses a lower number, so an older version is built again under a new one: ci.yml does that.
# Refused, unless ANYWAY is true: a version that can't read the notes another one on the tablet may have written,
# and one that would write notes the version there now can't read, since going back would leave them closed.
# ci.yml checks the second at the merge (ricknotes-format-check.sh), but he may have gone back since then.
# What it did goes to the run's page, in words for the owner. Needs the repo's history with its tags.
# Usage: VERSION=<number, or empty for the newest> ANYWAY=<true|false> .github/scripts/ricknotes-tablet.sh
set -euo pipefail

# shellcheck source=.github/scripts/ricknotes-formats.sh
source "$(CDPATH='' cd -- "$(dirname "${BASH_SOURCE[0]}")" && pwd)/ricknotes-formats.sh"

say() {
  printf '%s\n' "$1"
  if [[ -n ${GITHUB_STEP_SUMMARY:-} ]]; then printf '%s\n' "$1" >>"$GITHUB_STEP_SUMMARY"; fi
}
refuse() {
  say "**Nothing changed.** $1"
  exit 1
}

contains() { git merge-base --is-ancestor "ricknotes-v$2" "ricknotes-v$1"; }
same_code() { [[ $(git rev-parse "ricknotes-v$1^{commit}") == $(git rev-parse "ricknotes-v$2^{commit}") ]]; }

version=${VERSION:-}
version=${version//[[:space:]]/}
[[ -z $version || $version =~ ^(ricknotes-v)?[1-9][0-9]{0,8}$ ]] || refuse "\"$version\" is no version number. Type one such as 1423, or nothing for the newest."
version=${version#ricknotes-v}

# A second press now would build twice, or offer a version that this build then replaces.
building=$(gh run list --workflow ci.yml --event workflow_dispatch --limit 20 --json status --jq 'map(select(.status != "completed")) | length')
((building == 0)) || refuse "An older version is still being built from an earlier press. Try again in about 10 minutes."

waiting=$(versions '.[] | select(.isPrerelease) | .tagName')
offered=$(versions '.[] | select(.isPrerelease | not) | .tagName')
highest=$(head -1 <<<"$offered")
highest=${highest:-0}

if [[ -z $version ]]; then
  # The newest is the one with the newest code: an older version built again has a high number and old code.
  for candidate in $(printf '%s\n' "$waiting" "$offered" | sort -rn); do
    if [[ -z $version ]] || { ! same_code "$version" "$candidate" && contains "$candidate" "$version"; }; then
      version=$candidate
    fi
  done
  [[ -n $version ]] || refuse "There is no RickNotes version yet."
elif ! grep -qx "$version" <<<"$waiting"$'\n'"$offered"; then
  refuse "There is no RickNotes version $version. The newest ones are $(printf '%s\n' "$waiting" "$offered" | sort -rn | awk 'NF && n++ < 5' | paste -sd' ')."
fi

if ((highest > 0)) && same_code "$version" "$highest"; then
  refuse "Your tablet already has version $version, or Obtainium there is offering it as version $highest."
fi

# The newest version that opens this format and itself writes one the tablet's version opens; nothing if there is none.
step_between() { # FILE FORMAT OPENS_NOW
  local candidate opens writes
  for candidate in $(printf '%s\n' "$waiting" "$offered" | sort -rn); do
    opens=$(reads "$candidate" "$1") || return
    writes=$(writes "$candidate" "$1") || return
    if ((opens >= $2 && writes <= $3)); then
      echo "$candidate"
      return
    fi
  done
}

if ((highest > 0)) && [[ ${ANYWAY:-false} != true ]]; then
  for file in "${formats[@]}"; do
    opens=$(reads "$version" "$file")
    already=0 # the newest format that a version offered to the tablet writes
    for other in $offered; do
      written=$(writes "$other" "$file")
      if ((written > already)); then already=$written; fi
    done
    if ((already > opens)); then
      refuse "Version $version can't open notes that a newer version on your tablet may have saved. Pick a later one, or run this again with the box ticked: those notes then stay closed until you update again."
    fi
    # A format the tablet already had written passes: refusing it now would protect nothing.
    new=$(writes "$version" "$file")
    opens_now=$(reads "$highest" "$file")
    if ((new > already && new > opens_now)); then
      between=$(step_between "$file" "$new" "$opens_now")
      refuse "Version $version saves notes in a new way that the version on your tablet now can't open, so you couldn't go back to it. ${between:+Put version $between on the tablet first, then version $version. }Or run this again with the box ticked."
    fi
  done
fi

if ((version > highest)); then
  gh release edit "ricknotes-v$version" --prerelease=false --latest
  say "**Version $version is ready for your tablet.** Open Obtainium there and tap Update, or wait for its notification."
  exit 0
fi

gh workflow run ci.yml --ref main -f "version=$version"
say "**Version $version is being built again, with a higher number.** In about 10 minutes, open Obtainium on your tablet and tap Update. If nothing is offered after 30 minutes, the build failed: tell Claude."
