# 03: Needs you, notifications, who works on a card, and calm

**What to build:** The `needs` feed and group in Tasks, its box with 5-second Undo and jump links, UnifiedPush wake-ups with the three notification channels and quick-answer buttons, who works on a Working card, and the structured CPU box with `Calm it down`. See `docs/spec.md`.

**Blocked by:** 02

**Status:** round 6 fixes written in code; locks/checksums, Gradle (`lintAll test assembleDebug`) and emulator run against a made-up desk are done; only the owner's phone check remains

**Touches:** `core` (needs, wake, jump, boxes, notifications, undo, structured load, calls), `app` (TaskList, Accounts, BoxActivity, BoxCard, Links, Send, Refresh, Notifier, NotifyBuilder, DeskPushService, NotifySettings, Settings, Door, manifest)

**Effort:** medium

- [ ] `needs` loads with every tasks load, on a wake, and when its box opens; 404 hides the group without turning Tasks orange
- [x] Needs you box handles single pick, multi-question, `many`, typed text (1..2,000 chars, <= 6,000 JSON chars, <= 8,000 UTF-8 call bytes), `can: open`, errors on top, gone vs never-loaded text, and kept drafts (core tests written)
- [x] 5-second Undo shows the owner's answer (truncated at 40 chars with `…`) before sending `answer`; app stopped during Undo sends nothing (core tests written)
- [x] Jump addresses validate Claude session ids and fall back cleanly for Codex and Gemini (core tests written)
- [x] Notification diff covers first load, new, failed/unsure (even without `ring`, re-notifying after retry, `Open` only for `unsure`), answered elsewhere, asleep then up, restart, restored notification on failure, and button choice for 1..4 options (core tests written)
- [x] Wake endpoint state keeps unsent addresses (and `""` when switching off) across unreachable/404 responses, tracks registration failures, exposes all six Settings status labels, and blocks `Send me a test` until ready (core tests written)
- [x] UnifiedPush dependency locks and SHA-256 checksums regenerated and verified on a build machine
- [x] `./gradlew lintAll test assembleDebug` passes
- [ ] On the owner's phone: switch notifications on, send a test, answer from a notification and from the box, undo once, jump to each AI, and tap `Calm it down`

**Owner steps:** build and install, allow notifications, pick ntfy, send a test, and exercise each Needs you and CPU flow once
