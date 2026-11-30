import "./theme.css";
import {
  createNightStore,
  type NightStore,
} from "./adapters/browser-storage/night-store";
import { runNight } from "./adapters/dom-ui/night-app";
import { renderUnreadableSave } from "./adapters/dom-ui/unreadable-save-screen";
import { type Config, GAME_CONFIG, loadConfig } from "./config";
import { createConsoleLogger, logLevelFromQuery } from "./logger";
import { defaultDieNames, type Night, startNight } from "./night/night";
import { withNoUndo } from "./night/undo";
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

function newNight(config: Config): Night {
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
  logger.info("night started", { dice: started.night.settings.dice });
  return started.night;
}

/** localStorage can throw on access when site data is blocked; that is a startup fault, said plainly. */
function browserStore(config: Config): NightStore {
  try {
    return createNightStore(window.localStorage, config.savedNightKey);
  } catch (error) {
    const reason = error instanceof Error ? error.message : String(error);
    throw new StartupError(
      `This browser won't let the page save the night (${reason}). Allow site data and reload.`,
    );
  }
}

function start(): void {
  const config = loadConfig(GAME_CONFIG);
  const root = document.getElementById("app");
  if (root === null) {
    throw new StartupError("index.html has no #app element.");
  }
  const store = browserStore(config);

  const screen = document.createElement("div");
  screen.className = "screen";
  root.append(screen);

  const saved = store.load();
  switch (saved.kind) {
    case "loaded":
      logger.info("night loaded", {
        rounds: saved.state.night.rounds.length,
        undoable: saved.state.earlier.length,
      });
      runNight(screen, saved.state, store, logger, () => newNight(config));
      break;
    case "none":
      runNight(screen, withNoUndo(newNight(config)), store, logger, () =>
        newNight(config),
      );
      break;
    case "unreadable":
      logger.warn("saved night unreadable", { code: saved.error.code });
      renderUnreadableSave(screen, saved.error.message, () => {
        runNight(screen, withNoUndo(newNight(config)), store, logger, () =>
          newNight(config),
        );
      });
      break;
  }
}

try {
  start();
} catch (error) {
  const message = error instanceof Error ? error.message : String(error);
  logger.error("startup failed", { error: message });
  showFatalError(`The page couldn't start: ${message}`);
}
