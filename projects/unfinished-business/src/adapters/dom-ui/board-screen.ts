import type { Night } from "../../night/night";
import { board, clock, nextRoundTime } from "../../night/queries";
import { onPress } from "./long-press";

export interface BoardHandlers {
  readonly onRoll: () => void;
  /** Steps back the last action. */
  readonly onUndo: () => void;
  readonly onEndNight: () => void;
  readonly onNewNight: () => void;
  /** A tap on a die: the public die menu (accuse, eliminate or restore, rename). */
  readonly onDieTap: (position: number) => void;
  /** A long press on a rolled die: the host's secret change sheet. */
  readonly onDieHold: (position: number) => void;
}

/**
 * The board: the clock card, one card per die, and the big button that rolls the next round
 * (or ends the night after the last one). A changed die looks exactly like a rolled one: the board
 * reads only `board()`, which has no field that could mark it. It reads queries and sends actions; it holds no rules.
 * `notice` is a rule error to show the host, if the last action was refused.
 * Undo sits under the roll button, one tap away, and is disabled when there is nothing to undo.
 */
export function renderBoard(
  screen: HTMLElement,
  night: Night,
  handlers: BoardHandlers,
  notice: string | null = null,
  canUndo = false,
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

  const undoButton = document.createElement("button");
  undoButton.type = "button";
  undoButton.className = "secondary-button";
  undoButton.textContent = "Undo";
  undoButton.disabled = !canUndo;
  undoButton.addEventListener("click", handlers.onUndo);

  const parts: HTMLElement[] = [
    clockCard(night),
    diceGrid(night, handlers),
    button,
    undoButton,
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

/** The board's menu. More items (round log, end early) join it in later tickets. */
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

function diceGrid(night: Night, handlers: BoardHandlers): HTMLElement {
  const grid = document.createElement("section");
  grid.className = "dice-grid";
  grid.setAttribute("aria-label", "Dice");
  for (const die of board(night)) {
    const card = document.createElement("button");
    card.type = "button";
    card.className = die.eliminated
      ? "card die-card die-eliminated"
      : "card die-card";
    // Always tappable: a die can be renamed, eliminated or restored anytime, even with no result.
    onPress(card, {
      onTap: () => {
        handlers.onDieTap(die.position);
      },
      onLongPress: () => {
        handlers.onDieHold(die.position);
      },
    });
    const name = document.createElement("span");
    name.className = "die-name";
    name.textContent = die.name;
    const result = document.createElement("span");
    result.className = "die-result";
    result.textContent = die.result === null ? "–" : String(die.result);
    if (die.eliminated) {
      card.setAttribute("aria-label", `${die.name}, eliminated`);
    }
    card.append(name, result);
    grid.append(card);
  }
  return grid;
}
