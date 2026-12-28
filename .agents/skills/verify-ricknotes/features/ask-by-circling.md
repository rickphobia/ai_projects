# Ask by circling

Source: ticket `125-ask-by-circling.md`; `projects/ricknotes/docs/how-it-works.md` (Ask).

## What it does

`Ask` turns circling on as a switch under the page (when the AI panel is on) and under a Question, letting the pen draw a dashed loop on a page, a Question or an AI panel item without writing ink. On lift, the target, box and timestamp freeze for 3 s with `Undo`, then the Ask goes out to the receiver with `"circled": true` and its marker is written in `sent/`.

## Drive

All steps below were tried on the emulator on 28 Dec 2026.

1. Open a PDF as in `open-a-pdf.md` and start a stand-in receiver for `POST /send` and `GET /new` over HTTPS on this computer (the contract is in `how-it-works.md`).
   - Put its address in Settings under Instant Send, run `adb reverse` for its port, and trust its certificate on the test tablet.
   - Have `GET /new` hand out a Lesson with a picture, a Lesson of words only, a Lesson with `html`, and a Reply, with `"circle"` in `can`.
2. **Page:** turn `AI` on, stay on `Learning`, and tap `Ask`. The line slot shows `Circle what you don’t get`.
   - Drag with a finger: the page scrolls and `Ask` stays on. Tap with a finger: `Ask` turns off.
   - Tap `Ask` again, draw a loop with `input stylus motionevent`, then write a line at once: after 3 s one request arrives with `"circled": true`, and its picture lacks that line. `You asked` shows the circled part only.
3. **Undo and settle:** draw a loop and tap `Undo` within 3 s: no request arrives and no marker is written in `sent/`. Draw a loop and tap `Next` within 3 s: the Ask arrives first, then the Next. Draw a loop and press the Home key or Back within 3 s: the Ask goes at once (logcat: `Ask circle goes out`) and a closed Document still draws and sends its picture by opening the PDF itself.
4. **Question:** repeat steps 2 and 3 under `Doing questions`, also using `Done` in place of `Next`.
5. **AI panel:** circle each item. For the picture Lesson and the Reply, the sent picture is the file's own bytes. For the words-only Lesson and the moving drawing, it is what shows on the screen, without the loop. While `Ask` is on, a finger still moves the moving drawing and the pen never reaches it. Scroll the list within the 3 s: the loop stays with its item.
6. **Receiver capabilities:** serve `can` without `circle`, then omit `can` completely: circling an item sends nothing and a message says so, while a page circle still goes. Clear the receiver address in Settings: circling an item sends nothing.
7. **AI panel closed:** close the AI panel while `Ask` is on: it turns off and the pen writes. With the panel closed and
   the scratch pad beside the page, circle the page: the AI panel opens when the Ask goes once the pen has been away
   (if you keep writing on the Question, it stays expanded until you pause, and tapping AI or Scratch pad, or switching
   Tabs, drops the wait). Circle a page with the AI panel open and close AI within the 3 s: it stays closed.

Watch for two traps:

- The row under the page ignores a finger for 0.5 s after the pen lifts (palm rejection), so wait 0.7 s before tapping `Undo`.
- A UI dump takes 1 to 2 s, so read the `Undo` button's bounds before the 3 s start.

**Only on the tablet:** how a real pen feels drawing the loop.

## Evidence

The receiver's recorded `POST /send` bodies and decoded pictures, the markers in `sent/`, screenshots of the loop, `Circle what you don’t get`, `You asked` and the AI panel messages, and the `Ask circle goes out` line in logcat.

## Cleanup

Stop the stand-in receiver and remove the `adb reverse` rule. Clear the Instant Send address if needed. Remove the test folder and shut down as in `open-a-pdf.md`.
