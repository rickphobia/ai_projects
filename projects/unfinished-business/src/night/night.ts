/**
 * The night: its stored shape and the actions that change it (docs/spec.md, "Rules").
 * Pure and DOM-free. Each action takes a night and returns a new night or a typed rule error;
 * the clock, round count and board are derived by queries.ts, never stored twice.
 */
import type { NightSettings } from "../config";
import {
  formatClockTime,
  roundCount,
  type RoundSchedule,
  roundStartMinute,
} from "./clock-time";
import { type DieFace, rollDie } from "./dice-roll";

export interface RolledRound {
  /** One result per die, by position. */
  readonly results: readonly DieFace[];
}

export interface Night {
  readonly settings: NightSettings;
  readonly startMinute: number;
  readonly dieNames: readonly string[];
  /** A 32-bit unsigned integer, made once at night start; every result comes from it. */
  readonly seed: number;
  /** Rounds rolled so far, oldest first; the last one is the current round. */
  readonly rounds: readonly RolledRound[];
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

export type NightAction = RollAction;

export type RuleErrorCode = "wrong-name-count" | "no-rounds-left";

export interface RuleError {
  readonly code: RuleErrorCode;
  /** Plain words the host can read. */
  readonly message: string;
}

export type NightResult =
  | { readonly ok: true; readonly night: Night }
  | { readonly ok: false; readonly error: RuleError };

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
    night: { settings, startMinute, dieNames: [...dieNames], seed, rounds: [] },
  };
}

export function act(night: Night, action: NightAction): NightResult {
  return ACTIONS[action.kind](night);
}

/** Rolls every die for the next round, which becomes the current one. */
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
  const results = night.dieNames.map((_, position) =>
    rollDie(night.seed, roundIndex, position),
  );
  return {
    ok: true,
    night: { ...night, rounds: [...night.rounds, { results }] },
  };
}

/** The parts of a night that fix its round times. */
export function scheduleOf(night: Night): RoundSchedule {
  return {
    startMinute: night.startMinute,
    endMinute: night.settings.endMinute,
    minutesPerRound: night.settings.minutesPerRound,
  };
}

function refuse(code: RuleErrorCode, message: string): NightResult {
  return { ok: false, error: { code, message } };
}

// With one action a switch on `kind` reads as always true to the linter; a map keeps act() total as actions are added.
const ACTIONS: Readonly<
  Record<NightAction["kind"], (night: Night) => NightResult>
> = { roll };
