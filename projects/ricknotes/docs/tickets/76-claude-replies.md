# 76: The study chat's replies show in the scratch pad

**What to build:** the owner sends a Question with Done or Stuck, and the answer comes back to the tablet instead of only to Telegram.
The study chat writes `<name>.pdf.scratch/replies/<question-id>-<n>.png`, a `.md` with the same name holding the text, or both, and the folder sync brings them down.
The app shows them read-only below the Question they answer, newest last. A Reply whose Question is gone shows in a **Loose replies** row.
One that arrives while the panel is open appears by itself. A half-synced, broken or huge picture shows its text or a short message.
The app never writes, renames or deletes anything in `replies/`. The study chat's half is built elsewhere.
The contract, and what renaming, moving, exporting and the rest do with the folder: `docs/how-it-works.md`, "Replies from the study chat". Spec: `docs/specs/tutor-and-chapters.md`, stories 27–29.

**Blocked by:** 71 (the same scratch files)

**Status:** ready

**Touches:** core-scratch, app-viewer

**Effort:** medium

- [ ] A Reply sits under its Question, newest last, with a `.png`, a `.md` or both; a loose one is told apart; names that don't fit are passed over (tested)
- [ ] Writing, sending, renaming and moving leave every byte in `replies/` as it was (tested)
- [ ] Half a picture is a message until the rest arrives; a broken or huge one shows its text, or a message (tested)
- [ ] On the emulator, in `y1s1/circuit`: replies pushed with the panel closed and open, several under one Question, a long one scrolled
- [ ] On the emulator: a split, a turned screen, and pen writing on the Question beside a Reply, also while one arrives
- [ ] On the emulator: with the Question deleted, its Reply is under Loose replies
- [ ] On the emulator: after an update from the build before, the Questions are unchanged and the Replies show; the build before ignores the folder

**Owner steps:** none: covered on the emulator.
