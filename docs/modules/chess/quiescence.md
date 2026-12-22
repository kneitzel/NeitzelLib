# Quiescence and exchange ordering

At depth zero the quiescence mode keeps examining captures and
promotions. All legal replies are searched if the active king is
in check. A static estimate may stand at a quiet node. Terminal
decisions and available draw claims are checked before either step.

```text
if the king is in check, search all legal replies
otherwise compare the static score with any draw claim
then search only captures and promotions in exchange order
```

```mermaid
flowchart TD
    Leaf[Depth limit] --> Terminal{Automatic result?}
    Terminal -->|Yes| End[Return result]
    Terminal -->|No| Check{In check?}
    Check -->|Yes| Replies[Search all evasions]
    Check -->|No| Pat[Allow static stand-pat]
    Pat --> Tactical[Search captures and promotions]
    Replies --> Search[Return best examined line]
    Tactical --> Search
```

Static exchange evaluation scores one move against optional
recaptures on the same square. It recomputes legal replies after
each capture, which includes revealed lines and possible promotions.
A rook that takes a pawn and is then taken loses 400 centipawns.
The exchange estimate orders moves and the full search evaluates
their wider consequences. The test corpus includes a queen sacrifice
on g5 with a negative exchange score that still yields mate in two.

```text
localScore(move) = capturedMaterial + promotionGain - bestRecapture
bestRecapture = max(0, localScore of every legal recapture on the square)
```

```mermaid
flowchart TD
    Move[Legal capture or promotion] --> Gain[Count material change]
    Gain --> Replies[Recompute legal replies on the target square]
    Replies --> Stop[Compare each recapture with declining]
    Stop --> Value[Subtract the best reply's material value]
```

Quiescence can expand more nodes than fixed-depth search. Restricted
exchange scoring explores just captures on one square. It can still
branch when various pieces can recapture. A bounded stack protects the
reference from pathological tactical paths, and an exhausted stack
signals an incomplete search. The static reference remains available.

See [Negamax.java](../../../chess/src/main/java/de/neitzel/chess/search/Negamax.java),
[StaticExchange.java](../../../chess/src/main/java/de/neitzel/chess/search/StaticExchange.java)
and the [quiescence tests](../../../chess/src/test/java/de/neitzel/chess/search/QuiescenceTest.java).
