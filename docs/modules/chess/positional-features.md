# Explainable positional features

Positional terms use the geometric attack map, square coordinates and
piece locations. Each term records the evaluated figure, the related
squares, and both signed phase values. Terms use the same phase
interpolation as the material score.

| Feature | Rule |
| --- | --- |
| Mobility | Add two middle-game points per pseudo-target of a knight, bishop, rook or queen. A friendly occupant or the opposing king excludes the target. |
| Development | Add twelve middle-game points for a knight or bishop away from its traditional home squares. |
| Center | Count geometric attacks on d4, e4, d5 and e5 at five middle-game points each. |
| Rook file | Award sixteen middle-game points on an open file and eight if only the opponent has a pawn there. |
| Bishop pair | Count one pair of opposite square colors for each side. |
| King attack | Award six middle-game points per square attacked in the opposing king's immediate neighborhood. |
| Pawn shield | Award ten middle-game points per modeled pawn one rank in front of the king on its own or a neighboring file. |
| Isolation and doubled pawns | Check whether a neighbouring file contains a friendly pawn and whether another pawn of the same side is ahead on this file. |
| Passed pawn | Check the three forward files for an opposing pawn. Rank progress raises the bonus, with a reduced bonus for a blocked advance. |

```text
for each piece:
    compute its target squares and read the related pawns or kings
    evaluate the enabled predicates
    record the signed term with the origin and relevant squares
sum the terms per phase, then interpolate once
```

```mermaid
flowchart TD
    Board[Position] --> Attacks[Geometric attack targets]
    Board --> Pawns[Pawn locations by side and file]
    Attacks --> Active[Mobility, center and king attack]
    Pawns --> Structure[Pawn structure, shields and rook files]
    Board --> Pieces[Development and bishop pair]
    Active --> Terms[Signed and traceable scoring terms]
    Structure --> Terms
    Pieces --> Terms
    Terms --> Phase[Phase-weighted total]
```

For a black king on h8, a rook on g1 and bishop on c4 both attack
g8. The explanation has two contributions and retains g8 in each.
With a passed white pawn on d5 and a knight blocking d6, the endgame
contribution is twenty points. Removing the blocker doubles it.

Attack scans visit at most seven squares in a sliding direction.
The current implementation inspects the occupied squares to find
related pawns and kings. Individual effects can be enabled in
isolation for comparison. These terms estimate a position. The
search resolves tactics and mating outcomes.

See [MiddlegameFeatures.java](../../../chess/src/main/java/de/neitzel/chess/evaluation/MiddlegameFeatures.java)
and its [feature tests](../../../chess/src/test/java/de/neitzel/chess/evaluation/MiddlegameFeaturesTest.java).
