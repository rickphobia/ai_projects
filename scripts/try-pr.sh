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
#   --commit SHA --project P  build this commit of project P, which the caller checked (what
#              scripts/previews.sh passes); nothing is read from GitHub
#
# The PR is checked out in .claude/worktrees/try-pr-<N>-<port>, so no other checkout changes branch.
# Building runs the PR's code as you, and the repo is public. Run by hand, it reads the PR first
# and refuses one from a fork, one by an author not allowed, one changing any file outside one
# projects/<project>/ folder, and one whose details it can't read in full. Either way it builds
# only if the commit it fetches is the one checked.
# Press Ctrl+C to stop; the folder is then removed unless --keep was given.
#
# Settings (environment variables, all optional):
#   TRY_PR_RSS_NEWS_PASSWORD  the password an rss-news preview signs in with (default "preview")
#   ALLOWED_PR_AUTHORS        the GitHub logins whose PRs it builds, separated by spaces or commas
#                             (only when unset: the account gh is signed in as. Set but naming no
#                             login, or unset while gh can't say, nothing builds). Not read with
#                             --commit: the caller has checked the PR.
#   TRY_PR_WEB_PROJECTS       the projects it builds, space-separated (default none: all parked)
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

# The projects it builds. scripts/previews.sh reads this list through --projects. Parked projects
# (`abandoned` in the root README's index) are left out, though build_web keeps their steps for
# when one is unparked; all web projects are parked now, so the list is empty. TRY_PR_WEB_PROJECTS
# (space-separated) replaces it, for tests.
read -r -a web_projects <<<"${TRY_PR_WEB_PROJECTS-}"

# Prints the GitHub logins whose PRs may be built, in lower case, one per line: ALLOWED_PR_AUTHORS
# when it is set, or else the account gh is signed in as. When that gives no login (set but empty,
# or gh can't say) it prints why and fails, so the caller builds nothing rather than guess.
allowed_authors() {
  local -a given=() logins=()
  local login
  if [[ -n ${ALLOWED_PR_AUTHORS+set} ]]; then
    IFS=$', \t\n' read -r -d '' -a given <<<"$ALLOWED_PR_AUTHORS" || true
    for login in "${given[@]}"; do
      [[ -z $login ]] || logins+=("$login")
    done
    if ((${#logins[@]} == 0)); then
      echo "ALLOWED_PR_AUTHORS is set but names no login"
      return 1
    fi
  else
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
    if type != "object" then "the answer from GitHub was not a PR"
    elif .isCrossRepository == true then "it comes from a fork"
    elif .isCrossRepository != false then "GitHub did not say whether it comes from a fork"
    elif login == null then "GitHub did not say who opened it"
    elif (.headRefOid | type) != "string" or (.headRefOid | test("^[0-9a-f]{40}$") | not)
    then "GitHub did not give its head commit"
    elif ((login | ascii_downcase) as $a | $allowed | any(. == $a) | not) then
      "it was opened by \(login), who is not an allowed author"
    elif (file_paths | length) as $n | $n == 0 or $n >= 100 or $n != .changedFiles or any(file_paths[]; . == null)
    then "GitHub did not list all its files"
    elif project == "-" then "it changes files outside one project folder"
    elif (project as $p | all(file_paths[]; inside($p)) | not) then "it changes files outside projects/\(project)/"
    else null end;'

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

# Reads PR $pr from GitHub and, if it may be built, sets the caller's $commit (its head commit) and
# $project. Anything it can't read in full is refused, never guessed.
check_pr() {
  local authors info refusal
  local -a allowed
  authors=$(allowed_authors) || die "refusing PR #$pr: $authors"
  mapfile -t allowed <<<"$authors"
  info=$(gh pr view "$pr" --json isCrossRepository,author,files,changedFiles,headRefOid) ||
    die "could not read PR #$pr"
  jq -s -e 'length == 1 and (.[0] | type == "object")' >/dev/null 2>&1 <<<"$info" ||
    die "refusing PR #$pr: GitHub's answer could not be read"
  refusal=$(jq -r --args "$pr_checks"'refusal($ARGS.positional) // ""' "${allowed[@]}" <<<"$info") ||
    die "refusing PR #$pr: GitHub's answer could not be read"
  [[ -z $refusal ]] || die "refusing PR #$pr: $refusal"
  commit=$(jq -r .headRefOid <<<"$info")
  project=$(jq -r "$pr_checks"'project' <<<"$info")
}

main() {
  local pr="" port=8000 keep=0 commit="" project=""
  while (($# > 0)); do
    case $1 in
      --port) port=${2:?--port needs a number}; shift ;;
      --keep) keep=1 ;;
      --commit) commit=${2:?--commit needs a commit}; shift ;;
      --project) project=${2:?--project needs a project}; shift ;;
      --projects) ((${#web_projects[@]} == 0)) || printf '%s\n' "${web_projects[@]}"; exit 0 ;;
      -h | --help) usage 0 ;;
      -*) die "unknown option $1 (see --help)" ;;
      *) [[ -z $pr && $1 =~ ^[0-9]+$ ]] || die "not a PR number: $1"; pr=$1 ;;
    esac
    shift
  done
  [[ -n $pr ]] || usage 1

  [[ (-n $commit && -n $project) || (-z $commit && -z $project) ]] || die "--commit and --project go together"

  cd "$(git rev-parse --show-toplevel)"
  if [[ -n $commit ]]; then
    [[ $commit =~ ^[0-9a-f]{40}$ ]] || die "refusing PR #$pr: not a full commit SHA: $commit"
    [[ " ${web_projects[*]} " == *" $project "* ]] || die "refusing PR #$pr: can't build project '$project'"
  else
    check_pr
  fi

  git fetch -q origin "pull/$pr/head" || die "could not fetch PR #$pr"
  local sha worktree=".claude/worktrees/try-pr-$pr-$port"
  sha=$(git rev-parse FETCH_HEAD)
  # A push after the check would otherwise be built unchecked.
  [[ $sha == "$commit" ]] || die "refusing PR #$pr: GitHub now has ${sha:0:7} for it, not the checked ${commit:0:7}"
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
