# 03: Saved on the phone

**What to build:** The night is saved in the phone's browser after every action, so a reload, a locked screen or a closed tab comes back to the same board. If the saved night can't be read, the host gets a plain message and a button to start a new night.

**Blocked by:** 02

**Status:** ready

**Touches:** storage, app-shell

**Effort:** low

- [ ] Storage adapter saves and loads the night in `localStorage` under one versioned key; the night module never touches storage
- [ ] Loading checks the version and shape; damaged data and an unknown version give typed errors, which the app shows as a plain message with "Start a new night" (never a blank screen, never dropped silently)
- [ ] A failed save is logged as a warning with what was being saved, and the host sees a short notice
- [ ] Tests: round trip of a night mid-way through; damaged JSON; unknown version
