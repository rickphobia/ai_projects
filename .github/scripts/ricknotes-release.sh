#!/usr/bin/env bash
# Publishes a RickNotes APK on GitHub Releases as `ricknotes-v<build>`.
# A new build from main waits as a prerelease, which the tablet's Obtainium passes over, until the
# owner puts it on the tablet (ricknotes-tablet.sh). An older version he goes back to is a full
# release at once, so Obtainium offers it. A re-run for an existing tag only replaces the APK.
# Usage: .github/scripts/ricknotes-release.sh <build-number> <apk-path> <commit-sha> <commit-message> [older-version]
set -euo pipefail

if (($# < 4 || $# > 5)); then
  echo "usage: $0 <build-number> <apk-path> <commit-sha> <commit-message> [older-version]" >&2
  exit 2
fi

build_number=$1
apk_path=$2
sha=$3
commit_message=$4
older=${5:-}

for number in "$build_number" ${older:+"$older"}; do
  if [[ $number == *$'\n'* || ! $number =~ ^[1-9][0-9]*$ ]]; then
    echo "ricknotes-release: invalid build number: $number" >&2
    exit 2
  fi
done
if [[ -z $apk_path || $apk_path == *$'\n'* || ! -f $apk_path || ! -r $apk_path ]]; then
  echo "ricknotes-release: APK file not found or not readable: $apk_path" >&2
  exit 2
fi
if [[ -z $sha || $sha == *[[:space:]]* || $sha == -* ]]; then
  echo "ricknotes-release: invalid commit SHA: $sha" >&2
  exit 2
fi

# Prevent a relative path starting with '-' from being parsed as a gh flag.
if [[ $apk_path == -* ]]; then
  apk_path="./$apk_path"
fi

tag="ricknotes-v$build_number"

# A re-run of the same workflow run reuses its number, so replace the APK instead.
if gh release view "$tag" >/dev/null 2>&1; then
  gh release upload "$tag" "$apk_path" --clobber
  exit 0
fi

if [[ -n $older ]]; then
  state=(--latest)
  notes="Version $older again, from $sha, with a higher number so that it installs over a newer one."
else
  state=(--prerelease --latest=false)
  notes="RickNotes build $build_number, from $sha: ${commit_message%%$'\n'*}"
fi
gh release create "$tag" "$apk_path" --title "$tag" --target "$sha" "${state[@]}" --notes "$notes"
