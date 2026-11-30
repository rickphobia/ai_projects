import type { Config, NightSettings } from "../../config";
import {
  checkNewNight,
  minuteFromTimeField,
  timeFieldFromMinute,
} from "../../night/night-settings";

export interface NewNightHandlers {
  readonly onStart: (
    settings: NightSettings,
    dieNames: readonly string[],
  ) => void;
  /** Shown as "Back to the night" when a night is still saved; null when there is none. */
  readonly onBack: (() => void) | null;
}

/**
 * The new-night screen: one tap starts the base night, or the host edits the mod settings and names
 * the dice first. Every edit re-checks the draft; a problem disables Start and is listed in plain words.
 * The rules live in night-settings.ts; this file only reads fields and draws.
 */
export function renderNewNight(
  screen: HTMLElement,
  config: Config,
  handlers: NewNightHandlers,
): void {
  const base = config.baseNight;
  const typedNames: string[] = [];

  const baseButton = button("Start base night", "primary-button");
  baseButton.addEventListener("click", () => {
    const result = checkNewNight(base, [], config);
    if (result.ok) handlers.onStart(result.settings, result.dieNames);
  });

  const dice = numberField("Dice", base.dice);
  const changes = numberField(
    "Secret changes per round",
    base.secretChangesPerRound,
  );
  const minutes = numberField("Minutes per round", base.minutesPerRound);
  const end = field("End time", "time", timeFieldFromMinute(base.endMinute));
  const startNote = document.createElement("p");
  startNote.className = "muted";
  startNote.textContent = "Every night starts at 12:00am.";

  const settingsCard = document.createElement("section");
  settingsCard.className = "card form-card";
  settingsCard.setAttribute("aria-label", "Mod settings");
  settingsCard.append(
    heading("Mod settings"),
    dice.label,
    changes.label,
    minutes.label,
    end.label,
    startNote,
  );

  const namesCard = document.createElement("section");
  namesCard.className = "card form-card";
  namesCard.setAttribute("aria-label", "Die names");
  const namesList = document.createElement("div");
  namesList.className = "form-card";
  namesCard.append(heading("Die names"), namesList);

  const problemsBox = document.createElement("ul");
  problemsBox.className = "card notice problems";
  problemsBox.setAttribute("role", "alert");

  const startButton = button("Start night", "primary-button");

  const draft = (): NightSettings => ({
    dice: dice.input.valueAsNumber,
    secretChangesPerRound: changes.input.valueAsNumber,
    minutesPerRound: minutes.input.valueAsNumber,
    endMinute: minuteFromTimeField(end.input.value),
  });

  /** One name field per die; typed names survive a change in the number of dice. */
  function drawNameFields(): void {
    const count = dice.input.valueAsNumber;
    if (
      !Number.isInteger(count) ||
      count < 1 ||
      count > config.allowed.dice.max
    )
      return;
    const fields = Array.from({ length: count }, (_, position) => {
      const nameField = field(`Die ${String(position + 1)}`, "text", "");
      nameField.input.value = typedNames[position] ?? "";
      nameField.input.placeholder = `Die ${String(position + 1)}`;
      nameField.input.addEventListener("input", () => {
        typedNames[position] = nameField.input.value;
        recheck();
      });
      return nameField.label;
    });
    namesList.replaceChildren(...fields);
  }

  function recheck(): void {
    const result = checkNewNight(draft(), typedNames, config);
    startButton.disabled = !result.ok;
    problemsBox.hidden = result.ok;
    problemsBox.replaceChildren(
      ...(result.ok ? [] : result.problems).map((problem) => {
        const item = document.createElement("li");
        item.textContent = problem.message;
        return item;
      }),
    );
  }

  for (const input of [changes.input, minutes.input, end.input]) {
    input.addEventListener("input", recheck);
  }
  dice.input.addEventListener("input", () => {
    drawNameFields();
    recheck();
  });
  startButton.addEventListener("click", () => {
    const result = checkNewNight(draft(), typedNames, config);
    if (result.ok) handlers.onStart(result.settings, result.dieNames);
  });

  drawNameFields();
  recheck();

  const title = document.createElement("h1");
  title.textContent = "New night";
  const parts: HTMLElement[] = [
    title,
    baseButton,
    settingsCard,
    namesCard,
    problemsBox,
    startButton,
  ];
  if (handlers.onBack !== null) {
    const back = button("Back to the night", "secondary-button");
    back.addEventListener("click", handlers.onBack);
    parts.push(back);
  }
  screen.replaceChildren(...parts);
}

interface Field {
  readonly label: HTMLLabelElement;
  readonly input: HTMLInputElement;
}

function field(text: string, type: string, value: string): Field {
  const label = document.createElement("label");
  label.className = "form-field";
  const input = document.createElement("input");
  input.type = type;
  input.value = value;
  label.append(text, input);
  return { label, input };
}

function numberField(text: string, value: number): Field {
  const result = field(text, "number", String(value));
  result.input.inputMode = "numeric";
  result.input.step = "1";
  return result;
}

function heading(text: string): HTMLElement {
  const element = document.createElement("h2");
  element.className = "card-heading";
  element.textContent = text;
  return element;
}

function button(text: string, className: string): HTMLButtonElement {
  const element = document.createElement("button");
  element.type = "button";
  element.className = className;
  element.textContent = text;
  return element;
}
