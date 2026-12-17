# Crazy Alpaca AI — NB-Dragon-inspired Android solver

This branch replaces the earlier beam-search move planner with a Kotlin backtracking engine based on the documented search model in NB-Dragon/SheepSolver.

## Solver mechanism

- Recursive depth-first search over currently verified exposed tile identities.
- Reversible tray updates: add a tile, clear a matching triple, and restore the exact prior state when a search branch fails.
- Failed-state memoization to avoid searching the same remaining-board/tray state repeatedly.
- Seven-slot capacity pruning; unknown tray entries consume slots but never match a tile.
- Pair-first and alternative move-ordering strategies exposed in the Android UI.
- Bounded node budget so search cannot run indefinitely on-device.
- Rescan after each confirmed tap; newly exposed faces are added only after they are visible.

## Important map limitation

The original NB-Dragon solver works from a complete layered map with card IDs, card types, and overlap relationships. Its CardContainer builds parent/child edges from intersecting card rectangles, and its operation pool makes child cards available when their covering cards are removed.

The current Crazy Alpaca Android scanner does not recover the full hidden map or those parent/child relationships from a screenshot. This adaptation therefore searches the currently exposed snapshot and then rescans after a tap. It does not claim to reproduce full-map layer-aware planning until the WePlay board topology can be read reliably.

## Android interface

The Android screen keeps the live board scan, seven-slot tray, scan-only mode, full-auto mode, stop control, speed control, and a search-strategy selector. NB-Dragon's upstream repository is a Python command-line tool rather than an Android UI, so this is a native Android interface adapted to the same solver workflow.

## Research and attribution

- NB-Dragon/SheepSolver: https://github.com/NB-Dragon/SheepSolver
- Upstream README documents backtracking and six selection-order modes.
- Upstream project license: GNU Affero General Public License v3.0. Review the license before redistributing any source-derived implementation.
- This Android Kotlin implementation is independently written and does not include copied Python source files.

## Android capture and input

Screen capture uses Android MediaProjection with explicit user permission; automatic taps use the app's AccessibilityService.

## Validation status

Unit tests cover triple clearing, pair completion with a nearly full tray, unknown tray occupancy, confidence filtering, and search completion on a known visible snapshot. Passing these tests does not prove that the app can win an arbitrary live WePlay level; real-device recognition and board-topology validation are still required.