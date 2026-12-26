# 120: Hold to paste with Finger erase on, erase from the side button or volume up, no dot under the pen

**What to build:** what the owner found and asked for on the tablet on 26 Dec 2026.

- **Hold to paste with Finger erase on.** A still finger offers Paste when something was copied or cut. What that finger
  had begun to erase comes back. With nothing to paste it goes on erasing.
- **Press the pen's side button to erase.** One press picks the Eraser, the next what was picked before. The tablet doesn't
  tell apps when the button is let go ([Pen buttons](../how-it-works.md#pen-buttons)), so it can't be held.
- **Hold volume up to erase.** While a Document shows, the pen erases for as long as the key is held, in both Panes, and
  the toolbar shows the Eraser as picked.
- **The pen test screen shows every press** of the side button. It missed all but the double one.
- **No dot under the pen.** It trailed the pen. The Eraser keeps its ring, and the setting is now **Ring round the Eraser**.

**Choices made here:**

- **A stroke or an erase already begun ends as what it began as,** whenever the key goes down or up.
- **Volume up counts as let go when the window loses its focus** (a menu, a dialog, another app), as the app may not hear it then.
- **The setting keeps its stored key,** so a ring turned off before stays off.

**Blocked by:** 75, 89

**Status:** done

**Touches:** core-touch, core-settings, app-ink, app-viewer, app-toolbar, app-settings, `MainActivity.kt`

**Effort:** medium

- [x] A still finger with Finger erase on is held, and one that rubs isn't (tested)
- [x] The volume-up key is taken only while a Document shows, and never stays held (tested)
- [x] The side button switches between the Eraser and what was picked, in both Panes together (tested)
- [x] Only the Eraser has a ring (tested)

**Owner steps:** only what an emulator can't show.

- With Finger erase on, cut something, hold a finger still, and tap Paste.
- Press the side button, rub something out, press again and write.
- Hold volume up, rub something out, let go and write.
