# Game history, draw claims and automatic results

A game owns its chronological positions and moves. The starting snapshot
counts as the first known position. A FEN clock conveys the half-move count.
A path constructed from FEN begins its repetition history at the imported
position.

A played move is checked against a prospective history. Once its automatic
result is known, the game records the move, position and result together.
If result calculation fails, all three retain their previous values.

```mermaid
flowchart LR
    Move[Validate move and compute next position] --> Result[Determine result using prospective history]
    Result -->|Success| Commit[Record move, position and result]
    Result -->|Failure| Keep[Keep existing game]
```

Repetition compares piece placement, active side, castling rights and a
legally usable en passant target. For example, a raw target f6 is ignored
if g5–f6 would expose the white king. Counters do not affect repetition
identity.

```text
effectiveTarget = raw target if some legal en passant move uses it
count earlier snapshots matching board, active side, rights and effectiveTarget
for an announced move, include the hypothetical next snapshot once
```

```mermaid
flowchart TD
    Start[Proposed claim] --> Announced{Announced move?}
    Announced -->|Yes| Legal{Move is legal?}
    Legal -->|No| Reject[Reject claim]
    Legal -->|Yes| Hypothesis[Use hypothetical child and retain current game]
    Announced -->|No| Current[Use current position]
    Current --> Evaluate[Test threshold for selected claim]
    Hypothesis --> Evaluate
```

After two returns to the initial position via the four knight moves,
a player may claim the third occurrence. The fifth occurrence ends the
game automatically. A fifty-move claim needs 100 half-moves without a
pawn move or capture. The 150-half-move limit ends the game automatically.
Mate delivered on the final move wins. The game also records resignation,
agreement and clock events.

```mermaid
flowchart TD
    Current[Current position and known path] --> Replies{Has legal moves?}
    Replies -->|No| Check{Active king checked?}
    Check -->|Yes| Mate[Checkmate]
    Check -->|No| Stalemate[Stalemate]
    Replies -->|Yes| Dead{Dead position proved?}
    Dead -->|Yes| DeadDraw[Record dead-position draw]
    Dead -->|No| Threshold{150 half-moves or fifth occurrence?}
    Threshold -->|Yes| Auto[Record automatic draw]
    Threshold -->|No| Continue[Keep game in progress]
```

## Proofs of dead positions

The implementation recognizes bare kings, a single bishop or knight,
and bishop-only positions with all bishops on the same square color.
Two knights can cooperate with the other king to create mate, so that
material alone does not prove a dead position.

The pawn-only proof first checks that every pawn is blocked by a pawn
and no pawn can capture a pawn. It then traces the squares each king
could reach under the fixed pawn attacks. The opposing king is ignored
during the reachability search, which makes the set an upper bound.
If neither king can reach an opposing pawn and neither is in check,
all attacks by the pawns stay fixed and legal king moves cannot create
a check. The sealed position is dead.

```mermaid
flowchart TD
    Pawns[Only kings and pawns] --> Fixed{Pawns physically blocked with no capture?}
    Fixed -->|Yes| Flood[Search king-reachable squares for both sides]
    Flood --> Reach{Any opposing pawn reachable or a king in check?}
    Fixed -->|No| Unknown[Proof inconclusive]
    Reach -->|Yes| Unknown
    Reach -->|No| Draw[No continuation can produce mate]
```

Repetition counting takes time linear in the known path. King
reachability visits at most 64 squares per side. These proofs cover
specific families. Unrecognized no-mate positions may require a broader
reachability analysis. For time forfeit and resignation the same proofs
apply, with a bare opposing king also sufficient for a draw.

See [GameRules.java](../../../chess/src/main/java/de/neitzel/chess/game/GameRules.java),
[DeadPosition.java](../../../chess/src/main/java/de/neitzel/chess/game/DeadPosition.java),
[GameTest.java](../../../chess/src/test/java/de/neitzel/chess/game/GameTest.java) and the
[FIDE Laws of Chess](https://handbook.fide.com/chapter/e012023).
