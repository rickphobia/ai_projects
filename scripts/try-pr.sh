#!/usr/bin/env bash
# Builds a PR's web version on this machine and serves it, so you can try it before merging. For
# PRs whose build is too big for a `▶ Try this version` Artifact link (my-piggy's engine is ~40 MB).
#
# Browsers only run a Godot web build from HTTPS or localhost. When this machine has Tailscale with
# HTTPS certificates, the build is served at https://<machine>.<tailnet>.ts.net:<port>/ to your
# Tailscale devices (needs `sudo tailscale set --operator=$USER` once); otherwise only at
# http://localhost:<port>/.
#
# Usage: scripts/try-pr.sh <PR number> [--port N] [--keep]
#   --port N   port to serve on (default 8000)
#   --keep     keep the build folder after you stop the server (faster next time)
#   --projects print the projects it can build, one per line, and exit
#
# The PR is checked out in .claude/worktrees/try-pr-<N>-<port>, so no other checkout changes branch.
# Building runs the PR's code as you, and the repo is public, so before fetching anything it
# refuses a PR from a fork, one by an author not allowed, one changing any file outside one
# projects/<project>/ folder, and one it can't read all of that for.
# Press Ctrl+C to stop; the folder is then removed unless --keep was given.
#
# Settings (environment variables, all optional):
#   TRY_PR_RSS_NEWS_PASSWORD  the password an rss-news preview signs in with (default "preview")
#   ALLOWED_PR_AUTHORS        the GitHub logins whose PRs it builds, separated by spaces or commas
#                             (default: the account gh is signed in as; if gh can't say, it builds
#                             nothing)
set -euo pipefail

# A preview-only password, not the real site's: a preview has a throwaway database and is reachable
# only from this machine and your Tailscale devices.
rss_news_password="${TRY_PR_RSS_NEWS_PASSWORD:-preview}"

die() {
  printf 'try-pr: %s\n' "$*" >&2
  exit 1
}

usage() {
  sed -n '6,10p' "$0" | sed 's/^# \{0,1\}//'
  exit "${1:-0}"
}

# The projects build_web knows. scripts/previews.sh reads this list through --projects.
web_projects=(against-all-tod ascii-sky happy-cotton my-piggy pawn-swarm rss-news unfinished-business)

