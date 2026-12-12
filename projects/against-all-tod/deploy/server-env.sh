# shellcheck shell=bash
# Reads where things live on the server, which isn't in this public repo. Sourced, not run.
# Every web project's deploy/ holds an identical copy (projects don't share code);
# scripts/tests/server-env.test.sh at the repo root checks that the copies match and tests them.
#
# Two settings, each from the environment or else from ~/.config/ai_projects/server.env:
#   AI_PROJECTS_SERVER_ROOT     the folder holding html/, dev/ai_projects, env/ and data/
#   AI_PROJECTS_DOCKER_NETWORK  the Docker network nginx is on (container projects only)
# server.env is read, never sourced. It may hold only blank lines, whole-line # comments and
# KEY=value lines for those two keys, the value bare or wrapped in one matched pair of quotes.
# A set root must be an absolute path to an existing folder, not / and with no . or .. part; a
# set network name must be a plain Docker name. Anything else stops the script with a message
# before it touches a file or Docker. A setting set nowhere is left unset for the script to report.

SERVER_ENV="${XDG_CONFIG_HOME:-$HOME/.config}/ai_projects/server.env"

server_env_stop() {
  printf '%s: %s; see "Deploy" in the README\n' "${SCRIPT_NAME:-$(basename "$0")}" "$*" >&2
  exit 1
}

server_env_read_file() {
  local text name value number=0
  [ -e "$SERVER_ENV" ] || return 0
  if ! [ -f "$SERVER_ENV" ] || ! [ -r "$SERVER_ENV" ]; then
    server_env_stop "$SERVER_ENV is not a readable file"
  fi
  while IFS= read -r text || [ -n "$text" ]; do
    number=$((number + 1))
    case "$text" in '' | '#'*) continue ;; esac
    if ! [[ $text =~ ^(AI_PROJECTS_SERVER_ROOT|AI_PROJECTS_DOCKER_NETWORK)=(.*)$ ]]; then
      server_env_stop "$SERVER_ENV line $number is not AI_PROJECTS_SERVER_ROOT=... or AI_PROJECTS_DOCKER_NETWORK=..."
    fi
    name=${BASH_REMATCH[1]}
    value=${BASH_REMATCH[2]}
    if [[ $value =~ ^\"([^\"\']*)\"$ || $value =~ ^\'([^\"\']*)\'$ ]]; then
      value=${BASH_REMATCH[1]}
    elif [[ $value == *[\"\']* ]]; then
      server_env_stop "$SERVER_ENV line $number has a quote that isn't one matched pair around the whole value"
    fi
    # A value already in the environment wins.
    [ -n "${!name+set}" ] || export "$name=$value"
  done <"$SERVER_ENV"
}

server_env_check_root() {
  local root=$1 part parts
  [[ $root =~ ^/[^[:cntrl:]]*$ ]] || server_env_stop "AI_PROJECTS_SERVER_ROOT must be an absolute path, not '$root'"
  [[ $root =~ ^/+$ ]] && server_env_stop "AI_PROJECTS_SERVER_ROOT must not be /"
  IFS=/ read -r -a parts <<<"$root"
  for part in "${parts[@]}"; do
    case "$part" in . | ..) server_env_stop "AI_PROJECTS_SERVER_ROOT must not have a . or .. part: '$root'" ;; esac
  done
  [ -d "$root" ] || server_env_stop "AI_PROJECTS_SERVER_ROOT is not an existing folder: '$root'"
}

load_server_env() {
  server_env_read_file
  if [ -n "${AI_PROJECTS_SERVER_ROOT+set}" ]; then
    server_env_check_root "$AI_PROJECTS_SERVER_ROOT"
  fi
  if [ -n "${AI_PROJECTS_DOCKER_NETWORK+set}" ] && ! [[ $AI_PROJECTS_DOCKER_NETWORK =~ ^[A-Za-z0-9][A-Za-z0-9_.-]*$ ]]; then
    server_env_stop "AI_PROJECTS_DOCKER_NETWORK is not a Docker network name: '$AI_PROJECTS_DOCKER_NETWORK'"
  fi
}
