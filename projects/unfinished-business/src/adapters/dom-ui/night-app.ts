import type { Logger } from "../../logger";
import { act, type Night, type NightAction } from "../../night/night";
import {
  changeSheet,
  clock,
  dieName,
  latestAccusation,
} from "../../night/queries";
import { renderBoard } from "./board-screen";
import { accusationAnswerLayer, changeSheetLayer, dieMenu } from "./die-sheets";
import { renderNightOver } from "./night-over-screen";

/** What is open over the board. */
type Layer =
  | { readonly kind: "none" }
  | { readonly kind: "die-menu"; readonly position: number }
  | { readonly kind: "change-sheet"; readonly position: number }
  | { readonly kind: "answer" };

const NO_LAYER: Layer = { kind: "none" };

/**
 * Runs one night on the page: holds the current night, sends each tap to the night module as an action,
 * and redraws. A refused action is logged and shown to the host; the night stays as it was.
 */
export function runNight(
  screen: HTMLElement,
  firstNight: Night,
  logger: Logger,
): void {
  let night = firstNight;
  let layer: Layer = NO_LAYER;
  let notice: string | null = null;

  const show = (): void => {
    const boardNotice = layer.kind === "none" ? notice : null;
    renderBoard(
      screen,
      night,
      {
        onRoll: () => {
          send({ kind: "roll" }, NO_LAYER);
        },
        onEndNight: endNight,
        onDieTap: (position) => {
          open({ kind: "die-menu", position });
        },
        onDieHold: (position) => {
          open({ kind: "change-sheet", position });
        },
      },
      boardNotice,
    );
    const overlay = layerElement();
    if (overlay !== null) {
      screen.append(overlay);
      overlay.focus();
    }
  };

  function layerElement(): HTMLElement | null {
    switch (layer.kind) {
      case "none":
        return null;
      case "die-menu": {
        const { position } = layer;
        return dieMenu(
          dieName(night, position),
          {
            onAccuse: () => {
              // Before the first roll there is no round 1 yet; the night module refuses it in plain words.
              const round = clock(night).roundNumber ?? 1;
              send({ kind: "accuse", round, position }, { kind: "answer" });
            },
            onClose: close,
          },
          notice,
        );
      }
      case "change-sheet": {
        const { position } = layer;
        const sheet = changeSheet(night, position);
        if (sheet === null) {
          return null;
        }
        return changeSheetLayer(
          sheet,
          {
            onSetChange: (face) => {
              send(
                { kind: "set-change", round: sheet.round, position, face },
                layer,
              );
            },
            onClearChange: () => {
              send(
                { kind: "clear-change", round: sheet.round, position },
                layer,
              );
            },
            onClose: close,
          },
          notice,
        );
      }
      case "answer": {
        const answer = latestAccusation(night);
        return answer === null ? null : accusationAnswerLayer(answer, close);
      }
    }
  }

  function open(next: Layer): void {
    layer = next;
    notice = null;
    show();
  }

  function close(): void {
    open(NO_LAYER);
  }

  /** Sends an action; on success opens `next`, on a refusal stays where it was and shows why. */
  function send(action: NightAction, next: Layer): void {
    const result = act(night, action);
    if (!result.ok) {
      logger.warn(`${action.kind} refused`, { code: result.error.code });
      notice = result.error.message;
      show();
      return;
    }
    night = result.night;
    // Positions only: what a die was changed to is the host's secret, even in the console.
    logger.debug(action.kind, {
      round: night.rounds.length,
      ...("position" in action ? { position: action.position } : {}),
    });
    layer = next;
    notice = null;
    show();
  }

  function endNight(): void {
    logger.info("night over", { rounds: night.rounds.length });
    renderNightOver(screen);
  }

  show();
}
