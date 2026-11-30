/** What the screens show, derived from a night. Nothing here changes the night. */
import { formatClockTime, roundCount, roundStartMinute } from "./clock-time";
import type { DieFace } from "./dice-roll";
import { type Night, scheduleOf } from "./night";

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
  /** This round's result; null before the first roll. */
  readonly result: DieFace | null;
}

export function roundsTotal(night: Night): number {
  return roundCount(scheduleOf(night));
}

export function clock(night: Night): Clock {
  const rolled = night.rounds.length;
  const schedule = scheduleOf(night);
  return {
    time: formatClockTime(roundStartMinute(schedule, Math.max(0, rolled - 1))),
    roundNumber: rolled === 0 ? null : rolled,
    roundsTotal: roundCount(schedule),
  };
}

/** The time of the round the next roll starts, or null once the last round is rolled. */
export function nextRoundTime(night: Night): string | null {
  const schedule = scheduleOf(night);
  const next = night.rounds.length;
  return next < roundCount(schedule)
    ? formatClockTime(roundStartMinute(schedule, next))
    : null;
}

export function board(night: Night): BoardDie[] {
  const current = night.rounds.at(-1);
  return night.dieNames.map((name, position) => ({
    position,
    name,
    result: current?.results[position] ?? null,
  }));
}
