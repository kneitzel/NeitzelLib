# Incremental evaluation with an NNUE accumulator

## Purpose and inputs

NNUE evaluates a chess position with a small network whose expensive first
transform can be updated from sparse chess features. In this example, a
feature is a piece on a square from an assumed king-relative perspective.
Ordinary moves change only a few active features. The evaluator's output is
an input to the search, which still owns legal moves, repetition and mate.

## Invariants and steps

```mermaid
flowchart TD
    Board[Board position and king perspective] --> Active[Find active feature indices]
    Active --> Test{Previous perspective still valid}
    Test -->|No| Full[Recompute bias plus active feature vectors]
    Test -->|Yes| Update[Subtract removed vectors and add new vectors]
    Full --> Value[Apply activation and remaining layers to estimate position value]
    Update --> Value
```

```text
accumulator = bias + sum of active feature columns
if perspective and feature layout did not change:
    subtract columns for removed features
    add columns for new features
else:
    recompute from all active features
apply the remaining trained layers to evaluate the resulting accumulator
```

The feature changes for a capture include the captured piece's removal.
Castling also moves a rook. A promotion removes a pawn and adds the
promoted piece. En passant removes the pawn from its occupied square.
If a king-relative feature bucket changes, that perspective may require
a refresh. The incremental invariant is equality with a full recomputation.

## Worked example

Let the bias be (4, -2). Use the columns (3, 5) for a White pawn on e2,
(6, 1) for the same pawn on e4, and (-4, 2) for a Black knight on c6.
Before e2–e4, the accumulator is (4, -2) + (3, 5) + (-4, 2) = (3, 5).
Updating gives (3, 5) − (3, 5) + (6, 1) = (6, 1). Rebuilding from the
new active columns gives (4, -2) + (6, 1) + (-4, 2) = (6, 1).

## Cost and limits

A full rebuild sums all active columns. The incremental update visits only
changed columns when the feature layout permits it. A trained evaluator
also requires an architecture, consistent quantization, a training corpus,
a validated inference implementation and an identified network artifact.
Network weights and training data can carry rights different from engine
source code. The example uses original vectors and fits no network.

## Implementation and verification

[Executable accumulator example](../../../chess/src/test/java/de/neitzel/chess/LearningExamplesTest.java) ·
[Classical evaluator interface](static-evaluation.md)

[Stockfish implementation and NNUE notes](https://official-stockfish.github.io/docs/nnue-pytorch-wiki/docs/nnue.html)
