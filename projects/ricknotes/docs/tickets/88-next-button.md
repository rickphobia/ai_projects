# 88: A Next button that tells the waiting study chat to go on

**What to build:** A row under the writing side with **Done** and **Stuck** at the left and a big **Next** at the right end. Next does what typing "next" in the study chat does: the next concept, example or question.
With the AI panel on the row is under both sides, with only Next on Learning. With it off, it is under the scratch pad.
If the Question showing has unsent writing, Next asks first: **Send it** (with its Confidence, one tap) or **Skip it**. Otherwise one tap goes on. On Learning it never asks, since notes are no answer.
Contract and rules: `docs/how-it-works.md`, "Next". Spec: `docs/specs/tutor-and-chapters.md`, stories 38–41.

**Unsent writing** is ink on the Question showing that its last Send didn't have. After a restart only the time of that Send is known, from its marker. So a Question changed since then counts as unsent if it has ink, even if the change only took ink away. Asking once too often loses nothing.

**The lead's choices,** not the owner's picks:

- A page passed with **Skip it** and not changed since gives way, so the next question opens by itself. Any stroke, erase or undo on it puts that question behind the badge again. The skipped ink stays on its page.
- A Next tapped by hand within 2 minutes of a Done or Stuck also names that Send in `after`, and is posted after it.

**Also here:**

- An asked question passed with Next, with nothing written under it, leaves its **New question** badge for good.
- The badge reaches every waiting question. With two of today waiting, one over a day old was never reached.
- A Send that couldn't be saved counts as unsent. Before, its page gave way to the next question.

**Blocked by:** 81, 86, 90

**Status:** ready

**Touches:** core-scratch, app-viewer, app-panes

**Effort:** high

- [ ] The marker and the request carry what the contract names and nothing else (tested)
- [ ] The Send goes before the Next, also when its POST is slow or fails (tested)
- [ ] A double tap is one Next, also across the two sides and a turned screen (tested)
- [ ] An app killed between the two markers loses nothing, and doesn't ask again about what was sent (tested)
- [ ] A Next needs no Question and no pad folder (tested)
- [ ] A skipped question leaves the badge, also after a restart, and the badge reaches the others (tested)
- [ ] On the emulator, in `y1s1/circuit`, with a stand-in receiver: Next on both sides, Send it, Skip it, a double tap, and going back to skipped ink
- [ ] On the emulator: a receiver that hangs, one that refuses, and none
- [ ] On the emulator: the panel off, a split, a narrow panel, and the number keys
- [ ] On the emulator: a palm resting on the row while the pen writes presses nothing, and a pen tap works right after a stroke
- [ ] On the emulator: an update from an older build changes no ink

**Owner steps:** none: covered on the emulator.
