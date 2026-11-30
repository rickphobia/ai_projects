import { describe, expect, it } from "vitest";
import { type DieFace, rollDie } from "../../src/night/dice-roll";

function countFaces(faces: readonly DieFace[]): number[] {
  const counts = [0, 0, 0, 0, 0, 0];
  for (const face of faces) {
    counts[face - 1] = (counts[face - 1] ?? 0) + 1;
  }
  return counts;
}

describe("rollDie", () => {
  it("gives the same face for the same seed, round and position", () => {
    const night = (): DieFace[] =>
      Array.from({ length: 36 * 16 }, (_, i) =>
        rollDie(1234, Math.floor(i / 16), i % 16),
      );
    expect(night()).toEqual(night());
  });

  it("always gives a whole number from 1 to 6", () => {
    for (let seed = 0; seed < 200; seed += 1) {
      for (let position = 0; position < 40; position += 1) {
        const face = rollDie(seed * 2654435761, seed % 36, position);
        expect(Number.isInteger(face)).toBe(true);
        expect(face).toBeGreaterThanOrEqual(1);
        expect(face).toBeLessThanOrEqual(6);
      }
    }
  });

  it("gives each face about a sixth of the time over many seeds", () => {
    const seeds = 60_000;
    const faces = Array.from({ length: seeds }, (_, seed) =>
      rollDie(seed, 0, 0),
    );
    for (const count of countFaces(faces)) {
      // A fair die lands within about 1.5% of a sixth (10,000) at this count; 3% leaves room.
      expect(count / seeds).toBeGreaterThan((1 / 6) * 0.97);
      expect(count / seeds).toBeLessThan((1 / 6) * 1.03);
    }
  });

  it("gives each face about a sixth of the time across one seed's dice and rounds", () => {
    const rolls = 720 * 40;
    const faces = Array.from({ length: rolls }, (_, i) =>
      rollDie(42, Math.floor(i / 40), i % 40),
    );
    for (const count of countFaces(faces)) {
      expect(count / rolls).toBeGreaterThan((1 / 6) * 0.97);
      expect(count / rolls).toBeLessThan((1 / 6) * 1.03);
    }
  });

  it("gives different results for different seeds", () => {
    const facesFor = (seed: number): DieFace[] =>
      Array.from({ length: 16 }, (_, position) => rollDie(seed, 0, position));
    expect(facesFor(1)).not.toEqual(facesFor(2));
  });
});
