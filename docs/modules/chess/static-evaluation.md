# Material and phase-weighted squares

The static evaluator sums centipawn terms for every occupied square,
positive for White and negative for Black. Material has the same value
in each phase. Square bonuses use a king or piece's distance from the
center and a pawn or rook's advance where suitable. Black's ranks are
mirrored before using these formulas.

```text
units = count knights and bishops + 2 * rooks + 4 * queens
middle = min(units, 24)
end = 24 - middle
whiteScore = (middle * sumMiddleTerms + end * sumEndTerms) / 24
activeScore = whiteScore for White to move, otherwise -whiteScore
```

```mermaid
flowchart TD
    Board[Occupied squares and active side] --> Pieces[Sum signed material and square bonuses]
    Board --> Phase[Count remaining phase units and cap at 24]
    Pieces --> Blend[Blend middle-game and endgame sums]
    Phase --> Blend
    Blend --> Perspective[Report both perspectives and individual terms]
```

With a white knight on d4, a black pawn on a7 and mirrored kings, the
material advantage is 220. The knight adds 24 middle-game and 18 endgame
points. The black pawn subtracts 2 and 6. The phase weights are 1 and
23, so the white score is `(242 + 23 * 232) / 24 = 232` with integer
rounding towards zero. Swapping the colors and the active side flips
the White score and preserves the active-side score.

Evaluation visits the 64 squares and collects at most two base terms
per occupied square. These initial hand-defined weights describe a
static position. Search examines replies and owns any mate scores.

See [PositionEvaluator.java](../../../chess/src/main/java/de/neitzel/chess/evaluation/PositionEvaluator.java)
and its [phase and symmetry tests](../../../chess/src/test/java/de/neitzel/chess/evaluation/PositionEvaluatorTest.java).
