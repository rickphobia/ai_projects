/**
 * The night: its stored shape and the actions that change it (docs/spec.md, "Rules").
 * Pure and DOM-free. Each action takes a night and returns a new night or a typed rule error;
 * the clock, round count and board are derived by queries.ts, never stored twice.
 */
import type { NightSettings } from "../config";
import { formatClockTime, roundCount, roundStartMinute } from "./clock-time";
import { type DieFace, rollDie } from "./dice-roll";
import {
  type AccuseAction,
  accuse,
  type ClearChangeAction,
  clearChange,
  type SetChangeAction,
  setChange,
} from "./round-actions";
import {
  type EliminateAction,
  eliminate,
  isEliminated,
  type RenameAction,
  rename,
  type RestoreAction,
  restore,
} from "./die-actions";
import { type NightResult, refuse } from "./rule-error";
import { scheduleOf } from "./rounds";

export type { NightResult, RuleError, RuleErrorCode } from "./rule-error";
export type {
  AccuseAction,
  ClearChangeAction,
  SetChangeAction,
} from "./round-actions";
export type {
  EliminateAction,
  RenameAction,
  RestoreAction,
} from "./die-actions";

/** The host's secret number for one die in one round. */
export interface SecretChange {
  readonly position: number;
  readonly face: DieFace;
}

/** One accusation and the answer it got when it was made. */
export interface Accusation {
  readonly position: number;
  readonly changed: boolean;
}

export interface RolledRound {
  /** One rolled result per die, by position, before any secret change; null for a die eliminated before the roll. */
  readonly results: readonly (DieFace | null)[];
  /** At most one per die, in the order first made. */
  readonly changes: readonly SecretChange[];
  /** Oldest first. */
  readonly accusations: readonly Accusation[];
}

/** A die switched off (eliminated) or back on. */
export interface DieSwitch {
  readonly position: number;
  readonly on: boolean;
  /** The round it happened in, counted from 1; 0 before the first roll. */
  readonly round: number;
}

export interface Night {
  readonly settings: NightSettings;
  readonly startMinute: number;
  readonly dieNames: readonly string[];
  /** A 32-bit unsigned integer, made once at night start; every result comes from it. */
  readonly seed: number;
  /** Rounds rolled so far, oldest first; the last one is the current round. */
  readonly rounds: readonly RolledRound[];
  /** Every elimination and restore, oldest first; a die's last switch says whether it is out now. */
  readonly switches: readonly DieSwitch[];
  /** True once the host ends the night: the summary shows, and only Undo goes back. */
  readonly ended: boolean;
}

export interface StartNightInput {
  readonly settings: NightSettings;
  readonly startMinute: number;
  readonly dieNames: readonly string[];
  readonly seed: number;
}

export interface RollAction {
  readonly kind: "roll";
}

/** Ends the night: after the last round, or early from the menu. */
export interface EndNightAction {
  readonly kind: "end-night";
}

export type NightAction =
  | RollAction
  | EndNightAction
  | SetChangeAction
  | ClearChangeAction
  | AccuseAction
  | EliminateAction
  | RestoreAction
  | RenameAction;

/** "Die 1", "Die 2" … for a night of `count` dice. */
export function defaultDieNames(count: number): string[] {
  return Array.from(
    { length: count },
    (_, position) => `Die ${String(position + 1)}`,
  );
}

/** Starts a night with nothing rolled. Settings are assumed valid: today they come from the checked config. */
export function startNight(input: StartNightInput): NightResult {
  const { settings, startMinute, dieNames, seed } = input;
  if (dieNames.length !== settings.dice) {
    return refuse(
      "wrong-name-count",
      `The night has ${String(settings.dice)} dice but ${String(dieNames.length)} names.`,
    );
  }
  return {
    ok: true,
    night: {
      settings,
      startMinute,
      dieNames: [...dieNames],
      seed,
      rounds: [],
      switches: [],
      ended: false,
    },
  };
}

export function act(night: Night, action: NightAction): NightResult {
  if (night.ended) {
    return refuse(
      "night-ended",
      "The night is over: Undo brings it back, or start a new night.",
    );
  }
  switch (action.kind) {
    case "roll":
      return roll(night);
    case "end-night":
      return endNight(night);
    case "set-change":
      return setChange(night, action);
    case "clear-change":
      return clearChange(night, action);
    case "accuse":
      return accuse(night, action);
    case "eliminate":
      return eliminate(night, action);
    case "restore":
      return restore(night, action);
    case "rename":
      return rename(night, action);
  }
}

/** Rolls every die for the next round, which becomes the current one and closes the last. */
function roll(night: Night): NightResult {
  const schedule = scheduleOf(night);
  const roundIndex = night.rounds.length;
  if (roundIndex >= roundCount(schedule)) {
    const lastTime = formatClockTime(
      roundStartMinute(schedule, roundIndex - 1),
    );
    return refuse(
      "no-rounds-left",
      `The night's last round (${lastTime}) has already been rolled.`,
    );
  }
  // Skipping an eliminated die leaves every other die's (seed, round, position) roll as it was.
  const results = night.dieNames.map((_, position) =>
    isEliminated(night, position)
      ? null
      : rollDie(night.seed, roundIndex, position),
  );
  return {
    ok: true,
    night: {
      ...night,
      rounds: [...night.rounds, { results, changes: [], accusations: [] }],
    },
  };
}

/** Nothing rolled means nothing to end; the menu disables it then. */
function endNight(night: Night): NightResult {
  if (night.rounds.length === 0) {
    return refuse("nothing-rolled", "Nothing has been rolled yet.");
  }
  return { ok: true, night: { ...night, ended: true } };
}
