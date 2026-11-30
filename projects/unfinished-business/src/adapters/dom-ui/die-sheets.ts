/**
 * The layers that open over the board for one die: the public die menu (a tap), the host's secret
 * change sheet (a long press) and the accusation answer. They read queries and send actions; they hold no rules.
 */
import type { DieFace } from "../../night/dice-roll";
import type { AccusationAnswer, ChangeSheet } from "../../night/queries";

const FACES: readonly DieFace[] = [1, 2, 3, 4, 5, 6];

export interface DieMenuHandlers {
  readonly onAccuse: () => void;
  readonly onEliminate: () => void;
  readonly onRestore: () => void;
  readonly onRename: (name: string) => void;
  readonly onClose: () => void;
}

/** What the public die menu shows for one die. */
export interface DieMenuState {
  readonly name: string;
  /** False with no result this round (before the first roll, or eliminated before this roll). */
  readonly canAccuse: boolean;
  readonly eliminated: boolean;
  readonly maxNameLength: number;
}

export interface ChangeSheetHandlers {
  readonly onSetChange: (face: DieFace) => void;
  readonly onClearChange: () => void;
  readonly onClose: () => void;
}

/** What the table may watch the host open: Accuse, Eliminate or Restore, and the die's name to edit. Nothing secret. */
export function dieMenu(
  state: DieMenuState,
  handlers: DieMenuHandlers,
  notice: string | null,
): HTMLElement {
  const sheet = sheetLayer(state.name, handlers.onClose);
  if (state.canAccuse) {
    sheet.panel.append(button("Accuse", "primary-button", handlers.onAccuse));
  }
  sheet.panel.append(
    state.eliminated
      ? button("Restore", "secondary-button", handlers.onRestore)
      : button("Eliminate", "secondary-button", handlers.onEliminate),
    renameForm(state, handlers.onRename),
  );
  appendNotice(sheet.panel, notice);
  sheet.panel.append(button("Cancel", "secondary-button", handlers.onClose));
  return sheet.layer;
}

/** The host's change sheet: the rolled number, the secret one, and changes left this round. */
export function changeSheetLayer(
  sheet: ChangeSheet,
  handlers: ChangeSheetHandlers,
  notice: string | null,
): HTMLElement {
  const { layer, panel } = sheetLayer(
    `${sheet.name} · ${sheet.time}`,
    handlers.onClose,
  );

  const state = paragraph(
    sheet.changedTo === null
      ? `Rolled ${String(sheet.rolled)} · not changed`
      : `Rolled ${String(sheet.rolled)} · shows ${String(sheet.changedTo)}`,
    "sheet-state",
  );
  const left = paragraph(
    `Changes left this round: ${String(sheet.changesLeft)} of ${String(sheet.changesPerRound)}`,
    "muted",
  );
  panel.append(state, left);

  const faces = document.createElement("div");
  faces.className = "face-grid";
  faces.setAttribute("role", "group");
  faces.setAttribute("aria-label", "Set a secret number");
  for (const face of FACES) {
    const faceButton = button(String(face), "face-button", () => {
      handlers.onSetChange(face);
    });
    faceButton.setAttribute("aria-pressed", String(sheet.changedTo === face));
    faceButton.disabled = !sheet.canChange;
    faces.append(faceButton);
  }
  panel.append(faces);

  if (!sheet.canChange) {
    panel.append(
      paragraph(
        "No changes left this round. Clear another die's change to free one.",
        "notice",
      ),
    );
  }
  if (sheet.changedTo !== null) {
    panel.append(
      button("Clear change", "secondary-button", handlers.onClearChange),
    );
  }
  appendNotice(panel, notice);
  panel.append(button("Done", "primary-button", handlers.onClose));
  return layer;
}

/** The name field: the night module trims it, and an empty name goes back to the default. */
function renameForm(
  state: DieMenuState,
  onRename: (name: string) => void,
): HTMLElement {
  const form = document.createElement("form");
  form.className = "rename-form";
  const input = document.createElement("input");
  input.className = "rename-input";
  input.type = "text";
  input.value = state.name;
  input.maxLength = state.maxNameLength;
  input.setAttribute("aria-label", "Die name");
  const save = document.createElement("button");
  save.type = "submit";
  save.className = "secondary-button";
  save.textContent = "Rename";
  form.append(input, save);
  form.addEventListener("submit", (event) => {
    event.preventDefault();
    onRename(input.value);
  });
  return form;
}

/** The answer, big enough to read across a table; any tap dismisses it. */
export function accusationAnswerLayer(
  answer: AccusationAnswer,
  onDismiss: () => void,
): HTMLElement {
  const layer = document.createElement("div");
  layer.className = `answer-layer ${answer.changed ? "answer-changed" : "answer-not-changed"}`;
  layer.setAttribute("role", "alertdialog");
  layer.setAttribute("aria-label", `Accusation: ${answer.name}`);
  layer.tabIndex = -1;
  layer.append(
    paragraph(answer.changed ? "Changed" : "Not changed", "answer-text"),
    paragraph(answer.name, "answer-die"),
    paragraph("Tap to close", "muted"),
  );
  layer.addEventListener("click", onDismiss);
  return layer;
}

function sheetLayer(
  title: string,
  onClose: () => void,
): { layer: HTMLElement; panel: HTMLElement } {
  const layer = document.createElement("div");
  layer.className = "sheet-layer";
  layer.addEventListener("click", (event) => {
    if (event.target === layer) {
      onClose();
    }
  });
  const panel = document.createElement("section");
  panel.className = "card sheet";
  panel.setAttribute("role", "dialog");
  panel.setAttribute("aria-label", title);
  const heading = document.createElement("h2");
  heading.className = "sheet-title";
  heading.textContent = title;
  panel.append(heading);
  layer.append(panel);
  return { layer, panel };
}

/** A refused action's reason, read out to screen readers too. */
function appendNotice(panel: HTMLElement, notice: string | null): void {
  if (notice !== null) {
    const alert = paragraph(notice, "notice");
    alert.setAttribute("role", "alert");
    panel.append(alert);
  }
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

function paragraph(text: string, className: string): HTMLElement {
  const element = document.createElement("p");
  element.className = className;
  element.textContent = text;
  return element;
}
