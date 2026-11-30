import type { Logger } from "../../logger";
import { act, type Night, type NightAction } from "../../night/night";
import { isEliminated, MAX_NAME_LENGTH } from "../../night/die-actions";
import {
  board,
  changeSheet,
  clock,
  dieName,
  latestAccusation,
} from "../../night/queries";
import {
  type NightStore,
  SaveFailedError,
} from "../browser-storage/night-store";
import { renderBoard } from "./board-screen";
import { accusationAnswerLayer, changeSheetLayer, dieMenu } from "./die-sheets";
import { renderNightOver } from "./night-over-screen";

const SAVE_FAILED_NOTICE =
  "This phone couldn't save the night. Keep this tab open: a reload would lose it.";

/** What is open over the board. */
type Layer =
  | { readonly kind: "none" }
  | { readonly kind: "die-menu"; readonly position: number }
  | { readonly kind: "change-sheet"; readonly position: number }
  | { readonly kind: "answer" };

const NO_LAYER: Layer = { kind: "none" };

/**
 * Runs one night on the page: holds the current night, sends each tap to the night module as an action,
 * saves the result, and redraws. A refused action is logged and shown to the host; the night stays as it was.
 * A failed save is logged and shown too, but play goes on.
 */
export function runNight(
  screen: HTMLElement,
  firstNight: Night,
  store: NightStore,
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
          {
            name: dieName(night, position),
            canAccuse: board(night)[position]?.result != null,
            eliminated: isEliminated(night, position),
            maxNameLength: MAX_NAME_LENGTH,
          },
          {
            onAccuse: () => {
              // Before the first roll there is no round 1 yet; the night module refuses it in plain words.
              const round = clock(night).roundNumber ?? 1;
              send({ kind: "accuse", round, position }, { kind: "answer" });
            },
            onEliminate: () => {
              send({ kind: "eliminate", position }, NO_LAYER);
            },
            onRestore: () => {
              send({ kind: "restore", position }, NO_LAYER);
            },
            onRename: (name) => {
              send({ kind: "rename", position, name }, NO_LAYER);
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

  /** Returns a notice for the host if the save failed. */
  function save(after: string): string | null {
    try {
      store.save(night);
      return null;
    } catch (error) {
      if (!(error instanceof SaveFailedError)) throw error;
      logger.warn("save failed", {
        after,
        round: night.rounds.length,
        error: error.message,
      });
      return SAVE_FAILED_NOTICE;
    }
  }

  /** Sends an action and saves; on success opens `next`, on a refusal stays where it was and shows why. */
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
    notice = save(action.kind);
    show();
  }

  function endNight(): void {
    logger.info("night over", { rounds: night.rounds.length });
    renderNightOver(screen);
  }

  notice = save("start");
  show();
}
