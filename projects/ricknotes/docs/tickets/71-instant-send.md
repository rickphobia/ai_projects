# 71: A Send goes straight to the owner's computer

**What to build:** Done or Stuck reaches the study chat at once, without waiting for the folder sync.
After the Question is saved and its Send marker written, as today, the app also posts the Question's page as a PNG, with the marker's fields, to a receiver's address from Settings.
The address is empty by default, which means off: no request at all.
If the receiver can't be reached, refuses, or takes longer than 5 seconds, the marker alone stands and the note says the Send went by sync.
Spec: `docs/specs/tutor-and-chapters.md`, stories 24–26. What is sent: `docs/how-it-works.md`, "Instant Send". Why `https` only: decision `0012`.

**Blocked by:** 55, 61, 63 and 66 (the same scratch files)

**Status:** ready

**Touches:** core-scratch, core-settings, app-viewer, app-settings, app-adapters

**Effort:** medium

- [ ] The marker is written before the request starts, and one Send makes one request with every field of the contract (tested)
- [ ] Skip and Stuck carry no Confidence (tested)
- [ ] An unreachable receiver, a 500 and a timeout each leave exactly the marker and the "by sync" note, with no second request (tested)
- [ ] No address means no request, and the note as before (tested)
- [ ] A request over 10 MB isn't sent, and the note says the page is too big (tested)
- [ ] An address that can't be used is refused as it is typed, with the reason. No log line or error shows the address (tested)
- [ ] On the emulator, in `y1s1/circuit`, with a stand-in receiver: a Done and a Stuck arrive once each, and the picture matches the page
- [ ] On the emulator: with the receiver stopped, and with one that never answers, the marker is written, the note says sync, and writing goes on meanwhile
- [ ] On the emulator: with the app killed right after Done, the marker is there
- [ ] On the emulator: after an update from the build before, the setting is empty and a Send works as before

**Owner steps:** none: covered on the emulator.
