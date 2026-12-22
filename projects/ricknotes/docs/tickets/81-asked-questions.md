# 81: The study chat's questions arrive in the scratch pad

**What to build:** The study chat asks a question, and it is there in the scratch pad to write under, with no copying from the phone.
The question shows at the top of a new page, read-only, with blank space below. The page gets its Question number from its first stroke, like any other.
Done and Stuck send the page with the question on it, and say which asked question it answers (`askedId`).
Questions and Replies come with the folder sync, and sooner from the receiver while the panel is open and its address is set.
A new question opens by itself when the page showing is blank or sent. Otherwise a **New question** badge shows, so a page never jumps away while it is written on.
The study chat's half is built elsewhere. The contract: `docs/how-it-works.md`, "Questions from the study chat". Spec: `docs/specs/tutor-and-chapters.md`, stories 30–33.

**Blocked by:** 76 (Replies), 83 (the Question's page), 84 (the scratch pad's saving) and 86 (the panel)

**Status:** ready

**Touches:** core-scratch, core-settings, app-viewer, app-adapters, app-main

**Effort:** high

- [ ] An asked question becomes one page, by the sync, by the receiver or by both, oldest first (tested)
- [ ] The question a page answers survives a restart, and a kill between the two writes loses neither ink nor question (tested)
- [ ] `askedId` is in the Send marker and the instant Send of such a page only. Markers with and without it are read (tested)
- [ ] No address means no request. A second request sends the cursor and gets only newer items (tested)
- [ ] The cursor moves on only once the items are stored (tested)
- [ ] A path with spaces, brackets and an en dash is encoded right (tested)
- [ ] A receiver that doesn't answer changes nothing and is asked less and less, up to once a minute (tested)
- [ ] The files in `asked/` never change, and an older app reads a Question that answers one (tested)
- [ ] On the emulator, in `y1s1/circuit`, with a stand-in receiver: a question arrives on a sent page, on a blank page and in the middle of writing
- [ ] On the emulator: write, Done, and the picture shows question and answer; Stuck; two questions waiting
- [ ] On the emulator: the receiver stopped, then the file pushed as if synced
- [ ] On the emulator: a split, a turned screen, and the app killed after the first stroke and reopened
- [ ] On the emulator: an update from an older build changes no Question

**Owner steps:** none: covered on the emulator.
