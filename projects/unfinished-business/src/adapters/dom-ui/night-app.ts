import type { Logger } from "../../logger";
import { act, type Night } from "../../night/night";
import {
  type NightStore,
  SaveFailedError,
} from "../browser-storage/night-store";
import { renderBoard } from "./board-screen";
import { renderNightOver } from "./night-over-screen";

const SAVE_FAILED_NOTICE =
  "This phone couldn't save the night. Keep this tab open: a reload would lose it.";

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
  /** Gets the night as it now stands, so "Back to the night" returns to the latest round. */
  onNewNight: (current: Night) => void,
): void {
  let night = firstNight;
  const newNight = (): void => {
    onNewNight(night);
  };

  const show = (notice: string | null = null): void => {
    renderBoard(
      screen,
      night,
      { onRoll: roll, onEndNight: endNight, onNewNight: newNight },
      notice,
    );
  };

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

  function roll(): void {
    const result = act(night, { kind: "roll" });
    if (!result.ok) {
      logger.warn("roll refused", { code: result.error.code });
      show(result.error.message);
      return;
    }
    night = result.night;
    logger.debug("rolled", { round: night.rounds.length });
    show(save("roll"));
  }

  function endNight(): void {
    logger.info("night over", { rounds: night.rounds.length });
    renderNightOver(screen);
  }

  show(save("start"));
}
