# Lucena and Philidor rook endgames

The pattern detector handles two kings, two rooks and one pawn.
It reflects ranks for a black pawn and reflects files if needed.
All marked squares and example moves are translated back to the
actual board.

The Lucena test looks for a seventh-rank non-rook pawn with its
king in front, a defending king cut off on the long side by the
attacking rook, and a defending rook on the short side. The
attacker prepares a rook on the fourth rank, walks the king
out and interposes the rook against a check from behind.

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

## Two original examples

Both positions were constructed for this module on 13 December 2026.
The examples start with White to move and a fresh half-move clock.

### Lucena

Place the pawn on f7 and its king on f8. The rook on c2 already
cuts off the king on b7. The defending rook on h3 can reach the
second rank. The attacking rook can therefore prepare the bridge
immediately, without first driving the defending king away.

```text
5K2/1k3P2/8/8/8/7r/2R5/8 w - - 0 1
1. Rc4 Rh2 2. Ke7 Re2+ 3. Kd6 Rd2+ 4. Ke5 Re2+ 5. Kf5 Rf2+ 6. Rf4
```

The king takes the route through d6 to f5. It now protects the
rook on f4. If Black exchanges rooks, the pawn can promote.

### Philidor

Keep the pawn on the same file but start it on f5. Put the defending
king on f8, the attacking rook on e7 and the attacking king on g5.
The rook on a6 already controls g6. Once the pawn reaches f6 it
interrupts that line, but can no longer shield a king on the fifth
rank from checks along the files.

```text
5k2/4R3/r7/5PK1/8/8/8/8 w - - 0 1
1. f6 Ra1 2. Kg6 Rg1+ 3. Kf5 Rf1+ 4. Ke6 Re1+
```

Black switches to the first rank and follows the white king with
checks. Each position in this line is drawn with best play.

### Verification

Both lines were composed from these constraints. The
[Lichess tablebase](https://github.com/lichess-org/lila-tablebase)
was used only to check the two starting positions and all 19 resulting
positions. The side to move alternates, so a White win alternates
between win and loss in the reported results. Every move preserved
the expected outcome. These are illustrative lines, not unique moves.
Changing the defending king's placement can invalidate the pattern.
A different half-move clock drops verified evidence.

Pattern checks visit the pieces on the board and at most one
legal rook transfer. Replaying a known line traverses its move
sequence. A geometric match is a teaching cue. Exact outcomes for
other positions require a tablebase or separate proof.

See [RookEndgame.java](../../../chess/src/main/java/de/neitzel/chess/endgame/RookEndgame.java)
and the [reference tests](../../../chess/src/test/java/de/neitzel/chess/endgame/RookEndgameTest.java).
