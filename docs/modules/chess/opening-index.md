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

## Multiple indexes and transpositions

A dictionary can be independent of an observation file. Walk the known
path backwards. At the nearest named position, retain every distinct
ECO, title and source triple in index priority order. Query observations
only at the cursor and only in the selected statistical index.

```mermaid
flowchart TD
    Start[Cursor] --> Key[Normalize current position]
    Key --> Read[Collect names from each index]
    Read --> Found{Any names?}
    Found -->|Yes| Hit[Return distinct aliases and distance]
    Found -->|No| Older{Previous known node?}
    Older -->|Yes| Back[Move back one ply and increment distance]
    Back --> Key
    Older -->|No| Empty[Unknown opening]
    Start --> Stats[Read selected counts at cursor only]
```

```text
for each position from the cursor back to the known root
    collect distinct names in source order using the shared position key
    if any exist return all of them and the number of steps back
return no match
```

In the transposition example above, a name at the position before
`Nf6` has distance zero on either route. After `Nf6`, if neither
index names that position, the same label has distance one. Black's
two observations belong only to the earlier position. The
[transposition test](../../../chess/src/test/java/de/neitzel/chess/opening/OpeningBookTest.java)
also checks two labels and a missing name. With a fixed board size,
expected lookup work is proportional to positions visited times indexes
plus the names examined. Extra space is proportional to returned aliases.

## File contract

The first line of the UTF-8, tab-separated `nchess-opening-book-1` format
contains the schema, a URL-safe Base64 UTF-8 version and selection label,
and the absolute statistical source URI. Give the period, filters and
minimum sample size in the label when applicable. Each subsequent row
has a type and the four-field key above followed by these fields.

| Type | Remaining fields |
| --- | --- |
| `N` | ECO, URL-safe Base64 UTF-8 title, absolute naming source URI |
| `S` | UCI move, wins, draws, losses for the side to move |

The loader checks canonical keys, unique legal moves at each key and
positive sample sizes. The format has no unfiltered total for a position.
Use the retained counts directly. The original population cannot be
recovered from a filtered file. See [selection and verification](https://github.com/kneitzel/NChess/blob/8781f7e9a917b97dd85a648452e8dd067a028c9d/docs/topics/openings.md).

See [OpeningBook.java](../../../chess/src/main/java/de/neitzel/chess/opening/OpeningBook.java),
[OpeningBookFiles.java](../../../chess/src/main/java/de/neitzel/chess/opening/OpeningBookFiles.java)
and its [roundtrip test](../../../chess/src/test/java/de/neitzel/chess/opening/OpeningBookTest.java).
