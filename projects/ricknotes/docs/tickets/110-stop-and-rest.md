# 110: Stop and Rest

**What to build:** Two buttons for the study chat. **Stop** ends the session: it marks what is there first and then wraps up. **Rest** is a break of 5, 15 or 25 minutes that rings at its end and waits until the student is back.
The row, every field and the ring: `docs/how-it-works.md`, "Stop and Rest".

**Choices made here,** not the owner's picks:

- **A row under the AI panel.** The toolbar is full, and beside **Next** a wrong tap would stop a session. With the AI panel off there is no row; the end of a break then shows on a card.
- **It is above Android's gesture strip,** as the row with **Next** is since ticket 114. In the strip the test tablet lost up to 4 of 10 taps that came soon after another.
- **"I'm back" on the notification opens the app** and sends the Back from there, to the Document of the Rest.
- **Next and Start in a running break ask,** as they want new work. Done, Stuck and Ask go at once and end it.
- **Stop needs a receiver that says it knows it.** An older one would mark the unfinished writing as a finished answer.
- **A missed end rings late only up to 10 minutes.** After that a ring would only startle.

**Known limits:**

- After a restart the alarm is set again only once the tablet was unlocked, and Android may take half a minute to tell the app.
- If Android stops the app during Undo, nothing was sent, and nothing says so.
- With notifications refused the ring ends when the app is left.
- A countdown with the AI panel off isn't on the screen; only its end is.
- With one Document in both Panes, closing either Tab during Undo sends the Stop at once, though the other Pane still shows Undo.

**Blocked by:** 88, 103, 105

**Status:** done

**Touches:** core-scratch, app-rest, app-viewer, app-start

**Effort:** high

- [x] Every field of a Stop, a Rest and a Back, and `after` (tested)
- [x] Undo in time and too late, a double tap, and leaving the app (tested)
- [x] A Stop with and without unsent writing, and with no Question on the screen (tested)
- [x] A receiver that knows the taps, an older one, none, and one that hasn't answered yet (tested)
- [x] The end of a break over a kill and a restart; Back early, on time and an hour late (tested)
- [x] Each other tap ends the break and its bell; a Stop only when it goes out (tested)
- [x] Leaving the app sends the Stop at once; Start and Next ask in a running break (device test `StopAndRestOnDeviceTest`)
- [x] On the emulator with a stand-in receiver: each tap in a break and after it, with Android's own list of alarms and messages
- [x] On the emulator: the ring with the app killed, the screen off and the tablet put in deep Doze; silence after a minute; after a restart; with notifications refused; none after an early **I'm back**
- [x] On the emulator: landscape, portrait and split; a finger and a pen on the lower half of **I'm back** and **Undo**, ten taps each

**Owner steps:** hear the ring once on the tablet, with the screen off.
