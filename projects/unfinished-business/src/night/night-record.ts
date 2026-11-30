/**
 * The night's record, derived from a night (docs/spec.md, "Round log" and "Summary").
 * The round log is what the table saw, so it has no field that could carry a secret change or an accusation.
 * The summary is the reveal at the end, and has them all.
 */
import type { DieFace } from "./dice-roll";
import type { Night } from "./night";
import { dieName } from "./queries";
import { changeFor, roundTime, shownResult } from "./rounds";

export interface LoggedDie {
  readonly name: string;
  /** The number the table saw (a change applied, unmarked); null if it didn't roll. */
  readonly result: DieFace | null;
  /** Didn't roll this round, or was eliminated by the round's end. */
  readonly out: boolean;
}

export interface LoggedRound {
  readonly time: string;
  readonly dice: readonly LoggedDie[];
}

export interface SummaryDie {
  readonly name: string;
  /** Null if it didn't roll this round. */
  readonly rolled: DieFace | null;
  /** What the table saw: the secret number if changed, else the rolled one. */
  readonly shown: DieFace | null;
  readonly changed: boolean;
}

export interface SummaryRound {
  readonly time: string;
  readonly dice: readonly SummaryDie[];
}

export interface SummaryAccusation {
  /** Counted from 1. */
  readonly round: number;
  readonly time: string;
  readonly name: string;
  readonly changed: boolean;
}

export interface SummarySwitch {
  /** Counted from 1; 0 before the first roll. */
  readonly round: number;
  readonly time: string;
  readonly name: string;
  /** False for an elimination, true for a restore. */
  readonly on: boolean;
}

export interface SummaryTotals {
  readonly changes: number;
  readonly accusations: number;
  /** Accusations whose answer was "Changed". */
  readonly caught: number;
}

export interface Summary {
  /** Oldest first. */
  readonly rounds: readonly SummaryRound[];
  readonly accusations: readonly SummaryAccusation[];
  readonly switches: readonly SummarySwitch[];
  readonly totals: SummaryTotals;
}

/** Rounds rolled so far, newest first, as the table saw them. */
export function roundLog(night: Night): LoggedRound[] {
  return night.rounds
    .map((round, index) => ({
      time: roundTime(night, index),
      dice: night.dieNames.map((_, position) => {
        const result = shownResult(round, position);
        return {
          name: dieName(night, position),
          result,
          out: result === null || offAtEndOf(night, index + 1, position),
        };
      }),
    }))
    .reverse();
}

export function summary(night: Night): Summary {
  const rounds = night.rounds.map((round, index) => ({
    time: roundTime(night, index),
    dice: night.dieNames.map((_, position) => {
      const rolled = round.results[position] ?? null;
      const change = changeFor(round, position);
      return {
        name: dieName(night, position),
        rolled,
        shown: change?.face ?? rolled,
        changed: change !== undefined,
      };
    }),
  }));
  const accusations = night.rounds.flatMap((round, index) =>
    round.accusations.map((accusation) => ({
      round: index + 1,
      time: roundTime(night, index),
      name: dieName(night, accusation.position),
      changed: accusation.changed,
    })),
  );
  const switches = night.switches.map((entry) => ({
    round: entry.round,
    time:
      entry.round === 0
        ? "before the first roll"
        : roundTime(night, entry.round - 1),
    name: dieName(night, entry.position),
    on: entry.on,
  }));
  return {
    rounds,
    accusations,
    switches,
    totals: {
      changes: night.rounds.reduce(
        (sum, round) => sum + round.changes.length,
        0,
      ),
      accusations: accusations.length,
      caught: accusations.filter((accusation) => accusation.changed).length,
    },
  };
}

/** Whether the die's last switch up to round `roundNumber` (counted from 1) turned it off. */
function offAtEndOf(
  night: Night,
  roundNumber: number,
  position: number,
): boolean {
  const last = night.switches
    .filter(
      (entry) => entry.position === position && entry.round <= roundNumber,
    )
    .at(-1);
  return last !== undefined && !last.on;
}
