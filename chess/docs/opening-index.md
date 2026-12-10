# Position-indexed opening data

Read the early main-line moves of each accepted game. Count a
position and candidate at most once per game. Positions use piece
placement, active color, castling rights and only a legally
usable en passant target. Move counters and move order do not
partition the index.

```text
for each game and each early move:
    key = canonical position before the move
    classify its result from the moving side's perspective
    increment the matching win, draw or loss count once per game
replay named opening lines to register a name at their final position
```

```mermaid
flowchart TD
    Games[Filtered game corpus] --> Moves[Replay and count early moves]
    Names[ECO, name and PGN lines] --> Replay[Replay named line]
    Moves --> Key[Canonical position]
    Replay --> Key
    Key --> Data[Statistics and separately sourced names]
```

After Nf3 d5 d4 and d4 d5 Nf3 the same position is reached.
If Black chooses Nf6 in both games and the results are 1–0
and 0–1, Nf6 has one loss and one win for Black. The most
recent named node identifies a played line. At a node with
several names, ECO code, title and source order provide a
deterministic preferred name. All matching names remain available.

The builder counts up to a configured number of half-moves per
game. Memory grows with distinct positions and continuations.
The versioned index keeps the games' source in its header and
records the naming source with each name. Data format checks
and atomic file replacement support offline loading.

See [OpeningBook.java](../src/main/java/de/neitzel/chess/opening/OpeningBook.java),
[OpeningBookFiles.java](../src/main/java/de/neitzel/chess/opening/OpeningBookFiles.java)
and its [roundtrip test](../src/test/java/de/neitzel/chess/opening/OpeningBookTest.java).
