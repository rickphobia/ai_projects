# Send to with Presets and Both Panes

Source: tickets `38-send-to-with-presets.md`, `46-send-both-panes.md`, and `51-presets-send-with-ink.md`; `projects/ricknotes/docs/how-it-works.md` (Send to).

## What it does

The `Send to` toolbar menu loads `_ricknotes/presets.json` (creating Default Presets if missing), lets you pick `This Document` or `Both Panes` when two different PDFs are open, copies the chosen Preset's prompt to the clipboard, exports ink first when the Preset is marked `with ink`, and launches Gemini or Claude in split screen (or falls back to Android's share sheet).

## Drive

Needs the tablet: not checkable on the emulator. End-to-end delivery with `FLAG_ACTIVITY_LAUNCH_ADJACENT`, attachment handling, and clipboard paste require the Gemini (`com.google.android.apps.bard`) or Claude (`com.anthropic.claude`) app installed on the tablet.

## Evidence

On the tablet with Gemini or Claude installed, send one Document and Both Panes using both a `no ink` and a `with ink` Preset; confirm the AI app opens beside RickNotes with the PDF(s) attached and the Preset prompt on the clipboard.

## Cleanup

No emulator resources are used. On the tablet, close the throwaway AI chat and clear any test edits to `_ricknotes/presets.json`.
