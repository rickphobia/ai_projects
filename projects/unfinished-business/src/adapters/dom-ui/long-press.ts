/**
 * Tells a tap from a deliberate long press on one element, so the secret change sheet can't open
 * by a slip of the finger while the table watches (docs/spec.md, "Secret changes").
 */

const HOLD_MS = 600;
/** A finger that moves further than this is scrolling, not holding. */
const MOVE_TOLERANCE_PX = 10;

export interface PressHandlers {
  readonly onTap: () => void;
  readonly onLongPress: () => void;
}

export function onPress(element: HTMLElement, handlers: PressHandlers): void {
  let timer: number | null = null;
  let held = false;
  let startX = 0;
  let startY = 0;

  const cancel = (): void => {
    if (timer !== null) {
      window.clearTimeout(timer);
      timer = null;
    }
  };

  element.addEventListener("pointerdown", (event) => {
    held = false;
    startX = event.clientX;
    startY = event.clientY;
    cancel();
    timer = window.setTimeout(() => {
      timer = null;
      held = true;
      handlers.onLongPress();
    }, HOLD_MS);
  });
  element.addEventListener("pointermove", (event) => {
    const moved = Math.hypot(event.clientX - startX, event.clientY - startY);
    if (moved > MOVE_TOLERANCE_PX) {
      cancel();
    }
  });
  element.addEventListener("pointerup", cancel);
  element.addEventListener("pointercancel", cancel);
  element.addEventListener("pointerleave", cancel);
  // A long press on a phone also opens the browser's own menu; the hold is ours.
  element.addEventListener("contextmenu", (event) => {
    event.preventDefault();
  });
  element.addEventListener("click", () => {
    if (held) {
      held = false;
      return;
    }
    handlers.onTap();
  });
}
