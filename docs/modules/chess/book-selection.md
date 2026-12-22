# Choosing and leaving the opening book

A configurable strategy uses the known half-move count and the
dataset's observations. A candidate must pass the minimum sample
threshold and a fresh legal-move check. The selector can choose
the most frequent move or draw from weights equal to the square
root of each sample size, with a seed derived from the caller and
the position.

```text
if the book is enabled and covers the current depth:
    select legal candidates with enough observations
    choose by frequency or seeded weight when candidates remain
otherwise run normal iterative search
```

```mermaid
flowchart TD
    Start[Position, book and settings] --> Coverage{Enabled, available and in range?}
    Coverage -->|No| Search[Use regular search]
    Coverage -->|Yes| Filter[Validate legal moves and sample threshold]
    Filter --> Eligible{Candidates remain?}
    Eligible -->|Yes| Choice[Select by frequency or seeded weight]
    Eligible -->|No| Search
    Choice --> Explain[Report candidates and dataset version]
    Search --> Explain
```

With seven e4 observations and three d4 observations, a threshold
of two accepts both moves. Most-observed selects e4. Weighted mode
uses weights of approximately 2.65 and 1.73. The same seed and
position produce the same selection. A stored illegal e2–e5
cannot enter the draw even if it has the most observations.

The selector checks one move list and visits each observed candidate
once. A missing or unreadable file and a position outside coverage
enter normal search. The recommendation reports a cause and never
claims that frequency is a tactical evaluation.

See [BookPlayer.java](../../../chess/src/main/java/de/neitzel/chess/opening/BookPlayer.java)
and its [fallback and weighting tests](../../../chess/src/test/java/de/neitzel/chess/opening/BookPlayerTest.java).
