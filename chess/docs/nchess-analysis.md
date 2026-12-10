# Analyzing a position or a complete game in NChess

## Purpose and inputs

The Engine tab can examine the study cursor or follow the main line from the
root to its final position. It calls the shared candidate analyzer with a
depth and node allowance per candidate. Reports retain the position history,
engine identity, compared move and search settings.

## Invariants and steps

```mermaid
sequenceDiagram
    participant UI
    participant Owner as Analysis view model
    participant Worker as Search worker
    UI->>Owner: Analyze current cursor or main line
    Owner->>Worker: Immutable position histories and search budget
    Worker-->>Owner: Ranked candidates and progress
    alt Request and cursor still match
        Owner-->>UI: Score, features, candidate arrow and curve
    else Cursor or document changed
        Owner-->>UI: Discard superseded work
    end
    opt User explicitly adopts a variant
        UI->>Owner: Insert the validated continuation
    end
```

```text
capture document ID, node ID, position history and played move
run candidate analysis away from the JavaFX thread
publish only results belonging to the current request
plot completed exact values relative to White
compare centipawn values only at equal depth and with exact bounds
insert a legal variation only when explicitly selected
```

## Worked example

A +60 centipawn best move and a +20 centipawn played move at the same
completed depth yield a loss of 40 centipawns. If either score is a bound
or a mate value, the UI retains its own score notation and omits the
centipawn loss. For a Black-to-move node, +60 centipawns for the active side
appear as -0.60 pawns on the White-perspective curve.

## Cost and limits

A batch runs one bounded comparison for each main-line position. The
turn indicator shows depth and the per-reply node allowance, and the
progress bar counts positions. Chart points use exact completed scores.
Large centipawn values are bounded for plotting and mate values are shown
at the edges. Hover over a point for the original score and click it to
navigate to its node. Preview arrows and saved engine evidence do not edit
handwritten comments. Adopting a principal variation creates one undoable
tree edit.

## Implementation and verification

[Shared move analysis](candidate-analysis.md) · [Study editor](nchess-study.md) ·
[Engine evidence in the native format](game-archive.md)

NChess tests queue an obsolete worker response after moving the cursor,
collect a complete main-line batch, preserve handwritten comments and
explicitly adopt and undo a validated variation.
