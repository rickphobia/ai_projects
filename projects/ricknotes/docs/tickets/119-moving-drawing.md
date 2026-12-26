# 119: A machine drawing in the AI panel that moves under the finger

**What to build:** a Lesson can bring a web page with a machine drawn on it. The AI panel shows it live: the student moves the machine with a finger on the left and writes with the pen on the right.

- **Both ways to the tablet:** `html` on a `lesson` from `GET /new`, and `lessons/<id>.html` from the sync. [How it works](../how-it-works.md#a-moving-drawing) has the rules.
- **Safe:** the page is shut in, with no network, files, storage or way into the app (decision [0015](../decisions/0015-drawings-are-cut-off-with-a-dead-proxy.md)).
- **The still picture** shows whenever the page can't.

**Not here:** making drawings (the study chat's side), and drawings in Replies and asked questions.

**Blocked by:** none

**Status:** in progress

**Touches:** `core`'s `scratch/`, `viewer/Drawing*`, `viewer/AiPanel`, `viewer/ReplyItem`, `viewer/StudyRow`

- [ ] A Lesson with `html` shows as a live page, from the receiver and from the synced file
- [ ] It works in flight mode after the app was closed and opened
- [ ] A finger on the machine moves it and the panel stays; a drag beside it scrolls the panel
- [ ] Without `html`, or when the page is cut short, too big, crashes or hangs, the still shows
- [ ] The pen writes on the right while a finger holds the machine, whichever lands first
- [ ] The page reaches no network, file or storage
- [ ] All of it with the first real drawing, the tensile test machine
