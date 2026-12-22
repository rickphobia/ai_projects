/**
 * Checks the mod settings and die names the host types on the new-night screen (docs/spec.md, "Mod settings", "Dice").
 * Pure and DOM-free. A draft may hold anything a form field gives (NaN for an empty number field);
 * every problem comes back named, in plain words, so the screen can block Start and say what to fix.
 */
import type { Config, NightSettings } from "../config";
import { formatClockTime } from "./clock-time";

export const MAX_DIE_NAME_LENGTH = 24;

export type SettingName = keyof NightSettings | "dieName";

export interface SettingProblem {
  readonly setting: SettingName;
  /** Plain words the host can read: which setting, and what it allows. */
  readonly message: string;
}

export type SettingsCheck =
  | {
      readonly ok: true;
      readonly settings: NightSettings;
      readonly dieNames: readonly string[];
    }
  | { readonly ok: false; readonly problems: readonly SettingProblem[] };

/**
 * Valid settings and names come back ready for startNight; otherwise every problem is listed.
 * Names are trimmed, and an empty one becomes "Die N".
 */
export function checkNewNight(
  draft: NightSettings,
  rawDieNames: readonly string[],
  config: Config,
): SettingsCheck {
  const { allowed, startMinute } = config;
  const problems: SettingProblem[] = [];

  const diceOk = checkWhole(problems, "dice", "Dice", draft.dice, allowed.dice);
  // Changes are capped by this night's own dice, so their range is only known once the dice are.
  const changesMax = diceOk
    ? Math.min(allowed.secretChangesPerRound.max, draft.dice)
    : allowed.secretChangesPerRound.max;
  checkWhole(
    problems,
    "secretChangesPerRound",
    "Secret changes per round",
    draft.secretChangesPerRound,
    { min: allowed.secretChangesPerRound.min, max: changesMax },
    diceOk ? ` (no more than the number of dice)` : "",
  );
  checkWhole(
    problems,
    "minutesPerRound",
    "Minutes per round",
    draft.minutesPerRound,
    allowed.minutesPerRound,
  );
  const endMin = Math.max(allowed.endMinute.min, startMinute + 1);
  if (
    !Number.isInteger(draft.endMinute) ||
    draft.endMinute < endMin ||
    draft.endMinute > allowed.endMinute.max
  ) {
    problems.push({
      setting: "endMinute",
      message: `End time must be after ${formatClockTime(startMinute)}, up to ${formatClockTime(allowed.endMinute.max)}, in whole minutes.`,
    });
  }

  const dieNames: string[] = [];
  if (diceOk) {
    for (let position = 0; position < draft.dice; position += 1) {
      const name = dieNameOrDefault(rawDieNames[position] ?? "", position);
      if (name.length > MAX_DIE_NAME_LENGTH) {
        problems.push({
          setting: "dieName",
          message: `Die ${String(position + 1)}'s name is ${String(name.length)} characters; a name is 1 to ${String(MAX_DIE_NAME_LENGTH)}.`,
        });
      }
      dieNames.push(name);
    }
  }

  if (problems.length > 0) return { ok: false, problems };
  return { ok: true, settings: { ...draft }, dieNames };
}

/** A typed name, trimmed; empty means the die's default name, "Die N". */
export function dieNameOrDefault(raw: string, position: number): string {
  const trimmed = raw.trim();
  return trimmed === "" ? `Die ${String(position + 1)}` : trimmed;
}

/** "HH:MM" from a time field (00:00 to 23:59) as minutes after midnight; NaN if it isn't one. */
export function minuteFromTimeField(value: string): number {
  const match = /^(\d{2}):(\d{2})$/.exec(value);
  if (match === null) return Number.NaN;
  const hours = Number(match[1]);
  const minutes = Number(match[2]);
  if (hours > 23 || minutes > 59) return Number.NaN;
  return hours * 60 + minutes;
}

/** The time field's value for a minute after midnight: 360 → "06:00". */
export function timeFieldFromMinute(minute: number): string {
  const hours = String(Math.floor(minute / 60) % 24).padStart(2, "0");
  return `${hours}:${String(minute % 60).padStart(2, "0")}`;
}

function checkWhole(
  problems: SettingProblem[],
  setting: keyof NightSettings,
  label: string,
  value: number,
  range: { readonly min: number; readonly max: number },
  note = "",
): boolean {
  if (Number.isInteger(value) && value >= range.min && value <= range.max) {
    return true;
  }
  problems.push({
    setting,
    message: `${label} must be a whole number from ${String(range.min)} to ${String(range.max)}${note}.`,
  });
  return false;
}
