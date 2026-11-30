/**
 * Seeded d6 rolls. A result is a pure function of (seed, round, die position), with no generator state,
 * so Undo then Roll gives the same numbers and leaving one die out never shifts another die's result
 * (docs/spec.md, "Rolling").
 */

export type DieFace = 1 | 2 | 3 | 4 | 5 | 6;

const FACES: readonly DieFace[] = [1, 2, 3, 4, 5, 6];

/** murmur3's 32-bit finalizer: every input bit flips each output bit with about even odds. */
function mix32(value: number): number {
  let hash = value >>> 0;
  hash ^= hash >>> 16;
  hash = Math.imul(hash, 0x85ebca6b);
  hash ^= hash >>> 13;
  hash = Math.imul(hash, 0xc2b2ae35);
  hash ^= hash >>> 16;
  return hash >>> 0;
}

/** `seed` is any 32-bit unsigned integer; `roundIndex` and `position` count from 0. */
export function rollDie(
  seed: number,
  roundIndex: number,
  position: number,
): DieFace {
  // Mix each input in turn, offset by an odd constant, so (round, position) pairs don't collide.
  let hash = mix32(seed);
  hash = mix32(hash + Math.imul(roundIndex + 1, 0x9e3779b1));
  hash = mix32(hash + Math.imul(position + 1, 0x85ebca77));
  // Scaling a 32-bit hash to 6 faces is biased by under one part in 700 million: far below any table's notice.
  const face = FACES[Math.floor((hash / 2 ** 32) * FACES.length)];
  if (face === undefined) {
    throw new RangeError(`Roll hash ${String(hash)} fell outside the faces.`);
  }
  return face;
}
