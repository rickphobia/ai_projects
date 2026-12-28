# 03: Needs you, notifications, who works on a card, and calm

**What to build:** The `needs` feed and group in Tasks, its box with 5-second Undo and jump links, UnifiedPush wake-ups with the three notification channels and quick-answer buttons, who works on a Working card, and the structured CPU box with `Calm it down`. See `docs/spec.md`.

**Blocked by:** 02

**Status:** built in code; Gradle, locks/checksums for UnifiedPush, emulator and phone checks still to run

**Touches:** `core` (needs, jump, boxes, notifications, undo, structured load, calls), `app` (TaskList, Accounts, BoxActivity, BoxCard, Send, Refresh, Notifier, DeskPushService, Settings, manifest)

**Effort:** medium

- [ ] `needs` loads with every tasks load, on a wake, and when its box opens; 404 hides the group without turning Tasks orange
- [x] Needs you box handles single pick, multi-question, `many`, typed text (1..2,000 chars), `can: open`, errors on top, and kept drafts (core tests written)
- [x] 5-second Undo before sending `answer`; app stopped during Undo sends nothing (core tests written)
- [x] Jump addresses validate Claude session ids and fall back cleanly for Codex and Gemini (core tests written)
- [x] Notification diff covers first load, new, answered elsewhere, asleep then up, restart, and button choice for 1..4 options (core tests written)
- [ ] UnifiedPush dependency locks and SHA-256 checksums regenerated and verified on a build machine
- [ ] `./gradlew lintAll test assembleDebug` passes
- [ ] On the owner's phone: switch notifications on, send a test, answer from a notification and from the box, undo once, jump to each AI, and tap `Calm it down`

**Owner steps:** regenerate locks/checksums, build and install, allow notifications, pick ntfy, send a test, and exercise each Needs you and CPU flow once
