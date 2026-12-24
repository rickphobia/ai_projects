# 95: A stroke written right after a menu closes is kept

**What to build:** After a Confidence was chosen, the menu took every touch on the screen until it had faded out, so a
stroke begun meanwhile was lost. The menus over a page now go away at once, without a fade (`toolbar/MenuOverPage`):
Done, Next, the page menu and Send to.

The menu used to swallow the second tap of a double tap as well. Now a tap that begins within 0.3 s of a menu closing
does nothing; a touch that moves is a stroke, kept from its first point (`ink/SecondTap`).

**Not covered:** a pen that comes down before the menu's window is gone, a few frames after the tap.

**Blocked by:** 88, 93, 100

**Status:** done

**Touches:** app-ink, app-viewer, app-sendto, app-toolbar

**Effort:** medium

- [x] On the emulator with animations on, 20 of 20 strokes begun once Done's menu is gone are kept. From the tap to the menu's window gone: 447 ms (median) and 975 ms (longest), 0 and 1 frames; before 1167 and 1736 ms, 3 and 4 frames
- [x] The same for the other menus over a page: 5 of 5 each for Next, the page menu and Send to, gone within 1 frame (up to 8 before)
- [x] A stroke after a Confidence is not in what was sent, and counts as unsent writing (device test)
- [x] A double tap on a choice sends once and leaves no dot; a tap beside the menu only closes it (device test)
- [x] The device test fails on the code before because the menu's window is still there
- [x] The device tests of tickets 69, 77, 79, 83, 85 and 100 pass

A stroke begun before the window is gone can still be lost: asked for 0.1 s after the tap on the emulator, 5 of 10 were
kept.

**Owner steps:** on the tablet: Done, a Confidence, write at once, 10 times. The emulator can't show it: it takes 0.2 to
0.5 s to draw a frame, and a real pen and screen are far quicker.
