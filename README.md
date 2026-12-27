# ai_projects

A home for the AI projects I build with Claude Code. Each project lives in its own folder and stands on its own.

Think of this repo as a bookshelf: every project is a separate book. Books sit side by side, but you can pull one off and read it without the others.

## Layout

```
ai_projects/
├── README.md            # this file: what the repo is and the project index
├── AGENTS.md            # rules every coding agent follows here (Codex, Antigravity, Claude Code)
├── CLAUDE.md            # @AGENTS.md plus the Claude Code-only lines
├── .agents/             # shared skills (linked from .claude/skills) and Antigravity hooks.json
├── .claude/agents/      # fact-finder: cheap read-only lookups on Haiku, used by /grilling
├── .claude/settings.json  # guardrails (permission rules, guard hook); each project links to it
├── .codex/hooks.json    # Codex PreToolUse hook wiring to .claude/hooks/guard-adapter.sh
├── .githooks/           # pre-push: CI's fast checks before each push (turned on below)
├── .github/             # ci.yml: one CI workflow; its last job, ci-gate, is the check main requires
├── scripts/             # next-tickets.sh: start ticket sessions; after-merge.sh: the ticket loop's timer
├── docs/                # how we work (workflow.md), new projects (new-project.md), tools (tooling.md)
├── projects/
│   └── <project-name>/  # one folder per project, fully self-contained
│       ├── README.md    # what it is, how to run it, current status
│       ├── docs/        # its spec, tickets and decision records
│       └── ...          # the project's own code, deps, config
└── templates/
    └── project/
        └── README.md    # starting point for a new project's README
```

## Rules

1. **One folder per project** under `projects/`. Use lowercase with hyphens: `projects/pdf-summarizer`.
2. **No sharing between projects.** A project never imports code from another project. If two need the same thing, copy it.
3. **Each project manages its own dependencies** (`package.json`, `requirements.txt`, etc.) inside its own folder. Nothing is installed at the repo root.
4. **Each project has a README** based on `templates/project/README.md`.
5. **Each project is built to company standards**: clear structure, tests, typed code, real logging, no hard-coded secrets. The rules are in `AGENTS.md`; the full code standards in `docs/new-project.md`.
6. **Add the project to the index below** when you create it.

## Working on a project

Once per clone, run `git config core.hooksPath .githooks`: a push that would fail CI's lint ratchet or shellcheck is then refused with the reason. It needs `python3` and [`uvx`](https://docs.astral.sh/uv/).

Start Claude Code at the repo root, locally or in the cloud (claude.ai/code, which always starts there), and name the project in your first message, e.g. "work on `projects/my-project`". `scripts/next-tickets.sh` starts its sessions from the root too.

The rules are shared; the code is not. Like a company handbook that every team follows, while each team keeps its own codebase.

A session started inside a project folder would also load that project's own `CLAUDE.md` and `.mcp.json`; no project has either yet (checked 1 Nov 2026). It reads `.claude/settings.json` (the guardrails: no reading `.env`, ask before force-pushes and hard resets, and the hook `.claude/hooks/guard.sh`) only from the folder it starts in, so each project links both `.claude/settings.json` and `.claude/hooks` to the root ones (see "Guardrails" in `docs/workflow.md`).

Codex (`.codex/hooks.json`) and Antigravity (`.agents/hooks.json`) run the same `guard.sh` checks through `.claude/hooks/guard-adapter.sh`. One-time trust step: Codex loads `.codex/` only for a trusted project and runs a project hook only after `/hooks` trusts it (again after every change to the hook); Antigravity loads hooks only in a trusted workspace.

**A local session that changes files** (on the home server) works in its own worktree, never in the root checkout: that one stays on `main`, and sessions sharing it would switch branches under each other. Start it from the repo root:

```bash
cd ~/path/to/ai_projects   # your checkout
claude -w pawn-swarm-16    # worktree in .claude/worktrees/pawn-swarm-16, on its own branch
```

