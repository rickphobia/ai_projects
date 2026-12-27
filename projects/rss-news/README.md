# rss-news

A personal news briefing for one owner: it reads many Sources (RSS and Atom feeds, subreddits, newsletters, ticker news) and writes a short Briefing on request, so the owner only opens an Item when something catches their interest. To be served at `rickphobia.com/ai-projects/rss-news/`. What it will do is in [`docs/spec.md`](docs/spec.md); the words it uses are in [`GLOSSARY.md`](GLOSSARY.md).

## Status

`working`: feeds arrive in the Inbox and get scored. On first run the starter Sources from [`docs/starter-sources.md`](docs/starter-sources.md) are loaded; every minute the server fetches the Sources that are due, stores new Items once each, and has Claude Haiku give each new Item an Importance from 1 to 5 and a one-line English summary. Every AI call is recorded in a spending ledger. The owner signs in with one password and sees the Inbox, unread Items first (read ones or all on request), latest or most important first, filtered by Folder and Importance, and reads through it Item by Item: scrolling on past the end of one marks it read and opens the next, and a swipe moves to the next or previous one, and manages Sources and Folders: add a feed URL or a subreddit, create, rename and delete Folders, move, pause or remove a Source, and see each Source's last success and last error. It installs to the home screen from Chrome, long-pressing its icon offers Brief me (24h), Chat and Notes shortcuts, and its service worker caches the app shell (never API answers). Deployable to the home server. Fetching is polite: Reddit requests are spaced out, retry delays are honoured and failing Sources back off. The home screen is the Chat (like oksskolten's): a greeting, one question box and suggested questions. Brief me is a compact bar at the top of the Inbox (Brief [All Sources or a Folder] over [a window] [Brief me (about $X)]) showing its estimated cost before pressing: it writes a Briefing of all Sources or one Folder over the last 24 hours, 7 days or 30 days (the longer windows only read Items of Importance 3 or higher), a section per Folder with each point linking to its Items, links to the finished Briefing on the Briefings screen, and links the saved one with a Regenerate button when pressed again the same day. Items ticked in the Inbox can be briefed with Brief these, and the Briefings screen lists every saved Briefing. Briefings, Chat answers and Simple summaries keep being written after the page is closed: coming back shows their progress or result, and a finished or failed Briefing sends an Alert that opens it. The Settings screen shows this month's AI cost by feature; the app warns at 80% of the monthly limit, and at 100% Briefings and Chat stop while scoring keeps running. Settings also turns Alerts on for the phone and sends a test Alert, which opens its Item when tapped. Outside quiet hours, every Importance 5 Item sends an Alert. A separate daily cap applies to Watchlist news of Importance 3 or 4. The Chat API answers questions such as "what happened in Malaysia" from the owner's Items, remembers follow-ups and saves every Chat, searches the web only when asked or when no Items match (and says so), and compacts long Chats. In the PWA the Chat is the home screen: each answer lists its Items as cards (a heading linking to the Item, a two-or-three-sentence summary, the Source, Importance and age) and offers Brief these, and earlier Chats can be reopened and continued. The Stocks screen edits the Watchlist (US and Bursa `.KL` tickers); each Watchlist stock gets its own ticker-news Source in the Stocks Folder, and scoring marks the owner's stocks each Item mentions, shown as tags in the Inbox and the Item view. The Item view's Summarise button explains the whole Item in plain words (a Simple summary), saved so reopening the Item shows it with Summarise again. Newsletters sent to a dedicated Gmail address arrive as Items, each sender its own Source in the Newsletters Folder until the owner moves it. What is left is in [`docs/tickets/`](docs/tickets/).

## Requirements