# Prints the GitHub logins whose PRs may be built, in lower case, one per line: ALLOWED_PR_AUTHORS,
# or else the account gh is signed in as. When neither gives a login it prints why and fails, so
# the caller builds nothing rather than guess.
allowed_authors() {
  local -a given=() logins=()
  local login
  IFS=$', \t\n' read -r -d '' -a given <<<"${ALLOWED_PR_AUTHORS:-}" || true
  for login in "${given[@]}"; do
    [[ -z $login ]] || logins+=("$login")
  done
  if ((${#logins[@]} == 0)); then
    login=$(gh api user --jq .login 2>/dev/null) || login=""
    if [[ -z $login ]]; then
      echo "ALLOWED_PR_AUTHORS is not set and gh could not say which account it is signed in as"
      return 1
    fi
    logins=("$login")
  fi
  for login in "${logins[@]}"; do
    if [[ ! $login =~ ^[A-Za-z0-9-]+$ ]]; then
      echo "not a GitHub login: '$login' (ALLOWED_PR_AUTHORS takes logins separated by spaces or commas)"
      return 1
    fi
    printf '%s\n' "${login,,}"
  done
}

# jq: why a PR (from gh pr list or gh pr view) must not be built, or null when it may. It must come
# from a branch of this repo, not a fork, be opened by one of $allowed, and change only files inside
# projects/<its project>/. gh lists at most 100 files, so a list shorter than changedFiles, or at
# that cap, counts as not fully read. Anything GitHub leaves out is a reason too.
# shellcheck disable=SC2016 # the $ names are jq's, not the shell's
pr_checks='
  def inside($p):
    type == "string" and startswith("projects/\($p)/")
    and (split("/") | all(. != "" and . != "." and . != ".."));
  def login:
    if (.author | type) == "object" and (.author.login | type) == "string" and .author.login != ""
    then .author.login else null end;
  def file_paths:
    if (.files | type) == "array"
    then [.files[] | if type == "object" and (.path | type) == "string" then .path else null end]
    else [] end;
  def project: (file_paths[0] // "" | capture("^projects/(?<p>[^/]+)/").p) // "-";
  def refusal($allowed):
    if .isCrossRepository == true then "it comes from a fork"
    elif .isCrossRepository != false then "GitHub did not say whether it comes from a fork"
    elif login == null then "GitHub did not say who opened it"
    elif ((login | ascii_downcase) as $a | $allowed | any(. == $a) | not) then
      "it was opened by \(login), who is not an allowed author"
    elif (file_paths | length) as $n | $n == 0 or $n >= 100 or $n != .changedFiles or any(file_paths[]; . == null)
    then "GitHub did not list all its files"
    elif project == "-" then "it changes files outside one project folder"
    elif (project as $p | all(file_paths[]; inside($p)) | not) then "it changes files outside projects/\(project)/"
    else null end;'

# Reads GitHub's REST list of PR N's files and succeeds when every path, and every path a file was
# renamed or copied from, is inside projects/<project>/. gh pr list shows a renamed file under its
# new path only, so a file moved in from scripts/ would otherwise look like the project's own.
# Fails with 1 when a file is outside (or a rename has no old path), and 2 when the list couldn't
# be read (gh failed, nothing listed, or not the shape expected), which may pass on a retry.
renames_inside() { # renames_inside <N> <project>
  local listed verdict
  listed=$(gh api --paginate "repos/{owner}/{repo}/pulls/$1/files?per_page=100") || return 2
  verdict=$(jq -r -s --arg p "$2" "$pr_checks"'
    (add // []) as $files
    | if ($files | type) != "array" or ($files | length) == 0 then "unreadable"
      elif all($files[];
        (.filename | inside($p))
        and if .status == "renamed" or .status == "copied" then (.previous_filename | inside($p))
            else (.previous_filename == null or (.previous_filename | inside($p))) end)
      then "inside" else "outside" end' <<<"$listed" 2>/dev/null) || return 2
  case $verdict in
    inside) return 0 ;;
    outside) return 1 ;;
    *) return 2 ;;
  esac
}
# Builds the project in the current folder and prints the folder to serve. Each web project's
# build steps come from its README. $2 names the build ("PR #41 · 1ae5b74").
build_web() {
  case $1 in
    happy-cotton | my-piggy)
      printf '%s\n' "$2" >version.txt # shown on the title screen
      command -v godot >/dev/null || die "godot not found; run projects/$1/scripts/setup-godot.sh"
      godot --headless --import >&2
      mkdir -p build/web
      godot --headless --export-release Web build/web/index.html >&2
      echo build/web
      ;;
    against-all-tod | ascii-sky)
      [ -f .env ] || cp .env.example .env
      npm ci >&2
      VITE_BUILD_VERSION="$2" npm run build >&2
      echo dist
      ;;
    pawn-swarm | unfinished-business)
      npm ci >&2
      npm run build >&2
      echo dist
      ;;
    rss-news)
      uv sync --locked >&2
      (cd pwa && npm ci && npm run build) >&2
      echo pwa/dist
      ;;
    *) die "don't know how to build '$1'; add it to build_web and web_projects in $0" ;;
  esac
}

# Prints this machine's Tailscale HTTPS name (e.g. box.tailnet.ts.net), or nothing.
tailscale_https_host() {
  command -v tailscale >/dev/null || return 0
  tailscale status --json 2>/dev/null | jq -r '(.CertDomains // [])[0] // empty' || true
}

# Commands run on exit, whatever the reason (see the traps in main).
cleanup_steps=()
cleanup() {
  local step
  for step in "${cleanup_steps[@]}"; do eval "$step" || true; done
}

