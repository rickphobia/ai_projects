#!/usr/bin/env bash
# Publishes a RickNotes release APK on GitHub Releases as `ricknotes-v<build>`.
# Re-runs for an existing tag replace the APK without touching Latest. New releases are marked
# Latest only when <build> is strictly above every existing `ricknotes-v<N>` release; otherwise
# they are created with `--latest=false` so an older build finishing late never demotes a newer one.
# Usage: .github/scripts/ricknotes-release.sh <build-number> <apk-path> <commit-sha> <commit-message>
set -euo pipefail

if [[ $# -ne 4 ]]; then
  echo "usage: $0 <build-number> <apk-path> <commit-sha> <commit-message>" >&2
  exit 2
fi

build_number=$1
apk_path=$2
sha=$3
commit_message=$4

if [[ $build_number == *$'\n'* || ! $build_number =~ ^[1-9][0-9]*$ ]]; then
  echo "ricknotes-release: invalid build number: $build_number" >&2
  exit 2
fi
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

# True when non-negative base-10 integer $1 is strictly greater than $2.
# Compares length, then 9-digit chunks so arbitrary-length numbers never overflow 64-bit math.
gt_uint() {
  local a=$1 b=$2 i=0
  a="${a#"${a%%[!0]*}"}"
  a="${a:-0}"
  b="${b#"${b%%[!0]*}"}"
  b="${b:-0}"
  if ((${#a} != ${#b})); then
    if ((${#a} > ${#b})); then return 0; else return 1; fi
  fi
  while ((i < ${#a})); do
    if ((10#${a:i:9} != 10#${b:i:9})); then
      if ((10#${a:i:9} > 10#${b:i:9})); then return 0; else return 1; fi
    fi
    i=$((i + 9))
  done
  return 1
}

tag="ricknotes-v$build_number"

# A re-run of the same workflow run reuses its number, so replace the APK instead.
if gh release view "$tag" >/dev/null 2>&1; then
  gh release upload "$tag" "$apk_path" --clobber
  exit 0
fi

if ! existing_tags="$(gh release list --exclude-drafts --exclude-pre-releases --limit 1000 --json tagName --jq '.[].tagName')"; then
  echo "ricknotes-release: gh release list failed; refusing to publish without knowing the highest release" >&2
  exit 1
fi

latest_flag="--latest"
while IFS= read -r existing_tag; do
  if [[ $existing_tag =~ ^ricknotes-v([0-9]+)$ ]]; then
    if ! gt_uint "$build_number" "${BASH_REMATCH[1]}"; then
      latest_flag="--latest=false"
      break
    fi
  fi
done <<<"$existing_tags"

subject="${commit_message%%$'\n'*}"
gh release create "$tag" "$apk_path" \
  --title "$tag" \
  --target "$sha" \
  "$latest_flag" \
  --notes "RickNotes build $build_number, from $sha: $subject"
