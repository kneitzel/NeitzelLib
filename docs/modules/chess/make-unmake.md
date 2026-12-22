# Make and unmake a move

A traversal owns its board and a stack of inverse changes. A generated
candidate supplies a populated origin and any valid promotion choice.
An immutable snapshot can be taken at any cursor depth.

```text
locate the moving piece and the actual capture square
compute the new rights, target and counters
push the original pieces and rule fields
apply board changes, including the castling rook or promotion
switch the active side
```

```mermaid
flowchart TD
    Candidate[Generated candidate] --> Inspect[Locate moved pieces and capture]
    Inspect --> Save[Save original pieces and rule fields]
    Save --> Board[Apply move and special piece changes]
    Board --> State[Set active side, rights, target and counters]
    State --> Undo[On undo, pop the most recent record]
    Undo --> Restore[Restore pieces and rule fields]
```

After e2–e4 and c7–c5, the target is c6. If White plays g1–f3, that target
expires. Undo restores c6 with White to move. A second undo restores e3
with Black to move. A rook captured on a home square loses that side's
matching castling right. Undo restores the captured rook and the right.

A make or unmake step updates a bounded number of squares and flags.
The stack grows by one record per half-move. Creating an external
snapshot copies the occupied squares. Each cursor belongs to one
traversal. The legal-move layer checks king safety.

The search uses `BoardTraversal` to apply legal moves and preserve the
generated parent list. The underlying cursor supplies the board changes
and key updates. Adjudication can reuse the generated move list because
the list carries the position it describes.

```mermaid
flowchart LR
    Parent[Position and generated legal moves] --> Check{Move in the list?}
    Check -->|No| Reject[Keep the parent]
    Check -->|Yes| Apply[Apply move and retain parent list]
    Apply --> Child[Visit child and generate its moves on demand]
    Child --> Undo[Restore parent, key and list]
```

See [PositionCursor.java](../../../chess/src/main/java/de/neitzel/chess/PositionCursor.java)
and the [transition tests](../../../chess/src/test/java/de/neitzel/chess/PositionCursorTest.java).
The [traversal tests](../../../chess/src/test/java/de/neitzel/chess/BoardTraversalTest.java)
exercise the interface used by the search.