main() {
  local pr="" port=8000 keep=0
  while (($# > 0)); do
    case $1 in
      --port) port=${2:?--port needs a number}; shift ;;
      --keep) keep=1 ;;
      --projects) printf '%s\n' "${web_projects[@]}"; exit 0 ;;
      -h | --help) usage 0 ;;
      -*) die "unknown option $1 (see --help)" ;;
      *) [[ -z $pr && $1 =~ ^[0-9]+$ ]] || die "not a PR number: $1"; pr=$1 ;;
    esac
    shift
  done
  [[ -n $pr ]] || usage 1

  cd "$(git rev-parse --show-toplevel)"
  local authors info refusal project
  local -a allowed
  authors=$(allowed_authors) || die "refusing PR #$pr: $authors"
  mapfile -t allowed <<<"$authors"
  info=$(gh pr view "$pr" --json isCrossRepository,author,files,changedFiles) || die "could not read PR #$pr"
  refusal=$(jq -r --args "$pr_checks"'refusal($ARGS.positional) // ""' "${allowed[@]}" <<<"$info") ||
    die "could not read PR #$pr's details"
  [[ -z $refusal ]] || die "refusing PR #$pr: $refusal"
  project=$(jq -r "$pr_checks"'project' <<<"$info")
  local inside=0
  renames_inside "$pr" "$project" || inside=$?
  ((inside != 1)) || die "refusing PR #$pr: it renames or copies a file in from outside projects/$project/"
  ((inside == 0)) || die "refusing PR #$pr: its full file list couldn't be read"

  git fetch -q origin "pull/$pr/head" || die "could not fetch PR #$pr"
  local sha worktree=".claude/worktrees/try-pr-$pr-$port"
  sha=$(git rev-parse FETCH_HEAD)
  if [[ -d $worktree ]]; then
    git -C "$worktree" checkout -q --detach "$sha"
  else
    git worktree add -q --detach "$worktree" "$sha"
  fi
  trap cleanup EXIT
  # Turn Ctrl+C, a closed terminal or kill into a normal exit, so the EXIT trap always runs.
  trap 'exit 130' INT TERM HUP
  if ((!keep)); then
    cleanup_steps+=("cd $(printf %q "$PWD") && git worktree remove --force $worktree && echo 'Removed $worktree.'")
  fi

  printf 'Building PR #%s (%s, %s)…\n' "$pr" "$project" "$(git rev-parse --short "$sha")"
  cd "$worktree/projects/$project"
  local site
  site=$(build_web "$project" "PR #$pr · $(git rev-parse --short "$sha")")

  # The server listens on localhost only; Tailscale serves it over HTTPS on the same port number.
  local host url
  host=$(tailscale_https_host)
  if [[ -n $host ]] && tailscale serve --bg --https="$port" "http://localhost:$port" >/dev/null; then
    cleanup_steps+=("tailscale serve --https=$port off >/dev/null && echo 'Stopped HTTPS on port $port.'")
    url="https://$host:$port/ (from your Tailscale devices; on this machine also http://localhost:$port/)"
  else
    url="http://localhost:$port/ (this machine only: browsers block Godot over plain http from other devices)"
  fi
  printf '\nPR #%s is at %s. Ctrl+C to stop.\n' "$pr" "$url"
  serve_web "$project" "$site" "$port"
}

# Serves the built site on localhost:$3 until stopped. Projects with a backend run it instead of a
# static file server, with a throwaway database inside the PR's checkout.
serve_web() {
  case $1 in
    rss-news)
      local password_hash
      password_hash=$(printf '%s\n' "$rss_news_password" | uv run rss-news hash-password) ||
        die "could not hash the rss-news preview password"
      RSS_NEWS_PORT=$3 RSS_NEWS_PWA_DIR=$2 RSS_NEWS_DATABASE_PATH=data/try-pr.sqlite3 \
        RSS_NEWS_PASSWORD_HASH=$password_hash RSS_NEWS_SESSION_SECRET=$(openssl rand -hex 32) \
        uv run rss-news serve
      ;;
    *) python3 -m http.server --bind 127.0.0.1 --directory "$2" "$3" ;;
  esac
}

main "$@"
