# Measuring correctness, runtime and match results

## Purpose and inputs

The versioned position suite records distinct expectations for move generation,
a mating tactic, a quiet evaluation and a terminal endgame. Engine matches
use pairs of games from the same opening, assigning the two engines opposite
colors in the second game. Both receive the same depth, node and time limits.
Each configured player records its revision, thread count and search switches.

## Invariants and steps

```mermaid
flowchart TD
    Data[Versioned opening schedule] --> First[Play with first engine as White]
    Data --> Reverse[Play with first engine as Black]
    First --> Pair[Pair both game records]
    Reverse --> Pair
    Pair --> Result[Count actual wins, draws, losses and clock flags]
    Pair --> Timing[Retain measured move time independently]
    Pair --> Interval[Estimate uncertainty from complete pair scores]
    Regression[Fixed positions and reference values] --> Correctness[Check legal correctness separately]
```

```text
for each prescribed opening, play both color assignments
enforce equal limits and record legal moves and elapsed time
count unfinished games separately from draws
average the two scores of each complete pair
report a conservative probability interval from those paired averages
```

## Worked example

In a mate-in-one opening, both engines find the mate as White. Each wins
once and loses once. This pair's mean score is one half. A separate pair
that reaches the half-move cap contributes to the incomplete count.
The 95 percent Hoeffding radius for N independent pairs is
`sqrt(log(40) / (2 N))`, clipped to the valid range. A tiny suite can
produce an interval of [0, 1], consistent with very little strength
evidence.

## Cost and limits

Perft and fixed puzzles detect specific regressions. Runtime reports need
the same toolchain, hardware and settings for fair comparison. Changing
several engine options at once compares those configurations as a whole.
Incidental tournament timing depends on scheduling and the host. A match
result from this small corpus cannot estimate Elo precisely.

## Implementation and verification

[Match runner](../../../chess/src/main/java/de/neitzel/chess/tools/EngineMatches.java) ·
[Regression fixtures](../../../chess/src/test/resources/de/neitzel/chess/tools/regression-v1.tsv) ·
[Fair pairing and flag tests](../../../chess/src/test/java/de/neitzel/chess/tools/EngineMatchesTest.java)

The reference suite's fixture positions are maintained in NeitzelLib under
its repository license. The exact starting Perft result at depth three
is 8,902. Run the tests through the library's Maven wrapper.
