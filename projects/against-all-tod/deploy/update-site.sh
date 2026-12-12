#!/usr/bin/env bash
# Build Against All TOD from the latest `main` and publish it to the nginx site root.
# Run on the server. Safe to run often: it does nothing when `main` has not changed.
# Settings come from environment variables; see "Deploy" in the project README.
set -Eeuo pipefail

REPO_URL="${AGAINST_ALL_TOD_REPO_URL:-https://github.com/rickphobia/ai_projects.git}"
BRANCH="${AGAINST_ALL_TOD_BRANCH:-main}"
# Where things live on the server isn't in this public repo. AI_PROJECTS_SERVER_ROOT, the folder
# holding the site root (html/) and the deploy checkout (dev/ai_projects), comes from the
# environment or from KEY=value lines in ~/.config/ai_projects/server.env; see "Deploy" in the README.
SERVER_ENV="${XDG_CONFIG_HOME:-$HOME/.config}/ai_projects/server.env"
if [ -f "$SERVER_ENV" ]; then
  while IFS='=' read -r name value || [ -n "$name" ]; do
    value=${value%\"} && value=${value#\"}
    case "$name" in AI_PROJECTS_*) [ -n "${!name:-}" ] || export "$name=$value" ;; esac
  done <"$SERVER_ENV"
fi
SRC_DIR="${AGAINST_ALL_TOD_SRC_DIR:-${AI_PROJECTS_SERVER_ROOT:+$AI_PROJECTS_SERVER_ROOT/dev/ai_projects}}"
SITE_ROOT="${AGAINST_ALL_TOD_SITE_ROOT:-${AI_PROJECTS_SERVER_ROOT:+$AI_PROJECTS_SERVER_ROOT/html}}"
if [ -z "$SRC_DIR" ] || [ -z "$SITE_ROOT" ]; then
  printf '%s: set AI_PROJECTS_SERVER_ROOT in %s or in the environment; see "Deploy" in the README\n' \
    "$(basename "$0")" "$SERVER_ENV" >&2
  exit 1
fi
SITE_SUBPATH="${AGAINST_ALL_TOD_SITE_SUBPATH:-ai-projects/against-all-tod}"
# Keep in step with .nvmrc.
NODE_IMAGE="${AGAINST_ALL_TOD_NODE_IMAGE:-node:22.22.0-bookworm-slim}"
FORCE="${AGAINST_ALL_TOD_FORCE:-0}"

PROJECT_SUBDIR="projects/against-all-tod"
LIVE_DIR="$SITE_ROOT/$SITE_SUBPATH"
NEW_DIR="$LIVE_DIR.new"
PREVIOUS_DIR="$LIVE_DIR.previous"
DEPLOYED_COMMIT_FILE="$(dirname "$SRC_DIR")/against-all-tod.deployed-commit"
LOCK_FILE="$(dirname "$SRC_DIR")/against-all-tod.lock"

log() { printf '%s update-site: %s\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$*" >&2; }
step="starting"
trap 'log "FAILED while ${step}. The live site was not changed unless the step was \"swapping folders\"."' ERR

# Everything runs inside main() so bash reads the whole script up front; the checkout below
# replaces this very file, and bash must not read a half-changed script.
main() {
step="taking the lock"
mkdir -p "$(dirname "$LOCK_FILE")"
exec 9>"$LOCK_FILE"
if ! flock -n 9; then
  log "another update is already running; exiting"
  exit 0
fi

step="fetching $BRANCH"
if [ ! -d "$SRC_DIR/.git" ]; then
  log "cloning $REPO_URL into $SRC_DIR"
  git clone --quiet --branch "$BRANCH" "$REPO_URL" "$SRC_DIR"
fi
git -C "$SRC_DIR" fetch --quiet origin "$BRANCH"
# The checkout is only ever built from, so discarding local changes is safe.
git -C "$SRC_DIR" checkout --quiet --force --detach FETCH_HEAD
commit="$(git -C "$SRC_DIR" rev-parse HEAD)"

if [ "$FORCE" != "1" ] && [ -f "$DEPLOYED_COMMIT_FILE" ] \
  && [ "$(cat "$DEPLOYED_COMMIT_FILE")" = "$commit" ] && [ -f "$LIVE_DIR/index.html" ]; then
  log "$BRANCH is still at ${commit:0:8}; nothing to do (AGAINST_ALL_TOD_FORCE=1 rebuilds anyway)"
  exit 0
fi

step="building ${commit:0:8} in $NODE_IMAGE"
log "$step"
project_dir="$SRC_DIR/$PROJECT_SUBDIR"
rm -rf "$project_dir/dist"
# Run as the current user so the build files are not owned by root.
docker run --rm \
  --user "$(id -u):$(id -g)" \
  --volume "$project_dir:/app" \
  --workdir /app \
  --env HOME=/tmp \
  --env "VITE_BUILD_VERSION=${commit:0:8}" \
  "$NODE_IMAGE" \
  sh -c 'cp -n .env.example .env && npm ci --no-audit --no-fund && npm run build'
if [ ! -f "$project_dir/dist/index.html" ]; then
  log "the build finished but dist/index.html is missing"
  false
fi

step="copying the build next to the live folder"
mkdir -p "$(dirname "$LIVE_DIR")"
rm -rf "$NEW_DIR"
cp -a "$project_dir/dist" "$NEW_DIR"

step="swapping folders"
# Two renames in a row; the gap between them is a few milliseconds.
if [ -d "$LIVE_DIR" ]; then
  rm -rf "$PREVIOUS_DIR"
  mv "$LIVE_DIR" "$PREVIOUS_DIR"
fi
mv "$NEW_DIR" "$LIVE_DIR"
printf '%s\n' "$commit" >"$DEPLOYED_COMMIT_FILE"
log "deployed ${commit:0:8} to $LIVE_DIR (previous build kept in $PREVIOUS_DIR)"
}

main "$@"
