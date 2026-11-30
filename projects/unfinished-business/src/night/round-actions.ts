/**
 * Actions on the current, rolled round: secret changes and accusations (docs/spec.md, "Secret changes"
 * and "Accusations"). Each names the round it is meant for, so a tap left over from a round that the next
 * roll has closed is refused instead of landing on the new one.
 */
import type { DieFace } from "./dice-roll";
import type { Night, RolledRound } from "./night";
import { isEliminated } from "./die-actions";
import { dieName } from "./queries";
import { type NightResult, refuse } from "./rule-error";
import { changeFor, currentRound, roundTime } from "./rounds";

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
  if (isEliminated(night, action.position)) {
    return eliminatedRefusal(night, action.position);
  }
  const { changes } = open.round;
  const already = changeFor(open.round, action.position) !== undefined;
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
  if (isEliminated(night, action.position)) {
    return eliminatedRefusal(night, action.position);
  }
  const { changes } = open.round;
  if (changeFor(open.round, action.position) === undefined) {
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
  const changed = changeFor(open.round, action.position) !== undefined;
  return withCurrentRound(night, {
    ...open.round,
    accusations: [
      ...open.round.accusations,
      { position: action.position, changed },
    ],
  });
}

function openRound(night: Night, round: number, position: number): OpenRound {
  const current = currentRound(night);
  if (current === undefined) {
    return closed(refuse("nothing-rolled", "Nothing has been rolled yet."));
  }
  const currentNumber = night.rounds.length;
  if (round < currentNumber) {
    return closed(
      refuse(
        "round-closed",
        `The ${roundTime(night, round - 1)} round is closed: the next round has been rolled.`,
      ),
    );
  }
  if (round > currentNumber) {
    return closed(
      refuse(
        "round-not-rolled",
        `The ${roundTime(night, round - 1)} round hasn't been rolled yet.`,
      ),
    );
  }
  // A die with no result this round (not in the night, or later one that didn't roll) can't be changed or accused.
  if (current.results[position] == null) {
    return closed(
      refuse(
        "no-result",
        `${dieName(night, position)} has no result this round.`,
      ),
    );
  }
  return { ok: true, round: current };
}

/** Eliminated after this round's roll: its change, if any, stays as it was. */
function eliminatedRefusal(night: Night, position: number): NightResult {
  return refuse(
    "die-eliminated",
    `${dieName(night, position)} is eliminated: switch it back on to change it.`,
  );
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
