/** Shown after "End night". A placeholder: ticket 08 replaces it with the summary. */
export function renderNightOver(screen: HTMLElement): void {
  const card = document.createElement("section");
  card.className = "card";
  const title = document.createElement("p");
  title.className = "card-value";
  title.textContent = "Night over";
  const note = document.createElement("p");
  note.className = "muted";
  note.textContent = "The summary is coming soon.";
  card.append(title, note);
  screen.replaceChildren(card);
}
