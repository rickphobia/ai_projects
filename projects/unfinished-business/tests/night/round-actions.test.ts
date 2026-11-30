import { describe, expect, it } from "vitest";
import type { NightSettings } from "../../src/config";
import type { DieFace } from "../../src/night/dice-roll";
import {
  act,
  defaultDieNames,
  type Night,
  type NightResult,
  startNight,
} from "../../src/night/night";
import {
  board,
  changeSheet,
  changesLeft,
  latestAccusation,
} from "../../src/night/queries";

const BASE: NightSettings = {
  dice: 16,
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

function start(settings: NightSettings = BASE): Night {
  return nightOf(
    startNight({
      settings,
      startMinute: 0,
      dieNames: defaultDieNames(settings.dice),
      seed: 7,
    }),
  );
}

function roll(night: Night): Night {
  return nightOf(act(night, { kind: "roll" }));
}

/** A night with `rounds` rolled; the current round is the last of them. */
function rolled(rounds = 1, settings: NightSettings = BASE): Night {
  let night = start(settings);
  for (let i = 0; i < rounds; i += 1) {
    night = roll(night);
  }
  return night;
}

function change(night: Night, position: number, face: DieFace): NightResult {
  return act(night, {
    kind: "set-change",
    round: night.rounds.length,
    position,
    face,
  });
}

function clear(night: Night, position: number): NightResult {
  return act(night, {
    kind: "clear-change",
    round: night.rounds.length,
    position,
  });
}

function accuse(night: Night, position: number): NightResult {
  return act(night, {
    kind: "accuse",
    round: night.rounds.length,
    position,
  });
}

function shown(night: Night, position: number): DieFace | null {
  return board(night)[position]?.result ?? null;
}

function rolledFace(night: Night, position: number): DieFace {
  const sheet = changeSheet(night, position);
  if (sheet === null) {
    throw new Error("expected a change sheet");
  }
  return sheet.rolled;
}

/** A face other than `face`. */
function otherThan(face: DieFace): DieFace {
  return face === 6 ? 1 : 6;
}

describe("secret changes", () => {
  it("shows the changed number on the board exactly as a rolled one", () => {
    const night = rolled();
    const target = otherThan(rolledFace(night, 3));

    const changed = nightOf(change(night, 3, target));

    expect(board(changed)[3]).toEqual({
      position: 3,
      name: "Die 4",
      result: target,
      eliminated: false,
    });
    expect(Object.keys(board(changed)[3] ?? {})).toEqual(
      Object.keys(board(night)[3] ?? {}),
    );
    const others = board(changed).filter((die) => die.position !== 3);
    expect(others).toEqual(board(night).filter((die) => die.position !== 3));
  });

  it("allows up to the limit on different dice, then refuses another die", () => {
    const night = rolled();
    const twice = nightOf(change(nightOf(change(night, 0, 1)), 1, 2));

    expect(changesLeft(twice)).toBe(0);
    expect(change(twice, 2, 3)).toEqual({
      ok: false,
      error: {
        code: "change-limit-reached",
        message: "No secret changes left this round: the limit is 2.",
      },
    });
    expect(changeSheet(twice, 2)?.canChange).toBe(false);
  });

  it("counts re-changing the same die as one change", () => {
    const night = rolled();
    const once = nightOf(change(night, 5, 2));
    const again = nightOf(change(once, 5, 4));

    expect(changesLeft(again)).toBe(1);
    expect(shown(again, 5)).toBe(4);
    expect(changeSheet(again, 5)?.changedTo).toBe(4);
  });

  it("lets a die already changed be re-changed once the limit is used", () => {
    const full = nightOf(change(nightOf(change(rolled(), 0, 1)), 1, 2));

    expect(changeSheet(full, 0)?.canChange).toBe(true);
    expect(shown(nightOf(change(full, 0, 6)), 0)).toBe(6);
  });

  it("frees the slot and shows the rolled number again when a change is cleared", () => {
    const night = rolled();
    const original = rolledFace(night, 0);
    const once = nightOf(change(night, 0, otherThan(original)));
    const full = nightOf(change(once, 1, 2));

    const cleared = nightOf(clear(full, 0));

    expect(shown(cleared, 0)).toBe(original);
    expect(changesLeft(cleared)).toBe(1);
    expect(changeSheet(cleared, 0)?.changedTo).toBeNull();
    expect(change(cleared, 2, 3).ok).toBe(true);
  });

  it("refuses to clear a die that has no change", () => {
    expect(clear(rolled(), 4)).toEqual({
      ok: false,
      error: {
        code: "not-changed",
        message: "Die 5 has no secret change to clear.",
      },
    });
  });

  it("counts a change to the rolled number as a change", () => {
    const night = rolled();
    const same = rolledFace(night, 2);

    const changed = nightOf(change(night, 2, same));

    expect(shown(changed, 2)).toBe(same);
    expect(changesLeft(changed)).toBe(1);
    expect(changeSheet(changed, 2)?.changedTo).toBe(same);
  });

  it("refuses every change on a night that allows none", () => {
    const night = rolled(1, { ...BASE, secretChangesPerRound: 0 });

    expect(changesLeft(night)).toBe(0);
    expect(change(night, 0, 1)).toEqual({
      ok: false,
      error: {
        code: "change-limit-reached",
        message: "This night allows no secret changes.",
      },
    });
  });

  it("refuses a change before anything is rolled", () => {
    const night = start();

    expect(
      act(night, { kind: "set-change", round: 1, position: 0, face: 3 }),
    ).toEqual({
      ok: false,
      error: {
        code: "nothing-rolled",
        message: "Nothing has been rolled yet.",
      },
    });
    expect(changeSheet(night, 0)).toBeNull();
    expect(changesLeft(night)).toBe(2);
  });

  it("refuses a die that isn't in the night", () => {
    expect(change(rolled(), 16, 3)).toEqual({
      ok: false,
      error: { code: "no-result", message: "Die 17 has no result this round." },
    });
    expect(changeSheet(rolled(), 16)).toBeNull();
  });

  it("refuses a die with no result this round", () => {
    // Stands in for a die that didn't roll this round (ticket 05's elimination).
    const night = rolled();
    const current = night.rounds[0];
    if (current === undefined) {
      throw new Error("expected a rolled round");
    }
    const withoutLast: Night = {
      ...night,
      rounds: [{ ...current, results: current.results.slice(0, 15) }],
    };
    const refusal = {
      ok: false,
      error: { code: "no-result", message: "Die 16 has no result this round." },
    };

    expect(change(withoutLast, 15, 3)).toEqual(refusal);
    expect(accuse(withoutLast, 15)).toEqual(refusal);
  });

  it("refuses a round that hasn't been rolled yet", () => {
    const night = rolled();

    expect(
      act(night, { kind: "set-change", round: 2, position: 0, face: 3 }),
    ).toEqual({
      ok: false,
      error: {
        code: "round-not-rolled",
        message: "The 12:10am round hasn't been rolled yet.",
      },
    });
  });

  it("tells the change sheet the round, its time and the die", () => {
    const night = rolled(10);

    expect(changeSheet(night, 0)).toEqual({
      round: 10,
      time: "1:30am",
      position: 0,
      name: "Die 1",
      rolled: rolledFace(night, 0),
      changedTo: null,
      changesLeft: 2,
      changesPerRound: 2,
      canChange: true,
      eliminated: false,
    });
  });
});

describe("rolling the next round", () => {
  it("closes the current round to changes and accusations", () => {
    const first = nightOf(change(rolled(), 0, 1));
    const next = roll(first);
    const closed = {
      ok: false,
      error: {
        code: "round-closed",
        message: "The 12:00am round is closed: the next round has been rolled.",
      },
    };

    expect(
      act(next, { kind: "set-change", round: 1, position: 1, face: 2 }),
    ).toEqual(closed);
    expect(act(next, { kind: "clear-change", round: 1, position: 0 })).toEqual(
      closed,
    );
    expect(act(next, { kind: "accuse", round: 1, position: 0 })).toEqual(
      closed,
    );
  });

  it("starts the new round with every change free and no change carried over", () => {
    const first = nightOf(change(nightOf(change(rolled(), 0, 1)), 1, 2));
    const next = roll(first);

    expect(changesLeft(next)).toBe(2);
    expect(changeSheet(next, 0)?.changedTo).toBeNull();
    expect(shown(next, 0)).toBe(rolledFace(next, 0));
    expect(latestAccusation(next)).toBeNull();
  });
});

describe("accusations", () => {
  it("answers Changed for a changed die", () => {
    const night = nightOf(change(rolled(), 3, 5));

    expect(latestAccusation(nightOf(accuse(night, 3)))).toEqual({
      position: 3,
      name: "Die 4",
      changed: true,
    });
  });

  it("answers Not changed for a die that wasn't changed", () => {
    const night = nightOf(change(rolled(), 3, 5));

    expect(latestAccusation(nightOf(accuse(night, 4)))?.changed).toBe(false);
  });

  it("answers Changed for a die changed to the number it rolled", () => {
    const night = rolled();
    const same = nightOf(change(night, 2, rolledFace(night, 2)));

    expect(latestAccusation(nightOf(accuse(same, 2)))?.changed).toBe(true);
  });

  it("answers Not changed once the change is cleared", () => {
    const cleared = nightOf(clear(nightOf(change(rolled(), 2, 1)), 2));

    expect(latestAccusation(nightOf(accuse(cleared, 2)))?.changed).toBe(false);
  });

  it("records every accusation with its round, die and answer, with no limit", () => {
    let night = nightOf(change(rolled(), 0, 1));
    for (const position of [0, 1, 0, 2, 0]) {
      night = nightOf(accuse(night, position));
    }
    night = roll(night);
    night = nightOf(accuse(night, 0));

    expect(night.rounds.map((round) => round.accusations)).toEqual([
      [
        { position: 0, changed: true },
        { position: 1, changed: false },
        { position: 0, changed: true },
        { position: 2, changed: false },
        { position: 0, changed: true },
      ],
      [{ position: 0, changed: false }],
    ]);
  });

  it("doesn't change the die or anything the board shows", () => {
    const night = nightOf(change(rolled(), 0, 1));

    const accused = nightOf(accuse(night, 0));

    expect(board(accused)).toEqual(board(night));
    expect(changesLeft(accused)).toBe(changesLeft(night));
    expect(accused.rounds[0]?.changes).toEqual(night.rounds[0]?.changes);
  });

  it("refuses an accusation before anything is rolled", () => {
    expect(act(start(), { kind: "accuse", round: 1, position: 0 })).toEqual({
      ok: false,
      error: {
        code: "nothing-rolled",
        message: "Nothing has been rolled yet.",
      },
    });
  });

  it("refuses a die that isn't in the night", () => {
    expect(accuse(rolled(), -1).ok).toBe(false);
    expect(accuse(rolled(), 1.5).ok).toBe(false);
  });
});

describe("the night it was given", () => {
  it("is left unchanged by changes, clears and accusations", () => {
    const night = nightOf(change(rolled(), 0, 1));
    const before = structuredClone(night);

    change(night, 0, 6);
    change(night, 1, 2);
    clear(night, 0);
    accuse(night, 0);

    expect(night).toEqual(before);
  });
});
