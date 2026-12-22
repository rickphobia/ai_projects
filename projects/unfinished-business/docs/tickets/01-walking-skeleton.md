# 01: Walking skeleton

**What to build:** A new developer can clone the repo, run the commands in the README, and see a dark Unfinished Business page in the phone browser. Lint, type checks and tests run locally and in CI, and the page can be deployed to `rickphobia.com/ai-projects/unfinished-business/`.

**Blocked by:** None (can start immediately)

**Status:** done

**Touches:** scaffold, ci, deploy

**Effort:** medium

- [x] Project laid out as in `docs/new-project.md`: TypeScript (strict), Vite, Vitest, ESLint and Prettier with pinned versions and a committed lock file; copy of the root `.claude/settings.json`
- [x] Config module holds the base settings (16 dice, 2 secret changes, 10 minutes per round, 12:00am to 6:00am) and the allowed ranges from the spec, validated at startup with a clear error
- [x] Level-based logger; no `console.log` elsewhere
- [x] The page shows the title and the dark card theme (colour tokens in one place), fits a phone in portrait with no sideways scroll
- [x] One passing test (config validation)
- [x] `.github/workflows/unfinished-business.yml` (`name: unfinished-business`, scoped with `paths:`) runs lint, type check, tests and build, and is green
- [x] `deploy/update-site.sh` and `deploy/rollback.sh` copied from pawn-swarm's pattern; project added to `web_projects` and `build_web` in `scripts/try-pr.sh`
- [x] README filled in from `templates/project/README.md` (install, run, test, deploy, layout; status `in progress`); row added to the root `README.md` index

**Owner steps:** run `projects/unfinished-business/deploy/update-site.sh` on the home server after merge.
