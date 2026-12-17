# Crazy Alpaca AI — fresh solver branch

This branch introduces a new deterministic look-ahead move planner. It is not a claim that an arbitrary Crazy Alpaca board can be solved without observing it: hidden tile identities and cover relationships are not inferable from a single screenshot.

## Solver design

- Read only tile faces and tray entries confirmed by the current frame.
- Normalize visual identities so board and tray matches use the same key.
- Complete a currently available triple before opening a new set.
- Search a bounded beam of future selections, scoring cleared triples, pairs, singleton risk and remaining tray capacity.
- Treat unrecognized tray tiles as occupied slots, never as matching identities.
- Refuse a move when the tray is too full and no verified triple is available.
- Re-capture and re-detect after each executed move. Newly uncovered tiles enter the next search only after they are actually visible.

## Research foundation

The strategy is informed by public Sheep-a-Sheep solver research:
- NB-Dragon/SheepSolver documents backtracking and multiple tile-pick strategies: https://github.com/NB-Dragon/SheepSolver
- duule/SheepSolver describes breadth-first search, deduplication, parallel search and tray-aware heuristics: https://github.com/duule/SheepSolver

This branch independently implements a Kotlin planner; it does not copy their Python source. Check upstream licenses before incorporating any source code from those projects.

## Android capture and input

Screen capture uses Android MediaProjection with explicit user permission; automatic taps use the app's AccessibilityService. Android requires the capture token and foreground-service lifecycle to be handled correctly:
https://developer.android.com/media/grow/media-projection

## Current limitation

A full-game guarantee requires an accurate Crazy Alpaca board topology, cover/occlusion model, visual identity calibration and live tray parsing for the exact WePlay game mode. The planner deliberately rescans after moves rather than pretending a fixed visible-tile snapshot contains the hidden board.
