# Legal moves and Perft

Legal moves start with the geometry and occupancy candidates. For each
candidate, temporarily apply it, test the mover's king against geometric
attacks, and undo the move. For castling, also test the king on its
original square and after stepping to the transit square.

```text
for each pseudolegal move:
    if castling and the origin or transit is attacked, skip it
    make the candidate
    retain it if the mover's king is safe
    unmake the candidate
```

```mermaid
flowchart TD
    Candidate[Generated candidate] --> Castle{Castling?}
    Castle -->|Yes| Transit{Origin and transit safe?}
    Castle -->|No| Apply[Apply candidate]
    Transit -->|Yes| Apply
    Transit -->|No| Reject[Discard candidate]
    Apply --> Check[Record whether mover's king is attacked]
    Check --> Undo[Restore the original position]
    Undo --> Safe{King was safe?}
    Safe -->|Yes| Retain[Keep move]
    Safe -->|No| Reject
```

With a black rook on a5, white king on h5, white pawn on g5 and black
pawn on f5, the en passant capture g5–f6 clears both blocking squares.
The rook then attacks the king. The generator provides the candidate
and the legal filter discards it.

Perft sums legal paths of exactly the requested depth. At depth zero
the current node counts as one. At positive depth, a node with no
legal children contributes zero. The initial position has 20 candidates
at depth one and each has 20 replies, yielding 400 paths at depth two.
Divide reports those 20 paths separately for each root move.

```mermaid
flowchart TD
    Node[Position and remaining depth] --> Limit{Depth is zero?}
    Limit -->|Yes| One[Return one]
    Limit -->|No| Generate[Generate legal moves]
    Generate --> Recurse[For each move, make, count at depth minus one, and undo]
    Recurse --> Sum[Return the sum, zero for an empty list]
```

Legal filtering checks each candidate once or, for castling, on up to
three boards. Perft grows with the move tree and uses a traversal stack
proportional to depth. The totals cover move legality. Repetition and
other game adjudication depend on history outside this count.

See [ChessRules.java](../../../chess/src/main/java/de/neitzel/chess/ChessRules.java),
[Perft.java](../../../chess/src/main/java/de/neitzel/chess/Perft.java) and the
[reference tests](../../../chess/src/test/java/de/neitzel/chess/ChessRulesTest.java).
