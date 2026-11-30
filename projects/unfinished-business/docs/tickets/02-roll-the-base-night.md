# 02: Roll the base night

**What to build:** Opening the page starts a base night: a big clock card and 16 die cards named Die 1 to Die 16. One big button rolls each round in turn, from "Roll 12:00am" to 5:50am, with the clock reading e.g. "1:30am · round 10 of 36". After the last round the button reads "End night", which shows a plain "Night over" placeholder (the summary comes in 08).

**Blocked by:** 01

**Status:** ready

**Touches:** night, board-screen

**Effort:** medium

- [ ] Night module (no DOM): start night (settings, names, seed passed in) and roll actions, returning a new night or a typed rule error; queries for the clock, rounds total and the board
- [ ] Round times follow the spec: `start + k × round length` while before the end; tested for the base night (36 rounds, 12:00am to 5:50am), a round length that doesn't divide evenly (7 minutes → last round 5:57am), and 12-hour formatting at 12:00am, 11:59am and an end of 12:00pm
- [ ] Seeded rolls: result depends only on (seed, round number, die position); same seed gives the same results; every result is 1 to 6; over many seeds each face appears about a sixth of the time
- [ ] Rolling after the last round is a rule error; the seed comes from the browser's crypto random source at the entrypoint
- [ ] Board: dice grid 4 across on a phone, one full-width roll button whose label names the next round's time
