# Unfinished Business — spec

Written on 2026-11-30 from the design interview. Words in **bold** on first use are defined in `GLOSSARY.md`.

## Problem Statement

We play a dice game in person over one **night** of rounds. Every round, 16 named six-sided dice are rolled, the **host** may secretly change up to 2 of the results, players **accuse** dice they think were changed, and dice get **eliminated**. Tracking this by hand is slow, and nobody can prove afterwards what was rolled and what was changed. I want the host's phone to roll the dice, keep the clock, hide the changes, answer accusations honestly, and reveal everything at the end, much as the Cashflow tracker keeps one player's sheet.

## Solution

A web page for the host's phone, at `rickphobia.com/ai-projects/unfinished-business/`. It doesn't link to any other phone.

1. **New night.** The host picks the base game or changes the **mod** settings, names the dice if they like, and starts the night.
2. **Board.** A big clock on top shows the **round**'s time and number ("1:30am · round 10 of 36"). Below it the dice are cards in a grid, each with its name and this round's result. One big button rolls the next round.
3. **Secret change.** After a roll, the host opens a die's card and sets a new number. The board then shows the new number exactly as it would show a rolled one.
4. **Accusation.** The table names a die; the host taps Accuse on it, and the app says "changed" or "not changed" for this round.
5. **Eliminate.** The host switches a die off. It greys out and stops rolling, and can be switched back on.
6. **Round log.** Earlier rounds as the table saw them, without the changes.
7. **Summary.** After the last round, or when the host ends the night early, the app reveals every round's results, every secret change, every accusation, and when each die was eliminated.

The night is saved on the phone after every action, and Undo steps back one action at a time.

## Rules

### The night and its rounds
- Base night: start 12:00am, end 6:00am, 10 minutes per round, so 36 rounds, from 12:00am to 5:50am.
- Rounds start at `start + k × round length` for every k whose time is before the end time. So the last round is the last one that starts before the end (a 7-minute round length ending at 6:00am gives a last round at 5:57am).
- Times show in 12-hour form: 12:00am, 12:10am … 5:50am. A modded night ending after 12:00pm isn't possible (see Mod settings).

### Mod settings (set only on the new-night screen, then locked)
| Setting | Base | Allowed |
|---|---|---|
| Dice | 16 | 2 to 40 |
| Secret changes per round | 2 | 0 to the number of dice |
| Minutes per round | 10 | 1 to 60, whole minutes |
| End time | 6:00am | any time after 12:00am, up to 12:00pm, in whole minutes |
| Start time | 12:00am | fixed |

A value outside its range blocks Start and says which setting is wrong and what it allows. Settings that give 0 rounds can't happen (the end is after the start, and a round is at most 60 minutes, so there's always at least one round).

### Dice
- Every die is a d6.
- Names default to "Die 1", "Die 2" …; the host can rename any die anytime, including mid-night. A name is 1 to 24 characters after trimming spaces; an empty name goes back to the default.
- Two dice may share a name; the app tells them apart by position, never by name.

### Face colours
- Wherever a die's number is shown (board, round log, summary), a 1 shines red, a 3 shines yellow and a 6 shines blue, so the table spots them at a glance. A 2, 4 or 5 is plain.
- The colour follows the number shown, not the number rolled: a die secretly changed to 6 shines blue exactly like a rolled 6, so the colour never gives a change away. In the summary, each number (rolled and changed) takes its own colour.
- An eliminated die keeps its grey look; its number this round still takes its colour.

### Rolling
- The night begins with nothing rolled. The big button reads "Roll 12:00am".
- Tapping it rolls every die that isn't eliminated, for that round, and moves the clock to that round. It then reads "Roll 12:10am", and so on. On the last round it reads "End night".
- Rolling the next round closes the current one: no more secret changes or accusations for it.
- **A round's results are fixed the first time they're shown.** They come from a seed saved with the night, the round's number and the die's position. So Undo then Roll gives the same numbers, and eliminating or restoring one die never changes another die's number.

