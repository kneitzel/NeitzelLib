# Candidate analysis and explanations

Each legal candidate advances the position along the known path. Its
opponent reply search receives the same budget as other candidates.
Scores and bounds are turned back to the original mover's perspective.
A positive score helps that mover whether the side is White or Black.
A mate distance in half-moves includes the played candidate.

```text
for each candidate:
    play it on its own copy of the root path
    search replies using the per-candidate budget
    negate the reply value and exchange lower and upper bounds
    prepend the candidate to its reported line
    compare static feature terms before and just after the candidate
```

```mermaid
flowchart TD
    Root[Known root and candidate moves] --> Child[Play one candidate on its path]
    Child --> Search[Search opponent replies]
    Search --> Report[Convert score, bound and line to root perspective]
    Child --> Static[Compare weighted feature contributions]
    Static --> Candidate[Candidate explanation]
    Report --> Candidate
    Candidate --> List[Rank available scores and retain played move separately]
```

A rook move d1–d5 may initially gain a pawn. When the discovered best
reply is c6xd5, the two-move line shows why the resulting score is worse.
On a mirrored board the score is again negative for the player who
lost the rook. A developing move such as g1–f3 also shows a positive
development contribution before considering the reply.

The estimator returns integer numerators in units of one twenty-fourth
centipawn for positional deltas. This preserves separately weighted
terms and postpones rounding. A search result and these immediate
position terms represent different stages. A partial iteration provides
no new score. The stop reason and depth accompany the last completed
line. Available scores can rank at different depths when limits are
reached, so consumers should display the actual completed depth.

This straightforward implementation runs up to one reply search per
legal root move. Budgets are per candidate. Cancellation also stops
the outer list and leaves unpublished candidates absent.

See [MoveAnalysis.java](../../../chess/src/main/java/de/neitzel/chess/analysis/MoveAnalysis.java)
and its [candidate tests](../../../chess/src/test/java/de/neitzel/chess/analysis/MoveAnalysisTest.java).
