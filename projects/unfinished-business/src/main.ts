import "./theme.css";
import { runNight } from "./adapters/dom-ui/night-app";
import { GAME_CONFIG, loadConfig } from "./config";
import { createConsoleLogger, logLevelFromQuery } from "./logger";
import { defaultDieNames, startNight } from "./night/night";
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
  const seed = crypto.getRandomValues(new Uint32Array(1))[0];
  if (seed === undefined) {
    throw new StartupError("The browser's crypto source gave no random seed.");
  }
  return seed;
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

  runNight(screen, started.night, logger);
  logger.info("night started", { dice: started.night.settings.dice });
}

try {
  start();
} catch (error) {
  const message = error instanceof Error ? error.message : String(error);
  logger.error("startup failed", { error: message });
  showFatalError(`The page couldn't start: ${message}`);
}
