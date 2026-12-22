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
  let startX = 0;
  let startY = 0;

  const cancel = (): void => {
    if (timer !== null) {
      window.clearTimeout(timer);
      timer = null;
    }
  };

  element.addEventListener("pointerdown", (event) => {
    startX = event.clientX;
    startY = event.clientY;
    cancel();
    timer = window.setTimeout(() => {
      timer = null;
      swallowLiftClick();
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
  element.addEventListener("click", handlers.onTap);
}

/**
 * On a touch screen the finger's lift sends a click to whatever is under it by then: after a long press,
 * that is the sheet that just opened, so the lift would close it or press one of its numbers. This drops
 * that one click. The next press ends the guard too, in case the lift sends no click (as with a mouse).
 */
function swallowLiftClick(): void {
  const swallow = (event: Event): void => {
    event.preventDefault();
    event.stopPropagation();
    stop();
  };
  const stop = (): void => {
    document.removeEventListener("click", swallow, true);
    document.removeEventListener("pointerdown", stop, true);
  };
  document.addEventListener("click", swallow, true);
  document.addEventListener("pointerdown", stop, true);
}
