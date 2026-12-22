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
import { board, changeSheet } from "../../src/night/queries";

const SETTINGS: NightSettings = {
  dice: 4,
  secretChangesPerRound: 2,
  minutesPerRound: 10,
  endMinute: 360,
};

function nightOf(result: NightResult): Night {
  if (!result.ok) {
    throw new Error(`expected a night, got ${result.error.code}`);
  }
  return result.night;
}

function errorOf(result: NightResult): string {
  if (result.ok) {
    throw new Error("expected a rule error, got a night");
  }
  return result.error.code;
}

function start(seed = 7): Night {
  return nightOf(
    startNight({
      settings: SETTINGS,
      startMinute: 0,
      dieNames: defaultDieNames(SETTINGS.dice),
      seed,
    }),
  );
}

/** Applies each action in turn, failing the test on any refusal. */
function play(night: Night, ...actions: NightAction[]): Night {
  return actions.reduce(
    (current, action) => nightOf(act(current, action)),
    night,
  );
}

const ROLL: NightAction = { kind: "roll" };
const eliminate = (position: number): NightAction => ({
  kind: "eliminate",
  position,
});
const restore = (position: number): NightAction => ({
  kind: "restore",
  position,
});

function results(night: Night): (number | null)[] {
  return board(night).map((die) => die.result);
}

describe("eliminate and restore", () => {
  it("records each switch with the round it happened in", () => {
    const night = play(start(), eliminate(1), ROLL, ROLL, restore(1));

    expect(night.switches).toEqual([
      { position: 1, on: false, round: 0 },
      { position: 1, on: true, round: 2 },
    ]);
  });

  it("greys out the die on the board straight away", () => {
    const night = play(start(), ROLL, eliminate(2));

    expect(board(night).map((die) => die.eliminated)).toEqual([
      false,
      false,
      true,
      false,
    ]);
  });

  it("keeps this round's result and change, and the die can still be accused", () => {
    const rolled = play(start(), ROLL, {
      kind: "set-change",
      round: 1,
      position: 0,
      face: 6,
    });
    const night = play(rolled, eliminate(0));

    expect(results(night)).toEqual(results(rolled));
    expect(changeSheet(night, 0)?.changedTo).toBe(6);
    const accused = nightOf(
      act(night, { kind: "accuse", round: 1, position: 0 }),
    );
    expect(accused.rounds[0]?.accusations).toEqual([
      { position: 0, changed: true },
    ]);
  });

  it("refuses a change on a die eliminated after this round's roll", () => {
    const night = play(start(), ROLL, eliminate(0));

    expect(
      errorOf(
        act(night, { kind: "set-change", round: 1, position: 0, face: 3 }),
      ),
    ).toBe("die-eliminated");
    expect(changeSheet(night, 0)?.canChange).toBe(false);
  });

  it("has no result in later rounds until restored, then rolls again", () => {
    const out = play(start(), ROLL, eliminate(3), ROLL);
    expect(results(out)[3]).toBeNull();

    const back = play(out, restore(3), ROLL);
    expect(results(back)[3]).not.toBeNull();
  });

  it("refuses a change or accusation on a die eliminated before this round's roll", () => {
    const night = play(start(), eliminate(1), ROLL);

    expect(
      errorOf(
        act(night, { kind: "set-change", round: 1, position: 1, face: 3 }),
      ),
    ).toBe("no-result");
    expect(errorOf(act(night, { kind: "accuse", round: 1, position: 1 }))).toBe(
      "no-result",
    );
  });

  it("never changes another die's rolled number (fixed seed)", () => {
    const plain = play(start(42), ROLL, ROLL, ROLL);
    const switched = play(
      start(42),
      eliminate(0),
      ROLL,
      restore(0),
      eliminate(2),
      ROLL,
      ROLL,
    );

    const others = (night: Night): (number | null)[][] =>
      night.rounds.map((round) =>
        round.results.filter((_, position) => position === 1 || position === 3),
      );
    expect(others(switched)).toEqual(others(plain));
    // A restored die rolls the number it would have had all along.
    expect(switched.rounds[1]?.results[0]).toBe(plain.rounds[1]?.results[0]);
  });

  it("refuses to eliminate twice, to restore a die that's on, or a die that isn't there", () => {
    const out = play(start(), eliminate(0));

    expect(errorOf(act(out, eliminate(0)))).toBe("already-eliminated");
    expect(errorOf(act(start(), restore(0)))).toBe("not-eliminated");
    expect(errorOf(act(start(), eliminate(4)))).toBe("no-such-die");
  });
});

describe("rename", () => {
  const rename = (position: number, name: string): NightAction => ({
    kind: "rename",
    position,
    name,
  });

  it("trims the name and works mid-night", () => {
    const night = play(start(), ROLL, rename(0, "  Ana  "));

    expect(board(night)[0]?.name).toBe("Ana");
  });

  it("goes back to the default name when emptied", () => {
    const night = play(start(), rename(2, "Ana"), rename(2, "   "));

    expect(board(night)[2]?.name).toBe("Die 3");
  });

  it("allows 24 characters and refuses 25", () => {
    const night = play(start(), rename(0, "x".repeat(24)));
    expect(board(night)[0]?.name).toHaveLength(24);

    expect(errorOf(act(start(), rename(0, "x".repeat(25))))).toBe(
      "name-too-long",
    );
  });

  it("allows two dice to share a name", () => {
    const night = play(start(), rename(0, "Ana"), rename(1, "Ana"));

    expect(board(night).map((die) => die.name)).toEqual([
      "Ana",
      "Ana",
      "Die 3",
      "Die 4",
    ]);
  });

  it("refuses a die that isn't there", () => {
    expect(errorOf(act(start(), rename(9, "Ana")))).toBe("no-such-die");
  });
});
