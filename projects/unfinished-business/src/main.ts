import "./theme.css";
import { renderTitleScreen } from "./adapters/dom-ui/title-screen";
import { GAME_CONFIG, loadConfig } from "./config";
import { createConsoleLogger, logLevelFromQuery } from "./logger";
import { StartupError } from "./startup-error";

const logger = createConsoleLogger(logLevelFromQuery(window.location.search));

function showFatalError(message: string): void {
  const errorBox = document.getElementById("startup-error");
  if (errorBox !== null) {
    errorBox.textContent = message;
    errorBox.hidden = false;
  }
}

function start(): void {
  const config = loadConfig(GAME_CONFIG);
  const root = document.getElementById("app");
  if (root === null) {
    throw new StartupError("index.html has no #app element.");
  }
  renderTitleScreen(root, config.baseNight);
  logger.info("page ready", { dice: config.baseNight.dice });
}

try {
  start();
} catch (error) {
  const message = error instanceof Error ? error.message : String(error);
  logger.error("startup failed", { error: message });
  showFatalError(`The page couldn't start: ${message}`);
}
