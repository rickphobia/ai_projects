import "./theme.css";
import { renderBoard } from "./adapters/dom-ui/board-screen";
import { renderNightOver } from "./adapters/dom-ui/night-over-screen";
import { GAME_CONFIG, loadConfig } from "./config";
import { createConsoleLogger, logLevelFromQuery } from "./logger";
import { act, defaultDieNames, type Night, startNight } from "./night/night";
import { StartupError } from "./startup-error";

const logger = createConsoleLogger(logLevelFromQuery(window.location.search));

function showFatalError(message: string): void {
  const errorBox = document.getElementById("startup-error");
  if (errorBox !== null) {
    errorBox.textContent = message;
    errorBox.hidden = false;
  }
}

/** A fresh 32-bit seed from the browser's crypto source, so nobody can predict the rolls. */
function randomSeed(): number {
  return crypto.getRandomValues(new Uint32Array(1))[0] ?? 0;
}

function start(): void {
  const config = loadConfig(GAME_CONFIG);
  const root = document.getElementById("app");
  if (root === null) {
    throw new StartupError("index.html has no #app element.");
  }
  const started = startNight({
    settings: config.baseNight,
    startMinute: config.startMinute,
    dieNames: defaultDieNames(config.baseNight.dice),
    seed: randomSeed(),
  });
  if (!started.ok) {
    throw new StartupError(
      `The night couldn't start: ${started.error.message}`,
    );
  }

  const screen = document.createElement("div");
  screen.className = "screen";
  root.append(screen);

  let night: Night = started.night;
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
  logger.info("night started", { dice: night.settings.dice });
}

try {
  start();
} catch (error) {
  const message = error instanceof Error ? error.message : String(error);
  logger.error("startup failed", { error: message });
  showFatalError(`The page couldn't start: ${message}`);
}
