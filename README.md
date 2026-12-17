# Crazy Alpaca AI — hybrid SheepNSheep solver

This branch integrates two complementary open-source SheepNSheep solver ideas into a native Kotlin Android planner.

## Combined solver

- **NB-Dragon/SheepSolver-inspired backtracking:** reversible rack updates, pair-first selection, alternative order strategies, and depth-first fallback.
- **duule/SheepSolver-inspired search:** heuristic priority-queue frontier, breadth-first expansion, parallel root branches, and duplicate-state pruning.
- **Crazy Alpaca adaptation:** only verified visible tile identities and measured screen coordinates are used. The app returns one tap, then captures and recognizes the board again before choosing the next move.
- Seven-slot safety: unknown tray tiles consume capacity but never count as a match. At six occupied slots, a move is allowed only when it completes a verified triple.
- The move planner does not invent hidden tile identities or coordinates.

## Selection and recognition

The Android app uses its existing screenshot capture, board detector, tile recognizer, and AccessibilityService tap controller. The 13 requested item categories (diamond, pea, leaf, carrot, socks, barbecue, cake, cotton, fork, glove, cheese, wool, milk) must be learned/detected from actual game imagery; the solver matches visual identities and does not rely on a manually typed item-name list.

The board is rescanned after each confirmed tap. This is essential because newly uncovered tiles cannot be known from the current screenshot.

## Search details

For each possible first tile, the hybrid engine explores a bounded best-first frontier in parallel. Each branch uses NB-Dragon-style ordering and a memoized depth-first fallback. It scores completed triples highest, then pairs, while penalizing isolated singles and tray occupancy. The search is bounded to keep on-device work finite.

## Important limitation

The upstream SheepNSheep projects operate on game-specific map data. Crazy Alpaca uses a different board layout and visual assets. This adaptation does not claim to know hidden layers or guarantee a full-game win from a screenshot alone. Reliable performance depends on recognition confidence, correct tray detection, accurate tap coordinates, and repeated live-device testing.

## Upstream references and licenses

- NB-Dragon/SheepSolver: https://github.com/NB-Dragon/SheepSolver (AGPL-3.0)
- duule/SheepSolver: https://github.com/duule/SheepSolver (see upstream LICENSE)
- This Android integration is a Kotlin adaptation of documented algorithmic ideas; it does not copy upstream source files. Review both upstream licenses before redistribution.

## Build and tests

GitHub Actions runs unit tests and assembles a debug APK on pushes to `fresh-solver-v1`. A successful build artifact is a debug APK for installation/testing, not a claim of guaranteed live-game completion.


### Triple-first selection rule

The planner now applies a strict immediate-match override before either hybrid search strategy runs: if any currently exposed tile type plus the recognized tray contains at least three identical tiles, it selects that type first and does not compare unrelated candidates. It returns one physical tile tap at a time; after the tap, the screen must be captured and recognized again before selecting the next member of the triple. Unknown tray icons consume capacity but never count as a match.
