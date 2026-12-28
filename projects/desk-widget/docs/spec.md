# Desk widget: spec

An Android app for one owner with two home-screen widgets, **Tasks** and **Desk**. They show and change what the owner's control desk (a private service on a home server) knows: the task cards, the usage left of each AI plan, who runs, builds and checks, and the chat switches. The app talks only to the desk's **door**, a small public service that accepts requests signed with this phone's key.

## Must hold

1. A tap opens a small box beside the tapped place, over the home screen. It never opens a whole screen, except the settings and pairing screen. The app's icon opens the desk's page in the browser once the phone is paired; settings are behind a long press on the icon.
2. Every fact stands once. Tasks has no CPU or usage; Desk has no task counts.
3. The desk words, sorts and filters everything. The app shows its texts as they come and never makes up a number: not known is `–`, never 0.
4. A change shows at once, and goes back with the desk's own words if it is refused. A change whose result is not known is never sent again by itself. A guess is kept apart from the desk's last answer, so an app that is stopped halfway never shows a guess as saved: it reads the desk again.
5. No connection: the last data stays, with its age and a sign that the last load failed. The age counts up by itself between loads.
6. Works at 320 to 420 dp width and font sizes 1.0 to 1.3 without cut numbers or overlap. Touch places are at least 40 dp high where the layout allows, never under 32 dp.
7. No address, account name or real answer of the owner's is in this repo.

## Tasks widget (the large one: a whole home screen, about 369 x 612 dp)

