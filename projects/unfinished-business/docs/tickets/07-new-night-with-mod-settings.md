# 07: New night with mod settings

**What to build:** A new-night screen where the host starts the base night in one tap, or changes the mod settings (dice, secret changes per round, minutes per round, end time) and names the dice before starting. Settings are locked once the night starts. Starting a new night while one is saved asks first.

**Blocked by:** 03

**Status:** ready

**Touches:** night-settings, setup-screen, app-shell

**Effort:** low

- [ ] Settings validation in its own module: dice 2 to 40; changes 0 to the number of dice; minutes 1 to 60, whole; end time after 12:00am up to 12:00pm, whole minutes; start fixed at 12:00am
- [ ] A value out of range blocks Start and names the setting and what it allows; tested at every range edge
- [ ] Die name fields on the new-night screen follow the rename rules (1 to 24 characters, empty means "Die N")
- [ ] A New night item in the board's menu opens this screen; with a saved night it asks "Replace the current night?" first
- [ ] With no saved night, the app opens on this screen, with the base settings filled in
