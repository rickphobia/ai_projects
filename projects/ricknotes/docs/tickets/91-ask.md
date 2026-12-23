# 91: Ask, the student's own handwritten question

**What to build:** An **Ask** button in the row under the writing side, on both sides. The study chat answers what is written there and never marks it.
On a Question it is a Send of kind `ask`, without Confidence. On the Document's page (Learning) it sends the page, with a box round the ink that is new.
The AI panel shows **You asked** with a picture of it, and then the answer.
Contract and rules: `docs/how-it-works.md`, "Ask". Spec: `docs/specs/tutor-and-chapters.md`, stories 42–44.

**An Ask is never an answer.** Next still asks about the writing, the page doesn't give way to the next question, and `after` in a Next names the last Done or Stuck. That holds after a restart too, so the kind is read from the marker and not guessed from its name.

**Choices made here,** not the owner's picks:

- **Which page:** of those on the screen, the one last written on since the last item or Ask. Without new ink it is the page filling most of the screen, or the next one in view that has ink.
- **New ink goes by when it was drawn.** Pasted or moved ink keeps its old time, so the box leaves it out. The picture has it.
- **Ask on a page needs the AI panel on,** as Next does there: only then is there a row under the page.
- **You asked shows only the part asked about,** at the page's full width. A whole page would push the answer out of view. The receiver gets the whole page.
- That picture is kept on this tablet only, for the newest 100 Asks of a Document. On another tablet, or once older, the row says there is none.

**Also fixed here:** the AI panel didn't scroll to a new item that came while the pen was writing. That was so for Lessons too, since ticket 90.

**Blocked by:** 88

**Status:** done

**Touches:** core-scratch, app-viewer

**Effort:** high

- [x] The marker and the request of both kinds carry what the contract names and nothing else (tested)
- [x] An Ask counts as no answer, also after a restart (tested)
- [x] The box: what is new, cut to the page, none without new ink (tested)
- [x] The page's ink is on disk before the marker, and when it can't be saved there is no marker (tested)
- [x] A double tap is one Ask, on both sides (tested)
- [x] On the emulator, in `y1s1/circuit`, with a stand-in receiver: Ask on both sides, the answer in the AI panel, Ask then Next
- [x] On the emulator: a receiver that hangs, one that refuses, and none
- [x] On the emulator: a Notebook with Chapters, a page that isn't A4 and a rotated one, with the box in the right place on the picture
- [x] On the emulator: an update from an older build changes no ink

**Owner steps:** none: covered on the emulator.
