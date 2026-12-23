# How we work with Claude Code

Distilled 2026-10-01 from Anthropic's [best practices](https://code.claude.com/docs/en/best-practices), Harper Reed's codegen workflow, and talks by Boris Cherny (creator of Claude Code), Matt Pocock, Dex Horthy and Andrej Karpathy. The skills are adapted from [mattpocock/skills](https://github.com/mattpocock/skills) and live in `.agents/skills/` (`.claude/skills` links to it for Claude Code).

Experienced engineers all land on the same loop: **spec → plan → build in small steps → verify → review → merge.** The difference between "vibe coding" and real engineering is that you stay responsible for the code — you read it.

## The loop

| # | Step | You type | What you get |
|---|------|----------|--------------|
| 1 | Start a session on `main`: in the cloud (claude.ai/code), or on the home server in your checkout of the repo | "New project: `pdf-summarizer`" (or "work on `projects/pdf-summarizer`") | Claude knows which folder it owns |
| 2 | Describe it | What you want and what the finished product looks like | — |
| 3 | Get grilled | `/grill-with-docs` | Rounds of questions in Claude Code's question picker, your recommended answer first. Builds `GLOSSARY.md` and decision records as you go |
| 4 | Write the spec | `/to-spec` | `docs/spec.md`. **Read it.** |
| 5 | Split into tickets | `/to-tickets` | `docs/tickets/01-…md`, `02-…md`, each with **Blocked by** and **Touches**, plus which can run in parallel. You approve the breakdown |
| 6 | Build the skeleton | `scripts/next-tickets.sh <name>` (or a new session: `/implement projects/<name>/docs/tickets/01-…md`) | Project runs, one test passes, CI green. One PR |
| 7 | Build in parallel | `scripts/next-tickets.sh <name>`: one background session per ticket that can start now | One PR per ticket |
| 8 | Review and merge | The timer merges eligible ticket PRs. The lead session merges the others (see "Merging without you"). To try one, use its `▶ Try this version` link (see "Previews"). GitHub only allows a merge once `ci-gate` is green | Tickets marked `done` on `main` |
| 9 | Deploy | On the home server: `projects/<name>/deploy/update-site.sh`, or ask a local session to run it | Live at `rickphobia.com/ai-projects/<name>/` |
| 10 | Repeat 7–9 | Tell your main session "merged": it **first** runs `scripts/stop-merged.sh <name>` (stops the finished sessions), then `scripts/next-tickets.sh <name>` again | — |

New feature on an existing project: start again at step 2 — `/to-spec` writes `docs/specs/<feature>.md` and `/to-tickets` continues the numbering.

Bug: `/diagnosing-bugs`. It builds a failing check first, then fixes.

## Rules for parallel work

- Only run tickets in parallel when all their blockers are `done` **and** their **Touches** don't overlap. Two sessions editing the same area is like two painters on the same wall.
- Each parallel ticket gets its own fresh session, branch and PR. Two small tickets of the same kind can share one session to save its start-up cost.
- **On the home server, each parallel session needs its own worktree.** Cloud sessions each get their own clone; local sessions share one checkout and would switch branches under each other. Start the extra ones from the repo root with `claude -w <project>-<NN>`: a worktree under `.claude/worktrees/`, on its own branch from `origin/main`, removed when you exit if it has nothing unsaved.
- Each ticket's session watches its own PR until it is green and mergeable: it fixes merge conflicts (by merging `main` in) and failing CI by itself, so a PR is only ready once it is green. A local session runs `gh pr checks --watch` (one command, not an event stream), tells you it is ready, and stops (reopen it with `claude --resume` to answer comments). A cloud session keeps watching until merge and answers review comments only for a big change; for a small one it completes the app checks and stops, and you resume it if CI fails. The lead session merges PRs the timer leaves.
- Merge one PR at a time; merging one can make the next conflict, and its session then fixes that.

## Starting tickets with `scripts/next-tickets.sh`

On the home server, from your checkout of the repo (any branch):

```bash
scripts/next-tickets.sh my-piggy --dry-run   # show the plan, start nothing
scripts/next-tickets.sh my-piggy             # show the plan, ask, then start
scripts/next-tickets.sh my-piggy 04 05       # consider only these tickets
```

It reads the tickets from `origin/main` and starts a ticket when:

- its status is `ready` and every ticket in **Blocked by** is `done`;
- nobody is working on it: no `<project>/<NN>-…` branch, no open PR, no running session named `<project>-<NN>`;
- none of its **Touches** areas is taken by a running or starting ticket.

Limits keep the home server usable (4 cores, 15 GB):

- At most 5 ticket sessions run at once across all projects (`NEXT_TICKETS_MAX_SESSIONS` changes that).
- A project can set its own limit in `docs/tickets/.max-parallel`. RickNotes sets 3: builds run on the laptop and VMs, and builders take turns on the test tablets.

Each one runs as `claude --bg` with Opus 5.6 in auto permission mode, at the ticket's **Effort** (default: medium for 01, low otherwise), and moves into its own worktree before it edits anything. Each is started in its own systemd user scope (`systemd-run --user --scope -p OOMPolicy=continue`; `NEXT_TICKETS_OWN_SCOPE=0` turns that off): the first `claude --bg` starts the background service that hosts every session, and without its own scope that service dies with whatever started it, such as the after-merge timer's run or a restarted remote-control session.

`OOMPolicy=continue` keeps the scope, and so every session in it, alive when the kernel kills one process in it for memory.

**Answering them.** Run `claude agents` (agent view). A session that needs you is under **Needs input** with the question or permission prompt on its row: press `Space` to reply in place, or `Enter` to open the full session. While agent view is open, Claude Code sends a terminal notification when a session needs input, finishes or fails; in any other session the footer shows `← N agents` waiting. Sessions stop and wait for the guardrail prompts (force-push, `rm -rf` …) and for questions `/implement` asks.

**Stopping them after merge.** A finished session stays idle until it exits, holding 200–400 MB of RAM. `scripts/stop-merged.sh [<name>] [--dry-run]` stops every background ticket session whose PR is merged (it leaves a session that is still working, or whose ticket has another open PR). Its conversation is kept: `claude attach <id>` reopens it. When you tell a local session a PR is merged, it runs this for you, before anything else. If `scripts/stop-merged.sh` is missing, the repo root is behind `origin/main` (it doesn't pull by itself): fast-forward it with `git fetch origin main && git merge --ff-only origin/main`, then run the script. A stale root also means new sessions read an old `AGENTS.md`. Anything you miss is caught by `claude-reaper` after 2 h idle.

**Doing it without being told.** On the home server, check that `python3 -I -c 'import yaml'` works (PyYAML). Keep RickNotes off until the owner enables it after AI-59, AI-58 and RickNotes tickets 55–60. **Before install**, run both opt-outs from the updated checkout. Move the reviewed tag as described below before installing.

```bash
scripts/after-merge.sh off ricknotes
scripts/after-merge.sh automerge off ricknotes
scripts/after-merge.sh install
```

Before enabling the timer and starting the first pass, installation lists which projects will start tickets and which will merge. For every CI project, it warns once per switch still using its default and prints the command to turn that switch off. Installation continues immediately.

Every five minutes the timer reads the project directories and `.github/workflows/ci.yml` on `origin/main`. A job ID matching a project name enables both ticket starts and auto-merge by default, including for future projects.

If the workflow is missing, malformed or has no jobs, the timer logs one warning and uses only explicit opt-ins for that pass. Session cleanup and PR alerts still run.

Each pass runs `auto-merge.sh` and `fix-conflicts.sh` for projects with merging enabled, stops merged sessions for every project, then runs `next-tickets.sh <project> --yes` where starts are enabled. Newly unblocked tickets can start in that same pass, within the session limits above. A branch without a running session stays paused. Each session costs tokens.

Each pass then runs `stop-idle-vm.sh` (even when RickNotes starts and auto-merge are off) and `pr-alerts.sh`. Without `~/.config/ai-projects/emulator-vm.env`, `stop-idle-vm.sh` does nothing. If `claude agents --json` cannot be read, it logs why, leaves the VM running and fails the pass.

The two switches are independent. Run `scripts/after-merge.sh status` to see both settings and their reasons for every project. Overrides persist in the timer's state folder across installs. `uninstall` removes the timer, installed scripts and explicit opt-ins. Both opt-outs survive a reinstall. Use `uninstall --purge` to remove them too.

| Command after `scripts/after-merge.sh` | Effect |
|---|---|
| `off <project>` | Stop automatic starts, including after new merges. |
| `automerge off <project>` | Stop the timer's merges and disable automatic conflict fixes. |
| `on <project>` | Clear the start opt-out. Without a CI job, explicitly enable starts. |
| `automerge on <project>` | Clear the merge opt-out. Without a CI job, explicitly enable merging. |

Both `on` commands check that the project exists on `origin/main`. Projects without a matching job stay off unless explicitly enabled, including by an existing opt-in. To pause a project completely, use both `off` commands. To see the log, run `journalctl --user -u ai-projects-after-merge --since today`.

**Merging without you.** Only the timer merges eligible tickets. The timer requires a branch named `<project>/<NN>-…`, a PR out of draft with no `needs-owner` label, a green `ci-gate`, no merge conflict and a fresh `app-tested` label. It merges the exact commit whose checks passed and sends "PR #N merged by itself" to your phone.

The session that leads the work merges every other PR without asking you, never the one that built it.

- Scripts, CI and anything else outside a project: `ci-gate` is green and a model from another company than the builder's agreed to the final commit.
- Docs only: `ci-gate` is green and there is no conflict.
- Rule files (`AGENTS.md`, `CLAUDE.md`, skills): you first said yes to the exact words.
- Specs and tickets: you first said yes to what they say.

The timer uses the creation time of GitHub’s earliest check suite for the head SHA as its push time. The current `app-tested` label needs a `labeled` event strictly after that time. Rerunning CI leaves the first timestamp unchanged. Missing or unreadable evidence blocks merging. The timer cannot see the app run itself.

Known limit: the gate reads the earliest check suite GitHub made for the head SHA, so a SHA already pushed before (on another branch or in a closed PR) keeps that older push time.

The PR must come from a branch of this repo and an allowed author. Every changed path, including the original path of a rename, must be inside `projects/<project>/`. The timer leaves incomplete information for the lead session to review, including PRs with 100 or more files (`gh` lists at most 100).

One outside file may change too: `scripts/lint-baseline.json`, when the PR only lowers or removes its own project's limits in it. A raised or added limit, a deleted 0, another project's, or a file it can't read waits for the lead session, and the log says why.

A limit no longer needed drops to 0 and keeps its line, so two PRs that lower different files' limits merge without a conflict; 0 means the normal limit applies.

By default the allowed author is the account signed into `gh`. Set `ALLOWED_PR_AUTHORS` to a list of logins separated by spaces or commas to override it. With no allowed login, nothing merges and the log explains why.

Conflict sessions run only for projects with auto-merge on and use the same author and repository rules. For a conflict, even in draft, `fix-conflicts.sh` starts a session under the ticket's name once per head commit, stopping an idle or blocked session first.

It merges `main` into the branch and repeats the checks. If that fails, the PR waits for the lead session. Deployments still wait for you to run `deploy/update-site.sh`.

**A conflict only GitHub sees.** GitHub can report a conflict where git finds none. It happens when a ticket's branch was merged into another one before it reached `main`, which gives the PR two merge bases.

So `fix-conflicts.sh` and `pr-alerts.sh` first try the merge with `git merge-tree`, which changes no branch or working file. If it is clean, no session starts and no alert is sent; each pass logs one line with the PR's number. If the try fails, the log says so and the PR counts as a real conflict.

The PR still can't land until `main` is merged in. The session that leads the work does that. First take the PR back to draft and remove the label (skip a step that is already so):

```bash
gh pr ready <N> --undo
gh api -X DELETE "repos/{owner}/{repo}/issues/<N>/labels/app-tested"
```

Once both are done, merge in the ticket's own worktree and push, never forced:

```bash
git fetch origin main
git merge --no-edit origin/main
git push
```

The new commit needs its app checks and any outside check again.

**App checks before ready.** `/implement` opens ticket PRs as drafts. The session runs every ticket check in the app on that commit and posts the evidence in the PR body. Android uses `/verify-ricknotes` on the emulator. Web uses Playwright against the built page. Only after every check passes and the evidence is posted does the session apply `app-tested` and mark the PR ready.

Before pushing again, including a conflict fix, return to draft and remove the old label. Test the new head and apply the label again. Failed or pending checks keep the PR in draft. For a step the session cannot drive, it records `Needs owner: <step> — <why>`, completes the other checks and adds `needs-owner`. The owner does the missing step; then the lead session merges.

**Hearing when a PR needs you.** Each pass runs `scripts/pr-alerts.sh`. Expect one notification of each kind per ticket PR head commit. Only “needs a step from you” asks you to do something; every other one says there is nothing for you to do.

| Alert | When | Who acts |
|---|---|---|
| needs a step from you | Green, mergeable and labelled `needs-owner`, even in draft. It names the step and the reason. | You |
| tested, lands without you | Ready, green and with a valid `app-tested` label. | The timer, or the lead session |
| not tested yet | Ready and green, but without a valid `app-tested` label. | A session tests it |
| stuck as a draft | A green draft, over two hours after its head commit, whose own session isn't working. | The lead session |
| CI failed | `ci-gate` failed. | A session fixes it |
| has a merge conflict | A conflict git finds too, or one it couldn't check. | A session merges `main` in |

The alert includes the preview button when there is a preview, except for failed CI and conflicts.

For phone alerts, run `scripts/pr-alerts.sh setup` on the home server to create a random [ntfy](https://ntfy.sh) topic. Keep it private. Anyone who knows the topic can read it. Subscribe in the ntfy app and check with `scripts/pr-alerts.sh test`. Without a topic, alerts only go to the log.

**Which scripts the timer runs.** Each pass installs the five commands (`auto-merge.sh`, `fix-conflicts.sh`, `stop-merged.sh`, `next-tickets.sh`, `pr-alerts.sh`) and their shared `ticket-checks.sh` from the tag `server-scripts`, never from `main`, so a merge can't change what the home server runs by itself.

When the tag includes `stop-idle-vm.sh`, it also installs `stop-idle-vm.sh` and `emulator-vm.sh` together; an older tag without `stop-idle-vm.sh` keeps the other steps running and warns if the VM config exists. Once you have read what changed in `scripts/` on `main`, move the tag from your checkout:

```bash
git fetch origin main && git tag -f server-scripts origin/main && git push -f origin server-scripts
```

The installed timer, its workflow reader `ci-jobs.py` and its own check `stale-timer.sh` come from your checkout. When any of them changes, or the service unit that `install` writes, run `scripts/after-merge.sh install` from the updated checkout after moving the tag.

It starts a pass immediately. Until then, each new tag commit gives one log warning and one phone alert, and the installed copy keeps running.

The unit sets `BOARD_OWNER=job:ai-projects-after-merge`, the name by which the home server's merge guard lets the timer land tested ticket PRs. A timer installed before that line existed needs a reinstall to get it. The sessions the timer starts don't inherit it.

The next pass (within 5 minutes) installs them and logs the commit. If the tag can't be fetched, isn't a commit or lacks a required file, the pass logs one warning and runs the copies installed earlier. With no tag and nothing installed yet, the pass fails and says how to make the tag. `AFTER_MERGE_TAG` names another tag.

If the tagged or cached merge script lacks support for `needs-owner` or the check suite time comparison for `app-tested`, the timer logs a pause and withholds all automatic merges and CI defaults. Explicit ticket starts, session cleanup and alerts continue. Move the tag to the reviewed version to resume. `status` reports configured switches. Check the log for a paused pass.

**Cost.** A background session costs the same as opening a new session by hand: same model, same prompt caching, same start-up read of `AGENTS.md` and the ticket. Running three at once spends the same tokens sooner; it doesn't add any. Two things do add cost: a session left waiting for more than an hour loses its cache, so answer within the hour; and auto mode's safety check on risky actions uses a little extra.

### Emulator VM launcher contract

When `~/.config/ai-projects/emulator-vm.env` exists, `stop-idle-vm.sh` stops the Cloud VM and closes `=emu-tunnel` only when RickNotes has no working or blocked background `ricknotes-<NN>` session in `claude agents --json`, no awake builder registered in `$AFTER_MERGE_STATE` (default `~/.local/state/ai-projects-after-merge`) and no open chat holding the emulator's lock.

Builders and the timer must share the same OS user, default tmux socket and `$AFTER_MERGE_STATE`.

- Before starting a builder, the launcher removes any leftover `$AFTER_MERGE_STATE/builders/<name>.sleep`, writes `$AFTER_MERGE_STATE/builders/<name>.pid` (one line, the launcher's PID, via a temp file and `mv`), and removes that `.pid` file on exit. A `.pid` file whose PID is not alive counts as gone; a malformed or unreadable `.pid` file warns and counts as awake.
- While sleeping on a usage limit, the launcher writes `$AFTER_MERGE_STATE/builders/<name>.sleep` (one line, the wake time in Unix seconds), atomically via a temp file and `mv`. Before resuming, it removes that file, runs `.agents/skills/verify-ricknotes/helpers/boot-emulator.sh`, and resumes only if that succeeds.
- A builder counts as asleep only when its `.sleep` file is a regular non-symlink file holding a single whole number (at most 18 digits after stripping leading zeros) strictly in the future; anything else counts as awake. Orphan `.sleep` files with no `.pid` file are ignored.
- `stop-idle-vm.sh` and `boot-emulator.sh` both take `flock` on `$AFTER_MERGE_STATE/emulator-vm.lock`. `stop-idle-vm.sh` reads the session inventory and builder markers inside that lock, so a stop cannot land on a VM a builder just woke.

**A second tablet.** Each `emulator-vm-2.env` (to `-9`) beside that file adds a tablet on its own VM ([setup and use](../.agents/skills/verify-ricknotes/emulator-vm.md#a-second-tablet)). The rules above are for the first VM.

A further one goes by its own lock: `stop-idle-vm.sh` stops it once nobody has held that tablet, or waited while it could be handed out, for `EMULATOR_VM_IDLE_GRACE` seconds (default 600). Passes run every five minutes, so it is off 10 to 20 minutes after its last turn.

Its flock is `$AFTER_MERGE_STATE/emulator-vm-2.lock`, and trouble with one VM doesn't keep the pass from the others.

**Taking turns.** One chat at a time holds each VM emulator, through `.agents/skills/verify-ricknotes/helpers/emulator-lock.sh` (`acquire [NAME [WAIT_S]]`, `release [NAME]`, `who`, `waits`, `run COMMAND`).

- The line is first come, first served. The helpers that change the emulator (boot, install, tap, push a PDF, shut down) refuse a chat that doesn't hold the lock. Reading ones don't, unless there are several tablets: then nothing else says which one to read. A local emulator needs no lock.
- A chat's name is its worktree folder's name, unless `EMULATOR_LOCK_NAME` says otherwise.
- A holder whose chat has closed loses the lock to the next in line. An open chat never does, however quiet. A person in a terminal has no chat to watch, so a forgotten lock needs `release NAME`, and until then it keeps the VM running.
- The lock lives in `$AFTER_MERGE_STATE/emulator-lock`, with every turn in its `emulator.log`. `EMU_LOCK_STATE` moves it: chats and the timer must all see the same folder.

## Previews

The home server never fetches or builds pull request code: a build runs that code as the server's user, and the repo is public. RickNotes (Android) gets a Preview APK from CI, which writes its link into the PR body's `▶ Try this version:` line (`projects/ricknotes/scripts/pr-try-link.sh`). A project with something to look at gets an Artifact link from its session (`/implement` step 6).

The old web previews are off. `scripts/previews.sh sync`, which the old previews timer still runs every minute, only stops any preview left running. Switch that timer off for good from your checkout:

```bash
scripts/previews.sh uninstall
```

`scripts/try-pr.sh` builds nothing; it stays until that timer is off, because the timer copies it from `main` once more.

## What protects `main`

You won't read every line of a 2,000-line PR, so automation carries most of the checking:

- **`ci-gate`** is the one required check: the last job of `.github/workflows/ci.yml`, the one workflow that runs on pull requests and on `main`. Its first job finds which parts a PR changes, each changed part's jobs run (the repo's own scripts, and each project that isn't parked), and `ci-gate` needs all of them: it fails unless each one passed or was skipped, so a cancelled or failed job turns it red. A PR that changes only docs runs no project job, only the repo's own checks, and goes green in about two minutes. Re-running a failed job by hand re-runs `ci-gate` with it. A PR runs its own copy of `ci.yml`, so a PR could weaken the gate; `scripts/tests/ci-workflow.test.sh` fails if `ci-gate` drops a job from `needs:` or stops failing on a failed one, and a change to `.github/` is a repo PR, which the timer never merges: a model from another company checks it first. This repo is public, so its checks run on GitHub's machines, never on the owner's own test machines.
- **Same tools as CI.** CI runs shellcheck 0.9.0.6, so run it locally the same way: `uvx --from shellcheck-py==0.9.0.6 shellcheck <files>` (a newer shellcheck flags things CI doesn't, and the reverse).
- **Fast checks before a push.** `.githooks/pre-push` runs the lint ratchet, and shellcheck on the changed scripts CI checks, on the commit being pushed. Turn it on once per clone: `git config core.hooksPath .githooks`. `git push --no-verify` skips it once.
- **Ticket size.** `/to-tickets` aims for about 500 hand-written changed lines per ticket, so a PR can be skimmed.
- **Review line.** Every PR body says which review ran: `/review-diff` (Standards and Spec) for big or core-rule changes, `/review-diff --spec-only` (fresh Spec reviewer) for small ones.
- **Guardrails.** `.claude/settings.json` (linked, along with `.claude/hooks`, from each project's `.claude/`, because a session reads settings only from the folder it starts in) blocks reading `.env` files and asks before force-pushes, `git reset --hard`, `git clean -f`, `git branch -D` and `rm -rf`. It also runs the hook `.claude/hooks/guard.sh` before each Bash, Edit and Write call, in sessions started at the root or in a project folder: it blocks a Bash command that names `.env`, `.env.local` or `.env.<mode>.local` (`.env.example` passes), an edit under the root `scripts/` or `.github/` (checked against both the session's logical root and the repo's physical root, so a linked repo path is caught too while a project's own `scripts/` stays editable), and any edit through a symlink inside the repo (including the project `.claude/` links). A session whose task is that tooling starts with `AI_PROJECTS_ALLOW_INFRA_EDITS=1`, which lifts the edit rules only. The hook matches text, so it catches accidents, not a determined command; its header lists the exact rules. It needs `jq`: without it, it warns and lets every call through. Agent worktrees get only the `.env.example` files (`.worktreeinclude`), never real `.env` files.
  - **Codex and Antigravity.** `.codex/hooks.json` and `.agents/hooks.json` run `guard.sh` via `.claude/hooks/guard-adapter.sh` (blocking `.env` commands and repo-tooling edits). Codex loads `.codex/` only for a trusted project and runs a project hook only after `/hooks` trusts it (and again after every change to the hook); Antigravity loads hooks only in a trusted workspace.

## Keeping token use down

Each step in a session re-reads everything the session has seen so far, so long sessions get expensive fast.

- **Opus 5.6 for everything; pick the effort, not the model.** Opus costs twice Sonnet per token but needs fewer tokens per task, so per finished task it is as cheap or cheaper at the same quality (Artificial Analysis, 2026-10, measured on Opus 5.5: Opus low 42 points for $0.55 vs Sonnet medium 41 for $0.59; Opus medium 51 for $1.34 vs Sonnet high 47 for $1.08). Use **medium** for grilling, `/to-spec`, `/to-tickets` and hard tickets (walking skeletons, tricky logic), **low** for small tickets. If a low ticket needs more than one fix round, move it to medium. Avoid high and above unless a ticket keeps failing: cost climbs fast for little gain. Re-check when new models ship.
- **The one exception: plain lookups go to Haiku 5.5.** The `fact-finder` subagent (`.claude/agents/fact-finder.md`, read-only, low effort) answers questions like "where is X used" or "what does the tuning file say" at about 1/40 of Opus's price per token ($0.10/$0.50 vs $4/$20 per million). It got six happy-cotton lookups right in a 2026-10-08 test, about 1 cent for 63k tokens. Haiku isn't careful enough for anything important, so it never reviews, designs, debugs or makes a judgment call: those stay on Opus. `/grilling` uses it for its fact lookups.
- **Keep the saved default at medium.** `/effort <level>` is saved as the default for every new session, so raising it for one hard task raises it for all of them. Set it back with `/effort medium` when that task is done.
- **Keep sessions short.** Start a fresh session when the topic changes or the old one has run all day. Ticket files hold the status (`ready` / `done`), so nothing is lost. The planning session ends once the tickets are committed; changes to the workflow itself get their own short session.
- **Watch a PR only when it matters.** Every GitHub event adds a few thousand tokens that are re-read for the rest of the session, so only big changes subscribe to PR activity (see `/implement` step 8). A local `gh pr checks --watch` is a single command and fine for any size. The planning session never watches PRs; a second watcher doubles the cost.
- **Batch small changes.** Collect small fixes (a rename, a doc line) into one session instead of one session each.
- **Full `/review-diff` only for big tickets** (see `/implement`). A full run starts two extra sessions (Standards and Spec); smaller tickets run `/review-diff --spec-only`, which starts one.
- **No agents or multi-agent workflows in parallel** unless the owner asks. Each one has its own full cost. The exceptions, which start agents by design:
  - the `fact-finder` lookups above;
  - `/review-diff`'s reviewers: the Spec reviewer on every ticket (one extra agent), plus the Standards reviewer on big tickets (two);
  - the 3+ designers of Design It Twice (`codebase-design`), which runs only when the owner asks for alternative interfaces.
- **Check where the money goes** on the account usage page (cost per session and model) before guessing.

## Habits that prevent slop

- **Read the code, not just the plan.** Dex Horthy's team stopped reading code for six months and had to rip out large parts.
- **Fresh session per ticket.** Quality drops once the context is ~40% full. After two failed corrections, `/clear` and restate the problem instead of arguing.
- **Keep `AGENTS.md` short.** It loads into every session (`CLAUDE.md` is `@AGENTS.md` plus a few Claude-only lines), so every line is paid for every time. For each line ask "would an agent make a mistake without this?" Add a line each time an agent gets something wrong; prune after model upgrades. Detail goes in the doc for its topic, with a one-line pointer. `scripts/tests/agents-md.test.sh` fails when `AGENTS.md` reaches 6,000 bytes or either file has a line over 400 characters: Codex reads at most 32 KiB of rule files joined, and Antigravity 24,000 bytes per file.
- **Turn hard rules into settings.** `AGENTS.md` is advice; permission rules in `.claude/settings.json` always apply (see "What protects `main`"). Format and lint run in CI and before every commit. Reach for a hook only when a rule needs logic a permission pattern can't express.
- **Guard the tests.** Agents have been caught mocking, editing or hard-coding tests to go green. Every ticket gets a fresh `/review-diff` check against the ticket (`--spec-only` on small ones, both axes on big ones).
- **Give it the docs.** Paste URLs or use Context7 so it doesn't invent APIs.
- **Security for anything deployed:** no API keys in frontend code, database access rules switched on. These are the most common holes in AI-built apps.

## Skills reference

| Skill | Use it to |
|-------|-----------|
| `/grill-with-docs` | Get interviewed about an idea; records glossary terms and decisions |
| `/grilling` | Same interview, without writing docs |
| `/to-spec` | Turn the conversation into a spec file |
| `/to-tickets` | Turn a spec into ticket files with blockers and parallel batches |
| `/implement` | Build one ticket end to end, open a PR and keep it green until it merges |
| `/tdd` | Test-first loop (used by `/implement`) |
| `/review-diff` | Review a diff against `AGENTS.md`, `docs/new-project.md` and the ticket |
| `/pr` | Write a PR description with evidence and risk |
| `/diagnosing-bugs` | Debug with a failing check first |
| `codebase-design`, `domain-modeling` | Reference vocabulary the other skills load |
