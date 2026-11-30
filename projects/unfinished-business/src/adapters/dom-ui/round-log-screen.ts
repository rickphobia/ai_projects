import type { LoggedRound } from "../../night/night-record";
import { faceNumber } from "./face-number";

/**
 * The round log over the board: rounds rolled so far, newest first, as the table saw them.
 * It reads only `roundLog()`, which has no field for a secret change or an accusation.
 */
export function roundLogLayer(
  log: readonly LoggedRound[],
  onClose: () => void,
): HTMLElement {
  const layer = document.createElement("div");
  layer.className = "sheet-layer";
  layer.tabIndex = -1;
  layer.addEventListener("click", (event) => {
    if (event.target === layer) onClose();
  });
  const panel = document.createElement("section");
  panel.className = "card sheet scroll-sheet";
  panel.setAttribute("role", "dialog");
  panel.setAttribute("aria-label", "Round log");
  panel.append(text("h2", "Round log", "sheet-title"));

  if (log.length === 0) {
    panel.append(text("p", "Nothing has been rolled yet.", "muted"));
  }
  for (const round of log) {
    const list = document.createElement("ul");
    list.className = "record-dice";
    for (const die of round.dice) {
      const item = text(
        "li",
        `${die.name}: `,
        die.out ? "record-die die-eliminated" : "record-die",
      );
      item.append(faceNumber(die.result));
      if (die.out) item.append(" (out)");
      list.append(item);
    }
    const section = document.createElement("section");
    section.append(text("h3", round.time, "record-heading"), list);
    panel.append(section);
  }

  const close = text("button", "Close", "secondary-button");
  close.setAttribute("type", "button");
  close.addEventListener("click", onClose);
  panel.append(close);
  layer.append(panel);
  return layer;
}

function text(tag: string, content: string, className: string): HTMLElement {
  const element = document.createElement(tag);
  element.className = className;
  element.textContent = content;
  return element;
}
