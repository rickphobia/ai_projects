import type { NightSettings } from "../../config";

/** The first screen: the base night's settings as cards. The new-night screen replaces it in a later ticket. */
export function renderTitleScreen(
  root: HTMLElement,
  baseNight: NightSettings,
): void {
  const tiles = document.createElement("section");
  tiles.className = "tiles";
  tiles.setAttribute("aria-label", "Base night");
  tiles.append(
    statCard("Dice", String(baseNight.dice)),
    statCard("Changes per round", String(baseNight.secretChangesPerRound)),
    statCard("Minutes per round", String(baseNight.minutesPerRound)),
  );

  const start = document.createElement("button");
  start.type = "button";
  start.className = "primary-button";
  start.textContent = "Start night";
  start.disabled = true;

  const note = document.createElement("p");
  note.className = "muted";
  note.textContent = "The board is coming soon.";

  root.append(tiles, start, note);
}

function statCard(label: string, value: string): HTMLElement {
  const card = document.createElement("div");
  card.className = "card";
  const labelText = document.createElement("p");
  labelText.className = "card-label";
  labelText.textContent = label;
  const valueText = document.createElement("p");
  valueText.className = "card-value";
  valueText.textContent = value;
  card.append(labelText, valueText);
  return card;
}
