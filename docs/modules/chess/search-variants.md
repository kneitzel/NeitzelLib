# Comparing complete and selective search

## Purpose and inputs

The reference search supports four independent switches. Principal variation
search (PVS) and aspiration windows aim to reuse a plausible score while
recovering the same completed fixed-depth value. Late-move reduction (LMR)
and null-move pruning are selective experiments that can change the result.
The default reference configuration leaves all four off.

## Invariants and steps

```mermaid
flowchart TD
    Start[Search first move with the full window] --> Alpha[Keep the best confirmed score as alpha]
    Alpha --> Trial[Probe later move with integer window alpha to alpha + 1]
    Trial --> Result{Trial score}
    Result -->|At most alpha| Next[Continue to the next move]
    Result -->|At least beta| Cut[Return a lower bound]
    Result -->|Between alpha and beta| Wide[Re-search at full depth and full window]
    Wide --> Alpha
```

```mermaid
flowchart TD
    Prior[Prior completed root value] --> Window[Try root window of plus or minus forty centipawns]
    Window --> Bound{Exact within window}
    Bound -->|Yes| Publish[Publish completed depth]
    Bound -->|No| Full[Repeat at full root width]
    Full --> Publish
    Full -->|Budget exhausted| Last[Retain the previous completed iteration]
```

```text
PVS: search the first child completely, probe later children near alpha
if a full-depth probe rises above alpha below beta, repeat at full width
LMR: after four explored moves, probe an eligible quiet move one ply shallower
if it challenges alpha, search it at full depth
null move: at an eligible interior null-window node, let the side pass hypothetically
if the reduced position still reaches beta, return a selective lower bound
```

The hypothetical pass uses an isolated cursor and clears the en passant
target. Its descendants do not use actual draw-claim history or write into
the real transposition table. The engine forbids the trial in check, in
small endgames, near the fifty-move rule, and for a side with only king and
pawns.

## Worked example

With alpha 20 and beta 100, a later child's result of 15 after the trial
cannot improve the best score. A trial indicating 45 requires a full-width
re-search. At the root, a prior score of 0 offers the first aspiration
window from -40 to +40. An actual score of +250 causes a fail-high and
full root re-search.

The sacrifice position uses the traditional end of Anderssen–Kieseritzky,
with the three half-moves `Qf6+ Nxf6 Be7#`. LMR's tactical guards retain
checks and tactical moves at full depth. In the opposition diagram
`8/8/4k3/8/4K3/4P3/8/8 w - - 0 1`, Black has the opposition. Granting a
free pass to White transfers the obligation to Black, so an arbitrary
pass is unsuitable evidence in this endgame.

The local comparison at iteration depth four produced these cumulative
node counts with static leaves and an empty cache.

| Position | Reference score / nodes | LMR score / nodes | Null-move score / nodes |
| --- | ---: | ---: | ---: |
| Queen sacrifice | 99997 / 35949 | 99997 / 7163 | 99997 / 35949 |
| Opposition | 149 / 298 | 149 / 283 | 149 / 298 |

## Cost and limits

A successful narrow trial may save nodes; a failed trial repeats work.
LMR and null-move can miss tactical or zugzwang exceptions, and the same
score on a small fixture suite cannot establish general equivalence.
The comparison test records score and visited nodes for one switch at a
time. Selective timings and results should be compared against the
unchanged reference and a larger opening-pair schedule.

## Implementation and verification

[Negamax variants](../../../chess/src/main/java/de/neitzel/chess/search/Negamax.java) ·
[Aspiration and iterative deepening](../../../chess/src/main/java/de/neitzel/chess/search/IterativeSearch.java) ·
[Fixed-path and selective comparisons](../../../chess/src/test/java/de/neitzel/chess/search/SearchVariantsTest.java)

[Variable-depth search by Marsland and Björnsson](https://webdocs.cs.ualberta.ca/~tony/RecentPapers/01-Marsland-8b.pdf) ·
[Traditional end of the Immortal Game](https://dieschwalbe.de/download/buecher/Keym_Problem_Chess_Art.pdf#page=60)
