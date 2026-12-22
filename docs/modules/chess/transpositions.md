# Incremental keys and transpositions

The Zobrist table has seeded random words for each piece, side and
square combination, each castling right, the raw en passant target,
and Black to move. The board key is their XOR. XOR removes a component
when the same value is applied again.

```text
xor out old side and special rights
xor out every vacated or captured square
xor in arriving pieces including promoted piece and castling rook
xor in new side and special rights
restore saved key on undo
```

```mermaid
flowchart TD
    Before[Key before move] --> Remove[Remove old flags and changed occupants]
    Remove --> Add[Add arriving pieces and new flags]
    Add --> Key[Incrementally updated key]
    Key --> Undo[Restore saved key when undoing]
```

The cache verifies raw placement and flags after key lookup so that
collisions do not establish identity. The first move must still be
legal. It can guide ordering when the value itself is unavailable.
A score also requires the same remaining depth and the known path
suffix since the last pawn move or capture, including the current
counters. This conservative comparison avoids reusing a value when
one path permits a different draw claim.

```mermaid
flowchart TD
    Lookup[Find bucket for board key] --> Board{Same board and legal hash move?}
    Board -->|No| Search[Search normally]
    Board -->|Yes| Context{Same depth and rule context?}
    Context -->|No| Ordering[Use legal hash move for ordering]
    Context -->|Yes| Window{Exact score or bound closes window?}
    Window -->|Yes| Value[Reuse with mate distance converted]
    Window -->|No| Ordering
```

For example, mate scored as `MATE - 7` at ply 4 is three moves in
the search's half-move units from that node. The cache stores
`MATE - 3`. Reusing it at ply 8 returns `MATE - 11`.

The move cursor updates a bounded number of components. A lookup
takes constant bucket time followed by board, move and history
checks. Table slots are bounded by the chosen capacity. Each entry
shares immutable snapshots of the relevant path and owns its path
list. The first implementation reuses exact depths and does not
cache quiescence leaves or claim-only results.

See [Zobrist.java](../../../chess/src/main/java/de/neitzel/chess/Zobrist.java),
[TranspositionTable.java](../../../chess/src/main/java/de/neitzel/chess/search/TranspositionTable.java)
and its [regression tests](../../../chess/src/test/java/de/neitzel/chess/search/TranspositionTableTest.java).
