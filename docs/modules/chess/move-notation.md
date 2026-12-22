# SAN and UCI move notation

UCI encodes the origin and destination by coordinate, with a lowercase
piece letter appended on promotion. For example, a7a8n promotes to a
knight. In standard chess e1g1 identifies the white short castle when
castling is legal. The contextual decoder validates the proposed move
against the position.

SAN identifies the moving piece and its destination. Candidates must be
legal. The formatter adds the shortest required origin qualifier,
capture marker, promotion piece and check or mate suffix.

```text
select the legal moves that match the token's piece, target and qualifiers
reject zero or multiple matches
if a check suffix is supplied, verify it in the resulting position
return the unique move
```

```mermaid
flowchart TD
    Token[Move text and position] --> Read[Read movement fields]
    Read --> Match[Filter legal moves by fields]
    Match --> Unique{One legal match?}
    Unique -->|No| Error[Report ambiguity or illegality]
    Unique -->|Yes| Suffix[Verify supplied check or mate suffix]
    Suffix --> Move[Return selected move]
```

If knights on b1 and f1 can both reach d2, the move from b1 is Nbd2.
If the alternatives start on b1 and b3, use N1d2. If all three can
reach d2, identify b1 with Nb1d2. Only legal moves count towards
ambiguity. The suffix uses the opponent's king and legal replies
after playing the move. A capture onto an empty en passant target
still requires the capture marker in SAN.

Reading UCI coordinates is constant time. SAN compares candidates
from one move list and checks the resulting board for a suffix.
SAN uses English piece letters as required for PGN.

See [San.java](../../../chess/src/main/java/de/neitzel/chess/notation/San.java),
[UciMove.java](../../../chess/src/main/java/de/neitzel/chess/notation/UciMove.java) and the
[notation tests](../../../chess/src/test/java/de/neitzel/chess/notation/NotationTest.java).
