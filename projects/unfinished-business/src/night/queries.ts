/** What the screens show, derived from a night. Nothing here changes the night. */
import { formatClockTime, roundCount, roundStartMinute } from "./clock-time";
import type { DieFace } from "./dice-roll";
import type { Night, RolledRound } from "./night";
import { scheduleOf } from "./schedule";

export interface Clock {
  /** The current round's time, or the night's start time before the first roll. */
  readonly time: string;
  /** Counted from 1; null before the first roll. */
  readonly roundNumber: number | null;
  readonly roundsTotal: number;
}

export interface BoardDie {
  readonly position: number;
  readonly name: string;
  /** This round's number as the table sees it (a secret change applied, unmarked); null before the first roll. */
  readonly result: DieFace | null;
}

/** What only the host's change sheet sees for one die in the current round. */
export interface ChangeSheet {
  /** Counted from 1: the round the sheet's actions are for. */
  readonly round: number;
  readonly time: string;
  readonly position: number;
  readonly name: string;
  readonly rolled: DieFace;
  /** The secret number, or null if this die isn't changed. */
  readonly changedTo: DieFace | null;
  readonly changesLeft: number;
  readonly changesPerRound: number;
  /** False once the limit is used on other dice; a die already changed can always be re-changed. */
  readonly canChange: boolean;
}

export interface AccusationAnswer {
  readonly position: number;
  readonly name: string;
  readonly changed: boolean;
}

export function roundsTotal(night: Night): number {
  return roundCount(scheduleOf(night));
}

export function clock(night: Night): Clock {
  const rolled = night.rounds.length;
  return {
    time: roundTime(night, Math.max(0, rolled - 1)),
    roundNumber: rolled === 0 ? null : rolled,
    roundsTotal: roundsTotal(night),
  };
}

/** The time of the round the next roll starts, or null once the last round is rolled. */
export function nextRoundTime(night: Night): string | null {
  const next = night.rounds.length;
  return next < roundsTotal(night) ? roundTime(night, next) : null;
}

export function board(night: Night): BoardDie[] {
  const current = night.rounds.at(-1);
  return night.dieNames.map((name, position) => ({
    position,
    name,
    result: current === undefined ? null : shownResult(current, position),
  }));
}

/** Secret changes still free in the current round; the full limit before the first roll. */
export function changesLeft(night: Night): number {
  const used = night.rounds.at(-1)?.changes.length ?? 0;
  return night.settings.secretChangesPerRound - used;
}

/** The change sheet for one die, or null before the first roll or for a position with no die. */
export function changeSheet(
  night: Night,
  position: number,
): ChangeSheet | null {
  const current = night.rounds.at(-1);
  const name = night.dieNames[position];
  const rolled = current?.results[position];
  if (current === undefined || name === undefined || rolled === undefined) {
    return null;
  }
  const changedTo =
    current.changes.find((change) => change.position === position)?.face ??
    null;
  const left = changesLeft(night);
  return {
    round: night.rounds.length,
    time: roundTime(night, night.rounds.length - 1),
    position,
    name,
    rolled,
    changedTo,
    changesLeft: left,
    changesPerRound: night.settings.secretChangesPerRound,
    canChange: changedTo !== null || left > 0,
  };
}

/** The answer to the current round's latest accusation, or null if it has none. */
export function latestAccusation(night: Night): AccusationAnswer | null {
  const latest = night.rounds.at(-1)?.accusations.at(-1);
  if (latest === undefined) {
    return null;
  }
  return {
    position: latest.position,
    name: night.dieNames[latest.position] ?? "",
    changed: latest.changed,
  };
}

function shownResult(round: RolledRound, position: number): DieFace | null {
  const change = round.changes.find((made) => made.position === position);
  return change?.face ?? round.results[position] ?? null;
}

function roundTime(night: Night, roundIndex: number): string {
  return formatClockTime(roundStartMinute(scheduleOf(night), roundIndex));
}
