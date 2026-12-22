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
  type NightAction,
  startNight,
} from "../../../src/night/night";
import {
  actWithUndo,
  type NightWithUndo,
  UNDO_LIMIT,
  withNoUndo,
} from "../../../src/night/undo";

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

/** Changes die 1 and accuses it and die 2 in the current round. */
function withChangeAndAccusation(night: Night): Night {
  const round = night.rounds.length;
  let current = night;
  for (const action of [
    { kind: "set-change", round, position: 0, face: 4 },
    { kind: "accuse", round, position: 0 },
    { kind: "accuse", round, position: 1 },
  ] as const) {
    const result = act(current, action);
    if (!result.ok) throw new Error(result.error.message);
    current = result.night;
  }
  return current;
}

function playWithUndo(
  state: NightWithUndo,
  ...actions: NightAction[]
): NightWithUndo {
  return actions.reduce((current, action) => {
    const result = actWithUndo(current, action);
    if (!result.ok) throw new Error(result.error.message);
    return result.state;
  }, state);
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

    createNightStore(storage, KEY).save(withNoUndo(night));

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it("round-trips a round's secret changes and accusations", () => {
    const storage = fakeStorage();
    const night = withChangeAndAccusation(nightAfterRolls(2));

    createNightStore(storage, KEY).save(withNoUndo(night));

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it("round-trips eliminations, restores and a round an eliminated die sat out", () => {
    const storage = fakeStorage();
    let night = nightAfterRolls(1);
    for (const action of [
      { kind: "eliminate", position: 0 },
      { kind: "roll" },
      { kind: "eliminate", position: 5 },
      { kind: "restore", position: 0 },
    ] as const) {
      const result = act(night, action);
      if (!result.ok) throw new Error(result.error.message);
      night = result.night;
    }

    createNightStore(storage, KEY).save(withNoUndo(night));

    expect(night.rounds[1]?.results[0]).toBeNull();
    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it("round-trips the undo stack with the night", () => {
    const storage = fakeStorage();
    const state = playWithUndo(
      withNoUndo(nightAfterRolls(0)),
      { kind: "roll" },
      { kind: "set-change", round: 1, position: 2, face: 6 },
      { kind: "accuse", round: 1, position: 2 },
      { kind: "eliminate", position: 3 },
      { kind: "rename", position: 0, name: "Lucky" },
    );

    createNightStore(storage, KEY).save(state);

    expect(state.earlier).toHaveLength(5);
    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state,
    });
  });

  it(`round-trips a full undo stack of ${String(UNDO_LIMIT)} nights`, () => {
    const storage = fakeStorage();
    let state = withNoUndo(nightAfterRolls(0));
    for (let step = 0; step <= UNDO_LIMIT; step++) {
      state = playWithUndo(state, {
        kind: "rename",
        position: 0,
        name: `Name ${String(step)}`,
      });
    }

    createNightStore(storage, KEY).save(state);

    expect(state.earlier).toHaveLength(UNDO_LIMIT);
    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state,
    });
  });

  it("reads a version 3 save, from before undo, with nothing to undo", () => {
    const storage = fakeStorage();
    const night = withChangeAndAccusation(nightAfterRolls(2));
    storage.setItem(KEY, JSON.stringify({ version: 3, night }));

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it("calls a save with no undo stack damaged", () => {
    const storage = fakeStorage();
    storage.setItem(
      KEY,
      JSON.stringify({ version: SAVE_VERSION, night: nightAfterRolls(1) }),
    );
    expect(unreadableCode(storage)).toBe("damaged");
  });

  it("calls a save with a damaged night in the undo stack damaged", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(1);
    storage.setItem(
      KEY,
      JSON.stringify({
        version: SAVE_VERSION,
        night,
        earlier: [{ ...night, seed: "x" }],
      }),
    );
    expect(unreadableCode(storage)).toBe("damaged");
  });

  it("keeps an ended night ended, with Undo still bringing it back", () => {
    const storage = fakeStorage();
    const store = createNightStore(storage, KEY);
    const state = playWithUndo(withNoUndo(nightAfterRolls(2)), {
      kind: "end-night",
    });

    store.save(state);

    expect(store.load()).toEqual({ kind: "loaded", state });
    expect(state.night.ended).toBe(true);
    expect(state.earlier.at(-1)?.ended).toBe(false);
  });

  it("reads a version 4 save, from before a night could end, as not ended", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(2);
    const version4 = JSON.parse(JSON.stringify(night)) as Record<
      string,
      unknown
    >;
    delete version4.ended;
    storage.setItem(
      KEY,
      JSON.stringify({ version: 4, night: version4, earlier: [version4] }),
    );

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: { night, earlier: [night] },
    });
  });

  it("calls a save whose night's end isn't true or false damaged", () => {
    const storage = fakeStorage();
    const night = { ...nightAfterRolls(1), ended: "yes" };
    storage.setItem(
      KEY,
      JSON.stringify({ version: SAVE_VERSION, night, earlier: [] }),
    );
    expect(unreadableCode(storage)).toBe("damaged");
  });

  it("reads a version 2 save, from before eliminations, with every die on", () => {
    const storage = fakeStorage();
    const night = withChangeAndAccusation(nightAfterRolls(2));
    const version2 = JSON.parse(JSON.stringify(night)) as Record<
      string,
      unknown
    >;
    delete version2.switches;
    storage.setItem(KEY, JSON.stringify({ version: 2, night: version2 }));

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it("calls a save with an elimination after the last rolled round damaged", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(1);
    const broken = {
      ...night,
      switches: [{ position: 0, on: false, round: 2 }],
    };
    storage.setItem(
      KEY,
      JSON.stringify({ version: SAVE_VERSION, night: broken, earlier: [] }),
    );

    const loaded = createNightStore(storage, KEY).load();

    expect(loaded.kind).toBe("unreadable");
  });

  it("reads a version 1 save, from before secret changes, as rounds with none", () => {
    const storage = fakeStorage();
    const night = nightAfterRolls(3);
    const version1 = {
      ...night,
      rounds: night.rounds.map((round) => ({ results: round.results })),
    };
    storage.setItem(KEY, JSON.stringify({ version: 1, night: version1 }));

    expect(createNightStore(storage, KEY).load()).toEqual({
      kind: "loaded",
      state: withNoUndo(night),
    });
  });

  it.each([
    ["a change to 7", { changes: [{ position: 0, face: 7 }] }],
    [
      "a change on a die that isn't there",
      { changes: [{ position: 16, face: 2 }] },
    ],
    [
      "two changes on one die",
      {
        changes: [
          { position: 0, face: 2 },
          { position: 0, face: 3 },
        ],
      },
    ],
    [
      "more changes than the night allows",
      {
        changes: [
          { position: 0, face: 2 },
          { position: 1, face: 2 },
          { position: 2, face: 2 },
        ],
      },
    ],
    [
      "an answer that isn't true or false",
      { accusations: [{ position: 0, changed: "yes" }] },
    ],
    [
      "an accusation on a die that isn't there",
      { accusations: [{ position: -1, changed: false }] },
    ],
    ["missing changes", { changes: undefined }],
  ])("calls a round with %s damaged", (_, roundPatch) => {
    const storage = fakeStorage();
    const night = nightAfterRolls(1);
    const round = { ...night.rounds[0], ...roundPatch };
    storage.setItem(
      KEY,
      JSON.stringify({
        version: SAVE_VERSION,
        night: { ...night, rounds: [round] },
        earlier: [],
      }),
    );
    expect(unreadableCode(storage)).toBe("damaged");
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
      JSON.stringify({ version: SAVE_VERSION, night: broken, earlier: [] }),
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
      createNightStore(storage, KEY).save(withNoUndo(nightAfterRolls(0)));
    }).toThrow(SaveFailedError);
  });
});
