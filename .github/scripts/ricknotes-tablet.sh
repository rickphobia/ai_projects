#!/usr/bin/env bash
# The owner's button (.github/workflows/ricknotes-tablet.yml): puts one RickNotes version on the tablet.
# A version above every one the tablet was offered becomes a full release, which Obtainium then offers.
# Android refuses a lower number, so an older version is built again under a new one: ci.yml does that.
# An older version that can't read the notes a newer one may have written is refused, unless ANYWAY is true.
# What it did goes to the run's page, in words for the owner. Needs the repo's history with its tags.
# Usage: VERSION=<number, or empty for the newest> ANYWAY=<true|false> .github/scripts/ricknotes-tablet.sh
set -euo pipefail

core=projects/ricknotes/core/src/main/kotlin/com/rickphobia/ricknotes/core
# Each file the app saves with a format number of its own.
formats=("$core/inkfile/InkFileCodec.kt" "$core/revisionlog/RevisionLogCodec.kt")

say() {
  printf '%s\n' "$1"
  if [[ -n ${GITHUB_STEP_SUMMARY:-} ]]; then printf '%s\n' "$1" >>"$GITHUB_STEP_SUMMARY"; fi
}
refuse() {
  say "**Nothing changed.** $1"
  exit 1
}

# Prints the version numbers of the releases gh lists with these arguments, highest first.
versions() {
  gh release list --exclude-drafts --limit 1000 --json tagName,isPrerelease --jq "$1" |
    sed -nE 's/^ricknotes-v([1-9][0-9]*)$/\1/p' | sort -rn
}

# The format number a version writes in this file. A version from before the file had one gives 0.
format_of() { # VERSION FILE
  local number
  number=$(git show "ricknotes-v$1:$2" 2>/dev/null | sed -nE 's/.*const val FORMAT_VERSION = ([0-9]+).*/\1/p') || true
  printf '%s\n' "${number:-0}"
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

if ((version > highest)); then
  gh release edit "ricknotes-v$version" --prerelease=false --latest
  say "**Version $version is ready for your tablet.** Open Obtainium there and tap Update, or wait for its notification."
  exit 0
fi

if [[ ${ANYWAY:-false} != true ]]; then
  for file in "${formats[@]}"; do
    reads=$(format_of "$version" "$file")
    for other in $offered; do
      if (($(format_of "$other" "$file") > reads)); then
        refuse "Version $version can't open notes that a newer version on your tablet may have saved. Pick a later one, or run this again with the box ticked: those notes then stay closed until you update again."
      fi
    done
  done
fi
gh workflow run ci.yml --ref main -f "version=$version"
say "**Version $version is being built again, with a higher number.** In about 10 minutes, open Obtainium on your tablet and tap Update. If nothing is offered after 30 minutes, the build failed: tell Claude."
