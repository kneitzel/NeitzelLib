# PGN variations and annotations

A PGN record holds tag pairs, a starting position, a move tree and a
termination marker. A parser keeps the currently selected node and a
stack of nodes to resume after closing a variation.

```text
on a move: append its legal interpretation under the current node
on opening parenthesis: save the current node and select its parent
on closing parenthesis: restore the saved node
on a result marker outside variations: finish the current record
```

```mermaid
flowchart TD
    Token[Read next token] --> Kind{Token category}
    Kind -->|Move| Append[Parse SAN and append child]
    Kind -->|Opening parenthesis| Branch[Save current node and select its parent]
    Kind -->|Closing parenthesis| Resume[Restore saved node]
    Kind -->|Comment or glyph| Annotate[Attach to current move or hold for next move]
    Kind -->|Result| Finish[Complete one document]
    Append -->|Invalid move or counter overflow| Failure[Report game number and token]
    Failure -->|Recoverable import| Recover[Scan for result or next tag block]
    Recover --> Token
    Append --> Token
    Branch --> Token
    Resume --> Token
    Annotate --> Token
```

In `1.e4 e5 (1...c5 2.Nf3 (2.c3)) 2.Nf3 *`, c5 starts
at the position after e4. The nested c3 starts after c5.
The final Nf3 belongs after e5. The writer emits each selected move,
its siblings in order, and then its continuation. It uses a work
stack to keep nesting independent of Java call-stack depth.

The writer emits an explicit number before pre-move comments and
writes starting notes before the first move number. Comments following
a move stay with that node. Unknown tags and numeric glyphs survive
roundtrips. Tag quoting follows PGN escapes. The local editor may
contain multiline remarks with a closing brace that PGN cannot
represent losslessly. Export signals that case explicitly.

Parsing scans the input and validates each move once at its annotated
position. Storage scales with the source and produced trees. The public
parser builds fresh documents and returns them after a successful
parse. A failure includes the game number and source token. A move whose
result would exceed the supported counter range also fails at that token.
The recoverable importer reports the failed record and continues with the
next recognizable game.

See [Pgn.java](../../../chess/src/main/java/de/neitzel/chess/study/Pgn.java), the
[PGN regression tests](../../../chess/src/test/java/de/neitzel/chess/study/PgnTest.java) and
the [PGN specification](https://www.saremba.de/chessgml/standards/pgn/pgn-complete.htm).
