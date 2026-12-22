# Pawn endgame patterns and teaching variations

King activity and passed pawns become important as the material
decreases. The endgame analyzer identifies related squares for
each motif. An independently computed finite-depth variation is
available for replay, with each move checked by the rules engine.

Two kings in direct opposition stand on one file or rank with a
single square between them. The side waiting to move holds the
opposition. An active king without a spare pawn move shows
zugzwang pressure. This pattern alone does not determine the
game value. For example, with kings e4 and e6 and a white pawn
on e3, White and Black to move give different opposition holders
and different legal continuations. The customary key squares of
the e3 pawn are d5, e5 and f5.

```text
detect direct opposition and the waiting side
identify passed pawns and list the applicable key squares
for a single pawn, trace its straight promotion path
if the path is clear and unprotected, compare king distance to arrival time
```

```mermaid
flowchart TD
    Board[King-and-pawn position] --> Kings[Measure king activity and direct opposition]
    Board --> Passed[Find passed pawns]
    Passed --> Lone{Exactly one pawn?}
    Lone -->|Yes| Key[Find supported key squares and trace advance]
    Key --> Clear{Straight path clear and unprotected?}
    Clear -->|Yes| Race[Compare defender distance with pawn arrival times]
    Clear -->|No| Unknown[Report inconclusive square rule]
    Kings --> Line[Attach independently searched line]
    Race --> Line
    Unknown --> Line
```

A white pawn on e2 advances first to e4 in the unobstructed
model and can promote in five pawn moves. A king occupying e3
prevents those conclusions. The geometric comparison uses king
distance and which side moves first. A blocked or protected path
reports an inconclusive result. Consider actual king access and
check before relying on the comparison.

Motif detection scans the material and at most six advance
squares for a race. Search cost depends on the selected depth.
The key-square shortcut is limited to the supported non-rook
single-pawn cases. The final result requires a proof or tablebase.

See [PawnEndgame.java](../../../chess/src/main/java/de/neitzel/chess/endgame/PawnEndgame.java)
and its [motif and legality tests](../../../chess/src/test/java/de/neitzel/chess/endgame/PawnEndgameTest.java).
