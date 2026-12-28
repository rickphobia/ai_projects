# 01: The app pairs, and both widgets show real data

**What to build:** The project skeleton, the door client with the phone's key, the pairing screen, and the Tasks and Desk widgets with their data, refresh, tabs and age. See `docs/spec.md`.

**Blocked by:** none

**Status:** ready

**Touches:** everything in `projects/desk-widget`, `.github/workflows/ci.yml`, the root README's index

**Effort:** medium

- [ ] `./gradlew lintAll test assembleDebug` passes, and the CI job `desk-widget` runs it
- [ ] The signed bytes match the door's test vector (tested)
- [ ] The app pairs with a real door on the emulator, and the door accepts its requests
- [ ] Both widgets match the approved look at 3 sizes, font 1.0 and 1.3
- [ ] No connection keeps the last data and says so; a refused phone says to pair again
- [ ] The age counts up between loads

**Owner steps:** install, switch the door on, pair and place both widgets: this shows early that they fit his phone, with his private network off
