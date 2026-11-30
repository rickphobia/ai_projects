/** The night's rule errors: typed so callers can tell them apart, with plain words for the host. */
import type { Night } from "./night";

export type RuleErrorCode =
  | "wrong-name-count"
  | "no-rounds-left"
  | "nothing-rolled"
  | "round-closed"
  | "round-not-rolled"
  | "no-result"
  | "change-limit-reached"
  | "not-changed"
  | "die-eliminated"
  | "already-eliminated"
  | "not-eliminated"
  | "no-such-die"
  | "name-too-long"
  | "night-ended";

export interface RuleError {
  readonly code: RuleErrorCode;
  /** Plain words the host can read. */
  readonly message: string;
}

export type NightResult =
  | { readonly ok: true; readonly night: Night }
  | { readonly ok: false; readonly error: RuleError };

export function refuse(code: RuleErrorCode, message: string): NightResult {
  return { ok: false, error: { code, message } };
}
