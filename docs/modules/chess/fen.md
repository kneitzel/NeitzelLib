# FEN interchange

FEN transfers a position as six fields. The placement field runs from rank
eight down to rank one. The other fields supply the active side, castling
rights, raw en passant target, half-move clock and full-move number.

```text
split the input into six fields
for each rank from 8 to 1:
    expand a digit to empty squares or place the piece named by a letter
    require exactly eight squares
read active side, castling flags, target and counters
validate local consistency and construct an immutable snapshot
```

```mermaid
flowchart TD
    Input[Six FEN fields] --> Expand[Expand ranks into squares]
    Expand --> Read[Read side, rights, target and counters]
    Read --> Valid{Fields locally consistent?}
    Valid -->|Yes| Snapshot[Create a snapshot]
    Valid -->|No| Field[Report the invalid field]
```

After e2–e4 from the initial position, the active side is Black and the FEN
target is e3. The target records a double step even when Black has no pawn
that can capture. The parser checks that the target and origin are empty,
the preceding mover has a pawn on the expected square, and the half-move
clock is zero. When formatting, the raw target is written back. The
formatter also combines runs of empty squares and writes castling flags in
the order KQkq.

Parsing is linear in the input size. The parser checks local facts such as
the presence of both kings and home squares for retained castling rights.
Reaching the position from the initial layout, determining legal captures,
and reconstructing earlier repetitions require separate information or
algorithms.

See [Fen.java](../../../chess/src/main/java/de/neitzel/chess/notation/Fen.java),
[FenTest.java](../../../chess/src/test/java/de/neitzel/chess/notation/FenTest.java) and the
[FEN specification](https://www.saremba.de/chessgml/standards/pgn/pgn-complete.htm#c16.1).
