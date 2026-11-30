import { describe, expect, it } from "vitest";
import type { NightSettings } from "../../src/config";
import {
  act,
  defaultDieNames,
  type Night,
  type NightAction,
  type NightResult,
  startNight,
} from "../../src/night/night";
import { roundLog, summary } from "../../src/night/night-record";
import { board } from "../../src/night/queries";
import { actWithUndo, undo, withNoUndo } from "../../src/night/undo";

const SETTINGS: NightSettings = {
  dice: 3,
  secretChangesPerRound: 1,
  minutesPerRound: 30,
  endMinute: 90,
};

function nightOf(result: NightResult): Night {
  if (!result.ok) throw new Error(`expected a night, got ${result.error.code}`);
  return result.night;
}

function play(...actions: NightAction[]): Night {
  return actions.reduce(
    (night, action) => nightOf(act(night, action)),
    nightOf(
      startNight({
        settings: SETTINGS,
        startMinute: 0,
        dieNames: defaultDieNames(SETTINGS.dice),
        seed: 7,
      }),
    ),
  );
}

const ROLL: NightAction = { kind: "roll" };

/** A face that isn't the die's rolled one, so the change is visible in the results. */
function otherFace(night: Night, position: number): 1 | 6 {
  return board(night)[position]?.result === 6 ? 1 : 6;
}

/** Round 1: die 1 changed and accused, die 2 accused. Die 3 eliminated after round 1, back on in round 2. */
function playedNight(): Night {
  const rolled = play(ROLL);
  const face = otherFace(rolled, 0);
  return [
    { kind: "set-change", round: 1, position: 0, face },
    { kind: "accuse", round: 1, position: 0 },
    { kind: "accuse", round: 1, position: 1 },
    { kind: "eliminate", position: 2 },
    ROLL,
    { kind: "restore", position: 2 },
    { kind: "accuse", round: 2, position: 1 },
  ].reduce<Night>(
    (night, action) => nightOf(act(night, action as NightAction)),
    rolled,
  );
}

describe("round log", () => {
  it("is empty before the first roll", () => {
    expect(roundLog(play())).toEqual([]);
  });

  it("lists rolled rounds newest first, as the table saw them, with no secrets", () => {
    const night = playedNight();
    const firstRound = night.rounds[0];
    if (firstRound === undefined) throw new Error("no round 1");
    const change = firstRound.changes[0];
    if (change === undefined) throw new Error("no change");

    const log = roundLog(night);

    expect(log.map((entry) => entry.time)).toEqual(["12:30am", "12:00am"]);
    const [round2, round1] = log;
    expect(round1?.dice[0]).toEqual({
      name: "Die 1",
      result: change.face,
      out: false,
    });
    // Eliminated after round 1's roll: it keeps that result, and is out of the round after.
    expect(round1?.dice[2]).toEqual({
      name: "Die 3",
      result: firstRound.results[2],
      out: true,
    });
    expect(round2?.dice[2]).toEqual({ name: "Die 3", result: null, out: true });
    expect(JSON.stringify(log)).not.toMatch(/chang|accus|rolled/i);
  });
});

describe("summary", () => {
  it("shows each round oldest first with rolled and shown numbers, changes marked", () => {
    const night = playedNight();
    const rolled = night.rounds[0]?.results[0];
    const shown = night.rounds[0]?.changes[0]?.face;

    const { rounds } = summary(night);

    expect(rounds.map((round) => round.time)).toEqual(["12:00am", "12:30am"]);
    expect(rounds[0]?.dice[0]).toEqual({
      name: "Die 1",
      rolled,
      shown,
      changed: true,
    });
    expect(rounds[0]?.dice[1]?.changed).toBe(false);
    expect(rounds[0]?.dice[1]?.shown).toBe(rounds[0]?.dice[1]?.rolled);
    expect(rounds[1]?.dice[2]).toEqual({
      name: "Die 3",
      rolled: null,
      shown: null,
      changed: false,
    });
  });

  it("lists every accusation with its round, die and answer", () => {
    expect(summary(playedNight()).accusations).toEqual([
      { round: 1, time: "12:00am", name: "Die 1", changed: true },
      { round: 1, time: "12:00am", name: "Die 2", changed: false },
      { round: 2, time: "12:30am", name: "Die 2", changed: false },
    ]);
  });

  it("lists eliminations and restores by round, before the first roll included", () => {
    const night = nightOf(
      act(
        nightOf(act(playedNight(), { kind: "eliminate", position: 1 })),
        ROLL,
      ),
    );
    const early = nightOf(act(play(), { kind: "eliminate", position: 0 }));

    expect(summary(night).switches).toEqual([
      { round: 1, time: "12:00am", name: "Die 3", on: false },
      { round: 2, time: "12:30am", name: "Die 3", on: true },
      { round: 2, time: "12:30am", name: "Die 2", on: false },
    ]);
    expect(summary(early).switches).toEqual([
      { round: 0, time: "before the first roll", name: "Die 1", on: false },
    ]);
  });

  it("totals changes, accusations and accusations that caught a change", () => {
    expect(summary(playedNight()).totals).toEqual({
      changes: 1,
      accusations: 3,
      caught: 1,
    });
  });

  it("uses the dice's current names", () => {
    const night = nightOf(
      act(playedNight(), { kind: "rename", position: 0, name: "Ana" }),
    );
    expect(summary(night).rounds[0]?.dice[0]?.name).toBe("Ana");
    expect(summary(night).accusations[0]?.name).toBe("Ana");
  });
});

describe("ending the night", () => {
  it("is refused before the first roll", () => {
    const result = act(play(), { kind: "end-night" });
    expect(result.ok ? null : result.error.code).toBe("nothing-rolled");
  });

  it("ends early after a roll, and then refuses every other action", () => {
    const ended = nightOf(act(play(ROLL), { kind: "end-night" }));

    expect(ended.ended).toBe(true);
    for (const action of [
      ROLL,
      { kind: "end-night" },
      { kind: "accuse", round: 1, position: 0 },
      { kind: "eliminate", position: 0 },
    ] as const) {
      const result = act(ended, action);
      expect(result.ok ? null : result.error.code).toBe("night-ended");
    }
  });

  it("ends after the last round", () => {
    const ended = nightOf(act(play(ROLL, ROLL, ROLL), { kind: "end-night" }));
    expect(summary(ended).rounds).toHaveLength(3);
  });

  it("comes back with Undo, where it was", () => {
    const before = withNoUndo(play(ROLL));
    const result = actWithUndo(before, { kind: "end-night" });
    if (!result.ok) throw new Error(result.error.code);

    const back = undo(result.state);

    expect(back?.night).toEqual(before.night);
    expect(back?.night.ended).toBe(false);
  });
});