**Or let a script start the tickets.** `scripts/next-tickets.sh <project>` finds every ticket that can start now (blockers done, nobody on it, no shared **Touches** area) and starts each as a background session in its own worktree. Answer them in `claude agents`. Details in [`docs/workflow.md`](docs/workflow.md#starting-tickets-with-scriptsnext-ticketssh).

## Server settings and personal notes

This repo is public, so the server's own names and paths stay out of it.

- **Server settings.** The web projects' `deploy/*.sh` scripts read where things live on the server from the environment or from `~/.config/ai_projects/server.env` (`KEY=value` lines, not in git); a variable already set in the environment wins. The file is read, never sourced. Each project's `deploy/server-env.sh` does the reading (an identical copy per project, since projects share no code; `scripts/tests/server-env.test.sh` checks the copies match and tests them). It accepts only blank lines, whole-line comments and the two keys below, each value bare or in one matched pair of quotes, and a root that is an absolute path to an existing folder (not `/`, no `.` or `..` part). Anything else, or a missing setting, stops the script with a message before it touches a file or Docker. Run a deploy script from its project folder in the deploy checkout (`cd /path/to/server-root/dev/ai_projects/projects/<name> && deploy/update-site.sh`), not by a path built from the variable.

  ```bash
  # ~/.config/ai_projects/server.env: comments on their own lines only, no quotes needed.
  # The folder holding html/ (the site root), dev/ai_projects (the deploy checkout), env/, data/ and nginx/:
  AI_PROJECTS_SERVER_ROOT=/path/to/server-root
  # The Docker network nginx is on (the container projects, court-booker and rss-news):
  AI_PROJECTS_DOCKER_NETWORK=<network>
  ```

  The after-merge timer (`scripts/after-merge.sh`) needs nothing: it works from the checkout it is run from, and `install` writes that path into its unit.
- **Personal setup notes** (which account a device signs in as, a phone's address, your own folder layout) go in a `*.local.md` file beside the doc they belong to, such as `projects/ricknotes/docs/sync-setup.local.md`. Git ignores `*.local.md`, so they stay on your machine; the public doc says what kind of value goes there, not the value.

## Further reading

- [`docs/workflow.md`](docs/workflow.md) — the spec → plan → build → verify → review → deploy loop we follow
- [`docs/new-project.md`](docs/new-project.md) — the layout every project uses and the steps to start one
- [`docs/tooling.md`](docs/tooling.md) — recommended skills and MCP servers by topic (game dev, Blender, ML, ...)
- [`LICENSE`](LICENSE) — all rights reserved: read the code, but ask before copying or reusing it (some folders have their own licence)

## Starting a new project

Follow [`docs/new-project.md`](docs/new-project.md). It is ticket 01 of the project (the walking skeleton): folder, README from the template, a link to `.claude/settings.json`, checks, CI workflow, and a row in the index below.

## Project index

| Project | What it does | Stack | Status |
|---------|--------------|-------|--------|
| [pawn-swarm](projects/pawn-swarm) | Chess-board auto-battler where pawns are army and money | TypeScript, Vite, Canvas | abandoned |
| [my-piggy](projects/my-piggy) | First-person horror game: a human head on a pig's body, hunted by family in one night | Godot 4 (GDScript), web export | abandoned |
| [desk-widget](projects/desk-widget) | Tasks and account usage on the Android home screen through a paired public door | Kotlin, RemoteViews, Jetpack Compose | in progress |
| [ricknotes](projects/ricknotes) | Android tablet app for writing on study PDFs with a pen, with ink saved beside each PDF | Kotlin, Jetpack Compose, Android | in progress |
| [court-booker](projects/court-booker) | Books a badminton court on Picktime at midnight when a date opens, for one Operator | Python, FastAPI, SQLite, Playwright, Docker | abandoned |
| [happy-cotton](projects/happy-cotton) | Browser farm game in the style of Hay Day that satirises forced labour in Xinjiang's cotton fields | Godot 4 (GDScript), web export | abandoned |
| [rss-news](projects/rss-news) | Personal news briefing: reads many feeds for one owner and writes a short Briefing on request | Python, FastAPI, SQLite, TypeScript PWA, Docker | working |
| [ascii-sky](projects/ascii-sky) | Browser flight simulator drawn entirely in printable ASCII, from the cockpit to the instruments | TypeScript, Vite, three.js | abandoned |
| [duit-log](projects/duit-log) | Android money log that turns e-wallet payment notifications into sorted Income and Expenses, on the phone only | Kotlin, Jetpack Compose, SQLDelight, Android | abandoned |
| [against-all-tod](projects/against-all-tod) | Solo Tower Offense Defense: build a Maze, then switch sides and break it, on a Board that never resets | TypeScript, Vite, PixiJS | abandoned |
| [gloss](projects/gloss) | Android selection-menu helper that defines and explains words in the book open in Legado, using what the book has said so far | Kotlin, Jetpack Compose, Android | abandoned |
| [unfinished-business](projects/unfinished-business) | Phone tracker for an in-person dice game: rolls a night of rounds, hides the host's secret changes, answers accusations | TypeScript, Vite | abandoned |

Status values: `idea`, `in progress`, `working`, `abandoned`. Statuses checked 12 Dec 2026. An `abandoned` project is parked: its CI runs only by hand (gloss and duit-log still delete a closed PR's Preview prerelease), and no previews or ticket sessions start for it.
