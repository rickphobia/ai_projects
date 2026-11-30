/** Shown when the saved night can't be read: says why in plain words and offers a fresh night. */
export function renderUnreadableSave(
  screen: HTMLElement,
  message: string,
  onStartNewNight: () => void,
): void {
  const card = document.createElement("section");
  card.className = "card";
  card.setAttribute("role", "alert");
  const text = document.createElement("p");
  text.textContent = `${message} It can't be opened, so this night is lost.`;
  card.append(text);

  const button = document.createElement("button");
  button.type = "button";
  button.className = "primary-button";
  button.textContent = "Start a new night";
  button.addEventListener("click", onStartNewNight);

  screen.replaceChildren(card, button);
}
