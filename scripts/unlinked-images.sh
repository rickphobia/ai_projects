#!/usr/bin/env bash
# Lists committed images that nothing uses, and checks that the image links in Markdown resolve.
# Screenshots belong on the pull request, not in git; this keeps old ones from piling up.
#
# Usage: scripts/unlinked-images.sh [--check-links] [repo-dir]
#   (default)       print each tracked image whose file name appears in no other tracked text
#                   file (Markdown, HTML, code, manifests, tests); exit 1 if any
#   --check-links   print each image link in a tracked .md file whose target is missing; exit 1 if any
#   repo-dir        the git checkout to check (default: the current directory)
set -euo pipefail

image_pattern='\.(png|jpe?g|gif|webp|svg|ico)$'

die() {
  printf 'unlinked-images: %s\n' "$*" >&2
  exit 2
}

# unused_images: an image counts as used when its file name appears in any tracked text file
# other than itself. `git grep -I` skips binary files, so other images never count.
unused_images() {
  local image name found=0
  while IFS= read -r image; do
    name="${image##*/}"
    if ! git grep -qIF -e "$name" -- . ":(exclude)$image"; then
      echo "$image"
      found=1
    fi
  done < <(git ls-files | grep -iE "$image_pattern")
  return "$found"
}

# broken_links: reads ![..](target) and <img src="target"> in tracked .md files; a target that is
# a URL or an anchor is skipped, the rest are resolved from the .md file's folder.
broken_links() {
  local doc target path found=0
  while IFS= read -r doc; do
    while IFS= read -r target; do
      target="${target%% *}"
      target="${target#<}"
      target="${target%>}"
      target="${target%%#*}"
      [[ -z $target || $target =~ ^[a-zA-Z]+: ]] && continue
      [[ $target =~ $image_pattern ]] || continue
      if [[ $target == /* ]]; then path=".$target"; else path="$(dirname "$doc")/$target"; fi
      if [[ ! -e $path ]]; then
        echo "$doc: $target"
        found=1
      fi
    done < <(grep -oE '!\[[^]]*\]\([^)]+\)|<img[^>]*src="[^"]+"' "$doc" |
      sed -E 's/^!\[[^]]*\]\(//; s/\)$//; s/^<img[^>]*src="//; s/"$//')
  done < <(git ls-files '*.md')
  return "$found"
}

main() {
  local mode=unused dir=.
  for arg in "$@"; do
    case $arg in
      --check-links) mode=links ;;
      -h | --help) sed -n '5,10p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
      -*) die "unknown option $arg" ;;
      *) dir=$arg ;;
    esac
  done
  cd "$dir" || die "can't enter $dir"
  git rev-parse --git-dir >/dev/null 2>&1 || die "$dir is not a git checkout"
  if [[ $mode == links ]]; then broken_links; else unused_images; fi
}

main "$@"
