# Lucena and Philidor rook endgames

The pattern detector handles two kings, two rooks and one pawn.
It reflects ranks for a black pawn and reflects files if needed.
All marked squares and example moves are translated back to the
actual board.

The Lucena test looks for a seventh-rank non-rook pawn with its
king in front, a defending king cut off on the long side by the
attacking rook, and a defending rook on the short side. The
teaching example uses a check to drive away the defending king
and prepares a rook on the fourth rank. The rook then interposes
against side checks.

The Philidor test looks for the defending king in front of the
pawn on the promotion file and the attacking king and pawn on
or below their fifth rank. The defending rook holds its third
rank or can move to a barrier square there. After the pawn
advances the defender can switch to rear checks in the verified
line.

```text
normalize the strong side and files
check the required material and geometric constraints
return the plan and translated key squares
attach independently verified evidence for an exact reference board
```

```mermaid
flowchart TD
    Board[One pawn, two kings and two rooks] --> Normalize[Normalize pawn side and files]
    Normalize --> Geometry{Supported placement?}
    Geometry -->|Lucena| Bridge[Mark bridge and promotion]
    Geometry -->|Philidor| Barrier[Mark third-rank barrier and rear checks]
    Geometry -->|Neither| NoPattern[Return no plan]
    Bridge --> Reference{Matches reference with fresh clock?}
    Barrier --> Reference
    Reference -->|Yes| Replay[Translate and replay verified line]
    Reference -->|No| Teaching[Return geometric plan]
```

The Lucena reference preserves the winning result through 7. Rg4.
The Philidor reference preserves the draw from 1... Rb6 to the
rear check 4... Rg1+. The practice source shows both positions
and their teaching lines. Each listed move was checked against
the Lichess tablebase, accounting for the side change after each
half-move. Changing the defending king's placement can invalidate
the pattern. A different half-move clock drops verified evidence.

Pattern checks visit the pieces on the board and at most one
legal rook transfer. Replaying a known line traverses its move
sequence. A geometric match is a teaching cue. Exact outcomes for
other positions require a tablebase or separate proof.

See [RookEndgame.java](../src/main/java/de/neitzel/chess/endgame/RookEndgame.java),
the [reference tests](../src/test/java/de/neitzel/chess/endgame/RookEndgameTest.java),
[Lichess Practice: Rook Endgames](https://lichess.org/study/9c6GrCTk) and
the [tablebase API](https://github.com/lichess-org/lila-tablebase).
