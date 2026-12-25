# Starting a new project

Read this before creating a project or adding a top-level folder to one. The rules in the root `AGENTS.md` apply on top; it keeps a short form of the code standards below.

## Layout

Every project uses the standard layout for its language, with these parts:

```
projects/<name>/
├── README.md          # from templates/project/README.md
├── .env.example       # every env var the project reads, with dummy values
├── .claude/
│   ├── settings.json  # link to the root .claude/settings.json (see below)
│   └── hooks          # link to the root .claude/hooks (see below)
├── src/ (or the language's standard source folder)
│   ├── config         # loads and validates settings in one place
│   ├── <domain>/      # business logic, grouped by feature, not by file type
│   ├── adapters/      # code that talks to outside things: AI APIs, DBs, HTTP, files
│   └── entrypoint     # main / CLI / server startup — thin, just wires things together
├── tests/             # mirrors the src/ layout
├── GLOSSARY.md        # the project's own words and what they mean
├── docs/
│   ├── spec.md        # what we're building (from /to-spec)
│   ├── specs/         # specs for later features
│   ├── tickets/       # one file per ticket (from /to-tickets)
│   └── decisions/     # one short file per important design decision
└── dependency + tool config (pyproject.toml, package.json, etc.)
```

Web projects are hosted by the owner's own nginx on a home server, each under `/ai-projects/<name>/` on the public site. GitHub can't reach the server, so the server pulls: `deploy/update-site.sh` builds `main` and swaps it in, so a fix reaches the site by merging the PR, then running that script on the server.

Web projects that go on the home server also get `deploy/update-site.sh` and `deploy/rollback.sh`; copy the pattern from `projects/pawn-swarm/deploy/` and its README "Deploy" section, including an unchanged copy of `deploy/server-env.sh`. Their scripts take the server's paths from `AI_PROJECTS_SERVER_ROOT`, read and checked by that file, never a path written into the repo, which is public (see "Server settings and personal notes" in the root README). The home server builds no PR preview (see "Previews" in `docs/workflow.md`): a PR's preview is an Artifact link from its session.

## Steps

This is ticket 01, the walking skeleton, done before any feature.

1. Create `projects/<name>/` (lowercase, hyphens) with the layout above.
2. Copy `templates/project/README.md` into it and fill it in.
3. Link the root settings and hooks into the project: `mkdir -p projects/<name>/.claude && ln -s ../../../.claude/settings.json projects/<name>/.claude/settings.json && ln -s ../../../.claude/hooks projects/<name>/.claude/hooks`. Claude Code reads `settings.json` only from the folder a session starts in, and its hook command runs `"$CLAUDE_PROJECT_DIR"/.claude/hooks/guard.sh`. Sessions normally start at the repo root; the two links give a session started inside the project folder the same rules and guard hook. A change to the rules goes in the root file. `scripts/tests/guard.test.sh` (run by CI) fails if a project's `.claude/` doesn't have both links pointing at those targets.
   Codex (`.codex/hooks.json`) and Antigravity (`.agents/hooks.json`) reuse `guard.sh` from the repo root via `.claude/hooks/guard-adapter.sh` and need no per-project links; Codex requires trusting the project and running `/hooks` (again after hook changes), and Antigravity requires a trusted workspace.
4. Set up formatting, linting, type checks and a test runner before writing features.
5. Add `.env.example` and a config module.
6. Add the project to `.github/workflows/ci.yml`: a filter for `projects/<name>/**` in the `changes` job, a job named `<name>` running lint, type checks and tests with `if:` on that filter, and the new job in `ci-gate`'s `needs:` (`scripts/tests/ci-workflow.test.sh` fails without it). Copy the `ricknotes` job's shape.
   Once the job lands on `origin/main`, the timer merges eligible ticket PRs by default. It starts no tickets: run `scripts/next-tickets.sh <name>`. The lead session merges the PR adding CI and all other PRs, as "Merging without you" in `docs/workflow.md` says. See "Doing it without being told" in `docs/workflow.md` for the opt-out.
7. Add a row to the project index in the root `README.md`.

## Code standards

The full form of the short list in `AGENTS.md` › Projects and code. They apply to all code in every project, not only new ones. `/review-diff` checks against both.

- **Structure:** keep the business logic separate from outside services. The logic should not know which AI provider, database or web framework is used, so it tests without network calls and a provider swaps by changing one adapter. One job per module: if a file is past ~300 lines or its name needs "and" to describe it, split it. No `utils`/`helpers`/`misc` dumping grounds; name a module after what it does.
- **Types:** type hints (Python) or TypeScript with `strict` on. Avoid `Any`.
- **Formatting and linting:** the standard tools for the language (e.g. `ruff`, `eslint` + `prettier`), kept clean.
- **Names and functions:** names say what a thing is or does (no `data2`, `tmp`, `doStuff`). Functions are small, do one thing, and get their dependencies passed in rather than reaching for globals.
- **Comments** explain *why*, not *what*. Delete dead and commented-out code; git keeps the history.
- **Reproducible setup:** a new machine gets from clone to running with the commands in the README. Pin versions. Provide a `Dockerfile` or devcontainer when the project has system dependencies.
- **Observable by default:** structured logs, clear error messages, a health check for anything that runs as a service.
- **Explicit `TBC` for unverified copy.** On web pages and public copy, write explicit `TBC` placeholders for any unverified stat, user count, testimonial, or claim rather than inventing fake social proof or hardcoded widgets.

### Configuration and secrets

- All settings come from environment variables or a config file, loaded and validated in one config module at startup. Fail fast with a clear message if something is missing.
- No hard-coded API keys, URLs, model names or file paths in the logic.
- Never commit secrets. Keep `.env.example` up to date with every variable.

### Errors and logging

- Never swallow errors (`except: pass`, empty `catch`). Handle them, or let them surface with context about what was being done.
- Use custom error types for the project's own failure cases so callers can tell them apart.
- Use a real logger, not `print`/`console.log`, with meaningful levels (`debug` detail, `info` normal events, `warning` something odd, `error` failures).
- Log enough to debug without re-running: which input, which step, which external call failed. Never log secrets or full user data.
- For AI calls: log the model, token usage, latency and any retry. Set timeouts and retry with backoff on network errors.

### Testing

- Every project has automated tests and one command to run them, written in its README.
- Unit-test the business logic with the outside services faked. Do not call real AI APIs in unit tests.
- When fixing a bug, first write a test that reproduces it.
- Open ticket PRs as drafts. Record each check in the running app in the PR body before marking ready. Use `/verify-ricknotes` on the Android emulator or Playwright on the built web page. Apply `app-tested` only after every check passes at this head. If a check needs the owner, keep the draft and follow `/implement` to apply `needs-owner` and name the step and reason.

### Dependencies

- Pin versions with a lock file (`uv.lock`, `poetry.lock`, `package-lock.json`, etc.) and commit it.
- Add a dependency only when it saves real work. Prefer well-known, maintained libraries.

### Documentation

- The project README must let a new person install, configure, run and test the project without asking anyone.
- Write a decision record in `docs/decisions/NNNN-short-title.md` for choices that are hard to reverse, would surprise a future reader, and came from a real trade-off (picking a framework, a model, a storage approach). Format: `.agents/skills/domain-modeling/DECISION-FORMAT.md`.
