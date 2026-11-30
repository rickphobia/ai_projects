/**
 * Saves and loads the night in the browser's storage under one versioned key (docs/spec.md, "Storage adapter").
 * The night module never touches storage: the app shell calls save() after every action and load() at startup.
 * Loading checks the version and the night's shape, so a damaged or incompatible save gives a typed error
 * instead of a broken board.
 */
import type { DieFace } from "../../night/dice-roll";
import type { Night, RolledRound } from "../../night/night";

/** Bump when the saved shape changes; a save with another version is refused, never guessed at. */
export const SAVE_VERSION = 1;

/** The part of the Web Storage API the store uses, so tests can pass a fake. */
export type KeyValueStorage = Pick<Storage, "getItem" | "setItem">;

export type SavedNightErrorCode = "damaged" | "unknown-version";

/** The saved night can't be read. `message` is plain words for the host. */
export class SavedNightError extends Error {
  override name = "SavedNightError";
  constructor(
    readonly code: SavedNightErrorCode,
    message: string,
  ) {
    super(message);
  }
}

/** Writing to storage failed (full, or blocked in a private window). */
export class SaveFailedError extends Error {
  override name = "SaveFailedError";
}

export type LoadResult =
  | { readonly kind: "none" }
  | { readonly kind: "loaded"; readonly night: Night }
  | { readonly kind: "unreadable"; readonly error: SavedNightError };

export interface NightStore {
  /** Throws SaveFailedError if the browser refuses the write. */
  save(night: Night): void;
  load(): LoadResult;
}

interface SavedFile {
  readonly version: number;
  readonly night: Night;
}

export function createNightStore(
  storage: KeyValueStorage,
  key: string,
): NightStore {
  return {
    save(night) {
      const file: SavedFile = { version: SAVE_VERSION, night };
      try {
        storage.setItem(key, JSON.stringify(file));
      } catch (error) {
        const reason = error instanceof Error ? error.message : String(error);
        throw new SaveFailedError(`The browser refused the save: ${reason}`, {
          cause: error,
        });
      }
    },
    load() {
      const text = storage.getItem(key);
      if (text === null) return { kind: "none" };
      try {
        return { kind: "loaded", night: parseSave(text) };
      } catch (error) {
        if (error instanceof SavedNightError) {
          return { kind: "unreadable", error };
        }
        throw error;
      }
    },
  };
}

function parseSave(text: string): Night {
  let file: unknown;
  try {
    file = JSON.parse(text);
  } catch {
    throw damaged("it isn't valid JSON");
  }
  if (!isRecord(file)) throw damaged("it isn't an object");
  if (file.version !== SAVE_VERSION) {
    throw new SavedNightError(
      "unknown-version",
      `The saved night is from a different version of the app (save version ${String(file.version)}, this app reads ${String(SAVE_VERSION)}).`,
    );
  }
  return parseNight(file.night);
}

function parseNight(value: unknown): Night {
  if (!isRecord(value)) throw damaged("the night is missing");
  const { settings, startMinute, dieNames, seed, rounds } = value;
  if (!isRecord(settings)) throw damaged("the settings are missing");
  const { dice, secretChangesPerRound, minutesPerRound, endMinute } = settings;
  if (
    !isWholeNumber(dice) ||
    !isWholeNumber(secretChangesPerRound) ||
    !isWholeNumber(minutesPerRound) ||
    !isWholeNumber(endMinute)
  ) {
    throw damaged("a setting isn't a whole number");
  }
  if (!isWholeNumber(startMinute)) throw damaged("the start time is wrong");
  if (!isWholeNumber(seed)) throw damaged("the seed is wrong");
  if (!isStringList(dieNames) || dieNames.length !== dice) {
    throw damaged("the die names don't match the dice");
  }
  if (!Array.isArray(rounds)) throw damaged("the rounds are missing");
  return {
    settings: { dice, secretChangesPerRound, minutesPerRound, endMinute },
    startMinute,
    dieNames,
    seed,
    rounds: rounds.map((round: unknown) => parseRound(round, dice)),
  };
}

function parseRound(value: unknown, dice: number): RolledRound {
  if (!isRecord(value)) throw damaged("a round is missing");
  const { results } = value;
  if (
    !Array.isArray(results) ||
    results.length !== dice ||
    !results.every(isDieFace)
  ) {
    throw damaged("a round's results are wrong");
  }
  return { results };
}

function damaged(reason: string): SavedNightError {
  return new SavedNightError(
    "damaged",
    `The saved night is damaged (${reason}).`,
  );
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}

function isStringList(value: unknown): value is string[] {
  return (
    Array.isArray(value) && value.every((item) => typeof item === "string")
  );
}

function isWholeNumber(value: unknown): value is number {
  return typeof value === "number" && Number.isInteger(value);
}

function isDieFace(value: unknown): value is DieFace {
  return isWholeNumber(value) && value >= 1 && value <= 6;
}
