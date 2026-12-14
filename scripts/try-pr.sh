#!/usr/bin/env bash
# Previews on the server are off: the server never fetches or builds pull request code, because a
# build runs that code as the server's user and the repo is public. RickNotes gets a Preview APK
# from CI; a project with something to look at gets an Artifact link from its session.
#
# This file stays only because the previews timer installed before that change copies it from main
# on its next run and calls `try-pr.sh --projects`. Delete it once that timer is off
# (`scripts/previews.sh uninstall`; see "Previews" in docs/workflow.md).
#
# Usage: scripts/try-pr.sh --projects   prints the projects it builds: none
set -euo pipefail

if [[ ${1:-} == --projects ]]; then
  exit 0
fi
printf 'try-pr: previews on the server are off; nothing is built here. RickNotes PRs get a Preview APK from CI.\n' >&2
exit 1