- [uv](https://docs.astral.sh/uv/) 0.9 or later. It installs the pinned Python (3.13, see `.python-version`) by itself.
- Node.js 24.18 (see `pwa/.nvmrc`; `nvm use` picks it up) and npm, for the PWA.
- Docker, for the image the server runs.
- An Anthropic API key (<https://console.anthropic.com/>) for scoring, Briefings and Chat (not on [the agy route](#how-it-works)). Scoring about 500 Items a day costs roughly $3 a month, a Briefing $0.15 to $0.40, and a Chat question a few cents. You pick the sign-in password at setup.

## Setup

```bash
cd projects/rss-news
uv sync                          # creates .venv with the locked Python dependencies
(cd pwa && npm ci && npm run build)   # installs the PWA's locked dependencies and builds it into pwa/dist
cp .env.example .env
uv run rss-news hash-password    # asks for the password twice; paste the output into RSS_NEWS_PASSWORD_HASH
openssl rand -hex 32             # paste into RSS_NEWS_SESSION_SECRET
# and put your Anthropic API key in RSS_NEWS_ANTHROPIC_API_KEY
uv run rss-news vapid-key        # optional, for Alerts: paste the line it prints into .env
```

For a local run over plain http, also set `RSS_NEWS_SECURE_COOKIES=false` in `.env`, or the browser won't send the session cookie back. Every other value is a working default.

## Run

```bash
uv run --env-file .env rss-news serve
curl http://127.0.0.1:8000/ai-projects/rss-news/healthz   # {"status":"ok","database":"ok","last_tick_seconds_ago":12}
```

Then open <http://127.0.0.1:8000/ai-projects/rss-news/> and sign in. The backend serves whatever is in `pwa/dist`, so run `npm run build` in `pwa/` again after changing the PWA.

While working on the PWA, run the backend as above and `npm run dev` in `pwa/` alongside it: Vite serves the PWA with live reload at <http://127.0.0.1:5173/> and forwards `/healthz` and `/api` to the backend.

## Test

```bash
uv run ruff check && uv run ruff format --check && uv run mypy && uv run pytest   # backend
(cd pwa && npm run check)   # PWA: eslint, prettier, tsc and Vitest
```

A single file: `uv run pytest tests/web/test_app.py`, or `npx vitest run tests/screens/shell.test.ts` in `pwa/`. `uv run ruff format` and `npm run format` fix formatting.

CI (the `rss-news` job in `.github/workflows/ci.yml`) runs the same commands on every pull request and `main` push that changes this project, `shellcheck` on `scripts/` and `deploy/`, and the Docker smoke test below.

## Docker

```bash
docker build --tag rss-news .
docker run --rm --publish 127.0.0.1:8000:8000 --volume "$PWD/data:/app/data" --env-file .env rss-news
scripts/docker-smoke-test.sh   # builds, starts with dummy settings, checks /healthz, the PWA, sign-in and memory use
```

The image is built in two stages ([decision 0002](docs/decisions/0002-python-api-with-typescript-pwa.md)): a Node stage builds the PWA, and the Python stage runs `rss-news serve` and serves the built files from `/app/pwa`. The database lives in `/app/data`; mount a volume there so it survives new containers. The image runs as an unprivileged user and has a Docker `HEALTHCHECK` on `/healthz`.

The smoke test fails if `/healthz`, the page, its script, the manifest or the service worker don't answer under the prefix, if the database isn't written to the mounted folder, if `/api/session` doesn't answer 401 without a session or the dummy password doesn't sign in, or if the container uses 300MB of RAM or more (the spec's budget).

## Deploy

The app runs as a Docker container on the home server, on the shared `$AI_PROJECTS_DOCKER_NETWORK` network, behind the host nginx (`portfolio-nginx`) at `https://rickphobia.com/ai-projects/rss-news/`. GitHub can't reach the home network, so the server pulls: you run one script there. The scripts are the same as court-booker's.

Where things live on the server isn't in this public repo: the scripts read `AI_PROJECTS_SERVER_ROOT` (the folder holding the deploy checkout `dev/ai_projects`, `env/` and `data/`) and `AI_PROJECTS_DOCKER_NETWORK` (the Docker network nginx is on) from the environment or from `~/.config/ai_projects/server.env`, and stop with a message when they're missing or malformed (see "Server settings" in the root README). The commands below write the root as `/path/to/server-root`; put yours in its place. Run the deploy scripts from the project's folder in the deploy checkout, as shown, so they read and check the settings themselves.

`deploy/update-site.sh` fetches `main` into `$AI_PROJECTS_SERVER_ROOT/dev/ai_projects`, builds the image `rss-news:<commit>`, loads `deploy/settings.sh` again from that commit, starts a new container with the env file and the data folder mounted at `/app/data` (where the SQLite file lives), and waits up to 60 seconds for `/healthz`. Only then does it give the new container the network name `rss-news` (which nginx proxies to) and remove the old one. If any step fails, the script exits non-zero, names the step, and the old container keeps serving. If `main` hasn't moved and its container is running, it does nothing. The settings both scripts share are in `deploy/settings.sh`.

### One-time setup (on the home server)

Needs `git`, `docker` (your user can run it without sudo) and `flock` (already on Ubuntu).

1. **Env file** (the secrets file), outside the repo: `mkdir -p /path/to/server-root/env && cp projects/rss-news/.env.example /path/to/server-root/env/rss-news.env && chmod 600 /path/to/server-root/env/rss-news.env`. The deploy forces `RSS_NEWS_HOST`, `RSS_NEWS_DATABASE_PATH` and `RSS_NEWS_PWA_DIR` to the container's values, so leave the rest as is, except the two sign-in secrets: set `RSS_NEWS_PASSWORD_HASH` to the output of `docker run --rm -it rss-news:<commit> rss-news hash-password` (or `uv run rss-news hash-password` in a checkout), `RSS_NEWS_SESSION_SECRET` to `openssl rand -hex 32` and `RSS_NEWS_ANTHROPIC_API_KEY` to your Anthropic API key. Without them the container won't start (the API key isn't needed on the agy route). For Alerts, also add the line `docker run --rm rss-news:<commit> rss-news vapid-key` (or `uv run rss-news vapid-key`) prints; without it everything else works and Settings says Alerts aren't set up. For newsletters, also set the three `RSS_NEWS_NEWSLETTER_*` lines (see [Newsletters](#newsletters)). Keep the key: with a new one, each phone has to turn Alerts on again in Settings ([decision 0005](docs/decisions/0005-optional-vapid-private-key-with-derived-public-key.md)). Later tickets add more secrets to the Configuration table below; put them in this file and never commit them.
2. **Data folder** (the SQLite file, kept across deploys and rollbacks): `mkdir -p /path/to/server-root/data/rss-news`. The container runs as your user, so it can write there.
3. **nginx.** Save this as `$AI_PROJECTS_SERVER_ROOT/nginx/projects/rss-news.conf` (included inside the existing server block), then check and reload: `docker exec portfolio-nginx nginx -t && docker exec portfolio-nginx nginx -s reload`.

   ```nginx
   # rss-news: proxied to the container on $AI_PROJECTS_DOCKER_NETWORK.
   location = /ai-projects/rss-news { return 301 https://$host$uri/; }

   # ^~ stops default.conf's regex location for paths ending in / or .html from taking these
   # requests and serving them as static files (a 404 for /ai-projects/rss-news/).
   location ^~ /ai-projects/rss-news/ {
       # Resolve per request, so a missing container is a 502 here, not an nginx that won't start.
       resolver 127.0.0.11 valid=10s;
       set $rss_news_upstream rss-news:8000;
       # No URI part: the app gets the full /ai-projects/rss-news/... path and handles the prefix.
       proxy_pass http://$rss_news_upstream;
       proxy_set_header Host $host;
       proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
       proxy_set_header X-Forwarded-Proto https;
   }
   ```

4. **First deploy:** if `$AI_PROJECTS_SERVER_ROOT/dev/ai_projects` doesn't exist yet, `mkdir -p /path/to/server-root/dev && git clone https://github.com/rickphobia/ai_projects.git /path/to/server-root/dev/ai_projects`; then `cd /path/to/server-root/dev/ai_projects/projects/rss-news && deploy/update-site.sh`.
5. **Uptime Kuma:** add an HTTP(s) monitor on `https://rickphobia.com/ai-projects/rss-news/healthz`, expecting status 200, every 60 seconds.

### Update

```bash
cd /path/to/server-root/dev/ai_projects/projects/rss-news && deploy/update-site.sh
```

To redeploy even though `main` hasn't changed: `cd /path/to/server-root/dev/ai_projects/projects/rss-news && RSS_NEWS_FORCE=1 deploy/update-site.sh`.

Settings are environment variables with defaults; the scripts do not read `.env`:

| Variable | Default |
|----------|---------|
| `RSS_NEWS_ENV_FILE` | `$AI_PROJECTS_SERVER_ROOT/env/rss-news.env` |
| `RSS_NEWS_DATA_DIR` | `$AI_PROJECTS_SERVER_ROOT/data/rss-news` |
| `RSS_NEWS_NETWORK` | `$AI_PROJECTS_DOCKER_NETWORK` |
| `RSS_NEWS_SRC_DIR` | `$AI_PROJECTS_SERVER_ROOT/dev/ai_projects` |
| `RSS_NEWS_REPO_URL` | `https://github.com/rickphobia/ai_projects.git` |
| `RSS_NEWS_BRANCH` | `main` |
| `RSS_NEWS_FORCE` | `0` |

### Roll back

```bash
cd /path/to/server-root/dev/ai_projects/projects/rss-news && deploy/rollback.sh
```

Starts the previous image (recorded in `$AI_PROJECTS_SERVER_ROOT/dev/rss-news.previous-tag`) the same way, health check and data folder included. Run it again to undo. The next `update-site.sh` run puts `main` back, so fix `main` first. Old images stay until you prune them; a pruned previous image can't be rolled back to.

### Check that it worked

```bash
curl -I https://rickphobia.com/ai-projects/rss-news/healthz   # expect HTTP 200
cat /path/to/server-root/dev/rss-news.deployed-tag                      # the commit that is live
docker ps --filter name=rss-news-                            # one container, healthy
```

Logs: `docker logs rss-news-<tag>-<n>`, or Dozzle.

### Try a PR before merging

`scripts/try-pr.sh <PR number>` (at the repo root) checks the PR out in its own worktree, builds the PWA and runs the backend on `localhost:8000` with a throwaway database. The home server preview timer (`scripts/previews.sh`) does this for every open rss-news PR and links it in the PR body. The app answers both at `/` and under `/ai-projects/rss-news/`. A preview signs in with the password `preview` (set `TRY_PR_RSS_NEWS_PASSWORD` to change it), not the real site's.

## Alerts on the phone

Alerts are push notifications about one Item. The server needs `RSS_NEWS_VAPID_PRIVATE_KEY` (see Setup); the phone needs the app installed from Chrome (Chrome's menu → Add to home screen → Install).

1. Open the installed app, sign in, and go to **Settings**.
2. Tick **Alerts on this phone** and allow notifications when Android asks.
3. Press **Send a test Alert**. It should arrive within seconds; tapping it opens the newest Item (or the app, before any Items arrive).

No Alerts arrive during quiet hours (23:00 to 07:00 by default). Outside those hours, every Importance 5 Item gets one Alert. Watchlist news of Importance 3 or 4 gets up to 10 Alerts a day by default. Settings shows both limits from config. Blocked Alerts are dropped for good. Their Items stay in the Inbox.

A Briefing you started also sends an Alert when it is finished (tapping it opens the Briefing) or has failed, whatever the hour, since you asked for it. Briefings, Chat answers and Simple summaries keep being written when you leave the page; coming back shows their progress or result. A server restart or deploy in the middle loses one: the app then says it failed, and nothing of it was saved ([decision 0007](docs/decisions/0007-in-process-jobs-for-briefings-and-chat-answers.md)). Chat answers and Simple summaries send no Alert.

If Settings says notifications are blocked, allow them in Android's Settings → Apps → rss-news (or Chrome) → Notifications, then tick the box again.

### The Honor battery setting

MagicOS stops apps it thinks are idle, which holds Alerts back until the phone is next unlocked. Push messages reach the app through Chrome, so let Chrome run in the background. The names below are from MagicOS 8 and 9 and vary a little between versions:

1. Settings → Battery → **App launch** (also under Settings → Apps → App launch).
2. Find **Chrome**, switch off **Manage automatically**, and in the box that opens leave **Auto-launch**, **Secondary launch** and **Run in background** all on. Do the same for **rss-news** if it is listed.
3. Settings → Battery → More battery settings → turn on **Stay connected when device is asleep**, if your version has it.
4. Leave Power saving mode off; it holds back notifications as well.

Then send a test Alert with the screen locked to check. The server asks for high urgency on every Alert, which lets Android wake the phone from Doze for it, but MagicOS's own app launch control comes first.

## Newsletters

Newsletters go to a Gmail address used for nothing else; the app reads its inbox over IMAP every minute. Each unread message becomes one Item and is then marked read, so don't read that inbox in Gmail (a message read there is skipped).

1. Create the Gmail account and subscribe it to the newsletters.
2. Turn on 2-Step Verification for it (Google Account → Security), which app passwords need.
3. Make an app password: Google Account → Security → 2-Step Verification → App passwords (or go to https://myaccount.google.com/apppasswords), name it `rss-news`, and copy the 16 letters it shows once.
4. Put `RSS_NEWS_NEWSLETTER_ADDRESS=<the address>` and `RSS_NEWS_NEWSLETTER_APP_PASSWORD=<the 16 letters>` in the env file, then restart (`deploy/update-site.sh`). Gmail has IMAP on for every account; if sign-in still fails, check Gmail → Settings → Forwarding and POP/IMAP.

The logs then show `mailbox read` every minute and `newsletters collected` when something arrived. Without the two settings the app logs `newsletters are off` at start and works as before. Revoking the app password in the Google Account stops the reading; the tick then logs `tick step failed` for `read newsletters`.

## Configuration

Settings come from environment variables, checked at startup (`src/rss_news/config.py`). A bad or missing value stops `serve` with an error naming the variable. `.env.example` lists them all with their defaults.

| Variable | Required | What it does |
|----------|----------|--------------|
| `RSS_NEWS_LOG_LEVEL` | no (`INFO`) | `DEBUG`, `INFO`, `WARNING` or `ERROR` |
| `RSS_NEWS_HOST` | no (`127.0.0.1`) | Address the web server listens on; the image sets `0.0.0.0` |
| `RSS_NEWS_PORT` | no (`8000`) | Port the web server listens on |
| `RSS_NEWS_ROOT_PATH` | no (`/ai-projects/rss-news`) | Public path prefix the app is served under |
| `RSS_NEWS_DATABASE_PATH` | no (`data/rss-news.sqlite3`) | The SQLite file; its folder is created if missing. The image uses `/app/data/rss-news.sqlite3` |
| `RSS_NEWS_PWA_DIR` | no (`pwa/dist`) | The built PWA; must contain `index.html`. The image uses `/app/pwa` |
| `RSS_NEWS_TIMEZONE` | no (`Asia/Kuala_Lumpur`) | The owner's time zone, as an IANA name |
| `RSS_NEWS_PASSWORD_HASH` | **yes** | The owner password's hash, from `rss-news hash-password` |
| `RSS_NEWS_SESSION_SECRET` | **yes** | Signs the session cookie; at least 32 characters (`openssl rand -hex 32`). Changing it signs out every device |
| `RSS_NEWS_SESSION_DAYS` | no (`60`) | How long a sign-in lasts on a device |
| `RSS_NEWS_SECURE_COOKIES` | no (`true`) | Send the cookie over https only; `false` for local runs over plain http |
| `RSS_NEWS_LOGIN_MAX_FAILURES` | no (`5`) | Wrong passwords within the lockout time that lock sign-in |
| `RSS_NEWS_LOGIN_LOCKOUT_MINUTES` | no (`15`) | How long sign-in stays locked |
| `RSS_NEWS_FETCH_INTERVAL_MINUTES` | no (`15`) | How long after a successful fetch a Source is due again |
| `RSS_NEWS_REDDIT_GAP_SECONDS` | no (`60`) | Least time between the end of one Reddit request and the start of the next |
| `RSS_NEWS_REDDIT_INTERVAL_MINUTES` | no (`60`) | How long after a successful fetch a subreddit is due again |
| `RSS_NEWS_FETCH_MAX_BACKOFF_HOURS` | no (`24`) | The longest a failing Source waits between tries |
| `RSS_NEWS_FETCH_TIMEOUT_SECONDS` | no (`20`) | How long one feed or Reader view page request may take before it counts as failed |
| `RSS_NEWS_USER_AGENT` | no (`rss-news/0.1 (+https://rickphobia.com/ai-projects/rss-news/)`) | Sent with every feed and Reader view request; Reddit refuses generic ones |
| `RSS_NEWS_ITEM_MAX_AGE_DAYS` | no (`90`) | Items that arrived longer ago than this are deleted by the tick |
| `RSS_NEWS_AI_ROUTE` | no (`anthropic`) | Who does the AI jobs: `anthropic` (the API) or `agy` (Gemini through the agy helper on the server, free per call) |
| `RSS_NEWS_AGY_SOCKET` | on `agy` | The agy helper's Unix socket; the deploy sets it |
| `RSS_NEWS_AGY_SOCKET_DIR` | for a deploy on `agy` | The socket's folder on the server, which the deploy scripts mount into the container |
| `RSS_NEWS_AGY_TIMEOUT_SECONDS` | no (`300`) | How long one AI request to the agy helper may take |
| `RSS_NEWS_ANTHROPIC_API_KEY` | on `anthropic` | The Anthropic API key, for all AI jobs |
| `RSS_NEWS_ANTHROPIC_TIMEOUT_SECONDS` | no (`120`) | How long one AI request may take |
| `RSS_NEWS_ANTHROPIC_MAX_ATTEMPTS` | no (`4`) | Tries per AI call; network errors, 429 and 5xx are tried again with growing waits |
| `RSS_NEWS_SCORING_MODEL` | no (`claude-haiku-5-5`) | The model that scores new Items; it needs a price in `RSS_NEWS_MODEL_PRICES` |
| `RSS_NEWS_SCORING_BATCH_SIZE` | no (`100`) | Items per scoring call |
| `RSS_NEWS_SCORING_PROMPT_TOKEN_LIMIT` | no (`90000`) | Most estimated prompt tokens per scoring call; Haiku costs 5x more over 100K |
| `RSS_NEWS_SCORING_INTERVAL_MINUTES` | no (`0`, or `60` on `agy`) | Minutes between scoring rounds; `0` scores every minute. An Alert waits for its Item's score |
| `RSS_NEWS_BRIEFING_MODEL` | no (`claude-opus-5-5`) | The model that writes Briefings; it needs a price in `RSS_NEWS_MODEL_PRICES` |
| `RSS_NEWS_BRIEFING_EFFORT` | no (`low`) | How hard the Briefing model thinks: `low`, `medium` or `high` |
| `RSS_NEWS_BRIEFING_TOKEN_BUDGET` | no (`40000`) | Most estimated prompt tokens per Briefing section (one Folder) |
| `RSS_NEWS_BRIEFING_IMPORTANCE_CUTOFF` | no (`3`) | 7 and 30 day Briefings only read Items with at least this Importance (1 to 5) |
| `RSS_NEWS_CHAT_MODEL` | no (`claude-opus-5-5`) | The model that answers Chat questions; it needs a price in `RSS_NEWS_MODEL_PRICES` |
| `RSS_NEWS_CHAT_EFFORT` | no (`low`) | How hard the Chat model thinks: `low`, `medium` or `high` |
| `RSS_NEWS_CHAT_COMPACTION_TOKENS` | no (`70000`) | Once a Chat's prompt passes this many tokens, the API summarises its older turns (server-side compaction) |
| `RSS_NEWS_DICTIONARY_MODEL` | no (`claude-haiku-5-5`) | The model that defines selected words for the Dictionary; it needs a price in `RSS_NEWS_MODEL_PRICES` |
| `RSS_NEWS_SIMPLE_SUMMARY_MODEL` | no (`claude-haiku-5-5`) | The model that writes an Item's Simple summary when Summarise is pressed; it needs a price in `RSS_NEWS_MODEL_PRICES` |
| `RSS_NEWS_MODEL_PRICES` | no (Haiku, Sonnet and Opus 5.5 list prices) | `model=input/output,...` in USD per million tokens, for the spending ledger |
| `RSS_NEWS_WEB_SEARCH_PRICE_USD` | no (`0.01`) | USD per web search, for the spending ledger |
| `RSS_NEWS_MONTHLY_LIMIT_USD` | no (`100`) | Monthly AI budget in USD: a warning from 80%, Briefings and Chat refused from 100%; scoring never stops |
| `RSS_NEWS_VAPID_PRIVATE_KEY` | no (Alerts off) | Signs Web Push messages, from `rss-news vapid-key`. The public key is worked out from it. After a change, each phone turns Alerts on again |
| `RSS_NEWS_VAPID_SUBJECT` | no (`https://rickphobia.com`) | A `mailto:` address or an `https://` site with no path that push services can contact about our messages |
| `RSS_NEWS_ALERT_QUIET_HOURS` | no (`23:00-07:00`) | No Alerts from the first time up to the second, in `RSS_NEWS_TIMEZONE`; equal times mean no quiet hours |
| `RSS_NEWS_ALERT_DAILY_CAP` | no (`10`) | Maximum Watchlist Alerts for Importance 3 or 4 since midnight in `RSS_NEWS_TIMEZONE`. Importance 5 is unlimited |
| `RSS_NEWS_NEWSLETTER_ADDRESS` | no (newsletters off) | The Gmail address newsletters are sent to. Set together with the app password |
| `RSS_NEWS_NEWSLETTER_APP_PASSWORD` | no (newsletters off) | That account's Gmail app password (see [Newsletters](#newsletters)); spaces are ignored |
| `RSS_NEWS_NEWSLETTER_IMAP_HOST` | no (`imap.gmail.com`) | The IMAP server read over TLS on port 993 |

## How it works

- `rss-news serve` (`src/rss_news/cli.py`) loads the settings, sets up JSON logging, creates or migrates the SQLite file, and starts uvicorn.
- `src/rss_news/wiring.py` puts the app together over its adapters: the SQLite stores, the features and the tick. `serve` and the tests both use it; the tests pass fakes for the Clock and the FeedFetcher and run the tick by hand.
- The FastAPI app (`src/rss_news/web/app.py`) answers `/healthz` with whether the database answers a query (200, or 503 when it doesn't) and `last_tick_seconds_ago`, how long ago a tick last finished with every step succeeding (`null` until the first one), and serves the built PWA for every other path under the prefix. Neither needs a session: the PWA's files hold no data, and they include the login screen.
- Sign-in follows court-booker's auth (`src/rss_news/auth/`, `src/rss_news/web/auth.py`). `POST /api/login` with `{"password": …}` checks the scrypt hash and sets a signed, HttpOnly, SameSite=Strict cookie under the prefix (204), or answers 401 (wrong password) or 429 with `minutes_left` (locked out). Every other `/api` route sits behind the `require_session` dependency and answers 401 without the cookie; add new routers to the app with that dependency. Failed attempts are kept in the `login_failures` table, so a restart doesn't reset a lockout. The cookie's signature covers the password hash, so a new password signs out every device. No CSRF tokens: a SameSite=Strict cookie isn't sent on cross-site requests, and the API only takes JSON.
- **Starter Sources** (`src/rss_news/sources/starter.py`, a copy of `docs/starter-sources.md`) are loaded once, the first time the app starts on a database. The `done_once` table remembers it, so Sources the owner later removes don't come back.
- **The tick** (`src/rss_news/tick.py`) runs in a background thread: once at start, then every minute. Its steps run in order; a failing step is logged as `tick step failed` and doesn't stop the later ones, but then the tick doesn't count for `/healthz`. Its steps are fetching due Sources, reading newsletters (when configured), scoring new Items, sending Alerts, and deleting old Items (`OldItemCleanup` in `items/inbox.py`): those that arrived more than `RSS_NEWS_ITEM_MAX_AGE_DAYS` ago. Age counts from arrival, not publish time, so an old entry a feed still carries isn't deleted and fetched again every tick.
- **Fetching** (`src/rss_news/sources/fetching.py`): a Source is due when it was never fetched or its wait since the last try has passed: `RSS_NEWS_FETCH_INTERVAL_MINUTES` after a success (`RSS_NEWS_REDDIT_INTERVAL_MINUTES` for any `reddit.com` host). The FeedFetcher (`src/rss_news/adapters/feed_fetcher.py`, httpx) makes a conditional GET with the ETag and Last-Modified from last time. `feedparser` reads RSS, RDF and Atom (Reddit's too) in `sources/feed_parsing.py`. Each entry's link is cleaned of tracking parameters (`sources/clean_url.py`: `utm_*`, `fbclid`, BBC's `at_*` and others), and an Item whose clean URL is already stored is dropped, so the same story from two Sources appears once. An undated or future-dated entry counts as arriving at fetch time. One Source failing (network, HTTP status, not a feed, rate limited, or a bug) is logged with the Source and step and the next Source carries on.
- **Polite fetching** (`src/rss_news/sources/polite_queue.py`): the tick asks one host at a time, in one thread. Reddit hosts get `RSS_NEWS_REDDIT_GAP_SECONDS` between the end of one request and the start of the next; the queue asks other hosts meanwhile and sleeps only when every remaining due Source is waiting for Reddit. A 429 answer becomes `RateLimited` with its `Retry-After` (seconds or a date): every Source on that host is left due until the delay has passed, and the rate-limited Source itself waits at least that long. A failure, a 429 included, doubles the Source's wait each time in a row (15, 30, 60 minutes …) up to `RSS_NEWS_FETCH_MAX_BACKOFF_HOURS`; the first success brings back the normal interval. Sources are never disabled. The spacing, holds and failure counts live in memory, so a restart may ask a held host once more, and a broken Source starts its backoff again.
- **Scoring** (`src/rss_news/scoring/item_scoring.py`): each tick takes the unscored Items, newest first, and sends them to the scoring model in batches of up to `RSS_NEWS_SCORING_BATCH_SIZE`, keeping each call's estimated prompt under `RSS_NEWS_SCORING_PROMPT_TOKEN_LIMIT` (at most 10 calls a tick, none started after 2 minutes, so the first run's backlog takes a few minutes and fetching isn't held up). The model returns an Importance from 1 to 5 and a one-line summary in English, whatever the Item's language. The calls are ordinary Messages API calls, not the Batch API ([decision 0003](docs/decisions/0003-score-with-the-messages-api-not-the-batch-api.md)). When a call fails because of what was in it (a refusal, an answer that isn't the scores, a 400), or the answer leaves an Item out, those Items wait (1 minute, doubling to at most 6 hours) and go in batches half as big as last time, so one Item the model can't handle ends up alone. When the model is unavailable (network, outage, bad API key) the tick stops scoring and nothing is held against the Items. Unscored Items still show in the Inbox. Each call is also given the owner's Watchlist tickers, and the model lists the ones each Item names, by ticker or company; anything that isn't one of the owner's tickers is dropped, and the rest are saved in the Item's `stocks` (a JSON list).
- **Stocks** (`src/rss_news/stocks/`, API in `web/stocks.py`, tables `watchlist` and `ticker_sources`): the Watchlist is the owner's only stock list; they add the stocks they own to it by hand. `GET /api/stocks` gives the `watchlist`, oldest first. `POST /api/stocks/watchlist` with `{"ticker"}` adds one (201): a US ticker of 1 to 5 letters with an optional share class (`BRK-B`; `BRK.B` and `$NVDA` are accepted and rewritten), or a Bursa code with `.KL` (`1155.KL`, `5235SS.KL`); anything else answers 422 and a ticker already there 409. `DELETE /api/stocks/watchlist/{ticker}` removes one (404 when it isn't there). After every change `keep_ticker_sources` gives each Watchlist stock one Source named `<TICKER> news` for `https://feeds.finance.yahoo.com/rss/2.0/headline?s=<TICKER>&region=US&lang=en-US` in the Stocks Folder (made if missing), and deletes the Source, with its Items, of a stock no longer on it. A ticker Source the owner deletes by hand comes back at the next start or stock change.
- **Briefings** (`src/rss_news/briefings/`, API in `web/briefings.py`, table `briefings`): A Briefing's scope is all Sources or one Folder over `24h`, `7d` or `30d`, or a set of picked Items. 24 hours reads every Item published in the window; 7 and 30 days only those scored at or above `RSS_NEWS_BRIEFING_IMPORTANCE_CUTOFF`; picked Items are read whatever their age or Importance. The Items are grouped by Folder in the Folders' order. Each Folder is one call to `RSS_NEWS_BRIEFING_MODEL`, kept under `RSS_NEWS_BRIEFING_TOKEN_BUDGET` estimated prompt tokens (`briefings/fitting.py`): every Item's one-line summary, most important first, until the budget is used, then the full text of the top 5 Items fetched through the ArticleExtractor and cut to fit (a page that can't be extracted just goes without). The model answers points with the Item ids they came from; ids it wasn't given are dropped, and the Items' titles and Sources are copied into the saved Briefing so links still read well after the Items are deleted ([decision 0004](docs/decisions/0004-save-briefings-as-json-with-copied-item-links.md)). `GET /api/briefings/estimate?window=7d&folder=2` (or `?item=4&item=9` for picked Items; `window` defaults to `24h`) works out `estimated_cost_usd` from the Items and `RSS_NEWS_MODEL_PRICES` without calling the model, assuming every top article is as long as allowed and 2,000 output tokens per section. `POST /api/briefings` (`{"window": "7d", "folder_id": 2, "regenerate": false}`, or `{"item_ids": [4, 9]}`) answers a server-sent event stream: `progress` events (`step` is `reading` or `writing`, with `section`, `sections` and `folder`), then `briefing` with the saved Briefing and `reused`, or `failed` with a `detail`. The scope is saved as a key such as `all-24h`, `folder-2-168h` or `picked-4,9`, and each Briefing also carries a `title` such as `AI, last 7 days`. When a Briefing of the same scope was written the same day in `RSS_NEWS_TIMEZONE`, it is sent back with `reused: true` and nothing is called, unless `regenerate` is true. A failed section fails the whole Briefing: nothing is saved, and the sections already written (and a refused one) stay in the spending ledger. Nothing to brief answers 422, and a new Briefing once this month's spending limit is reached answers 429 with a `detail` (a reused one is still given back, as it costs nothing). `GET /api/briefings/latest` gives the newest one (`{"briefing": null}` before the first), `GET /api/briefings` lists every saved one newest first without its points, and `GET /api/briefings/{id}` gives one (404 when there is none). Leaving the page mid-write stops the Briefing, as a failure does.
- **Chat** (`src/rss_news/chat/`, API in `web/chats.py`, tables `chats` and `chat_messages`): each question is a turn of model calls to `RSS_NEWS_CHAT_MODEL`, which gets a `search_items` tool. The Chat (`chat/chatting.py`) runs each search the model asks for: Folder by name, `since` as an ISO date or time in `RSS_NEWS_TIMEZONE` (the last 24 hours when left out, and never more than 90 days back), keyword (as the Inbox search reads it) and minimum Importance. A search shows the model how many Items matched and the 40 most important; a Folder or date it can't use goes back as an error for the model to fix. After 4 searching calls the model must answer, and a turn that still searches fails. The model also has Anthropic's web search tool, sent with every call so the tool list never changes within a Chat ([decision 0006](docs/decisions/0006-offer-web-search-per-message-not-per-call.md)); each message tells it how many web searches it may make now. That is none unless the question mentions the web, internet, online or Google, or a round of `search_items` found nothing, and at most 5 per question in all. An answer that used web search starts with "Searched the web." and each search is priced at `RSS_NEWS_WEB_SEARCH_PRICE_USD` in the ledger. A call the API pauses during a long web search is resumed (up to 3 times). Calls use server-side compaction: past `RSS_NEWS_CHAT_COMPACTION_TOKENS` the API summarises older turns into a `compaction` block, kept in the context like any other, and the compaction's own tokens are added to the call's usage. The answer is an intro line naming the window and Item count, then `{item_id, summary}` entries; ids that aren't real Items are dropped and the rest get their titles, Sources, Importance and publish times copied in. Each summary is two or three plain sentences: what happened, then why it matters to the owner. The question goes to the model with the owner's local time and the Folder names, so "since Monday" becomes a date. The whole conversation, thinking and tool calls included, is saved as the Chat's `context` and sent again with the next question, so follow-ups remember it (`chat/conversation.py` treats it as opaque; `adapters/anthropic_chat.py` builds it; [decision 0005](docs/decisions/0005-keep-each-chats-model-conversation-as-saved.md)). `POST /api/chats` creates a Chat (201), `GET /api/chats` lists them, the most recently used first, with `title` (the first question) and `cost_usd`, and `GET /api/chats/{id}` gives one with its `messages` (`role` `owner` or `assistant`, `text`, and an answer's `items` with `id`, `title`, `source`, `summary`, `importance` and `published_at`; the last two are `null` in answers saved before they were kept). `POST /api/chats/{id}/messages` with `{"text": …}`, and for Ask AI a `quote` (`text` up to 4,000 characters, `origin` such as `Item: <title> (<Source>)`), answers a server-sent event stream: `searched` (`window`, `count`) for each search, then `message` with the saved answer, or `failed` with a `detail`. Each model call is one ledger row under `chat`; a failed turn saves nothing. It answers 404 for an unknown Chat and 429 once this month's spending limit is reached. A quote is saved after the question as "About this, from <origin>:" and the quoted lines, so the model sees it and the title stays the question.
- **Selection popup and Dictionary** (`pwa/src/screens/selection.ts`; `src/rss_news/dictionary/`, API in `web/dictionary.py`): selecting text in a Briefing, an Item or a Chat answer shows Ask AI, Note and Dictionary under it, once the selection has been still for 300 ms (Android's selection handles fire many changes). Ask AI in an Item opens the Chat beside it (`pwa/src/screens/ask-ai-panel.ts`): a panel on the right from 900px, with the Item moved left to make room, and a bottom sheet on a phone, with the selection quoted above the question box. Asking again from that Item or the next continues the same Chat; Close hides the panel, and leaving the Items ends that Chat. Ask AI in a Briefing or a Chat answer opens the Chat on Home with the quote. Dictionary sends the selection (up to 100 characters) and the paragraph around it to `POST /api/dictionary` (`{"term", "context"}`), which asks `RSS_NEWS_DICTIONARY_MODEL` for one or two sentences fitting that context, jargon, tickers and Malay words included, and answers `{term, definition, cost_usd}`. Each look-up is a ledger row under `dictionary`; it answers 429 once this month's spending limit is reached and 502 when the model gives no definition.
- **Simple summary** (`src/rss_news/simple_summaries/`, API in `web/simple_summaries.py`, prompt and parsing in `adapters/simple_summary_format.py`; PWA in `pwa/src/screens/simple-summary.ts`): the Item view's Summarise button sends `POST /api/items/<id>/simple-summary`, which writes the summary in a job (the same Jobs as Briefings, [decision 0007](docs/decisions/0007-in-process-jobs-for-briefings-and-chat-answers.md)) and answers a server-sent event stream: `job` with the id to follow it again by (`GET /api/jobs/<id>`), then `summary`, or `failed` with a `detail`. Pressing again while that Item's summary is written follows the same job. The job takes the Item's Reader view text (fetched again, as when the Item opens; the first 40,000 characters), asks `RSS_NEWS_SIMPLE_SUMMARY_MODEL` to explain it in plain words, and gives `{gist, points, from_preview, cost_usd}`: one sentence, then three to six points, about 100 to 180 words in all. The summary is saved for its Item (table `simple_summaries`, one row per Item, replaced by the next summary and deleted with the Item), and `GET /api/items/<id>/simple-summary` gives it back as `{"summary": …}` (`null` before the first). `from_preview` is true when the page couldn't be read and only the Source's text was summarised; the PWA says so under the points. Opening the Item shows the saved summary at once with Summarise again, which pays for a new one; a summary still being written when the owner left the Item is followed again on return ("Summarising…"), and one lost to a restart says so. No Alert is sent. Each summary is a ledger row under `simple_summaries` (about $0.001 with Haiku); it answers 404 for an unknown Item and 429 once this month's spending limit is reached; an Item with no text (a picture post) and a model that gives no summary end the stream with `failed`. Failures log `simple summary failed` with the `item_id`.
- **Notes** (`pwa/src/screens/notes.ts`; `src/rss_news/notes/`, API in `web/notes.py`): Note in the selection popup asks for an optional comment and saves the selection with a link back to its Briefing, Item or Chat (`POST /api/notes` with `{text, comment, source: {kind, id, title}}`). A Chat answer can be noted once its Chat is saved. The Notes screen lists them newest first (`GET /api/notes`), changes a comment (`PATCH /api/notes/{id}`), deletes one (`DELETE /api/notes/{id}`) and exports all as Markdown (`GET /api/notes/export`). A Note keeps the source's title, so when old-Item cleanup deletes its Item, the Note still shows its text and says the Item is gone. Notes are kept until the owner deletes them.
- **The LanguageModel** (`src/rss_news/adapters/language_model.py`) calls the Anthropic Messages API with structured JSON output at low effort. It retries network errors, 408, 409, 429 and 5xx itself (1, 2, 4… seconds, or the `retry-after` the API gives, at most 60), so each retry is logged; the SDK's own retries are off.
- **The agy route** (`adapters/agy_language_model.py`, on when `RSS_NEWS_AI_ROUTE=agy`): the same jobs, done by
  Gemini. The container can't run agy, so it asks a helper on the server over a Unix socket
  (`adapters/agy_helper.py`): one JSON request and one JSON reply per connection, one run at a time. The helper isn't
  part of this repo. Instructions, answer schemas and parsing are shared with the Anthropic route, except what an
  Importance 5 is (`scoring/instructions.py`): Gemini gave about ten times as many as Claude, so its wording is stricter.
  - A used-up quota, a timeout or a missing helper never counts against an Item: scoring waits for the next round, and
    the owner reads "the AI has no quota left right now" or "the AI can't answer right now".
  - Scoring runs once an hour. A round too big for one tick goes on in the next one.
  - Chat keeps its conversation as plain text entries and sends all of it each time. A Chat started on one route can be
    read but not continued on the other ([decision 0008](docs/decisions/0008-save-agy-chats-as-plain-text.md)).
  - Every call is in the ledger with its model and tokens, at a cost of 0.
- **The spending ledger** (`src/rss_news/spending/ledger.py`, table `ai_calls`): one row per AI call with the feature, model, tokens, web searches, cost and duration. The cost comes from `RSS_NEWS_MODEL_PRICES` and is kept in millionths of a dollar so totals add up exactly. A failed call the model answered (such as a refusal) is recorded too, because it was billed. The monthly limit (`spending/limit.py`) totals the calls since the 1st of this month at midnight in `RSS_NEWS_TIMEZONE`: the status is `ok`, `warning` from 80% of `RSS_NEWS_MONTHLY_LIMIT_USD`, or `stopped` from 100%, when Briefings refuse before calling the model. Scoring never checks it. `GET /api/spending` gives `month_start`, `total_usd`, `limit_usd`, `status` and `by_feature`; the PWA's Settings screen shows it, and every screen shows a banner from 80%.
- **The Inbox API**: `GET /api/inbox?folder=<id>&min_importance=<1-5>&search=<words>&sort=<newest|importance>&read=<all|unread|read>&cursor=<next_cursor>&limit=<1-200>` lists Items with their Source, Folder, Importance and summary (both `null` until scored), 50 to a page. `sort=importance` puts the highest Importance first, newest first within one, and unscored Items last; `min_importance` leaves unscored Items out. `read` defaults to `all`; the PWA asks for `unread`. `search` keeps Items whose title, excerpt or one-line summary has every word as the start of a word (SQLite FTS5 table `items_search`, kept in step by triggers; FTS syntax in the words is treated as plain text). Paging is by cursor (the last Item's position in the order), so Items arriving while you scroll don't shift the next page; a cursor only works with the order it came from. `GET /api/folders` lists the Folders for the filter.
- **Managing Sources and Folders** (`sources/managing.py`, API in `web/sources.py`): `POST/PATCH/DELETE /api/folders[/<id>]` and `GET/POST/PATCH/DELETE /api/sources[/<id>]`. `GET /api/sources` includes each Source's `paused`, `last_success_at`, `last_error_at` and `last_error`. A new feed URL (`{"folder_id", "url", "name"?}`) is fetched once and refused with 422 if it doesn't answer with a feed; a subreddit (`{"folder_id", "subreddit"}`, `r/` optional) becomes `https://www.reddit.com/r/<name>/top/.rss?t=day` without a check, since Reddit often answers a lone request with 429. Deleting a Folder that still has Sources, or adding a URL twice, answers 409; an unknown id 404. Each refusal's `detail` is shown to the owner as is. Paused Sources are skipped by the tick; removing a Source deletes its Items.
- The PWA (`pwa/`) is TypeScript built with Vite. Every backend call goes through the `ApiClient` in `pwa/src/api/client.ts`; screens get one passed in, and tests pass a fake. On any 401 the client sends the owner to the login screen. At start it asks `/api/session` and shows either login or the shell. Every screen has an address after the `#` (`#inbox`, `#inbox/folder/3`, `#items/4131`, `#briefings/12`, `#notes`, `#settings`…, in `pwa/src/screens/routes.ts`), so the browser's Back and Forward and a phone's back gesture move between screens, a reload stays on the screen, and Back to the Inbox scrolls to where it was (`pwa/src/screens/navigation.ts` keeps the scroll and the screen an Item was opened from in the history entry). The in-app Back buttons do the same as Back, or go Home when the Item was opened straight from an Alert. Hash addresses need nothing from nginx. The shell: a header saying whether the server is up, and a sidebar with Home, Inbox, Briefings, Notes, Sources, Stocks, Settings, every Folder (each opens the Inbox filtered to it) and Sign out. The shell starts on the home screen (`pwa/src/screens/home.ts`), which is the Chat: a greeting for the time of day over one big question box (Enter asks, Shift+Enter is a new line), suggested questions under it while the Chat is empty (What's interesting today? and Summarise the last 24 hours ask at once; Summarise the last 24 hours on… goes in the box for the owner to add a topic), then New Chat and Chat history. At the top of the Inbox is the Brief me bar (`pwa/src/screens/brief-me.ts`): Brief [All Sources or a Folder] over [a window] [Brief me (about $X)] on one row that wraps at phone width, its estimated cost fetched when the Inbox opens and again whenever the scope or window changes, progress while the Briefing is written (read from the event stream by `pwa/src/api/event-stream.ts`), then an Open the Briefing link to it on the Briefings screen, with Regenerate when today's saved one comes back. A Briefing (`pwa/src/screens/briefing-view.ts`) shows each point as a card with its first sentence in bold (the whole point when it is one sentence), a link to the point's first Item, and up to three links that open its Items in the Item view (+N more shows the rest), and a strip of Folder buttons that jumps to each section. The Inbox button shows the Inbox (`pwa/src/screens/inbox.ts`): Items linking to the original page, each with its Importance (a dash until scored) and one-line summary, Unread / Read / All and Latest / Importance toggles at the top (`pwa/src/screens/toggle-group.ts`; Unread and Latest at first), a search box (Enter or the Search button; clearing it shows everything again), filters for Folder and Importance, and a Load more button. Rows are drawn by `pwa/src/screens/inbox-row.ts`; opening one passes the ids of the loaded Items in order, which the history entry keeps (`listedIds`) so the Item view knows the next and previous Item, even after a reload. Each Item is its own card with its title as a heading. The Contents button slides in a panel listing the loaded Items (it follows the filters and Load more); choosing one scrolls to its card and closes the panel (`pwa/src/screens/inbox-contents.ts`). Each Item has a tick box; Brief these (with the count) turns the Brief me bar at the top of the Inbox into an offer of a Briefing of exactly the ticked Items, and ticks stay while the filters change. The Chat (`pwa/src/screens/chat.ts`, answers drawn by `chat-answer.ts`): a question shows each search as it runs (`Searched the last 24 hours: 12 Items.`), then the answer's intro line and its Items, each a card with its title as a heading that opens the Item view (with the answer's Items as the list to move through), the answer's two-or-three-sentence summary, and the Source, Importance and age, and Brief these, which opens the Inbox's Brief me with exactly those Items picked. A failed answer shows why (including the spending limit's message) and puts the question back in the box. New Chat starts afresh (a Chat is only created on its first question), and Earlier Chats lists the saved ones, most recently used first; choosing one shows its messages, and the next question continues it. The Chat open stays open after going to an Item and back. Ask AI outside an Item and the Chat shortcut open it on Home; the Brief me (24h) shortcut opens the Inbox and presses Brief me. The Briefings button lists every saved Briefing (`pwa/src/screens/briefings.ts`); choosing one shows it (`pwa/src/screens/briefing-view.ts`, shared with home). Unread Items carry a dot (labelled Unread); a title opens the Item view (`pwa/src/screens/item.ts`). The Sources button opens `pwa/src/screens/sources.ts`, the Stocks button `pwa/src/screens/stocks.ts` (add and remove Watchlist tickers), and the Settings button opens `pwa/src/screens/settings.ts`: this month's AI cost, in total and by feature, against the monthly limit. From 80% of the limit the shell shows a spending banner above every screen.
- **The look** (`pwa/src/styles.css`, modelled on oksskolten): one stylesheet holds every colour, spacing and type size as a CSS variable, with a light and a dark set picked by the device's `prefers-color-scheme`; no UI framework. On a wide screen (900px and up) the light grey sidebar sits on the left; on a phone it is a drawer opened from the ☰ Menu button and closed by the backdrop, Escape or choosing a screen. The current screen is highlighted. Every screen sits in one centred column about 42rem wide. Inbox rows are separate cards and show the title as a bold heading (darker while unread, with a dot), the summary cut to two lines, the Source, a short age (`now`, `5m`, `3h`, `6d`, then the date; the full time on hover) and the Importance, coloured from 3 up. Home centres the greeting and question box in the column with rounded suggestion chips under it; once the Chat starts, the greeting goes and the answers sit above the box. The Item view, Reader view and Briefings use a larger font and taller lines. The browser bar (`theme-color` in `index.html`) is white in the light theme and near-black in the dark one. Screens only add class names; change the look in `styles.css`.
- **Alerts** (`src/rss_news/alerts/push.py`, API in `web/alerts.py`, table `push_subscriptions`): `GET /api/push` gives `available` (false without a VAPID key), the `public_key` a browser subscribes with, how many `subscriptions` are stored, and the `quiet_hours` (`start`, `end` as `HH:MM`) and `daily_cap` from config. `POST /api/push/subscriptions` takes the browser's `PushSubscription.toJSON()` (`endpoint` and `keys.p256dh`, `keys.auth`; the endpoint must be https) and stores it once per endpoint (204); `POST /api/push/unsubscribe` with `{"endpoint"}` forgets it. `POST /api/push/test` sends a test Alert to every stored subscription and answers `delivered`, `removed` and `failed`; 409 with a `detail` when Alerts aren't set up or no phone has them on. The PushSender (`adapters/push_sender.py`, pywebpush) encrypts the Alert's `{"title", "body", "item_id"}`, signs it with the VAPID key (RFC 8292), and sends it with high urgency and a 6-hour time to live. A push service answering 404 or 410 means the subscription is gone (the app was uninstalled or notifications were turned off), so it is deleted; any other failure keeps it. In the PWA, Settings ticks the box when this browser has a subscription and sends it to the server again each time it opens, so the two agree; a subscription made with a different VAPID key (after the key changed) is dropped on both ends instead. The service worker (`pwa/src/pwa/service-worker.ts`) shows each push as a notification and, when it is tapped, opens `./?item=<id>` (reusing an open window); the app opens that Item with a Back to Home button and drops `?item` from the address. `sw.js` must not import a module the app imports: Vite would split it into a chunk a classic service worker can't load, so `vite.config.ts` fails the build if `sw.js` has any import.
- **Newsletters** (`src/rss_news/newsletters/collecting.py`, adapter `adapters/mailbox.py`): the tick's `read newsletters` step asks the Mailbox for unread messages (at most 50 a tick), stores each as an Item and then marks them read; a crash in between only reads them again, and the Item already stored is skipped. A sender is a Source with the URL `mailto:<address>`, named after the From display name and made in the Newsletters Folder (created if missing) the first time; moving it to another Folder keeps it there. These Sources are never fetched. An issue's Item is titled with the subject, its excerpt is the first 500 characters of the body as text (the plain part, or the HTML part stripped), and its link opens the message in Gmail (`#search/rfc822msgid:<Message-ID>`), which also makes it unique. The adapter reads with `BODY.PEEK[]`, so reading doesn't mark a message; IMAP errors become `MailboxError` naming the step. Bodies are never logged.
- **Alert rules** (`src/rss_news/alerts/rules.py`, columns `alert` and `alert_decided_at` on `items`): the tick's `send alerts` step, right after scoring, decides every Item scored since it last ran, oldest score first. Outside quiet hours, Importance 5 always qualifies, with or without a stock. Importance 3 or 4 qualifies only for a Watchlist stock while under the daily cap. Importance 1 or 2 gets `no_rule`. The Alert is titled with the tickers (`NVDA: <title>`) or just the title, with the summary as the body, and opens the Item. Each decision is saved on the Item as `sent`, `no_rule`, `quiet_hours`, `daily_cap` or `nobody_to_send_to` (no VAPID key, or no phone with Alerts on), so an Item never gets a second Alert and a dropped one is never sent later. Quiet hours and the start of the day are in `RSS_NEWS_TIMEZONE`; the cap counts only `sent` Items below Importance 5 since local midnight, including any sent before the upgrade. The spending limit isn't checked: Alerts cost no AI calls. Items already scored when this arrived were marked `no_rule` by the migration, so the upgrade sends nothing old.
- **The Item view and Reader view** (`items/reading.py`, API in `web/items.py`): `GET /api/items/<id>` returns the Item as the Inbox lists it; showing it leaves it unread. `PUT /api/items/<id>/read` marks it read (`read_at`, kept from the first time; the Inbox's `read` field) and `DELETE /api/items/<id>/read` marks it unread again (both 204, 404 for an unknown Item). The PWA shows the summary, Source, time and Importance with an Open the original page link (and Mark unread on a read Item) at once, then asks `GET /api/items/<id>/reader` straight away and shows Loading the article… until it answers. The ArticleExtractor (`adapters/article_extractor.py`) fetches the page with `RSS_NEWS_USER_AGENT` and `RSS_NEWS_FETCH_TIMEOUT_SECONDS`, refuses bodies over 10 MB, and keeps only the article text (trafilatura). Nothing is stored: each open fetches again. What the Source itself gave is stored with each Item when it arrives (`body`, `body_complete`, `linked_url`; `sources/feed_parsing.py`, `sources/reddit_posts.py`, `newsletters/collecting.py`), because Reddit refuses servers: a Reddit link post (or a short text post sharing a link) reads the article it points to; a Reddit text post or a newsletter shows its own whole text without fetching anything; a picture or video post says it has no text. Items stored before this keep only their excerpt. When no page can be read the API still answers 200, with the Source's text (or preview) as `text` (empty if there is none) and the reason in `problem`, such as `the page answered HTTP 403`; a working page has `problem: null`. The PWA shows the reason above the preview, and the original link again. Under the article (`pwa/src/screens/item-end.ts`, gestures in `item-gestures.ts`) a bar fills as the owner keeps scrolling past the end: a 90px pull with a finger, or 400px of wheel after a 0.4s pause at the end (so the momentum of the scroll that got there doesn't count). A full pull, or the Mark read: next Item ↓ button, marks the Item read and shows the next Item of the list in the same history entry, so Back goes to the Inbox, not through each Item; after the last one (or an Item opened from an Alert or a Briefing) it goes back instead. A swipe left or right of at least 70px (not from the screen's edge, which is the phone's back gesture, and not while selecting text), the arrow keys and ‹ Previous Item move without marking anything. If marking fails, it stays and says why. Not a 502: Cloudflare, in front of the site, swaps a 5xx body for its own page, so the reason would never reach the owner.

## Folder layout

```
src/rss_news/
  config.py          settings from the environment, validated at startup
  json_logging.py    JSON-lines logs on stdout
  clock.py           the current time, faked in tests
  cli.py             the entrypoint: `rss-news serve`, `rss-news hash-password` and `rss-news vapid-key`
  wiring.py          puts the stores, features and tick together over the adapters
  tick.py            the steps run every minute, and the background loop running them
  auth/              password hashes, signed session cookies, lockout
  sources/           Folders and Sources, the starter set, the owner's changes, fetching due Sources,
                     the polite fetch queue (host spacing, retry delays, backoff),
                     feed parsing and tracking-parameter cleaning
  items/             Items and the Inbox query with its orders, filters and paging cursor;
                     opening one Item (read state, Reader view)
  scoring/           giving new Items an Importance, a summary and the owner's stocks they
                     mention, in batches, with retries
  stocks/            ticker validation, the Watchlist, one ticker-news Source
                     per stock
  briefings/         choosing the Items, fitting each Folder into the token budget, the estimate,
                     writing a section per Folder, and reusing today's Briefing
  chat/              Chats: a question's turn of model calls, the search_items searches, checking
                     the answer's Item ids
  dictionary/        defining a selected word in the context it was selected from
  simple_summaries/  explaining one whole Item in plain words, from its Reader view text
  notes/             Notes: saving, listing, changing the comment, deleting, the Markdown export
  spending/          the ledger of AI calls and what they cost, and the monthly limit
  newsletters/       newsletter messages to Items, one Source per sender
  alerts/            push subscriptions, sending Alerts and the test Alert, the Alert rules, the VAPID key
  web/app.py         the FastAPI app: /healthz, the API routers and the PWA
  web/auth.py        login, logout, the session check and the guard on /api
  web/inbox.py       GET /api/inbox
  web/sources.py     /api/folders and /api/sources
  web/briefings.py   /api/briefings: list, show, latest, estimate, and writing one as server-sent events
  web/chats.py       /api/chats: list, create, show, and asking a question as server-sent events
  web/dictionary.py  POST /api/dictionary
  web/simple_summaries.py  /api/items/<id>/simple-summary: the saved one, and writing one in a job
  web/notes.py       /api/notes: list, save, change the comment, delete, export as Markdown
  web/stocks.py      /api/stocks: the Watchlist; add and remove a ticker
  web/spending.py    /api/spending: this month's cost by feature and the limit status
  web/alerts.py      /api/push: Alert set-up, subscribe, unsubscribe and the test Alert
  adapters/feed_fetcher.py  the FeedFetcher over HTTP (httpx)
  adapters/article_extractor.py  the ArticleExtractor: fetches a page (httpx), cleans it (trafilatura)
  adapters/language_model.py  the LanguageModel over the Anthropic Messages API
  adapters/agy_language_model.py  the LanguageModel over agy (Gemini)
  adapters/agy_helper.py  asks the agy helper on the server, over its Unix socket
  adapters/agy_chat.py  Chat turns over agy: the conversation as plain text
  adapters/answer_formats.py  prompts, answer schemas and parsing both LanguageModels share
  adapters/chat_format.py  the same for Chat
  adapters/anthropic_chat.py  Chat turns in Messages API terms: the tools, the messages
  adapters/anthropic_errors.py  which API errors to retry, and which are this request's fault
  adapters/simple_summary_format.py  the Simple summary prompt, answer schema and parsing
  adapters/push_sender.py  the PushSender over Web Push (pywebpush)
  adapters/mailbox.py  the Mailbox over IMAP (imaplib): unread newsletter messages, marking them read
  adapters/sqlite/   the database file, its migrations, login failures, Sources, Items, spending,
                     Briefings, Chats, Notes, stocks, push subscriptions, Simple summaries
tests/               mirrors src/rss_news/; tests/sources/feeds/ holds made-up feeds,
                     tests/adapters/anthropic/ saved scoring, Briefing-section, Chat and
                     definition answers
pwa/
  src/api/client.ts  the one module that talks to the backend
  src/screens/       one module per screen
  src/pwa/           the service worker (shell cache, showing Alerts) and the phone's push
                     subscription
  src/styles.css     the one stylesheet: theme tokens and every screen's look
  tests/             Vitest + Testing Library, against a fake ApiClient
scripts/docker-smoke-test.sh
deploy/              update-site.sh, rollback.sh and their shared settings.sh
docs/                spec, tickets, decisions
```

## Debugging

- Logs are JSON lines on stdout, one object per event with `time`, `level`, `logger`, `message` and any extra fields. Set `RSS_NEWS_LOG_LEVEL=DEBUG` for more. In Docker: `docker logs <container>`.
- `serve` exits with code 2 and an `invalid configuration` log line naming the variable when a setting is bad, and with `database unusable` when the SQLite file or its folder can't be opened or written (often a volume owned by another user).
- Each feed request logs `feed request` with the host, result and `duration_ms`; each Source then logs `source fetched` (with `entries` and `new_items`), `source not modified` (debug) or `source fetch failed` (warning) with `source`, `step` (`connect`, `timeout`, `http status`, `parse`, `rate limited`, …), `detail`, `failures_in_a_row` and `next_try_in_minutes`. A `Retry-After` logs `host on hold` with `retry_after_seconds`; Sources skipped for it log `source left for a later tick: host on hold` at debug. A Source's last error is also kept in the `sources` table: `sqlite3 data/rss-news.sqlite3 'SELECT name, last_error_at, last_error FROM sources WHERE last_error IS NOT NULL'`. If Reddit still answers 429 often, raise `RSS_NEWS_REDDIT_GAP_SECONDS` and check `RSS_NEWS_USER_AGENT` is specific.
- Reader view: each page logs `article extraction` with the `host`, `result` (`ok` or the reason shown to the owner) and `duration_ms`. Many failures for one host usually mean it blocks bots or needs JavaScript; the owner still gets the feed's preview and the original link.
- Scoring: each AI call logs `ai call` with `feature`, `model`, tokens, `cost_usd` and `duration_ms`; `ai call retried` (warning) names the attempt, wait and error; `ai call failed` (error) has the HTTP status and Anthropic request id. `scoring failed` (warning) lists the `item_ids` of a failed batch, which are retried later; `scoring paused until the next tick: the model is unavailable` (error) every minute usually means a wrong `RSS_NEWS_ANTHROPIC_API_KEY` (HTTP 401) or no credit. Items still waiting: `sqlite3 data/rss-news.sqlite3 'SELECT id, title, score_failures, score_retry_at FROM items WHERE scored_at IS NULL ORDER BY score_failures DESC LIMIT 20'`. This month's spend: `sqlite3 data/rss-news.sqlite3 "SELECT feature, count(*), sum(cost_micro_usd) / 1e6 FROM ai_calls WHERE called_at >= strftime('%Y-%m-01') GROUP BY feature"`.
- Briefings: `briefing started` (with `items` and `sections`), one `ai call` with `feature` `briefings` per section, then `briefing written` with its `briefing_id` and `cost_usd`, or `briefing failed` (error) naming the `folder` and the `detail`. `briefing section cut to fit` says how many of a Folder's Items made the budget; `briefing article unavailable` (warning) names an Item whose full text couldn't be fetched. `briefing points named items they weren't given; links dropped` (warning) lists ids the model made up; `briefing failed unexpectedly` (error, with a traceback) is a bug or database error, shown to the owner as a failed Briefing. `briefing reused` means today's was given back for free. Saved ones: `sqlite3 data/rss-news.sqlite3 'SELECT id, scope, created_at, item_count, cost_micro_usd / 1e6 FROM briefings ORDER BY id DESC LIMIT 5'`. If progress never shows on the phone but the Briefing arrives at the end, a proxy is buffering the stream; the API sends `X-Accel-Buffering: no` for nginx.
- Jobs (Briefings and Chat answers, which run on after the page closes): `job started` and `job finished` with the `job_id`, the `key` (such as `briefing-all-24h` or `chat-4`), the `outcome` event (`briefing`, `message` or `failed`) and `duration_ms`; `briefing joined` when a second press followed the running one. `job crashed` or `job's finishing step failed` (error, with a traceback) is a bug; the latter means the result was saved but its Alert wasn't sent. After a Briefing job, `alert sent` (with `delivered`, `removed`, `failed`) or `alert not sent: alerts are off`. A `job started` with no `job finished` before a restart is a job the restart lost.
- Chat: each question logs `chat question` (`chat_id`, `turn`), a `chat search` per search with its `window` and `count`, one `ai call` with `feature` `chat` per model call, then `chat answered` with `items`, `web_searches` and `cost_usd`, or `chat failed` (error) with the `detail`. `chat answer named items that don't exist; dropped` (warning) lists made-up ids; `chat searched the web without being offered it` (warning) means the model ignored the allowance; `chat call resumed after pause_turn` (info) marks a long web search; `chat failed unexpectedly` (error, with a traceback) is a bug or database error. An answer that misses obvious Items usually means the model searched the wrong window: the `chat search` lines show which. Saved ones: `sqlite3 data/rss-news.sqlite3 'SELECT id, title, updated_at, cost_micro_usd / 1e6 FROM chats ORDER BY updated_at DESC LIMIT 5'`.
- Alerts: `alerts are off: RSS_NEWS_VAPID_PRIVATE_KEY is not set` (warning) at start means Settings will say Alerts aren't set up. Each push logs `push message` (and the lines below) with the push service `host` (never the endpoint, which works like a password for the phone), `result` (`delivered`, `gone` or the failure) and `duration_ms`; `gone push subscription removed` and `alert not delivered` (warning) follow. A test Alert logs `test alert sent` with the counts. A test that says delivered but never shows on the phone is the phone holding it back: see the Honor battery setting above. Stored phones: `sqlite3 data/rss-news.sqlite3 'SELECT substr(endpoint, 1, 40), subscribed_at FROM push_subscriptions'`. The rules log `alert sent` (`item_id`, `rule`, the counts) and `alert dropped` (`item_id`, `reason`); why an Item did or didn't alert: `sqlite3 data/rss-news.sqlite3 "SELECT id, title, alert, alert_decided_at FROM items WHERE alert != 'no_rule' ORDER BY alert_decided_at DESC LIMIT 20"`.
- `last_tick_seconds_ago` in `/healthz` keeps growing: look for `tick step failed` in the logs (a whole step broke) or for no `tick loop started` line at all.
- `RSS_NEWS_PWA_DIR ... index.html is missing`: the PWA isn't built. Run `npm run build` in `pwa/`.
- The page loads but says "Can't reach the server": `/healthz` didn't answer with a health report; check the backend is running and the prefix matches.
- Signing in works but the next screen goes straight back to login: the browser dropped the cookie. Over plain http set `RSS_NEWS_SECURE_COOKIES=false`.
- Sign-ins log `owner signed in` (info), `sign-in failed: wrong password` and `sign-in refused: locked out…` (warning) with the client address; never the password. To lift a lockout early, delete the rows: `sqlite3 data/rss-news.sqlite3 'DELETE FROM login_failures'`.

## Decisions

See [`docs/decisions/`](docs/decisions/) for why things are the way they are.
