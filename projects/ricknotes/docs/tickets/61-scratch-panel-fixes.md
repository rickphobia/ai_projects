# 61: Scratch panel fixes from the audit of PR #392

**What to build:** Fix what the audit of ticket 54's PR (#392, Sonnet 5.5, 20 Dec 2026) found in the scratch panel. Opening the panel saves an empty Question. A cancelled stroke grows the page. The panel can write to a closed pad after a rename. A folded panel's ink waits on the save timer when the app stops. The panel doesn't come back as it was left. Two of ticket 54's ticked criteria have no test behind them.
Start each fix from the finding's own input: a test that fails on `main` first. A finding that can't be reproduced is dropped, with what was tried in the PR body. Spec: `docs/specs/tutor-and-chapters.md`, stories 1–4.

**Blocked by:** 60 (tickets 55, 56 and 60 change the same panel)

**Status:** ready

**Touches:** core-scratch, app-viewer

**Effort:** medium

- [ ] Opening the panel on a Document with no scratch pad saves nothing and makes no `.scratch` folder until the first stroke; `+` on an empty Question makes no second empty one (tested)
- [ ] A Question's page grows only when a stroke is kept, so a cancelled stroke or a rejected palm leaves its height as it was (tested)
- [ ] After the Document is renamed, or a pad fails to load, the panel never writes to the old, closed pad (tested)
- [ ] Ink on a folded panel is saved when the app stops, as on an open one
- [ ] After the app is killed, the panel reopens as it was left: open or folded, the same Question, the same scroll (ticket 54's criterion 2)
- [ ] A test shows scratch ink never reaches Export with ink (ticket 54's criterion 4 was ticked without one)
- [ ] "Q3", "‹ Q" and "+" come from string resources; the load catches `Exception`, not `Throwable`; the `revision` read in `QuestionPage` has a comment saying why
- [ ] On the emulator: open the panel on a new PDF and leave: no `.scratch` folder; write, fold and send the app home: the ink is saved; kill the app and reopen: the panel is as it was left

**Owner steps:** the on-tablet check (in the PR body): write on a Question, fold the panel, switch apps, come back; the ink and the panel are as left.
