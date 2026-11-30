import type { RoundSchedule } from "./clock-time";
import type { Night } from "./night";

/** The parts of a night that fix its round times. */
export function scheduleOf(night: Night): RoundSchedule {
  return {
    startMinute: night.startMinute,
    endMinute: night.settings.endMinute,
    minutesPerRound: night.settings.minutesPerRound,
  };
}
