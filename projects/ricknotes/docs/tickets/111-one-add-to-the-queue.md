# 111: A second tap on Add to queue doesn't add the entry twice

**What to build:** On a slow connection nothing told the student that **Add to queue** had been tapped, and a second tap put the same entry in the queue again. The window now says "Adding to your queue…", and the same entry is not sent again while it is on its way.

**Blocked by:** 105

**Status:** done

**Touches:** app-start (`StartWindow.kt`, `SteadyList.kt`, `StartLists.kt`, `StartFlow.kt`)

**Effort:** low

Found by the outside check of ticket 105, with the first two of these smaller things in the same window, fixed here too:

- A window that closed under a finger could hold back a new list at its next opening, as it never heard that the finger lifted.
- Suggestions that came while a long queue was showing stayed out of sight above it.
- The window left the screen for a moment after every tap that adds, so a second tap could land on the screen below.

- [x] Adding the same twice while the first is on its way is one entry; another one, or the same again later, still goes (tested)
- [x] A window that closed under a finger shows a new list at its next opening (tested)
- [x] On the emulator with a stand-in receiver that answers after some seconds: three quick taps on Add to queue make one entry, and "Adding…" shows until the answer
- [x] On the emulator: suggestions that come with a queue of 50 on the screen are in sight
- [x] On the emulator: the window stays while an entry is added, and the questions (which folder, which course, start again) come over it

**Owner steps:** none: covered on the emulator.
