import { describe, expect, it } from "vitest";
import {
  type Config,
  ConfigError,
  GAME_CONFIG,
  loadConfig,
} from "../src/config";

describe("loadConfig", () => {
  it("returns the base night and ranges from the spec", () => {
    const config = loadConfig(GAME_CONFIG);

    expect(config.baseNight).toEqual({
      dice: 16,
      secretChangesPerRound: 2,
      minutesPerRound: 10,
      endMinute: 360,
    });
    expect(config.startMinute).toBe(0);
    expect(config.allowed).toEqual({
      dice: { min: 2, max: 40 },
      secretChangesPerRound: { min: 0, max: 40 },
      minutesPerRound: { min: 1, max: 60 },
      endMinute: { min: 1, max: 720 },
    });
  });

  it.each<[string, (config: Config) => Config, RegExp]>([
    [
      "base dice above its range",
      (c) => ({ ...c, baseNight: { ...c.baseNight, dice: 41 } }),
      /Base dice is 41, but it must be from 2 to 40\./,
    ],
    [
      "base minutes per round below its range",
      (c) => ({ ...c, baseNight: { ...c.baseNight, minutesPerRound: 0 } }),
      /Base minutes per round is 0, but it must be from 1 to 60\./,
    ],
    [
      "a base setting that isn't a whole number",
      (c) => ({ ...c, baseNight: { ...c.baseNight, minutesPerRound: 7.5 } }),
      /Base minutes per round must be a whole number, got 7\.5\./,
    ],
    [
      "more base secret changes than dice",
      (c) => ({
        ...c,
        baseNight: { ...c.baseNight, dice: 2, secretChangesPerRound: 3 },
      }),
      /Base secret changes per round is 3, but a night with 2 dice allows at most 2\./,
    ],
    [
      "a range whose min is above its max",
      (c) => ({
        ...c,
        allowed: { ...c.allowed, dice: { min: 20, max: 10 } },
      }),
      /Allowed dice has min 20 above max 10\./,
    ],
    [
      "an end time that isn't after the start",
      (c) => ({
        ...c,
        allowed: { ...c.allowed, endMinute: { min: 0, max: 720 } },
      }),
      /Allowed end time must be after the start \(minute 0\), got minute 0\./,
    ],
  ])("rejects %s with a clear message", (_label, change, message) => {
    const broken = change(GAME_CONFIG);
    expect(() => loadConfig(broken)).toThrow(ConfigError);
    expect(() => loadConfig(broken)).toThrow(message);
  });
});
