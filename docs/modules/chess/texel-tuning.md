# Tuning classical evaluation weights offline

## Purpose and inputs

The offline experiment adjusts multipliers of the existing explainable
features. Samples come from completed games, with White win, draw and
Black win labeled 1, 0.5 and 0. Each game retains a stable identity.
The baseline keeps factor 1 for every feature and remains the default
evaluation.

## Invariants and steps

```mermaid
flowchart LR
    PGN[Completed labeled games] --> Split[Shuffle game IDs with seed]
    Split --> Fit[Fit on training game positions]
    Split --> Holdout[Reserve all positions of remaining games]
    Fit --> Weights[Version weights and corpus]
    Weights --> Holdout
    Weights --> Match[Compare paired games against baseline]
```

```text
partition whole games before extracting training and holdout feature vectors
score = sum of phase-weighted feature values times their current factors
predict White score as 1 / (1 + 10 ^ (-score / 400))
minimize weighted mean squared prediction error on the training games
measure prediction error on holdout games and chess outcome in separate matches
```

The implementation uses bounded coordinate descent with the deterministic
steps 0.5, 0.25, 0.125 and 0.0625. Each game receives equal total weight,
so a long game with many samples cannot dominate the corpus on length alone.

## Worked example

A White-oriented feature score of 200 centipawns predicts about 0.760
tournament points. If White wins, the squared prediction error is about
0.0577. Changing the passed-pawn multiplier changes its term directly and
the user can recompute that term independently of the rest of the model.

The reproducibility fixture uses eight constructed game labels and a fixed
seed of 42. The partitions are disjoint by game ID. A separate paired match
compares the fitted evaluator against the same search with classical
weights. The two mate games split wins by color and the two shallow
opening games reach their half-move cap. This tests the evaluation route
and gives no strong evidence of a playing strength gain.

| Measurement | Classical | Fitted |
| --- | ---: | ---: |
| Training squared error | 0.095337 | 0.025589 |
| Holdout squared error | 0.095337 | 0.025589 |
| Passed-pawn term on the example board | 30.00 cp | 58.13 cp |

The fitted engine's paired result was one win, zero draws and one loss,
with two incomplete games and zero time forfeits.

## Cost and limits

Precomputing features costs one static evaluation per sampled position.
Each retry reads the training vectors. A holdout with positions from the
same game would leak correlated information. For actual tuning, deduplicate
the corpus, keep licenses and filters with its version, choose broader
training and holdout data and run a paired match large enough to give a
meaningful confidence interval. The test corpus is synthetic.

## Implementation and verification

[Texel experiment](../../../chess/src/main/java/de/neitzel/chess/tools/TexelTuning.java) ·
[Seed, persistence, motif and match tests](../../../chess/src/test/java/de/neitzel/chess/tools/TexelTuningTest.java) ·
[Paired match method](engine-measurement.md)

[Peter Österlund's published tuning method](https://chessprogramming.org/Texel%27s_Tuning_Method)
