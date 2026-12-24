# 103: A line says what became of a Done, Stuck, Next or Ask until its answer comes

**What to build:** After **Done**, **Stuck**, **Next** or **Ask**, one line by the buttons says what became of it, until the answer is there. The notes about these taps went after 3.5 seconds and an answer takes about a minute, so nobody could tell waiting from lost.
The words, the order they win in, and what ends a line: `docs/how-it-works.md`, "The waiting line".

**Choices made here,** not the owner's picks:

- **The room for it is always there,** between the buttons, or in a slot above them where the panel is too narrow. So nothing moves when a line comes or goes.
- **It has a small file of its own.** The Send markers don't tell whether the receiver got one or that the line was tapped away, a failed one leaves no marker, and those of another tablet come with the sync.
- **No clocks are compared.** An answer is one newer than the newest there at the tap. The tablet's and the computer's clocks can differ.
- **The sign is three dots that step,** not a spinner. A spinner draws the window anew all the time, also while the pen writes.
- **The notes about Done, Stuck, Next and Ask are gone.** Start keeps its own.

**Known limits:**

- Without `sends` from the receiver, one Reply ends everything waiting on that Question.
- After the receiver was out of reach the app asks less often, up to once a minute, so the line can be that late to notice it is back.

**Blocked by:** 91

**Status:** done

**Touches:** core-scratch, app-viewer

**Effort:** high

- [x] Each line and each way it ends (tested)
- [x] An answer without `sends`, with an unknown state or with an entry that can't be read (tested)
- [x] Several waiting: Ask then Next, Done and Ask on one Question, two Asks with one answer, a tap in each Pane (tested)
- [x] A file that can't be read counts as empty (tested)
- [x] Neither the page nor a button moves when a line comes or goes with the pen on the page (device test)
- [x] On the emulator with a stand-in receiver: sending, received, working, gone when the reply comes; back on its Tab; no chat; refused; computer off for a minute; app killed; an older receiver; no address
- [x] On the emulator: landscape, portrait and a split

**Owner steps:** none: covered on the emulator. The computer's half has to be live before the line can say that a chat is working.
