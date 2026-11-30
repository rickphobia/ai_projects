import type { Logger } from "../../logger";
import { act, type Night } from "../../night/night";
import { renderBoard } from "./board-screen";
import { renderNightOver } from "./night-over-screen";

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

  const show = (notice: string | null = null): void => {
    renderBoard(screen, night, { onRoll: roll, onEndNight: endNight }, notice);
  };

  function roll(): void {
    const result = act(night, { kind: "roll" });
    if (!result.ok) {
      logger.warn("roll refused", { code: result.error.code });
      show(result.error.message);
      return;
    }
    night = result.night;
    logger.debug("rolled", { round: night.rounds.length });
    show();
  }

  function endNight(): void {
    logger.info("night over", { rounds: night.rounds.length });
    renderNightOver(screen);
  }

  show();
}
