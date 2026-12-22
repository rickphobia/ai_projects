/**
 * The night's clock: when each round starts, and how a time reads (docs/spec.md, "The night and its rounds").
 * Times are whole minutes after midnight, as in config.ts.
 */

export interface RoundSchedule {
  readonly startMinute: number;
  readonly endMinute: number;
  readonly minutesPerRound: number;
}

/** Rounds start at `start + k × length` for every k whose time is before the end. */
export function roundCount(schedule: RoundSchedule): number {
  const length = schedule.endMinute - schedule.startMinute;
  return Math.max(0, Math.ceil(length / schedule.minutesPerRound));
}

/** The start minute of a round, counted from 0 for the night's first round. */
export function roundStartMinute(
  schedule: RoundSchedule,
  roundIndex: number,
): number {
  return schedule.startMinute + roundIndex * schedule.minutesPerRound;
}

/** 12-hour form, as the table reads it: 0 → "12:00am", 90 → "1:30am", 720 → "12:00pm". */
export function formatClockTime(minute: number): string {
  const hour24 = Math.floor(minute / 60) % 24;
  const hour12 = hour24 % 12 === 0 ? 12 : hour24 % 12;
  const minutes = String(minute % 60).padStart(2, "0");
  return `${String(hour12)}:${minutes}${hour24 < 12 ? "am" : "pm"}`;
}
