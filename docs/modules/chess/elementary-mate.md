# Elementary queen and rook mates

The solver normalizes three occupied squares as strong king,
officer and defending king, plus the active role. It builds one
small distance table for each material class. Mate seeds have
distance zero. Stalemate has no mate seed and a legal capture
of the officer counts as a defending escape.

```text
queue all positions where the lone king is checkmated
for each solved child in ascending distance:
    if an attacking parent can reach it, mark the parent won
    if a defending parent can move to it, count the solved reply
    mark the defending parent won only when all replies lead to mate
```

```mermaid
flowchart TD
    Seeds[Seed positions with checkmate] --> Queue[Process next known winning child]
    Queue --> Parents[Generate legal same-material predecessors]
    Parents --> Attacker{Attacker moves in predecessor?}
    Attacker -->|Yes| Win[Set distance and queue the parent]
    Attacker -->|No| Replies{All replies lead to mate?}
    Replies -->|Yes| Win
    Replies -->|No| Queue
    Win --> Queue
```

An attacking node minimizes the time to mate. A defending node
maximizes it. The replay picks a legal move whose stored distance
is one less and labels a step when replies shrink or the attacking
king approaches. A bare king on h8 can capture an unprotected rook
on g7, so that position with Black to move has no mating plan for
White. A safe extra piece preserves the solved sequence, and
stalemate is excluded by the mate seed condition.

At most `2 * 64^3` slots represent each material class. Table
construction visits each winning state once and enumerates its
predecessors. The replay uses the ordinary move and game APIs.
The fifty-move check assumes a fresh repetition path starting at
the provided position and uses the supplied half-move clock.

See [MateDistances.java](../../../chess/src/main/java/de/neitzel/chess/endgame/MateDistances.java),
[ElementaryMate.java](../../../chess/src/main/java/de/neitzel/chess/endgame/ElementaryMate.java)
and its [mating plan tests](../../../chess/src/test/java/de/neitzel/chess/endgame/ElementaryMateTest.java).
