#!/usr/bin/env bash
# Fails when RickNotes would write a file format that the version the tablet was offered last can't open: going back
# would then leave the owner's pages closed. projects/ricknotes/README.md, "A new file format", has the steps.
# It looks at full releases only: a prerelease was never on the tablet, so it is no version to go back to.
# A format that an offered version already writes passes, so an older version put back stops no other change.
# Usage, in the repo, with gh signed in: .github/scripts/ricknotes-format-check.sh
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"
# shellcheck source=.github/scripts/ricknotes-formats.sh
source "$(CDPATH='' cd -- "$(dirname "${BASH_SOURCE[0]}")" && pwd)/ricknotes-formats.sh"

# CI checks out one commit and no tags. A full clone must not become a shallow one.
fetch() { # VERSION
  local depth=()
  if git rev-parse -q --verify "refs/tags/ricknotes-v$1" >/dev/null; then return; fi
  if [[ $(git rev-parse --is-shallow-repository) == true ]]; then depth=(--depth=1); fi
  git fetch -q --no-tags "${depth[@]}" origin "refs/tags/ricknotes-v$1:refs/tags/ricknotes-v$1"
}

offered=$(versions '.[] | select(.isPrerelease | not) | .tagName')
if [[ -z $offered ]]; then
  echo "No RickNotes version was ever offered to the tablet, so there is none to go back to."
  exit 0
fi
last=$(head -1 <<<"$offered")
fetch "$last"

failed=0
for file in "${formats[@]}"; do
  name=$(basename "$file" .kt)
  new=$(constant FORMAT_VERSION <"$file")
  if [[ ! $new =~ ^[0-9]+$ ]]; then
    echo "::error file=$file::$name has no line \"const val FORMAT_VERSION = <number>\"."
    failed=1
    continue
  fi
  opens=$(reads "$last" "$file")
  if ((new <= opens)); then
    echo "ok: $name writes format $new, and version $last on the tablet opens up to $opens."
    continue
  fi
  known=
  for version in $offered; do
    fetch "$version"
    written=$(writes "$version" "$file")
    if ((written >= new)); then
      known=$version
      break
    fi
  done
  if [[ -n $known ]]; then
    echo "ok: $name writes format $new, as version $known, which the tablet was offered, already did."
  else
    echo "::error file=$file::$name writes format $new, but version $last, the last one offered to the tablet, opens only up to $opens. First release a version with READS_UP_TO = $new that still writes the old format, and have the owner put it on the tablet. See \"A new file format\" in projects/ricknotes/README.md."
    failed=1
  fi
done
exit "$failed"
