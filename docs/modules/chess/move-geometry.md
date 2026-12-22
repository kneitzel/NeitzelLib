# Geometric attacks and move candidates

Geometric attacks describe the squares threatened by a piece. The generator
caches the bounded target lists for kings, knights and pawn attacks at each of
the 64 origins. For a rook, bishop or queen it scans the occupied board.

```text
for each natural direction of a sliding piece:
    step to the next square while it is on the board
    include that square in attacks
    terminate the ray at the first piece
```

```mermaid
flowchart TD
    Origin[Origin and piece] --> Shape{Fixed jump pattern?}
    Shape -->|Yes| Lookup[Read the bounded target list]
    Shape -->|No| Step[Advance on the current ray]
    Step --> Inside{On the board?}
    Inside -->|Yes| Include[Include the reached square]
    Include --> Blocked{Occupied?}
    Blocked -->|No| Step
    Blocked -->|Yes| Done[End this ray]
    Inside -->|No| Done
```

A rook on d4 with a black pawn on b4 attacks c4 and b4 in that direction.
It can capture on b4 and cannot reach a4. A friendly pawn on f4 also ends
the ray. The attack geometry includes f4, but the move list excludes it.
A pinned attacker still informs king safety.

For pawn moves, a straight step needs an empty destination. An initial
double step needs both squares empty. A diagonal move needs an enemy
piece or a valid raw en passant target and the opposing pawn beside the
origin. Reaching the back rank produces queen, rook, bishop and knight
choices. Castling candidates require the historical right, pieces in
their home squares and an empty corridor.

```mermaid
flowchart TD
    Pawn[Pawn origin] --> Forward[Check empty forward path]
    Pawn --> Capture[Check enemy piece or en passant]
    Forward --> Rank{Reaches back rank?}
    Capture --> Rank
    Rank -->|Yes| Promote[Emit four choices]
    Rank -->|No| Move[Emit one candidate]
```

Lookups are constant time per origin. Sliding scans visit at most seven
squares per direction. The generator returns candidates in stable board
order. A later legal-move step checks king safety after applying each
candidate and checks attacked castling transit squares.

See [MoveGenerator.java](../../../chess/src/main/java/de/neitzel/chess/MoveGenerator.java)
and its [regression tests](../../../chess/src/test/java/de/neitzel/chess/MoveGeneratorTest.java).
