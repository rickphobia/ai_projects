#!/usr/bin/env bash
# Notify once per condition per ticket PR head. Check draft age and app-tested
# against the head commit, even when the session has stopped.
#
# Notifications go to an ntfy topic (https://ntfy.sh, a free push app). The repo is public, so the
# topic lives outside it; anyone who knows the topic can read it, so it is a long random name.
#
# Usage: scripts/pr-alerts.sh [command]
#   (none)   one pass: send what's new
#   setup    make a topic if there is none, and say how to subscribe on the phone
#   test     send a test notification
#   send <title> <message> <url>  send one notification (auto-merge.sh reports its merges with it)
#
# Settings (environment variables, all optional):
#   PR_ALERTS_NTFY_URL  the topic's URL (default: read from ~/.config/ai-projects/ntfy-url)
#   PR_ALERTS_STATE     where the sent list lives (default ~/.local/state/ai-projects-pr-alerts)
set -euo pipefail
# shellcheck source=scripts/ticket-checks.sh
source "$(dirname "$0")/ticket-checks.sh"

config_file="$HOME/.config/ai-projects/ntfy-url"
state="${PR_ALERTS_STATE:-$HOME/.local/state/ai-projects-pr-alerts}"
sent_file="$state/sent"
# Enough to remember every open PR's last few commits; older lines are dropped.
readonly sent_keep=500

die() {
  printf 'pr-alerts: %s\n' "$*" >&2
  exit 1
}

usage() {
  awk '/^# Usage:/ {p=1} p { if (!/^# .*[^[:space:]]/) exit; sub(/^# /, ""); print }' "$0"
  exit "${1:-0}"
}

ntfy_url() {
  if [[ -n ${PR_ALERTS_NTFY_URL:-} ]]; then
    echo "$PR_ALERTS_NTFY_URL"
  elif [[ -s $config_file ]]; then
    tr -d '[:space:]' <"$config_file"
  fi
}

