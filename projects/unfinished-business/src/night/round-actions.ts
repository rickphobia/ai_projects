/**
 * Actions on the current, rolled round: secret changes and accusations (docs/spec.md, "Secret changes"
 * and "Accusations"). Each names the round it is meant for, so a tap left over from a round that the next
 * roll has closed is refused instead of landing on the new one.
 */
import { formatClockTime, roundStartMinute } from "./clock-time";
import type { DieFace } from "./dice-roll";
import type { Night, RolledRound } from "./night";
import { type NightResult, refuse } from "./rule-error";
import { scheduleOf } from "./schedule";

export interface SetChangeAction {
  readonly kind: "set-change";
  /** Counted from 1, as the clock shows it. */
  readonly round: number;
  readonly position: number;
  readonly face: DieFace;
}

export interface ClearChangeAction {
  readonly kind: "clear-change";
  readonly round: number;
  readonly position: number;
}

export interface AccuseAction {
  readonly kind: "accuse";
  readonly round: number;
  readonly position: number;
}

type OpenRound =
  | { readonly ok: true; readonly round: RolledRound }
  | { readonly ok: false; readonly refusal: NightResult };

/** A new number for one die this round. Re-changing a die stays one change; any face counts, even the rolled one. */
export function setChange(night: Night, action: SetChangeAction): NightResult {
  const open = openRound(night, action.round, action.position);
  if (!open.ok) {
    return open.refusal;
  }
  const { changes } = open.round;
  const already = changes.some((change) => change.position === action.position);
  const limit = night.settings.secretChangesPerRound;
  if (!already && changes.length >= limit) {
    return refuse(
      "change-limit-reached",
      limit === 0
        ? "This night allows no secret changes."
        : `No secret changes left this round: the limit is ${String(limit)}.`,
    );
  }
  const change = { position: action.position, face: action.face };
  const nextChanges = already
    ? changes.map((old) => (old.position === action.position ? change : old))
    : [...changes, change];
  return withCurrentRound(night, { ...open.round, changes: nextChanges });
}

/** Puts a die back to its rolled number and frees its change for another die. */
export function clearChange(
  night: Night,
  action: ClearChangeAction,
): NightResult {
  const open = openRound(night, action.round, action.position);
  if (!open.ok) {
    return open.refusal;
  }
  const { changes } = open.round;
  if (!changes.some((change) => change.position === action.position)) {
    return refuse(
      "not-changed",
      `${dieName(night, action.position)} has no secret change to clear.`,
    );
  }
  return withCurrentRound(night, {
    ...open.round,
    changes: changes.filter((change) => change.position !== action.position),
  });
}

/** Records the answer as it stands now; clearing the change later doesn't rewrite it. */
export function accuse(night: Night, action: AccuseAction): NightResult {
  const open = openRound(night, action.round, action.position);
  if (!open.ok) {
    return open.refusal;
  }
  const changed = open.round.changes.some(
    (change) => change.position === action.position,
  );
  return withCurrentRound(night, {
    ...open.round,
    accusations: [
      ...open.round.accusations,
      { position: action.position, changed },
    ],
  });
}

function openRound(night: Night, round: number, position: number): OpenRound {
  const current = night.rounds.at(-1);
  if (current === undefined) {
    return closed(refuse("nothing-rolled", "Nothing has been rolled yet."));
  }
  const currentNumber = night.rounds.length;
  if (round < currentNumber) {
    return closed(
      refuse(
        "round-closed",
        `The ${roundTime(night, round)} round is closed: the next round has been rolled.`,
      ),
    );
  }
  if (round > currentNumber) {
    return closed(
      refuse(
        "round-not-rolled",
        `The ${roundTime(night, round)} round hasn't been rolled yet.`,
      ),
    );
  }
  if (
    !Number.isInteger(position) ||
    position < 0 ||
    position >= night.dieNames.length
  ) {
    return closed(
      refuse("unknown-die", `There is no die ${String(position + 1)} tonight.`),
    );
  }
  return { ok: true, round: current };
}

function closed(refusal: NightResult): OpenRound {
  return { ok: false, refusal };
}

function withCurrentRound(night: Night, round: RolledRound): NightResult {
  return {
    ok: true,
    night: { ...night, rounds: [...night.rounds.slice(0, -1), round] },
  };
}

function roundTime(night: Night, round: number): string {
  return formatClockTime(roundStartMinute(scheduleOf(night), round - 1));
}

function dieName(night: Night, position: number): string {
  return night.dieNames[position] ?? `Die ${String(position + 1)}`;
}
