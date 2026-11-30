import type { Summary } from "../../night/night-record";
import { faceNumber } from "./face-number";

export interface SummaryHandlers {
  /** Brings the night back where it was before it ended. */
  readonly onUndo: () => void;
  /** Asks first, since the old night is then gone. */
  readonly onNewNight: () => void;
}

/**
 * The reveal at the end of the night: every round's rolled and shown numbers with changes marked,
 * every accusation, each die's eliminations and restores, and totals. It reads `summary()` and holds no rules.
 */
export function renderSummary(
  screen: HTMLElement,
  record: Summary,
  handlers: SummaryHandlers,
  notice: string | null = null,
): void {
  const { totals } = record;
  const totalsCard = card("Night over");
  totalsCard.append(
    text(
      "p",
      `${count(totals.changes, "secret change")} · ${count(totals.accusations, "accusation")} · ${String(totals.caught)} caught a change`,
      "summary-totals",
    ),
  );

  const parts: HTMLElement[] = [
    totalsCard,
    button("Undo", "primary-button", handlers.onUndo),
    roundsCard(record),
    accusationsCard(record),
    switchesCard(record),
    button("New night", "secondary-button", handlers.onNewNight),
  ];
  if (notice !== null) {
    const alert = text("p", notice, "card notice");
    alert.setAttribute("role", "alert");
    parts.splice(1, 0, alert);
  }
  screen.replaceChildren(...parts);
}

function roundsCard(record: Summary): HTMLElement {
  const section = card("Rounds");
  for (const round of record.rounds) {
    const list = document.createElement("ul");
    list.className = "record-dice";
    for (const die of round.dice) {
      if (die.rolled === null) {
        list.append(
          text("li", `${die.name}: out`, "record-die die-eliminated"),
        );
      } else if (die.changed) {
        // Each number takes its own colour: the rolled one and the one it was changed to.
        const item = text("li", `${die.name}: `, "record-die record-changed");
        item.append(
          faceNumber(die.rolled),
          " → ",
          faceNumber(die.shown),
          " (changed)",
        );
        list.append(item);
      } else {
        const item = text("li", `${die.name}: `, "record-die");
        item.append(faceNumber(die.rolled));
        list.append(item);
      }
    }
    section.append(text("h3", round.time, "record-heading"), list);
  }
  return section;
}

function accusationsCard(record: Summary): HTMLElement {
  const section = card("Accusations");
  if (record.accusations.length === 0) {
    section.append(text("p", "None.", "muted"));
    return section;
  }
  const list = document.createElement("ul");
  list.className = "record-list";
  for (const accusation of record.accusations) {
    list.append(
      text(
        "li",
        `${accusation.time}: ${accusation.name}, ${accusation.changed ? "Changed" : "Not changed"}`,
        accusation.changed ? "record-changed" : undefined,
      ),
    );
  }
  section.append(list);
  return section;
}

function switchesCard(record: Summary): HTMLElement {
  const section = card("Eliminations and restores");
  if (record.switches.length === 0) {
    section.append(text("p", "None.", "muted"));
    return section;
  }
  const list = document.createElement("ul");
  list.className = "record-list";
  for (const entry of record.switches) {
    list.append(
      text(
        "li",
        `${entry.time}: ${entry.name} ${entry.on ? "restored" : "eliminated"}`,
      ),
    );
  }
  section.append(list);
  return section;
}

function count(n: number, one: string, many = `${one}s`): string {
  return `${String(n)} ${n === 1 ? one : many}`;
}

function card(title: string): HTMLElement {
  const section = document.createElement("section");
  section.className = "card summary-card";
  section.setAttribute("aria-label", title);
  section.append(text("h2", title, "sheet-title"));
  return section;
}

function button(
  label: string,
  className: string,
  onClick: () => void,
): HTMLButtonElement {
  const element = document.createElement("button");
  element.type = "button";
  element.className = className;
  element.textContent = label;
  element.addEventListener("click", onClick);
  return element;
}

function text(tag: string, content: string, className = ""): HTMLElement {
  const element = document.createElement(tag);
  if (className !== "") element.className = className;
  element.textContent = content;
  return element;
}
