import type { Night } from "../../night/night";
import { board, clock, nextRoundTime } from "../../night/queries";

export interface BoardHandlers {
  readonly onRoll: () => void;
  readonly onEndNight: () => void;
  readonly onNewNight: () => void;
}

/**
 * The board: the clock card, one card per die, and the big button that rolls the next round
 * (or ends the night after the last one). It reads queries and sends actions; it holds no rules.
 * `notice` is a rule error to show the host, if the last action was refused.
 */
export function renderBoard(
  screen: HTMLElement,
  night: Night,
  handlers: BoardHandlers,
  notice: string | null = null,
): void {
  const nextTime = nextRoundTime(night);
  const button = document.createElement("button");
  button.type = "button";
  button.className = "primary-button";
  button.textContent = nextTime === null ? "End night" : `Roll ${nextTime}`;
  button.addEventListener(
    "click",
    nextTime === null ? handlers.onEndNight : handlers.onRoll,
  );

  const parts: HTMLElement[] = [
    clockCard(night),
    diceGrid(night),
    button,
    menu(handlers),
  ];
  if (notice !== null) {
    const alert = document.createElement("p");
    alert.className = "card notice";
    alert.setAttribute("role", "alert");
    alert.textContent = notice;
    parts.push(alert);
  }
  screen.replaceChildren(...parts);
}

function clockCard(night: Night): HTMLElement {
  const { time, roundNumber, roundsTotal } = clock(night);
  const card = document.createElement("section");
  card.className = "card clock-card";
  card.setAttribute("aria-label", "Clock");
  card.setAttribute("aria-live", "polite");

  const timeText = document.createElement("span");
  timeText.className = "clock-time";
  timeText.textContent = time;
  const roundText = document.createElement("span");
  roundText.className = "clock-round";
  roundText.textContent =
    roundNumber === null
      ? ` · ${String(roundsTotal)} rounds tonight`
      : ` · round ${String(roundNumber)} of ${String(roundsTotal)}`;

  card.append(timeText, roundText);
  return card;
}

/** The board's menu. More items (round log, end early, undo) join it in later tickets. */
function menu(handlers: BoardHandlers): HTMLElement {
  const details = document.createElement("details");
  details.className = "card board-menu";
  const summary = document.createElement("summary");
  summary.textContent = "Menu";
  const newNight = document.createElement("button");
  newNight.type = "button";
  newNight.className = "secondary-button";
  newNight.textContent = "New night";
  newNight.addEventListener("click", handlers.onNewNight);
  details.append(summary, newNight);
  return details;
}

function diceGrid(night: Night): HTMLElement {
  const grid = document.createElement("section");
  grid.className = "dice-grid";
  grid.setAttribute("aria-label", "Dice");
  for (const die of board(night)) {
    const card = document.createElement("div");
    card.className = "card die-card";
    const name = document.createElement("p");
    name.className = "die-name";
    name.textContent = die.name;
    const result = document.createElement("p");
    result.className = "die-result";
    result.textContent = die.result === null ? "–" : String(die.result);
    card.append(name, result);
    grid.append(card);
  }
  return grid;
}
