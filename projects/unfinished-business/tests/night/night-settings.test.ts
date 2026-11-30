import { describe, expect, it } from "vitest";
import { GAME_CONFIG, type NightSettings } from "../../src/config";
import {
  checkNewNight,
  dieNameOrDefault,
  minuteFromTimeField,
  type SettingName,
  timeFieldFromMinute,
} from "../../src/night/night-settings";

const BASE = GAME_CONFIG.baseNight;

function problemsFor(
  change: Partial<NightSettings>,
  names: readonly string[] = [],
): SettingName[] {
  const result = checkNewNight({ ...BASE, ...change }, names, GAME_CONFIG);
  return result.ok ? [] : result.problems.map((problem) => problem.setting);
}

function messageFor(change: Partial<NightSettings>): string {
  const result = checkNewNight({ ...BASE, ...change }, [], GAME_CONFIG);
  if (result.ok) throw new Error("expected a problem");
  return result.problems.map((problem) => problem.message).join(" ");
}

describe("checkNewNight", () => {
  it("accepts the base night with default names", () => {
    const result = checkNewNight(BASE, [], GAME_CONFIG);
    expect(result).toEqual({
      ok: true,
      settings: BASE,
      dieNames: Array.from({ length: 16 }, (_, i) => `Die ${String(i + 1)}`),
    });
  });

  it.each([
    [2, []],
    [40, []],
    [1, ["dice"]],
    [41, ["dice"]],
    [2.5, ["dice"]],
    [Number.NaN, ["dice"]],
  ])("dice %s → %j", (dice, expected) => {
    expect(problemsFor({ dice, secretChangesPerRound: 0 })).toEqual(expected);
  });

  it.each([
    [4, 0, []],
    [4, 4, []],
    [4, 5, ["secretChangesPerRound"]],
    [4, -1, ["secretChangesPerRound"]],
    [40, 40, []],
  ])("%s dice with %s changes → %j", (dice, changes, expected) => {
    expect(problemsFor({ dice, secretChangesPerRound: changes })).toEqual(
      expected,
    );
  });

  it.each([
    [1, []],
    [60, []],
    [0, ["minutesPerRound"]],
    [61, ["minutesPerRound"]],
    [7.5, ["minutesPerRound"]],
  ])("minutes per round %s → %j", (minutesPerRound, expected) => {
    expect(problemsFor({ minutesPerRound })).toEqual(expected);
  });

  it.each([
    [1, []],
    [720, []],
    [0, ["endMinute"]],
    [721, ["endMinute"]],
    [90.5, ["endMinute"]],
    [Number.NaN, ["endMinute"]],
  ])("end minute %s → %j", (endMinute, expected) => {
    expect(problemsFor({ endMinute })).toEqual(expected);
  });

  it("names the setting and what it allows", () => {
    expect(messageFor({ dice: 41 })).toBe(
      "Dice must be a whole number from 2 to 40.",
    );
    expect(messageFor({ dice: 4, secretChangesPerRound: 5 })).toBe(
      "Secret changes per round must be a whole number from 0 to 4 (no more than the number of dice).",
    );
    expect(messageFor({ minutesPerRound: 0 })).toBe(
      "Minutes per round must be a whole number from 1 to 60.",
    );
    expect(messageFor({ endMinute: 0 })).toBe(
      "End time must be after 12:00am, up to 12:00pm, in whole minutes.",
    );
  });

  it("lists every problem at once", () => {
    expect(problemsFor({ dice: 4, minutesPerRound: 0, endMinute: 0 })).toEqual([
      "minutesPerRound",
      "endMinute",
    ]);
  });

  it("trims names and fills empty ones with the default", () => {
    const result = checkNewNight(
      { ...BASE, dice: 3, secretChangesPerRound: 1 },
      ["  Rick  ", "   "],
      GAME_CONFIG,
    );
    expect(result.ok && result.dieNames).toEqual(["Rick", "Die 2", "Die 3"]);
  });

  it("accepts a 24-character name and refuses 25", () => {
    const settings = { dice: 2, secretChangesPerRound: 0 };
    expect(problemsFor(settings, ["a".repeat(24)])).toEqual([]);
    expect(problemsFor(settings, ["a".repeat(25)])).toEqual(["dieName"]);
  });
});

describe("die names and time fields", () => {
  it("uses Die N for an empty name", () => {
    expect(dieNameOrDefault("", 4)).toBe("Die 5");
  });

  it.each([
    ["00:01", 1],
    ["06:00", 360],
    ["12:00", 720],
    ["", Number.NaN],
    ["24:00", Number.NaN],
  ])("time field %j → minute %s", (field, minute) => {
    expect(minuteFromTimeField(field)).toBe(minute);
  });

  it("writes a minute back as a time field", () => {
    expect(timeFieldFromMinute(360)).toBe("06:00");
    expect(timeFieldFromMinute(720)).toBe("12:00");
  });
});
