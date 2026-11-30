import { describe, expect, it } from "vitest";
import {
  createNightStore,
  type KeyValueStorage,
  SAVE_VERSION,
  SaveFailedError,
  SavedNightError,
} from "../../../src/adapters/browser-storage/night-store";
import { GAME_CONFIG } from "../../../src/config";
import {
  act,
  defaultDieNames,
  type Night,
  startNight,
} from "../../../src/night/night";

const KEY = "test/night";

function fakeStorage(): KeyValueStorage {
  const items = new Map<string, string>();
  return {
    getItem: (key) => items.get(key) ?? null,
    setItem: (key, value) => {
      items.set(key, value);
    },
  };
}

function nightAfterRolls(rolls: number): Night {
  const started = startNight({
    settings: GAME_CONFIG.baseNight,
    startMinute: GAME_CONFIG.startMinute,
    dieNames: defaultDieNames(GAME_CONFIG.baseNight.dice),
    seed: 123456789,
  });
  if (!started.ok) throw new Error(started.error.message);
  let night = started.night;
  for (let round = 0; round < rolls; round++) {
    const rolled = act(night, { kind: "roll" });
    if (!rolled.ok) throw new Error(rolled.error.message);
    night = rolled.night;
  }
  return night;
}

function unreadableCode(storage: KeyValueStorage): string {
  const result = createNightStore(storage, KEY).load();
  if (result.kind !== "unreadable") throw new Error(`got ${result.kind}`);
  expect(result.error).toBeInstanceOf(SavedNightError);
  return result.error.code;
}

describe("night store", () => {
  it("loads nothing when no night is saved", () => {
    expect(createNightStore(fakeStorage(), KEY).load()).toEqual({
      kind: "none",
    });
  });

  it("round-trips a night mid-way through", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(5);

    createNightStore(storage, KEY).save(night);

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      night,
    });
  });

  it("calls damaged JSON damaged", () => {
    const storage = fakeStorage();
    storage.setItem(KEY, "{not json");
    expect(unreadableCode(storage)).toBe("damaged");
  });

  it("calls a save with an impossible die result damaged", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(1);
    const results = [7, ...(night.rounds[0]?.results.slice(1) ?? [])];
    const broken = { ...night, rounds: [{ results }] };
    storage.setItem(
      KEY,
      JSON.stringify({ version: SAVE_VERSION, night: broken }),
    );
    expect(unreadableCode(storage)).toBe("damaged");
  });

  it("refuses an unknown version", () => {
    const storage = fakeStorage();
    storage.setItem(
      KEY,
      JSON.stringify({ version: SAVE_VERSION + 1, night: nightAfterRolls(1) }),
    );
    expect(unreadableCode(storage)).toBe("unknown-version");
  });

  it("turns a refused write into a SaveFailedError", () => {
    const storage: KeyValueStorage = {
      getItem: () => null,
      setItem: () => {
        throw new Error("QuotaExceededError");
      },
    };
    expect(() => {
      createNightStore(storage, KEY).save(nightAfterRolls(0));
    }).toThrow(SaveFailedError);
  });
});
