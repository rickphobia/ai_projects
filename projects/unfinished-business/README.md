# Unfinished Business

A tracker for a dice game played in person, kept on one host's phone: it rolls the dice over one night of rounds, hides the host's secret changes, answers accusations, and reveals everything at the end. Live at `https://rickphobia.com/ai-projects/unfinished-business/`.

## Status

`done` (first version): tickets 01 to 09. With no saved night the page opens on the new-night screen: "Start base night" in one tap (16 dice, 12:00am to 5:50am), or change the mod settings (dice, secret changes per round, minutes per round, end time) and name the dice, then "Start night". A value out of range disables Start and says what it allows. The board has a clock and one button that rolls each round, then "End night", which shows the summary. After a roll, a long press on a die opens the host's change sheet (set a secret number, clear it, changes left this round); a tap on a die offers Accuse, which shows "Changed" or "Not changed" across the screen, plus Eliminate (or Restore) and a name field to rename the die anytime. An eliminated die is greyed and struck through, keeps this round's result and sits out later rolls until restored. Undo, under the roll button, steps back the last action one at a time as far as the night's start (the last 500 actions); a roll undone and rolled again gives the same numbers. The Menu under it opens the round log (rounds rolled so far, newest first, as the table saw them: no changes or accusations), ends the night early after a confirm ("End the night at 2:30am?"), and has "New night", which asks "Replace the current night?" first and then opens the new-night screen. The summary reveals every round's rolled and shown numbers with changes marked, every accusation, each die's eliminations and restores, and totals; Undo there brings the night back, and New night asks first. The night and its undo stack are saved in the browser after every action, so a reload comes back to the same screen with Undo still working; a save that can't be read shows a plain message and "Start a new night". Face colours come in ticket 10 (`docs/tickets/`).

## Requirements

- Node.js 22.12 or newer (`.nvmrc` pins 22.22.0, the version CI and the deploy use) and npm
- No accounts or API keys

## Setup

```bash
cd projects/unfinished-business
npm ci
```

There is no `.env` to fill in: the page reads no environment variables (see Configuration).

## Run

```bash
npm run dev       # dev server with hot reload; open the URL it prints
npm run build     # type check, then a static build in dist/
npm run preview   # serve dist/ to try the build
```

To try it on a phone on the same network or tailnet, run `npm run dev -- --host` and open the "Network" URL it prints.

## Test

```bash
npm run check     # lint, format check, type check and tests: the same as CI
npm test          # tests only (Vitest)
npx vitest run tests/night/night.test.ts   # one test file
npm run format    # fix formatting
```

The phone test (Playwright, at Pixel 7 size) plays a whole modded night on the built page and checks every screen fits a phone with no sideways scroll. It needs the build and, once per machine, the browser:

```bash
npx playwright install --only-shell chromium   # once; add --with-deps on a fresh Linux box
npm run build && npm run test:phone
```

CI (`.github/workflows/unfinished-business.yml`) runs `npm run check`, `npm run build`, the phone test and `shellcheck deploy/*.sh` on every push that touches this folder.

## Deploy

The page is a static site, served at `https://rickphobia.com/ai-projects/unfinished-business/` by nginx in Docker on the home server, with `$AI_PROJECTS_SERVER_ROOT/html` as the site root. GitHub can't reach the home network, so the server pulls: you run one script there.

Where things live on the server isn't in this public repo: the scripts read `AI_PROJECTS_SERVER_ROOT` (the folder holding the site root `html/` and the deploy checkout `dev/ai_projects`) from the environment or from `~/.config/ai_projects/server.env`, and stop with a message when it's missing or isn't an absolute path to an existing folder (see "Server settings" in the root README). The commands below write that folder as `/path/to/server-root`; put yours in its place. Run the deploy scripts from the project's folder in the deploy checkout, as shown, so they read and check the setting themselves.

`deploy/update-site.sh` fetches `main` into `$AI_PROJECTS_SERVER_ROOT/dev/ai_projects`, builds in a pinned `node` Docker image (no Node install needed on the server), copies the result to `$AI_PROJECTS_SERVER_ROOT/html/ai-projects/unfinished-business.new`, then renames it into place. The old build stays as `unfinished-business.previous`. If any step fails, the script exits non-zero, names the step, and the live site stays as it was. If `main` hasn't moved since the last deploy, it does nothing.

### First-time setup (on the home server)

Needs `git`, `docker` (your user can run it without sudo) and `flock` (part of `util-linux`, already on Ubuntu). The checkout in `$AI_PROJECTS_SERVER_ROOT/dev/ai_projects` is shared with the other web projects; clone it only if it isn't there yet.

```bash
mkdir -p /path/to/server-root/dev && git clone https://github.com/rickphobia/ai_projects.git /path/to/server-root/dev/ai_projects
```

