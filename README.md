# Crazy Alpaca Solver

Fresh Android project. Build 1 establishes a conservative move policy:

- only selectable tiles with a confirmed visual identity are eligible;
- only a group of at least three identical tiles can produce a move;
- a move contains exactly three tile IDs;
- pairs, unknown identities, covered tiles and low-confidence observations are ignored;
- no triple means no move.

**Important:** this first build does not yet capture the game screen, recognize tile artwork, or tap the game. Those components must be implemented and validated separately before automatic play is safe.
