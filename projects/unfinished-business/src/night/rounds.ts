/** Reading a night's rounds: their times, the current one, and one die's secret change in a round. */
import {
  formatClockTime,
  type RoundSchedule,
  roundStartMinute,
} from "./clock-time";
import type { Night, RolledRound, SecretChange } from "./night";

/** The parts of a night that fix its round times. */
export function scheduleOf(night: Night): RoundSchedule {
  return {
    startMinute: night.startMinute,
    endMinute: night.settings.endMinute,
    minutesPerRound: night.settings.minutesPerRound,
  };
}

/** A round's clock time, e.g. "1:30am"; `roundIndex` counts from 0. */
export function roundTime(night: Night, roundIndex: number): string {
  return formatClockTime(roundStartMinute(scheduleOf(night), roundIndex));
}

/** The last rolled round, or undefined before the first roll. */
export function currentRound(night: Night): RolledRound | undefined {
  return night.rounds.at(-1);
}

export function changeFor(
  round: RolledRound,
  position: number,
): SecretChange | undefined {
  return round.changes.find((change) => change.position === position);
}
