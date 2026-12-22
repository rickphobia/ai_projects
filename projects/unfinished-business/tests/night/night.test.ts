import { describe, expect, it } from "vitest";
import type { NightSettings } from "../../src/config";
import { rollDie } from "../../src/night/dice-roll";
import {
  act,
  defaultDieNames,
  type Night,
  type NightResult,
  startNight,
} from "../../src/night/night";
import {
  board,
  clock,
  nextRoundTime,
  roundsTotal,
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

function start(settings: NightSettings = BASE, seed = 7): Night {
  return nightOf(
    startNight({
      settings,
      startMinute: 0,
      dieNames: defaultDieNames(settings.dice),
      seed,
    }),
  );
}

function rollTimes(night: Night, times: number): Night {
  let current = night;
  for (let i = 0; i < times; i += 1) {
    current = nightOf(act(current, { kind: "roll" }));
  }
  return current;
}

function results(night: Night): (number | null)[] {
  return board(night).map((die) => die.result);
}

describe("starting a night", () => {
  it("names the dice Die 1 to Die 16 with nothing rolled", () => {
    const night = start();

    expect(board(night)).toEqual(
      Array.from({ length: 16 }, (_, position) => ({
        position,
        name: `Die ${String(position + 1)}`,
        result: null,
        eliminated: false,
      })),
    );
    expect(clock(night)).toEqual({
      time: "12:00am",
      roundNumber: null,
      roundsTotal: 36,
    });
    expect(nextRoundTime(night)).toBe("12:00am");
  });

  it("keeps the names it is given, even repeated ones", () => {
    const names = ["Ana", "Ben", "Ana"];
    const night = nightOf(
      startNight({
        settings: { ...BASE, dice: 3 },
        startMinute: 0,
        dieNames: names,
        seed: 1,
      }),
    );

    expect(board(night).map((die) => die.name)).toEqual(names);
  });

  it("refuses a list of names that doesn't match the number of dice", () => {
    const result = startNight({
      settings: BASE,
      startMinute: 0,
      dieNames: defaultDieNames(15),
      seed: 1,
    });

    expect(result).toEqual({
      ok: false,
      error: {
        code: "wrong-name-count",
        message: "The night has 16 dice but 15 names.",
      },
    });
  });
});

describe("the base night's rounds", () => {
  it("has 36 rounds, from 12:00am to 5:50am", () => {
    const night = start();
    expect(roundsTotal(night)).toBe(36);

    const first = rollTimes(night, 1);
    expect(clock(first)).toEqual({
      time: "12:00am",
      roundNumber: 1,
      roundsTotal: 36,
    });
    expect(nextRoundTime(first)).toBe("12:10am");

    const last = rollTimes(night, 36);
    expect(clock(last)).toEqual({
      time: "5:50am",
      roundNumber: 36,
      roundsTotal: 36,
    });
    expect(nextRoundTime(last)).toBeNull();
  });

  it("reads 1:30am on round 10", () => {
    const night = rollTimes(start(), 10);

    expect(clock(night)).toEqual({
      time: "1:30am",
      roundNumber: 10,
      roundsTotal: 36,
    });
    expect(nextRoundTime(night)).toBe("1:40am");
  });

  it("refuses to roll after the last round", () => {
    const last = rollTimes(start(), 36);

    expect(act(last, { kind: "roll" })).toEqual({
      ok: false,
      error: {
        code: "no-rounds-left",
        message: "The night's last round (5:50am) has already been rolled.",
      },
    });
  });
});

describe("round times for modded nights", () => {
  it("ends on the last round that starts before the end when the length doesn't divide evenly", () => {
    const night = start({ ...BASE, minutesPerRound: 7 });
    expect(roundsTotal(night)).toBe(52);

    const last = rollTimes(night, 52);
    expect(clock(last)).toEqual({
      time: "5:57am",
      roundNumber: 52,
      roundsTotal: 52,
    });
    expect(nextRoundTime(last)).toBeNull();
  });

  it("runs 1-minute rounds up to 11:59am when the night ends at 12:00pm", () => {
    const night = start({ ...BASE, minutesPerRound: 1, endMinute: 720 });
    expect(roundsTotal(night)).toBe(720);

    const beforeLast = rollTimes(night, 719);
    expect(nextRoundTime(beforeLast)).toBe("11:59am");

    const last = rollTimes(beforeLast, 1);
    expect(clock(last)).toEqual({
      time: "11:59am",
      roundNumber: 720,
      roundsTotal: 720,
    });
    expect(nextRoundTime(last)).toBeNull();
  });

  it("has one round when the first round already reaches the end", () => {
    const night = start({ ...BASE, minutesPerRound: 60, endMinute: 30 });

    expect(roundsTotal(night)).toBe(1);
    expect(nextRoundTime(rollTimes(night, 1))).toBeNull();
  });
});

describe("seeded rolls", () => {
  it("gives every die the result for the seed, the round and its position", () => {
    const night = rollTimes(start(BASE, 99), 3);

    expect(results(night)).toEqual(
      Array.from({ length: 16 }, (_, position) => rollDie(99, 2, position)),
    );
  });

  it("gives the same results for the same seed, whatever the names", () => {
    const renamed = nightOf(
      startNight({
        settings: BASE,
        startMinute: 0,
        dieNames: defaultDieNames(16).map((name) => `${name}!`),
        seed: 5,
      }),
    );
    let plain = start(BASE, 5);
    let named = renamed;

    for (let round = 0; round < 36; round += 1) {
      plain = rollTimes(plain, 1);
      named = rollTimes(named, 1);
      expect(results(named)).toEqual(results(plain));
    }
  });

  it("gives every die a result from 1 to 6 every round", () => {
    let night = start(BASE, 2024);
    for (let round = 0; round < 36; round += 1) {
      night = rollTimes(night, 1);
      for (const result of results(night)) {
        expect(result).toBeGreaterThanOrEqual(1);
        expect(result).toBeLessThanOrEqual(6);
      }
    }
  });

  it("leaves the night it was given unchanged", () => {
    const night = start();
    const before = structuredClone(night);

    rollTimes(night, 1);

    expect(night).toEqual(before);
  });
});
