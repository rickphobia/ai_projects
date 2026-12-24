# 105: Start lets the student choose what to start

**What to build:** **Start** offers more than the course's files: **Carry on** with the course on it, what the computer suggests, the student's own queue, a box for his own words, and the file list. Anything can go in the queue instead, also from the long-press menu on the home screen.
The window, the list's fields and every answer to them: `docs/how-it-works.md`, "Start".

**Choices made here,** not the owner's picks:

- **The list is on the computer only.** The app keeps the last one to show at once, and asks again at each opening.
- **Undo is a wait, not an `add`.** The computer hears of a removal only when Undo is over. An `add` would need the entry's words, which the list doesn't give.
- **No entry moves under a finger.** A new list waits until the window hasn't been touched for a moment, and so does putting his latest course first, which is known only once the Study folder is listed.
- **A Start has a waiting line now,** as Done, Stuck, Next and Ask have.
- **A Course folder itself has no Add to queue.** Starting it is **Carry on**.

**Known limits:**

- Two tablets each see the other's change to the queue at their next opening.
- If Android stops the app in the 6 seconds of Undo before it can send, the entry is still in the queue.

**Blocked by:** 92, 103

**Status:** done

**Touches:** core-scratch, app-start, app-viewer

**Effort:** high

- [x] Every field of the list, a missing or unreadable one, an older receiver, a wrong login and no answer (tested)
- [x] A Start with an entry, with words and with a course named by hand (tested)
- [x] A lost answer: the same `timestamp` and the same `id` the next time, and the words still in the box (tested)
- [x] Undo sends nothing, and an entry that couldn't be taken off comes back (tested)
- [x] A full queue says so before anything is asked, and what was just taken off makes room (tested)
- [x] The order never changes under a finger either, nor when the window opens again (tested; found by the outside check)
- [x] On the emulator, from the home screen with 20,000 files to list: a finger held on the first entry keeps it there while his latest course becomes known, and the order changes once the finger is up. Before, the entry moved away under the finger
- [x] A `waiting.json` from before this ticket still loads (tested)
- [x] On the emulator with a stand-in receiver: start from a suggestion, the queue, typed words and a file; add from the box, the file list and home; take off and undo; another course; an unknown folder and an unknown course; empty, 50 entries, long titles; app killed with half-typed words
- [x] On the emulator: away, wrong login, broken, older and then newer receiver; sent, working and no chat in the waiting line; a pen's double tap
- [x] On the emulator: landscape, portrait, with the keyboard, and a real split

**Owner steps:** none: covered on the emulator. The computer's half has to be live before there is a list.