# notify <title> <message> <click url> [<try url>]: one push. Sent as JSON so a PR title with
# non-ASCII characters is fine, which HTTP headers are not.
notify() {
  local url
  url="$(ntfy_url)"
  if [[ -z $url ]]; then
    echo "pr-alerts: no ntfy topic (scripts/pr-alerts.sh setup), not sent: $1 — $2"
    return 0
  fi
  local body
  body="$(jq -n --arg topic "${url##*/}" --arg title "$1" --arg message "$2" --arg click "$3" \
    --arg try "${4:-}" '{topic: $topic, title: $title, message: $message, click: $click} +
      (if $try == "" then {} else {actions: [{action: "view", label: "Try it", url: $try}]} end)')"
  curl -fsS --max-time 20 -H 'Content-Type: application/json' -d "$body" "${url%/*}" >/dev/null ||
    die "couldn't reach ntfy for: $1"
  echo "pr-alerts: sent: $1"
}

# Succeeds while the ticket's own chat, the background session "<project>-<NN>", is working. One that
# waits for an answer is "blocked", so its draft is stuck. No session list counts as not working: an
# alert too many beats a stuck PR nobody hears about.
chat_works() { # chat_works <branch>
  local project=${1%%/*} number=${1#*/} working
  if ! working="$(claude agents --json </dev/null | jq -er '
      [.[] | select(.kind == "background" and .state == "working") | .name // empty] | join("\n")')"; then
    echo "pr-alerts: could not list sessions (claude agents --json), so $1 counts as stuck" >&2
    return 1
  fi
  grep -qxF -- "$project-${number%%-*}" <<<"$working"
}

# Prints "<number>\t<head sha>\t<branch>\t<kind>\t<message>\t<url>\t<try url>" for each open ticket PR with
# something to say. kind is ready, check, draft, owner, failed or conflict; only owner asks the
# owner for a step. A PR still running CI, or whose merge state GitHub hasn't worked out yet, prints
# nothing until a later pass.
alerts_due() {
  gh pr list --state open --limit 200 \
    --json number,title,url,headRefName,headRefOid,isDraft,labels,mergeable,statusCheckRollup,body |
    jq -r "$(ticket_filters)"'
      .[]
      | select(.headRefName | test("^[a-z0-9-]+/[0-9]+-"))
      | ([.statusCheckRollup[]? | select(.name == "ci-gate")] | last) as $gate
      | (if .mergeable == "CONFLICTING" then "conflict"
         elif $gate == null or $gate.status != "COMPLETED" then empty
         elif $gate.conclusion == "SUCCESS" and .mergeable == "MERGEABLE" then
           (if labeled("needs-owner") then "owner" else empty end),
           (if .isDraft == true then "draft"
            elif .isDraft != false then empty
            elif complete_labels and labeled("app-tested") then
              if labeled("needs-owner") then "owner-tested" else "ready" end
            else "check" end)
         elif ($gate.conclusion | IN("SUCCESS", "SKIPPED", "NEUTRAL")) then empty
         else "failed" end) as $kind
      | ((.body // "") | capture("▶ Try this version: \\[[^]]*\\]\\((?<u>[^)]+)\\)").u // "") as $try
      | (if $kind == "owner" then
           ([(.body // "") | split("\n")[] | rtrimstr("\r") | select(startswith("Needs owner: "))
             | ltrimstr("Needs owner: ") | select(length > 0)] | join(" / ")
             | if . == "" then "See the PR for the missing check." else . end)
         else .title end) as $message
      | [.number, .headRefOid, .headRefName, $kind, $message, .url, $try] | @tsv'
}

cmd_pass() {
  mkdir -p "$state"
  touch "$sent_file"
  local number sha branch kind message url try key committed
  while IFS=$'\t' read -r number sha branch kind message url try; do
    if [[ $kind == ready || $kind == owner-tested ]]; then
      if ! app_tested "$number" "$sha"; then kind=check
      elif [[ $kind == owner-tested ]]; then continue
      fi
    fi
    key="$number $sha $kind"
    if [[ $kind == conflict ]] && merges_cleanly "$number" "$sha"; then
      echo "pr-alerts: #$number: GitHub reports a conflict, git finds none. See 'A conflict only GitHub sees' in docs/workflow.md"
      continue
    fi
    grep -qxF "$key" "$sent_file" && continue
    case $kind in
      draft)
        if ! committed=$(head_time "$sha"); then
          echo "pr-alerts: cannot read head date for #$number" >&2
          continue
        fi
        (( $(date +%s) - committed > 7200 )) || continue
        if chat_works "$branch"; then continue; fi
        notify "PR #$number stuck as a draft" "$message. Nothing for you to do: the lead session picks it up." "$url" "$try" ;;
      check) notify "PR #$number not tested yet" "$message. This commit has no valid app-tested label. Nothing for you to do: a session has to test it." "$url" "$try" ;;
      ready) notify "PR #$number tested" "$message. Nothing for you to do: the merge timer or the lead session lands it. Try it if you like." "$url" "$try" ;;
      owner) notify "PR #$number needs a step from you" "$message" "$url" "$try" ;;
      failed) notify "PR #$number: CI failed" "$message. Nothing for you to do: a session has to fix it." "$url" ;;
      conflict) notify "PR #$number has a merge conflict" "$message. Nothing for you to do: a session has to merge main in." "$url" ;;
    esac
    echo "$key" >>"$sent_file"
  done < <(alerts_due)
  tail -n "$sent_keep" "$sent_file" >"$sent_file.new"
  mv "$sent_file.new" "$sent_file"
}

cmd_setup() {
  if [[ -z $(ntfy_url) ]]; then
    mkdir -p "$(dirname "$config_file")"
    (umask 077 && echo "https://ntfy.sh/ai-projects-$(head -c 18 /dev/urandom | base64 | tr -dc 'a-zA-Z0-9')" >"$config_file")
  fi
  local url
  url="$(ntfy_url)"
  cat <<EOF
Topic: ${url##*/}
On the phone: install the ntfy app, tap +, and subscribe to that topic (server ntfy.sh).
Then check it with: scripts/pr-alerts.sh test
EOF
}

main() {
  case ${1:-} in
    "") cmd_pass ;;
    setup) cmd_setup ;;
    test) notify "ai_projects alerts work" "Ticket PRs show up here. Each alert says whether you have to do something." "https://github.com" ;;
    send)
      [[ $# -eq 4 ]] || usage 1
      notify "$2" "$3" "$4"
      ;;
    -h | --help) usage 0 ;;
    *) usage 1 ;;
  esac
}

main "$@"