No nginx change is needed: `/ai-projects/` is already served from `$AI_PROJECTS_SERVER_ROOT/html/ai-projects/` (see pawn-swarm's README, "Deploy").

### Update

```bash
cd /path/to/server-root/dev/ai_projects/projects/unfinished-business && deploy/update-site.sh
```

To rebuild even though `main` hasn't changed: `cd /path/to/server-root/dev/ai_projects/projects/unfinished-business && UNFINISHED_BUSINESS_FORCE=1 deploy/update-site.sh`.

Settings (all optional, shown with defaults in `.env.example`) are environment variables: `UNFINISHED_BUSINESS_REPO_URL`, `UNFINISHED_BUSINESS_BRANCH`, `UNFINISHED_BUSINESS_SRC_DIR`, `UNFINISHED_BUSINESS_SITE_ROOT`, `UNFINISHED_BUSINESS_SITE_SUBPATH`, `UNFINISHED_BUSINESS_NODE_IMAGE`, `UNFINISHED_BUSINESS_FORCE`. The scripts do not read `.env`.

### Roll back

```bash
cd /path/to/server-root/dev/ai_projects/projects/unfinished-business && deploy/rollback.sh
```

Swaps `unfinished-business` and `unfinished-business.previous`. Run it again to undo. The next `update-site.sh` run builds the latest `main` again, so fix `main` first.

### Check that it worked

```bash
curl -I https://rickphobia.com/ai-projects/unfinished-business/   # expect HTTP 200
cat /path/to/server-root/dev/unfinished-business.deployed-commit   # the commit that is live
```

Then open the URL on a phone: a dark page titled "Unfinished Business" with a clock card, 16 dice cards 4 across, and a "Roll 12:00am" button, with no sideways scrolling.

### PR previews

`scripts/try-pr.sh` (repo root) builds this project for PR previews on the home server (`npm ci && npm run build`, served from `dist/`). See "Previews on the home server" in `docs/workflow.md`.

## Configuration

No environment variables. The game's fixed settings live in `src/config.ts` and are checked once at startup; a bad edit shows a red error on the page and in the console naming the setting.

| Setting | Base | Allowed |
|---|---|---|
| Dice | 16 | 2 to 40 |
| Secret changes per round | 2 | 0 to the number of dice |
| Minutes per round | 10 | 1 to 60 |
| End time (minutes after 12:00am) | 360 (6:00am) | 1 to 720 (12:00pm) |
| Start time | 0 (12:00am) | fixed |

The deploy scripts read `UNFINISHED_BUSINESS_*` variables from the shell (see Deploy).

## How it works

- `index.html` loads `src/main.ts`, the entrypoint. It validates the config, starts a base night with a seed from the browser's crypto random source, and hands it to `src/adapters/dom-ui/night-app.ts`, which renders the board into `#app`, sends each tap to the night module as an action, and redraws. If startup fails, it shows the reason in `#startup-error` and logs it.
- `src/config.ts` holds the base night and the allowed ranges (`docs/spec.md`, "Mod settings").
- `src/adapters/dom-ui/` draws the screens with plain DOM calls (no UI framework). It holds no game rules.
- `src/theme.css` holds every colour as a CSS custom property in `:root`; the rest of the CSS uses only those tokens.
- `src/night/` is the night module, with no DOM: `night.ts` holds the night's shape and its actions (`startNight`, `act`), which return a new night or a typed rule error; `queries.ts` derives the clock, round count and board; `clock-time.ts` holds round times and 12-hour formatting; `dice-roll.ts` gives each result from (seed, round, die position) alone, so the same seed always gives the same night.
- Secret changes, accusations and undo will join the night module, and saving a `localStorage` adapter (`docs/spec.md`, "Implementation Decisions").

## Folder layout

```
index.html                 page shell: title, error box, script tag
src/
  main.ts                  entrypoint: config, logger, seed, first night
  config.ts                base night and allowed ranges, validated at startup
  logger.ts                level-based console logger (the only file allowed to use console)
  startup-error.ts         error for a page that can't start
  theme.css                colour tokens and card styles
  night/                   night module (no DOM): actions, queries, round times, seeded rolls
  adapters/dom-ui/         screens drawn with plain DOM: board, night over, and night-app (the tap → action → redraw loop)
tests/                     Vitest tests, mirroring src/
deploy/                    update-site.sh and rollback.sh for the home server
docs/                      spec.md, tickets/
GLOSSARY.md                the game's words
```

## Debugging

- Logs go to the browser console, prefixed `[unfinished-business]`. Add `?debug=1` to the URL for debug-level logs; otherwise info and above.
- A red box under the title means startup failed; the message names the cause (for example a config value out of range). The same message is in the console.
- Deploy logs go to stderr with a UTC timestamp; a failure names the step it was on.

## Decisions

See `docs/decisions/` for why things are the way they are (0001: why rolls are a hash of seed, round and position). The stack and design choices are in `docs/spec.md`, "Implementation Decisions".
