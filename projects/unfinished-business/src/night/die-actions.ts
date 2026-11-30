/**
 * Actions on one die that work anytime in the night: eliminating, restoring and renaming
 * (docs/spec.md, "Eliminating" and "Dice"). None of them touches a rolled result.
 */
import type { Night } from "./night";
import { defaultDieName, dieName } from "./queries";
import { type NightResult, refuse } from "./rule-error";

export interface EliminateAction {
  readonly kind: "eliminate";
  readonly position: number;
}

export interface RestoreAction {
  readonly kind: "restore";
  readonly position: number;
}

export interface RenameAction {
  readonly kind: "rename";
  readonly position: number;
  /** As typed; spaces at either end are trimmed, and an empty name goes back to the default. */
  readonly name: string;
}

export const MAX_NAME_LENGTH = 24;

/** True if the die's last switch turned it off. */
export function isEliminated(night: Night, position: number): boolean {
  const last = night.switches
    .filter((entry) => entry.position === position)
    .at(-1);
  return last !== undefined && !last.on;
}

/** Switches a die off from the next roll; this round's result and change stay. */
export function eliminate(night: Night, action: EliminateAction): NightResult {
  return toggle(night, action.position, false);
}

/** Switches a die back on: it rolls again from the next roll. */
export function restore(night: Night, action: RestoreAction): NightResult {
  return toggle(night, action.position, true);
}

/** Two dice may share a name: the night tells them apart by position. */
export function rename(night: Night, action: RenameAction): NightResult {
  const missing = missingDie(night, action.position);
  if (missing !== null) {
    return missing;
  }
  const trimmed = action.name.trim();
  if (trimmed.length > MAX_NAME_LENGTH) {
    return refuse(
      "name-too-long",
      `A die's name can be at most ${String(MAX_NAME_LENGTH)} characters.`,
    );
  }
  const name = trimmed === "" ? defaultDieName(action.position) : trimmed;
  const dieNames = night.dieNames.map((old, position) =>
    position === action.position ? name : old,
  );
  return { ok: true, night: { ...night, dieNames } };
}

function toggle(night: Night, position: number, on: boolean): NightResult {
  const missing = missingDie(night, position);
  if (missing !== null) {
    return missing;
  }
  const name = dieName(night, position);
  if (isEliminated(night, position) !== on) {
    return on
      ? refuse("not-eliminated", `${name} isn't eliminated.`)
      : refuse("already-eliminated", `${name} is already eliminated.`);
  }
  const entry = { position, on, round: night.rounds.length };
  return {
    ok: true,
    night: { ...night, switches: [...night.switches, entry] },
  };
}

function missingDie(night: Night, position: number): NightResult | null {
  return night.dieNames[position] === undefined
    ? refuse("no-such-die", `There is no die ${String(position + 1)} tonight.`)
    : null;
}
