/**
 * The game's fixed settings: the base night and the ranges a modded night may use (docs/spec.md, "Mod settings").
 * They are constants, not env vars, but are still checked once at startup so a bad edit fails loudly.
 * Times are whole minutes after midnight: 0 is 12:00am, 360 is 6:00am, 720 is 12:00pm.
 */

export interface NightSettings {
  readonly dice: number;
  readonly secretChangesPerRound: number;
  readonly minutesPerRound: number;
  readonly endMinute: number;
}

export interface AllowedRange {
  readonly min: number;
  readonly max: number;
}

export interface Config {
  readonly baseNight: NightSettings;
  /** Every night starts here; the host can't change it. */
  readonly startMinute: number;
  /** The browser-storage key the night is saved under. */
  readonly savedNightKey: string;
  /** A night's secret changes are also capped by its own number of dice. */
  readonly allowed: Readonly<Record<keyof NightSettings, AllowedRange>>;
}

export const GAME_CONFIG: Config = {
  baseNight: {
    dice: 16,
    secretChangesPerRound: 2,
    minutesPerRound: 10,
    endMinute: 6 * 60,
  },
  startMinute: 0,
  savedNightKey: "unfinished-business/night",
  allowed: {
    dice: { min: 2, max: 40 },
    secretChangesPerRound: { min: 0, max: 40 },
    minutesPerRound: { min: 1, max: 60 },
    endMinute: { min: 1, max: 12 * 60 },
  },
};

export class ConfigError extends Error {
  override name = "ConfigError";
}

const SETTING_NAMES: Readonly<Record<keyof NightSettings, string>> = {
  dice: "dice",
  secretChangesPerRound: "secret changes per round",
  minutesPerRound: "minutes per round",
  endMinute: "end time",
};

const SETTING_KEYS = Object.keys(SETTING_NAMES) as (keyof NightSettings)[];

/** Returns the config unchanged if it is consistent; otherwise throws a ConfigError naming the setting. */
export function loadConfig(config: Config): Config {
  for (const key of SETTING_KEYS) {
    checkRange(SETTING_NAMES[key], config.allowed[key]);
  }
  if (config.allowed.endMinute.min <= config.startMinute) {
    throw new ConfigError(
      `Allowed end time must be after the start (minute ${String(config.startMinute)}), got minute ${String(config.allowed.endMinute.min)}.`,
    );
  }
  for (const key of SETTING_KEYS) {
    checkBaseValue(
      SETTING_NAMES[key],
      config.baseNight[key],
      config.allowed[key],
    );
  }
  const { dice, secretChangesPerRound } = config.baseNight;
  if (secretChangesPerRound > dice) {
    throw new ConfigError(
      `Base secret changes per round is ${String(secretChangesPerRound)}, but a night with ${String(dice)} dice allows at most ${String(dice)}.`,
    );
  }
  return config;
}

function checkRange(name: string, range: AllowedRange): void {
  if (!Number.isInteger(range.min) || !Number.isInteger(range.max)) {
    throw new ConfigError(
      `Allowed ${name} must use whole numbers, got ${String(range.min)} to ${String(range.max)}.`,
    );
  }
  if (range.min > range.max) {
    throw new ConfigError(
      `Allowed ${name} has min ${String(range.min)} above max ${String(range.max)}.`,
    );
  }
}

function checkBaseValue(
  name: string,
  value: number,
  range: AllowedRange,
): void {
  if (!Number.isInteger(value)) {
    throw new ConfigError(
      `Base ${name} must be a whole number, got ${String(value)}.`,
    );
  }
  if (value < range.min || value > range.max) {
    throw new ConfigError(
      `Base ${name} is ${String(value)}, but it must be from ${String(range.min)} to ${String(range.max)}.`,
    );
  }
}
