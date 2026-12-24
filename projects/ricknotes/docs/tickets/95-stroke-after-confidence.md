# 95: A stroke written right after a menu closes is kept

**What to build:** After a Confidence was chosen, the menu took every touch on the screen until it had faded out, so a
stroke begun meanwhile was lost. The menus over a page now go away at once, without a fade (`toolbar/MenuOverPage`):
Done, Next, the page menu and Send to.

The menu used to swallow the second tap of a double tap as well. Now a tap that begins within 0.3 s of a menu closing
does nothing; a touch that moves is a stroke, kept from its first point (`ink/SecondTap`).

**Not covered:** a pen that comes down before the menu's window is gone, a few frames after the tap.

**Blocked by:** 88, 93, 100

**Status:** ready

**Touches:** app-ink, app-viewer, app-sendto, app-toolbar

**Effort:** medium

- [ ] On the emulator with animations on, 20 of 20 strokes begun once Done's menu is gone are kept, and the menu goes in a few frames instead of the whole fade
- [ ] The same for the other menus over a page
- [ ] A stroke after a Confidence is not in what was sent, and counts as unsent writing (device test)
- [ ] A double tap on a choice sends once and leaves no dot; a tap beside the menu only closes it (device test)
- [ ] The device test fails on the code before because the menu's window is still there
- [ ] The device tests of tickets 69, 77, 79, 83, 85 and 100 pass

**Owner steps:** on the tablet: Done, a Confidence, write at once, 10 times. The emulator can't show it: it takes 0.2 to
0.5 s to draw a frame, and a real pen and screen are far quicker.
