# Rolls hash (seed, round, die position), with no generator state

Each die's result is a pure hash of the night's seed, the round's index and the die's position (`src/night/dice-roll.ts`, built on murmur3's 32-bit finalizer), not the next number from a seeded generator. The spec needs Undo then Roll to give the same numbers, and eliminating or restoring one die never to change another die's result. A stream generator would shift every later number whenever a die stops rolling, and Undo would have to rewind its state too.

**Trade-offs:** the hash function is now part of a night's meaning. Once nights are saved (ticket 03), changing it, or the order its inputs are mixed in, changes the numbers a saved night would roll next. A new roll function needs a new saved-night version, or the stored results kept as they are (each rolled round already stores its results).
