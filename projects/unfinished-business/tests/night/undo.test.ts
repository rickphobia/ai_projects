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
import { board } from "../../src/night/queries";
import {
  actWithUndo,
  canUndo,
  type NightWithUndo,
  UNDO_LIMIT,
  undo,
  withNoUndo,
} from "../../src/night/undo";

const SETTINGS: NightSettings = {
  dice: 4,
  secretChangesPerRound: 2,
  minutesPerRound: 10,
  endMinute: 360,
};

function nightOf(result: NightResult): Night {
  if (!result.ok) throw new Error(`expected a night, got ${result.error.code}`);
  return result.night;
}

function start(): Night {
  return nightOf(
    startNight({
      settings: SETTINGS,
      startMinute: 0,
      dieNames: defaultDieNames(SETTINGS.dice),
      seed: 99,
    }),
  );
}

function stateOf(result: ReturnType<typeof actWithUndo>): NightWithUndo {
  if (!result.ok) throw new Error(`expected a night, got ${result.error.code}`);
  return result.state;
}

/** Applies each action through the undo stack, failing the test on any refusal. */
function play(state: NightWithUndo, ...actions: NightAction[]): NightWithUndo {
  return actions.reduce(
    (current, action) => stateOf(actWithUndo(current, action)),
    state,
  );
}

function undone(state: NightWithUndo): NightWithUndo {
  const back = undo(state);
  if (back === null) throw new Error("expected something to undo");
  return back;
}

const ROLL: NightAction = { kind: "roll" };

describe("undo", () => {
  it("has nothing to undo at the night's start", () => {
    const state = withNoUndo(start());

    expect(canUndo(state)).toBe(false);
    expect(undo(state)).toBeNull();
  });

  it("steps back one action at a time, as far as the start", () => {
    const first = start();
    const state = play(withNoUndo(first), ROLL, ROLL, {
      kind: "eliminate",
      position: 0,
    });

    const once = undone(state);
    const twice = undone(once);
    const thrice = undone(twice);

    expect(once.night).toEqual(nightOf(act(nightOf(act(first, ROLL)), ROLL)));
    expect(twice.night).toEqual(nightOf(act(first, ROLL)));
    expect(thrice.night).toEqual(first);
    expect(canUndo(thrice)).toBe(false);
  });

  it("keeps a refused action off the stack and the night as it was", () => {
    const state = withNoUndo(start());

    const result = actWithUndo(state, {
      kind: "accuse",
      round: 1,
      position: 0,
    });

    expect(result.ok).toBe(false);
    expect(canUndo(state)).toBe(false);
  });

  // Every action from a round with a change, an accusation and a switched die, undone one by one.
  it.each<[string, NightAction[], NightAction]>([
    ["a roll", [ROLL], ROLL],
    [
      "a secret change",
      [ROLL],
      { kind: "set-change", round: 1, position: 1, face: 6 },
    ],
    [
      "clearing a secret change",
      [ROLL, { kind: "set-change", round: 1, position: 1, face: 6 }],
      { kind: "clear-change", round: 1, position: 1 },
    ],
    [
      "an accusation",
      [ROLL, { kind: "set-change", round: 1, position: 1, face: 6 }],
      { kind: "accuse", round: 1, position: 1 },
    ],
    ["an elimination", [ROLL], { kind: "eliminate", position: 2 }],
    [
      "a restore",
      [ROLL, { kind: "eliminate", position: 2 }, ROLL],
      { kind: "restore", position: 2 },
    ],
    ["a rename", [ROLL], { kind: "rename", position: 3, name: "Lucky" }],
  ])("undoes %s exactly", (_, before, action) => {
    const prepared = play(withNoUndo(start()), ...before);

    const after = play(prepared, action);
    const back = undone(after);

    expect(after.night).not.toEqual(prepared.night);
    expect(back).toEqual(prepared);
  });

  it("rolls the same numbers again after a roll is undone", () => {
    const rolled = play(withNoUndo(start()), ROLL, ROLL);
    const firstTime = board(rolled.night).map((die) => die.result);

    const again = play(undone(rolled), ROLL);

    expect(board(again.night).map((die) => die.result)).toEqual(firstTime);
    expect(again.night).toEqual(rolled.night);
  });

  it(`keeps only the last ${String(UNDO_LIMIT)} actions`, () => {
    const renames = (count: number, from: number): NightAction[] =>
      Array.from({ length: count }, (_, index) => ({
        kind: "rename",
        position: 0,
        name: `Name ${String(from + index)}`,
      }));
    const atLimit = play(withNoUndo(start()), ...renames(UNDO_LIMIT, 1));
    expect(atLimit.earlier).toHaveLength(UNDO_LIMIT);
    expect(atLimit.earlier[0]).toEqual(start());

    const overLimit = play(atLimit, ...renames(1, UNDO_LIMIT + 1));

    expect(overLimit.earlier).toHaveLength(UNDO_LIMIT);
    // The night's start fell off the bottom: the oldest left is after the first rename.
    expect(overLimit.earlier[0]?.dieNames[0]).toBe("Name 1");
    let state = overLimit;
    for (let step = 0; step < UNDO_LIMIT; step++) state = undone(state);
    expect(state.night.dieNames[0]).toBe("Name 1");
    expect(canUndo(state)).toBe(false);
  });
});