### Secret changes
- Allowed only on the current, rolled round, on dice that aren't eliminated.
- Up to the night's limit per round (base: 2), on different dice. The new number is any 1 to 6, even the number it rolled. It still counts as a change.
- The host can change the same die again in the same round (it's still one change) or clear its change (it shows the rolled number again and frees the slot).
- Once the limit is used, other dice can't be changed this round; the screen says so.
- The board, the cards and the round log show the changed number with no mark of any kind. Only the host's change sheet, an accusation and the summary know.
- The change sheet shows how many changes are left this round. It opens from a die's card with a deliberate action (e.g. a long press), so it doesn't open by a slip of the finger while the table watches.

### Accusations
- Any number per round, on any die that has a result this round, including one eliminated after this round's roll.
- The answer is "Changed" or "Not changed" for the current round only, shown large enough for the table to read, then dismissed.
- Every accusation is recorded: round, die, answer.
- Accusing doesn't change the die or the night.

### Eliminating
- Switching a die off greys it out. From the next roll it doesn't roll, can't be changed and has no result in later rounds.
- Its result in the current round stays (and can still be accused, and still holds any change made before).
- Switching it back on makes it roll again from the next roll.
- Every switch off and on is recorded with its round.

### Undo
- Undo steps back the last action: a roll, a secret change or clearing one, an accusation, an elimination or restore, a rename, or ending the night.
- It can step back as far as the night's start, one action at a time. Starting a new night can't be undone (it asks first).
- There's no redo.

### Round log
- Mid-night, the host can open a list of the rounds already rolled, newest first: time, then each die's name and result as the table saw it (changes applied, unmarked). Eliminated dice show as out.
- It never shows secret changes or accusations.

### Ending the night
- After the last round, the button reads "End night"; tapping it shows the summary.
- From the menu, the host can end the night early: "End the night at 2:30am?" then the summary. If no round has been rolled yet, there's nothing to end early, and the menu item is disabled.
- Undo from the summary brings the night back where it was.

### Summary
- Every rolled round, oldest first, with each die's rolled number and, where it was changed, the number shown instead, clearly marked.
- Every accusation: round, die, answer.
- Each die's eliminations and restores, by round.
- Totals: changes made, accusations made, accusations that caught a change.
- From the summary, the host can start a new night (it asks first, since the old night is then gone).

### Saving
- The whole night is saved in the phone's browser after every action, so a reload, a locked screen or a closed tab comes back to the same screen.
- Starting a new night while one is saved asks first.
- If the saved night can't be read (damaged or from an incompatible version), the app says so plainly and offers to start a new night. It never drops it silently.

## User Stories

1. As the host, I want to start the base night in one tap, so that we can play without setup.
2. As the host, I want to change the number of dice, changes per round, minutes per round and end time before the night starts, so that we can play modded nights.
3. As the host, I want a clear message when a mod setting is out of range, so that I know what to fix.
4. As the host, I want the mod settings locked once the night starts, so that the clock and round count can't change by accident.
5. As the host, I want to name each die on the new-night screen, so that the dice match the players or things at the table.
6. As the host, I want to rename a die mid-night, so that I can fix a typo or follow the game.
7. As the host, I want the clock to show the round's time and its number out of the total, so that everyone knows how far into the night we are.
8. As the host, I want one big button that rolls the next round, so that the game moves quickly.
9. As the host, I want every die that isn't eliminated to get a fresh 1-6 each round, so that the game is fair.
10. As the host, I want an undone roll to come back with the same numbers, so that Undo can't be used to get a better roll.
11. As the host, I want to secretly set up to 2 different dice to any number after the roll, so that I can play the hidden part of the game.
12. As the host, I want to see how many secret changes I have left this round, so that I don't try one too many.
13. As the host, I want to re-change or clear a change in the same round, so that I can fix a mistake without using up a change.
14. As the host, I want the board to show a changed die exactly like a rolled one, so that the table can't spot the change by looking.
15. As the host, I want the change sheet to need a deliberate action to open, so that I don't reveal it with a slip while the table watches.
16. As the host, I want to accuse any die with a result this round and get "changed" or "not changed", so that accusations are settled honestly.
17. As a player, I want the accusation answer shown large, so that I can read it from across the table.
18. As the host, I want no limit on accusations, so that the table's own rules decide how many are allowed.
19. As the host, I want to switch a die off when it's eliminated, so that it stops rolling and can't be changed.
20. As the host, I want to switch a die back on, so that a wrong tap can be fixed.
21. As the host, I want an eliminated die to keep this round's result, so that an accusation about this round still works.
22. As the host, I want to look back at earlier rounds without the secret changes, so that I can settle questions mid-night without giving anything away.
23. As the host, I want Undo to step back one action at a time, so that I can fix mistakes.
24. As the host, I want the night saved after every action, so that a reload or a locked phone doesn't lose the game.
25. As the host, I want a plain message if the saved night can't be read, so that I'm never left with a blank or broken screen.
26. As the host, I want to be asked before a new night replaces a saved one, so that I don't lose a night by accident.
27. As the host, I want to end the night early with a confirm, so that we get the summary when the game is decided before 6am.
28. As a player, I want the summary to show every roll, every secret change, every accusation and every elimination, so that we can see what really happened.
29. As a player, I want totals of changes and accusations that caught one, so that we can see who guessed well.
30. As the host, I want Undo from the summary to bring the night back, so that ending by mistake isn't final.
31. As a player, I want every 1 to shine red, every 3 yellow and every 6 blue, so that the numbers that matter in our game stand out at a glance.
32. As the host, I want a secretly changed die to shine by its shown number, so that its colour can't give the change away.
33. As the host, I want the page to fit my phone's screen in portrait with no sideways scrolling, so that I can run the night with one hand.

## Implementation Decisions

- **Stack:** TypeScript (strict), Vite, Vitest, ESLint and Prettier, Playwright for the browser test, like the repo's other web games. No UI framework: plain DOM rendering is enough for a few screens, and keeps the build small.
- **Night module (the core, no DOM).** It holds the rules above. Its interface is one pure function: given a night and an action, it returns the new night or a typed rule error (e.g. "change limit reached", "die eliminated", "round closed", "setting out of range"). Actions: start night, roll, set change, clear change, accuse, eliminate, restore, rename, end night. Queries derive what screens need: the board for the current round, the round log, the summary, changes left.
- **Night shape.** Settings, die names, the seed, the list of rolled rounds (each with rolled results for the dice that rolled, secret changes, accusations) and the record of eliminations and restores. Everything else (the clock, round count, what's shown) is derived, never stored twice.
- **Rolls.** A small seeded generator gives the result for (seed, round number, die position). The seed is made once at night start from the browser's crypto random source, passed into the start action so tests can pin it.
- **Undo.** The app keeps a stack of earlier nights (one per action) and Undo pops it. A night is small (40 dice × 36 rounds at most a few kB), so whole snapshots are simpler than reversing each action. The stack is saved with the night, so Undo works after a reload. It is capped (e.g. the last 500 actions) to bound storage, with a test.
- **Storage adapter.** Saves and loads the night plus its undo stack in `localStorage` under one versioned key. Loading checks the version and shape and returns a typed error for damaged or unknown data. The core never touches storage.
- **Time formatting** lives in the night module's queries (minutes since start → "1:30am"), tested at the edges: 12:00am, 11:59am, 12:00pm end.
- **Screens:** new night (settings and names), board (clock, dice grid, roll button, menu: round log, end night, undo, new night), change sheet, accusation answer, round log, summary. Rendering reads queries and sends actions. It holds no rules.
- **Look:** dark theme with cards, like the owner's Cashflow tracker: a big clock card at the top, dice as cards in a grid (4 across on a phone, more on a wide screen), and one full-width primary button. Eliminated dice are greyed and struck through. Face colours (red 1, yellow 3, blue 6) come from one number-to-colour mapping, shared by every screen, as a glow on the number, readable on the dark theme.
- **Config module:** the base settings and allowed ranges live in one place, validated at startup; no environment variables are needed beyond Vite's base path for deploy.
- **Deploy:** like pawn-swarm: `deploy/update-site.sh` builds `main` and swaps it into `$AI_PROJECTS_SERVER_ROOT/html/ai-projects/unfinished-business/`; `deploy/rollback.sh`; added to `scripts/try-pr.sh` for PR previews on the home server.
- **Logging:** a small logger that writes warnings and errors (e.g. a failed load or save) to the console with what was being done; no user data beyond die names.

## Testing Decisions

- A good test drives the night module through its public function and queries, and checks what a player would see: results, the clock, changes left, accusation answers, the round log and the summary. Tests never reach into private helpers.
- **Night module (most tests):** base night has 36 rounds, 12:00am to 5:50am; modded round lengths, end times, and a round length that doesn't divide evenly; change limit, same die re-changed, clear frees the slot, change on an eliminated die refused, change on a closed round refused; accusation answers for changed, unchanged and changed-to-the-same-number dice; elimination timing (keeps this round, absent from the next); restore; undo of each action, including that a re-roll after Undo repeats the numbers; ending early and undoing it; summary totals; setting validation at each range edge.
- **Rolls:** same seed gives the same results; each result is 1 to 6; over many seeds each face appears about a sixth of the time; eliminating one die doesn't change another's number.
- **Storage adapter:** round trip of a night with undo stack; damaged data and an unknown version give typed errors; the undo cap.
- **One browser test (Playwright, phone size):** start a modded night (4 dice, 1 change, 30-minute rounds, end 1:30am), roll, make a change, accuse it ("Changed") and another die ("Not changed"), eliminate one, reload the page and see the same board, finish the night, check the summary shows the change and accusations, Undo back to the board.
- Prior art: `projects/pawn-swarm/tests/` (seeded RNG and pure game logic with Vitest) and `projects/ascii-sky/` (Playwright with a phone viewport).

## Out of Scope

- Any link between phones: no accounts, server, sync or live game.
- Rules the table enforces: who wins, what an accusation costs, who gets eliminated and why.
- Dice other than d6, and a start time other than 12:00am.
- Changing mod settings mid-night.
- Export or import of a night as a file.
- Sound, animation beyond a short roll effect, and a spooky theme.
- Redo.

## Further Notes

- The game's own rules beyond what the tracker needs aren't written down here.
- An earlier idea had two host phones; the owner chose one host phone instead, since two unlinked phones can't share one roll.
