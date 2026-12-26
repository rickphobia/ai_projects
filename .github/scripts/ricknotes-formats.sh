# shellcheck shell=bash
# The format numbers RickNotes' files carry, read from any version's source. Sourced by ricknotes-tablet.sh (the
# owner's button) and ricknotes-format-check.sh. Both run at the root of the repo.

core=projects/ricknotes/core/src/main/kotlin/com/rickphobia/ricknotes/core
# Each file the app saves with a format number of its own.
# shellcheck disable=SC2034 # used by the scripts that source this
formats=("$core/inkfile/InkFileCodec.kt" "$core/revisionlog/RevisionLogCodec.kt")

# Prints the version numbers of the releases gh lists with this jq filter, highest first.
versions() {
  gh release list --exclude-drafts --limit 1000 --json tagName,isPrerelease --jq "$1" |
    sed -nE 's/^ricknotes-v([1-9][0-9]*)$/\1/p' | sort -rn
}

# The value of a constant in the Kotlin source on stdin, or nothing.
constant() { sed -nE "s/.*const val $1 = ([0-9]+).*/\1/p"; }

# In the functions below, "|| return" passes a failure on: bash doesn't stop inside $(...) by itself.

# A codec as this version has it: nothing if the version is from before the file. Fails if git can't tell.
source_of() { # VERSION FILE
  local listed
  listed=$(git ls-tree --name-only "ricknotes-v$1" -- "$2") || return
  if [[ -n $listed ]]; then git show "ricknotes-v$1:$2"; fi
}

# The format number a version writes in this file; 0 if it has no such file.
writes() { # VERSION FILE
  local code number
  code=$(source_of "$1" "$2") || return
  number=$(constant FORMAT_VERSION <<<"$code") || return
  printf '%s\n' "${number:-0}"
}

# The newest format number a version opens. Versions from before READS_UP_TO open what they write.
reads() { # VERSION FILE
  local code number
  code=$(source_of "$1" "$2") || return
  number=$(constant READS_UP_TO <<<"$code") || return
  if [[ -z $number ]]; then number=$(constant FORMAT_VERSION <<<"$code") || return; fi
  printf '%s\n' "${number:-0}"
}
