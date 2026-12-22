/**
 * Saves and loads the night and its undo stack in the browser's storage under one versioned key
 * (docs/spec.md, "Storage adapter").
 * The night module never touches storage: the app shell calls save() after every action and load() at startup.
 * Loading checks the version and the night's shape, so a damaged or incompatible save gives a typed error
 * instead of a broken board.
 */
import type { DieFace } from "../../night/dice-roll";
import type {
  Accusation,
  DieSwitch,
  Night,
  RolledRound,
  SecretChange,
} from "../../night/night";
import type { NightWithUndo } from "../../night/undo";

/**
 * Bump when the saved shape changes; a save with an unknown version is refused, never guessed at.
 * Version 1 (ticket 03) had no secret changes or accusations, and versions 1 and 2 had no eliminations;
 * they still read, as rounds with none and every die on. Versions 1 to 3 had no undo stack; they read with
 * nothing to undo. Versions 1 to 4 couldn't end a night; they read as not ended.
 */
export const SAVE_VERSION = 5;
const READABLE_VERSIONS: readonly unknown[] = [1, 2, 3, 4, SAVE_VERSION];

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
  | { readonly kind: "loaded"; readonly state: NightWithUndo }
  | { readonly kind: "unreadable"; readonly error: SavedNightError };

export interface NightStore {
  /** Throws SaveFailedError if the browser refuses the write. */
  save(state: NightWithUndo): void;
  load(): LoadResult;
}

interface SavedFile {
  readonly version: number;
  readonly night: Night;
  readonly earlier: readonly Night[];
}

export function createNightStore(
  storage: KeyValueStorage,
  key: string,
): NightStore {
  return {
    save({ night, earlier }) {
      const file: SavedFile = { version: SAVE_VERSION, night, earlier };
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
        return { kind: "loaded", state: parseSave(text) };
      } catch (error) {
        if (error instanceof SavedNightError) {
          return { kind: "unreadable", error };
        }
        throw error;
      }
    },
  };
}

function parseSave(text: string): NightWithUndo {
  let file: unknown;
  try {
    file = JSON.parse(text);
  } catch {
    throw damaged("it isn't valid JSON");
  }
  if (!isRecord(file)) throw damaged("it isn't an object");
  if (!READABLE_VERSIONS.includes(file.version)) {
    throw new SavedNightError(
      "unknown-version",
      `The saved night is from a different version of the app (save version ${String(file.version)}, this app reads ${String(SAVE_VERSION)}).`,
    );
  }
  const version = file.version as number;
  const night = parseNight(file.night, version);
  if (version < 4) return { night, earlier: [] };
  if (!Array.isArray(file.earlier)) throw damaged("the undo stack is missing");
  const earlier = file.earlier.map((entry: unknown) =>
    parseNight(entry, version),
  );
  return { night, earlier };
}

function parseNight(value: unknown, version: number): Night {
  const beforeChanges = version === 1;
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
  const switches =
    version < 3 ? [] : parseSwitches(value.switches, dice, rounds.length);
  const ended = version < 5 ? false : value.ended;
  if (typeof ended !== "boolean") throw damaged("the night's end is wrong");
  return {
    settings: { dice, secretChangesPerRound, minutesPerRound, endMinute },
    startMinute,
    dieNames,
    seed,
    rounds: rounds.map((round: unknown) =>
      parseRound(round, dice, secretChangesPerRound, beforeChanges),
    ),
    switches,
    ended,
  };
}

function parseRound(
  value: unknown,
  dice: number,
  changeLimit: number,
  beforeChanges: boolean,
): RolledRound {
  if (!isRecord(value)) throw damaged("a round is missing");
  const { results } = value;
  if (
    !Array.isArray(results) ||
    results.length !== dice ||
    !results.every((result) => result === null || isDieFace(result))
  ) {
    throw damaged("a round's results are wrong");
  }
  if (beforeChanges) return { results, changes: [], accusations: [] };
  return {
    results,
    changes: parseChanges(value.changes, dice, changeLimit),
    accusations: parseAccusations(value.accusations, dice),
  };
}

function parseChanges(
  value: unknown,
  dice: number,
  limit: number,
): SecretChange[] {
  if (!Array.isArray(value)) throw damaged("a round's changes are missing");
  const changes = value.map((change: unknown): SecretChange => {
    if (
      !isRecord(change) ||
      !isPosition(change.position, dice) ||
      !isDieFace(change.face)
    ) {
      throw damaged("a secret change is wrong");
    }
    return { position: change.position, face: change.face };
  });
  const dieCount = new Set(changes.map((change) => change.position)).size;
  if (dieCount !== changes.length || changes.length > limit) {
    throw damaged("a round has more secret changes than the rules allow");
  }
  return changes;
}

function parseAccusations(value: unknown, dice: number): Accusation[] {
  if (!Array.isArray(value)) {
    throw damaged("a round's accusations are missing");
  }
  return value.map((accusation: unknown): Accusation => {
    if (
      !isRecord(accusation) ||
      !isPosition(accusation.position, dice) ||
      typeof accusation.changed !== "boolean"
    ) {
      throw damaged("an accusation is wrong");
    }
    return { position: accusation.position, changed: accusation.changed };
  });
}

function parseSwitches(
  value: unknown,
  dice: number,
  roundsRolled: number,
): DieSwitch[] {
  if (!Array.isArray(value)) throw damaged("the eliminations are missing");
  return value.map((entry: unknown): DieSwitch => {
    if (
      !isRecord(entry) ||
      !isPosition(entry.position, dice) ||
      typeof entry.on !== "boolean" ||
      !isWholeNumber(entry.round) ||
      entry.round < 0 ||
      entry.round > roundsRolled
    ) {
      throw damaged("an elimination is wrong");
    }
    return { position: entry.position, on: entry.on, round: entry.round };
  });
}

function isPosition(value: unknown, dice: number): value is number {
  return isWholeNumber(value) && value >= 0 && value < dice;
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