- **Top:** `52 to do` and `19 done` as two tabs, then new idea, search, order and filters, and the age with refresh.
- **Line below:** `Auto` with its level, `Waiting` (with a count only when the desk's words give one), `Sleep`, or `Asleep` on a filled chip while it is on.
- **List:** groups `Needs you` (only on the to-do tab with no order or filter on; orange dot, title in at most two
  lines, `HL-604 · Codex waits`, `waits for you`, `sending your answer`, or orange `failed`/`unsure`, and a jump
  button of at least 40 dp where there is something to open), `Working` (cards a chat is on, with `6 of 6` builders
  and who works on each card: `Claude`, `Codex` or `Gemini`) and `Next` (the rest, with their count). Card rows are
  joined by a thin line, as stops on a route.
- With an order or filter on, the first row says `Filtered · clear`.
- `done` shows the finished cards the desk still watches.

## Desk widget (the small one: three rows between apps, about 340 x 280 dp)

- **Top:** a chip with the CPU (orange when busy, else grey), `Usage` with the running preset, `Chats` as on/total, and the age with refresh.
- **One line per account:** the desk's short name (its full name in the boxes) in a column as wide as the longest one, 5-hour bar, number, reset time, week bar, number, reset day. A white mark in a bar is what is kept for the owner. Under 20 is orange. An old reading is pale. `↺ 1` beside a name is a saved refill.
- **A plan's head line:** its name, the icons of the jobs it does now (runs, builds, checks), and a gift with a time when a free refill is announced. Every plan has one, so no icon or gift takes room from the bars.

## Boxes

| Opened by | What it does |
|---|---|
| Auto | the levels as the desk sends them. Off stops chats: it needs a second tap within 5 seconds. Below: what the chats say while they save |
| Waiting | why nothing more starts, in the desk's words |
| Sleep | the wake times, the pause where the desk allows it, and "I'm up" |
| Order and filters | order, project, importance, date, clear |
| New idea | text, importance, date. What was typed stays on an error |
| Search | words; also finished cards. A result opens its card |
| A card | plain words, its files in words, importance, date (none, today, tomorrow, in a week, another), top, up and down in the owner's own order, open on the desk's page (it says that this needs the owner's private network) |
| A Needs you row | error on top, where it waits, questions and options (`many`: tick several), `Type an answer`, `Send` when needed (single pick taps straight through), 5 s Undo showing the answer (cut at 40 chars with `…`), `Open the chat` (exact chat for Claude and Gemini when the desk names it, else the AI's front page or app; or card). `can: open`: words and `Open the chat` only |
| CPU | `The server is busy`, `All calm` or `Server`, builders, CPU, memory, `Most of it:` top processes, and `Calm it down` when busy or hot from the fallback text, else `Look into it anyway` (no Undo, shows the desk's text, and reads the desk again after it succeeds) |
| Usage | the presets; "Use it all" with the plans ticked, its end (also a typed time) and what may stop, then a second confirmation; what is kept of each plan |
| Chats | one switch per chat server, in groups Claude, Codex and Gemini |
| A job icon | who does this job, in order; up, tap to put first, effort, back to the defaults |
| An account | both windows with their long times; kept for the owner − / +; helpers may use it; use it up; a saved refill, after a second tap. Shared settings say with whom they are shared |

For a Needs you row, `Type an answer` takes 1 to 2,000 chars per question; answers over 6,000 JSON chars or 8,000
UTF-8 call bytes say `Too long: shorten your answer.`, kept on error. The typed draft stays in the open box after the
desk accepts an answer (so it is still there if delivery fails); while a row says `sending`, no `Send` or option can be
tapped. A gone row says `Nothing waits here any more.` when `needs` loaded.

## Data

- The door's calls and errors, and what a phone signs, are described in the server's own README, outside this repo. `core` has them as code, with the test vector.
- `queue` fills Tasks, `desk` fills Desk, `needs` fills Needs you and notifications. All three are kept on the phone.
  `needs` loads with every tasks load, on a wake, and when its box opens. An older door answering 404 for `needs`
  hides the group without turning the age orange. The age turns orange when the last request failed; a follow-up that
  only asks for newer numbers doesn't count when it is lost.
- Refresh on Desk asks for a new reading (`fresh=1`), then reads again until the desk has it, at most a minute.

## Notifications

- UnifiedPush wakes the phone through an installed distributor (such as ntfy). Settings has allow notifications
  (`POST_NOTIFICATIONS`, updating on the answer and on return from phone settings, and syncing immediately once
  allowed), wake-up status (`through ntfy` / `waiting for ntfy` /
  `not told to the desk yet` / `ntfy refused, switch off and on` / `no app for it: install ntfy` / `off`), a switch,
  and `Send me a test` (which reports why it cannot send while wake-ups are off or not yet told to the desk).
  Endpoints are never logged and are kept until the door accepts them (including `""` when switching off and retrying
  after 404 or unreachable door) at every refresh, on pairing, and when Settings opens; forgetting tries once and then
  clears all. Switching wake-ups off (or unregistering) and forgetting cancel all of the app's notifications regardless
  of saved state.
- A wake's content is ignored (also when undecrypted): it runs one expedited unique worker (`APPEND_OR_REPLACE`) that
  loads `needs` and `tasks`, draws the widgets, and brings notifications in line. The 15-minute job runs while either
  a widget is placed or notifications are switched on, so a lost wake is late, not lost. After an answer is accepted
  with a row still saying `sending`, `needs` is polled after 5, 10, 20 and 20 seconds and notifications are synced; a
  failed poll load still goes on to the next wait, and only an answer without a `sending` row ends it (at most those
  four loads).
- Three private lock-screen channels: **Needs you** (high, sound), **News** (low, silent), and **Now** (high, sound
  for `ring: true` news). Each ID notifies once across restarts, pruned to what the desk still sends; a shown
  notification stays while its row is still there with state `""` (whatever `ring` says), `"failed"` or `"unsure"`,
  and rows in `"sending"` or gone cancel it. Nothing is marked seen or active while notifications are not allowed. A
  row notifies when awake and either (`ring` and state `""`) or (state `"failed"` or `"unsure"`); an open row
  notifies once more when it turns `"failed"` or `"unsure"` (with `error` as big text, and `"unsure"` showing only
  `Open`), and once more again if answered again and failing again. Switching on clears prior seen/active Needs you
  state, so the first load after switching on shows open questions and `"failed"`/`"unsure"` rows once again, while
  old news stays silent; while asleep, new alerts wait until awake and already shown open notifications stay.
- A single non-`many` question with 1 to 3 options shows up to two quick-answer buttons (avoiding `Explain simpler`
  while others remain) plus `Open`. A button sends at once with the same worker and rules and updates the notification
  to `Sending…`. If another change is on its way, the answer is refused or unclear, or the app was stopped, the
  notification returns at once with the reason (and its buttons while still open); if the row is gone, it is
  cancelled and a toast shows.
