# 120: Hold to paste with Finger erase on, hold volume up to erase, no dot under the pen

**What to build:** three things the owner found on the tablet on 26 Dec 2026.

- **Hold to paste with Finger erase on.** A still finger offers Paste when something was copied or cut. What that finger
  had begun to erase comes back. With nothing to paste it goes on erasing.
- **Hold volume up to erase.** While a Document shows, the pen erases for as long as the key is held, in both Panes, and
  the toolbar shows the Eraser as picked. It stands in for the pen's side button, whose hold the
  tablet keeps from apps ([Pen buttons](../how-it-works.md#pen-buttons)).
- **No dot under the pen.** It trailed the pen. The Eraser keeps its ring, and the setting is now **Ring round the Eraser**.

**Choices made here:**

- **A stroke or an erase already begun ends as what it began as,** whenever the key goes down or up.
- **The key is let go when the window loses its focus** (a menu, a dialog, another app), as the app may not hear it then.
- **The setting keeps its stored key,** so a ring turned off before stays off.

**Blocked by:** 75, 89

**Status:** done

**Touches:** core-touch, core-settings, app-ink, app-viewer, app-toolbar, app-settings, `MainActivity.kt`

**Effort:** medium

- [x] A still finger with Finger erase on is held, and one that rubs isn't (tested)
- [x] The volume-up key is taken only while a Document shows, and never stays held (tested)
- [x] Only the Eraser has a ring (tested)

**Owner steps:** only what an emulator can't show.

- With Finger erase on, cut something, hold a finger still, and tap Paste.
- Hold volume up, rub something out, let go and write.
