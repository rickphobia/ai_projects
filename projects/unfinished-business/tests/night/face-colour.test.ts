import { describe, expect, it } from "vitest";
import type { NightSettings } from "../../src/config";
import type { DieFace } from "../../src/night/dice-roll";
import { faceColour } from "../../src/night/face-colour";
import {
  act,
  defaultDieNames,
  type Night,
  type NightAction,
  type NightResult,
  startNight,
} from "../../src/night/night";
import { board } from "../../src/night/queries";

const SETTINGS: NightSettings = {
  dice: 4,
  secretChangesPerRound: 4,
  minutesPerRound: 10,
  endMinute: 360,
};

function nightOf(result: NightResult): Night {
  if (!result.ok) throw new Error(`expected a night, got ${result.error.code}`);
  return result.night;
}

function play(night: Night, ...actions: NightAction[]): Night {
  return actions.reduce(
    (current, action) => nightOf(act(current, action)),
    night,
  );
}

function rolledNight(seed: number): Night {
  const night = nightOf(
    startNight({
      settings: SETTINGS,
      startMinute: 0,
      dieNames: defaultDieNames(SETTINGS.dice),
      seed,
    }),
  );
  return play(night, { kind: "roll" });
}

const change = (position: number, face: DieFace): NightAction => ({
  kind: "set-change",
  round: 1,
  position,
  face,
});

/** What a screen draws a board die's number from: everything but its name and place. */
function drawn(night: Night, position: number) {
  const die = board(night)[position];
  if (die === undefined) throw new Error(`no die at ${String(position)}`);
  return {
    result: die.result,
    eliminated: die.eliminated,
    colour: die.result === null ? "plain" : faceColour(die.result),
    fields: Object.keys(die),
  };
}

describe("faceColour", () => {
  it.each([
    [1, "red"],
    [2, "plain"],
    [3, "yellow"],
    [4, "plain"],
    [5, "plain"],
    [6, "blue"],
  ])("shows a %i as %s", (face, colour) => {
    expect(faceColour(face)).toBe(colour);
  });
});

describe("face colour on the board", () => {
  it("shines a die secretly changed to 6 exactly like a rolled 6", () => {
    // Find a roll where one die rolled a 6 and another didn't.
    for (let seed = 1; seed < 200; seed += 1) {
      const night = rolledNight(seed);
      const results = board(night).map((die) => die.result);
      const six = results.indexOf(6);
      const other = results.findIndex((result) => result !== 6);
      if (six === -1 || other === -1) continue;

      const changed = play(night, change(other, 6));
      expect(drawn(changed, other)).toEqual(drawn(changed, six));
      expect(drawn(changed, other).colour).toBe("blue");
      return;
    }
    throw new Error("no seed rolled a 6 beside another face");
  });

  it("makes a die changed from 6 to 2 plain", () => {
    const night = play(rolledNight(7), change(1, 6), change(1, 2));
    expect(drawn(night, 1).result).toBe(2);
    expect(drawn(night, 1).colour).toBe("plain");
  });
});
