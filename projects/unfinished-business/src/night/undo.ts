/**
 * Undo (docs/spec.md, "Undo"): a stack of whole earlier nights, one per action, popped one at a time.
 * A night is small, so a snapshot per action is simpler than reversing each kind of action.
 * Rolls come from (seed, round, position), so rolling again after an undone roll gives the same numbers.
 */
import { act, type Night, type NightAction } from "./night";
import type { RuleError } from "./rule-error";

/** Bounds the stack, and so the save, on a long night: older actions can no longer be undone. */
export const UNDO_LIMIT = 500;

export interface NightWithUndo {
  readonly night: Night;
  /** The nights before each action still undoable, oldest first; the last one is what Undo returns to. */
  readonly earlier: readonly Night[];
}

export type UndoableResult =
  | { readonly ok: true; readonly state: NightWithUndo }
  | { readonly ok: false; readonly error: RuleError };

export function withNoUndo(night: Night): NightWithUndo {
  return { night, earlier: [] };
}

/** Applies the action; on success the night before it goes on the stack. A refusal leaves both as they were. */
export function actWithUndo(
  state: NightWithUndo,
  action: NightAction,
): UndoableResult {
  const result = act(state.night, action);
  if (!result.ok) return result;
  const earlier = [...state.earlier, state.night].slice(-UNDO_LIMIT);
  return { ok: true, state: { night: result.night, earlier } };
}

export function canUndo(state: NightWithUndo): boolean {
  return state.earlier.length > 0;
}

/** The night before the last action, or null when there is nothing to undo. There is no redo. */
export function undo(state: NightWithUndo): NightWithUndo | null {
  const previous = state.earlier.at(-1);
  if (previous === undefined) return null;
  return { night: previous, earlier: state.earlier.slice(0, -1) };
}
