# Position snapshots

A position combines the occupied squares with the side to move, castling rights,
raw en passant target, half-move clock, and full-move number. The clock starts at
zero and the full-move number starts at one. A move records its origin,
destination, and optional promotion choice. A rules algorithm interprets this
proposal against the position.

The starting-position algorithm visits each file once. It places the back-rank
piece on ranks one and eight and the corresponding pawns on ranks two and seven.
White moves first and both sides retain both castling rights.

```text
for each file in back-rank order:
    place white back-rank piece and pawn on ranks 1 and 2
    place black pawn and back-rank piece on ranks 7 and 8
return immutable position with White to move and four castling rights
```

```mermaid
flowchart TD
    Start[Read back-rank order] --> File[Select next file]
    File --> Pieces[Place two back-rank pieces and two pawns]
    Pieces --> More{Files remain?}
    More -->|Yes| File
    More -->|No| Snapshot[Capture board and initial rule state]
```

The position owns immutable copies of its board and rights. Each search branch
can copy the board and construct a new snapshot from its own edits. For example,
after transferring the white pawn from e2 to e4 in the first copy, the root and a
second copy still contain the pawn on e2. The new snapshot still has the pawn on
e4 after its source map is cleared.

```mermaid
flowchart LR
    Root[Immutable root] --> First[Owned draft A]
    Root --> Second[Owned draft B]
    First --> ChildA[Immutable child A]
    Second --> ChildB[Immutable child B]
```

Construction visits at most 64 occupied squares and four rights. Copying is
linear in the number of pieces. This snapshot represents a position at one
instant. The game layer owns the move history used to qualify repetitions.

See [Position.java](../../../chess/src/main/java/de/neitzel/chess/Position.java) and the
[layout and ownership tests](../../../chess/src/test/java/de/neitzel/chess/PositionTest.java).
