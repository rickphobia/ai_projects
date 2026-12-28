# 127: A Lesson's heading shows its topic

**What to build:** The owner, 28 Dec 2026: "make it like 7.1 topic 1 of 6 but not in the lesson picture content, i wanna it beside the lesson heading". When the study chat sends a topic, the heading above a Lesson reads `Lesson · 7.1 · topic 1 of 6`; without one or with a broken one it reads `Lesson` as before.

**How:** [how it works](../how-it-works.md#the-ai-panel).

**Known limit:** headings stay `Lesson` until the computer's half (card C730) is live.

**Blocked by:** 90

**Status:** in progress

**Touches:** core-scratch, app-viewer

**Effort:** small

- [ ] A Lesson with a topic from the receiver keeps it as `<id>.json` and shows `Lesson · 7.1 · topic 1 of 6`, also after a restart
- [ ] A Lesson with a topic by the folder sync shows the same heading; a topic alone waits for its words or picture
- [ ] A broken, too big, half-written or non-UTF-8 topic gives `Lesson` with no "passed over" log and no exception
- [ ] Only a Lesson takes a topic; a topic arriving late or changing updates the heading without making it unread or turning the side
- [ ] The app's own copy serves until the synced `.json` is readable, whatever its spacing, then goes
- [ ] On the emulator: three synced lessons (topic, none, broken) show `Lesson · 7.1 · topic 1 of 6` once and `Lesson` twice

**Owner steps:** none, covered on the emulator.
