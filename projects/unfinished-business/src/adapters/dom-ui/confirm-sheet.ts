/** A yes-or-no question over the screen, for a step that is hard to take back. */
export function confirmSheet(
  question: string,
  yesLabel: string,
  handlers: { readonly onYes: () => void; readonly onNo: () => void },
): HTMLElement {
  const layer = document.createElement("div");
  layer.className = "sheet-layer";
  layer.tabIndex = -1;
  layer.addEventListener("click", (event) => {
    if (event.target === layer) handlers.onNo();
  });
  const panel = document.createElement("section");
  panel.className = "card sheet";
  panel.setAttribute("role", "alertdialog");
  panel.setAttribute("aria-label", question);
  const heading = document.createElement("h2");
  heading.className = "sheet-title";
  heading.textContent = question;
  panel.append(
    heading,
    button(yesLabel, "primary-button", handlers.onYes),
    button("Cancel", "secondary-button", handlers.onNo),
  );
  layer.append(panel);
  return layer;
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
