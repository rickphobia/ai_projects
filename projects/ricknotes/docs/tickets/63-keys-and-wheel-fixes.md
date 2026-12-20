# 63: Number keys and mouse wheel fixes from the audit of PR #395

**What to build:** Fix what the audit of ticket 56's PR (#395, Sonnet 5.5, 20 Dec 2026) found. The number keys got a second key handler in the viewer, where the spec puts them in `KeyShortcuts`. The text-focus guard reads `InputMethodManager.isAcceptingText`, which a hardware keyboard may not set. Every pointer-down asks focus for the whole Document. The wheel bypasses the page list's settled state. Ticket 56's tests only restate the key table.
Compose sends a key only along the focused node's path, so a focused text box should take a digit first. Prove that with a test or on the emulator before changing the guard, and drop what can't be reproduced, with what was tried, in the PR body. Spec: `docs/specs/tutor-and-chapters.md`, stories 9–11 and "Keys and mouse".

**Blocked by:** 61 (the same scratch panel and Question page)

**Status:** ready

**Touches:** app-viewer

**Effort:** low

- [ ] The number keys live with the Ctrl shortcuts in `KeyShortcuts` (the spec's one place), and the viewer's second handler is gone
- [ ] A digit typed in any text box reachable while the panel shows (rename, a "why" line, a Notebook name) sends nothing, with a hardware keyboard too (tested, or shown on the emulator with `adb shell input keyevent` while the box has focus)
- [ ] A held key and a key with Ctrl, Alt or Shift send nothing; only a key down counts (tested on the real key event path, not just the table)
- [ ] Wheel scrolling moves the page indicator and the saved position like a finger scroll; a Question with no width or no file is skipped, not divided by (tested)
- [ ] The wheel's step and direction live in one place, with a comment saying why that step
- [ ] On the emulator: key 2 with the panel open leaves one Done 75% marker; the same key in a text box types a 2; a wheel scroll moves the indicator

**Owner steps:** the on-tablet check with the keyboard and mouse (in the PR body).
