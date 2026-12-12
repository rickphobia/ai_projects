#!/usr/bin/env bash
# Tests the server settings reader that every web project keeps as deploy/server-env.sh: the copies
# must match, the reader must refuse any root or line it doesn't fully understand, and every deploy
# script must stop on a bad root before it touches a file, git or Docker.
# Run: scripts/tests/server-env.test.sh
set -euo pipefail

repo="$(cd "$(dirname "$0")/../.." && pwd)"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
failures=0

pass() { printf 'ok   %s\n' "$1"; }
fail() {
  printf 'FAIL %s\n' "$1"
  failures=$((failures + 1))
}

# Every project whose deploy scripts use the server root keeps an identical copy of the reader.
mapfile -t users < <(cd "$repo" && grep -l AI_PROJECTS_SERVER_ROOT projects/*/deploy/*.sh projects/*/deploy/*.service 2>/dev/null |
  grep -v '/server-env\.sh$' | cut -d/ -f2 | sort -u)
if ((${#users[@]} == 0)); then
  fail "no project uses AI_PROJECTS_SERVER_ROOT; this test has nothing to check"
fi
reader="$repo/projects/${users[0]}/deploy/server-env.sh"
for project in "${users[@]}"; do
  copy="$repo/projects/$project/deploy/server-env.sh"
  if [[ ! -f $copy ]]; then
    fail "$project uses AI_PROJECTS_SERVER_ROOT but has no deploy/server-env.sh"
  elif ! cmp -s "$reader" "$copy"; then
    fail "projects/$project/deploy/server-env.sh differs from projects/${users[0]}/deploy/server-env.sh"
  else
    pass "$project has the same deploy/server-env.sh"
  fi
done

good="$work/server-root"
mkdir -p "$good"
config="$work/config"
mkdir -p "$config/ai_projects"

# Runs the reader with server.env holding $1 and no AI_PROJECTS_ variable in the environment.
# Prints "root=<value> network=<value>" on success, or the error message.
read_with_file() {
  printf '%s\n' "$1" >"$config/ai_projects/server.env"
  # shellcheck disable=SC2016  # expanded by the inner bash
  env -u AI_PROJECTS_SERVER_ROOT -u AI_PROJECTS_DOCKER_NETWORK XDG_CONFIG_HOME="$config" SCRIPT_NAME=test \
    bash -c 'set -euo pipefail; source "$1"; load_server_env
      printf "root=%s network=%s\n" "${AI_PROJECTS_SERVER_ROOT-unset}" "${AI_PROJECTS_DOCKER_NETWORK-unset}"' \
    _ "$reader" 2>&1 || true
}

expect_refused() {
  local what=$1 content=$2 out
  out=$(read_with_file "$content")
  if [[ $out == test:* && $out != root=* ]]; then pass "refused: $what"; else fail "not refused: $what (got: $out)"; fi
}
expect_read() {
  local what=$1 content=$2 want=$3 out
  out=$(read_with_file "$content")
  if [[ $out == "$want" ]]; then pass "read: $what"; else fail "$what: want '$want', got '$out'"; fi
}

expect_refused "root ." "AI_PROJECTS_SERVER_ROOT=."
expect_refused "empty root" "AI_PROJECTS_SERVER_ROOT="
expect_refused "relative root" "AI_PROJECTS_SERVER_ROOT=server-root"
expect_refused "root /" "AI_PROJECTS_SERVER_ROOT=/"
expect_refused "root //" "AI_PROJECTS_SERVER_ROOT=//"
expect_refused "missing folder" "AI_PROJECTS_SERVER_ROOT=$work/no-such-folder"
expect_refused "root with a .. part" "AI_PROJECTS_SERVER_ROOT=$good/.."
expect_refused "root with a .. part in the middle" "AI_PROJECTS_SERVER_ROOT=$good/../server-root"
expect_refused "root with a . part" "AI_PROJECTS_SERVER_ROOT=$good/."
expect_refused "unmatched opening quote" "AI_PROJECTS_SERVER_ROOT=\"$good"
expect_refused "unmatched closing quote" "AI_PROJECTS_SERVER_ROOT=$good'"
expect_refused "mismatched quote pair" "AI_PROJECTS_SERVER_ROOT=\"$good'"
expect_refused "quote inside the value" "AI_PROJECTS_SERVER_ROOT=\"$good\"x\""
expect_refused "unknown key" "AI_PROJECTS_SERVER_ROOTS=$good"
expect_refused "export prefix" "export AI_PROJECTS_SERVER_ROOT=$good"
expect_refused "spaces around =" "AI_PROJECTS_SERVER_ROOT = $good"
expect_refused "trailing comment" "AI_PROJECTS_SERVER_ROOT=$good # the root"
expect_refused "network with a space" "AI_PROJECTS_DOCKER_NETWORK=my net"
expect_refused "network starting with -" "AI_PROJECTS_DOCKER_NETWORK=-net"
expect_refused "empty network" "AI_PROJECTS_DOCKER_NETWORK="

expect_read "bare absolute existing root" "AI_PROJECTS_SERVER_ROOT=$good" "root=$good network=unset"
expect_read "double-quoted root" "AI_PROJECTS_SERVER_ROOT=\"$good\"" "root=$good network=unset"
expect_read "single-quoted root" "AI_PROJECTS_SERVER_ROOT='$good'" "root=$good network=unset"
expect_read "comments, blank lines and a network" \
  "$(printf '# server settings\n\nAI_PROJECTS_SERVER_ROOT=%s\nAI_PROJECTS_DOCKER_NETWORK=web_net-1.0' "$good")" \
  "root=$good network=web_net-1.0"
expect_read "an empty file leaves both unset" "" "root=unset network=unset"

# A value in the environment wins over the file, and is checked the same way.
out=$(printf 'AI_PROJECTS_SERVER_ROOT=%s\n' "$work/no-such-folder" >"$config/ai_projects/server.env"
  XDG_CONFIG_HOME="$config" AI_PROJECTS_SERVER_ROOT="$good" SCRIPT_NAME=test \
    bash -c 'source "$1"; load_server_env; printf "root=%s\n" "$AI_PROJECTS_SERVER_ROOT"' _ "$reader" 2>&1 || true)
if [[ $out == "root=$good" ]]; then pass "the environment's root wins over the file"; else fail "env root: got '$out'"; fi
out=$(rm -f "$config/ai_projects/server.env"
  XDG_CONFIG_HOME="$config" AI_PROJECTS_SERVER_ROOT=. SCRIPT_NAME=test \
    bash -c 'source "$1"; load_server_env; printf "root=%s\n" "$AI_PROJECTS_SERVER_ROOT"' _ "$reader" 2>&1 || true)
if [[ $out == test:* ]]; then pass "refused: root . from the environment"; else fail "env root . not refused (got: $out)"; fi

# Every deploy script, given root ".", stops with a message before touching the folder it runs in,
# git, Docker or flock. Run from a folder that looks like a server root, with fake tools that log.
mkdir -p "$work/bin"
for tool in git docker flock npm; do
  printf '#!/usr/bin/env bash\nprintf "%%s %%s\\n" %s "$*" >>"%s/tools.log"\n' "$tool" "$work" >"$work/bin/$tool"
  chmod +x "$work/bin/$tool"
done
rm -f "$config/ai_projects/server.env"
for project in "${users[@]}"; do
  for script in "$repo/projects/$project"/deploy/update-site.sh "$repo/projects/$project"/deploy/rollback.sh; do
    [[ -f $script ]] || continue
    name="$project/deploy/$(basename "$script")"
    cwd="$work/cwd"
    rm -rf "$cwd" "$work/tools.log"
    mkdir -p "$cwd/html/ai-projects/$project.previous" "$cwd/dev"
    touch "$cwd/html/ai-projects/$project.previous/index.html"
    before=$(cd "$cwd" && find . | sort)
    if out=$(cd "$cwd" && env PATH="$work/bin:$PATH" XDG_CONFIG_HOME="$config" \
      AI_PROJECTS_SERVER_ROOT=. AI_PROJECTS_DOCKER_NETWORK=net "$script" 2>&1); then
      fail "$name ran with root ."
    elif [[ $out != *AI_PROJECTS_SERVER_ROOT* ]]; then
      fail "$name stopped without naming AI_PROJECTS_SERVER_ROOT: $out"
    elif [[ -e $work/tools.log ]] || [[ $(cd "$cwd" && find . | sort) != "$before" ]]; then
      fail "$name touched files or tools before stopping: $(cat "$work/tools.log" 2>/dev/null)"
    else
      pass "$name stops on root . before touching anything"
    fi
  done
done

# A systemd unit can't check a setting before it uses it, so no unit builds its command from one:
# ExecStart is a fixed path, and the script it runs reads and checks the settings itself.
for unit in "$repo"/projects/*/deploy/*.service; do
  [[ -f $unit ]] || continue
  name=${unit#"$repo"/}
  project=$(cut -d/ -f2 <<<"$name")
  exec_start=$(sed -n 's/^ExecStart=//p' "$unit")
  if grep -E '^(ExecStart|EnvironmentFile)=' "$unit" | grep -q -e '\$' -e 'server\.env'; then
    fail "$name builds ExecStart from a variable or loads server.env"
  elif [[ $exec_start != /path/to/deploy-checkout/projects/$project/deploy/* ]]; then
    fail "$name: ExecStart isn't the placeholder path the README's install sed fills in: $exec_start"
  else
    # What the README's install step does, run from the project's folder in a checkout.
    installed=$(cd "$repo/projects/$project" &&
      sed "s|/path/to/deploy-checkout/projects/$project|$PWD|" "$unit" | sed -n 's/^ExecStart=//p')
    if [[ -x $installed ]]; then
      pass "$name runs a fixed path, which the install step points at the real script"
    else
      fail "$name: after the install step, ExecStart is not an executable script: $installed"
    fi
  fi
done

if ((failures > 0)); then
  echo "$failures check(s) failed"
  exit 1
fi
echo "all checks passed"
