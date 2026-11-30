/** The colour a die face shines with on every screen. A 2, 4 or 5 is plain. */
export type FaceColour = "red" | "yellow" | "blue" | "plain";

/**
 * The one number-to-colour mapping. It takes only the number shown, so a die secretly
 * changed to a face shines exactly like a die that rolled it.
 */
export function faceColour(face: number): FaceColour {
  switch (face) {
    case 1:
      return "red";
    case 3:
      return "yellow";
    case 6:
      return "blue";
    default:
      return "plain";
  }
}
