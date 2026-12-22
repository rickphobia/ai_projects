import { faceColour } from "../../night/face-colour";

/** A die's number as a span that shines by its face colour; a plain "–" for no result. */
export function faceNumber(face: number | null, className = ""): HTMLElement {
  const span = document.createElement("span");
  const colour = face === null ? "plain" : faceColour(face);
  span.className = [className, "face", `face-${colour}`]
    .filter((part) => part !== "")
    .join(" ");
  span.textContent = face === null ? "–" : String(face);
  return span;
}
