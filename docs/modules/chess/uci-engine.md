# Running the reference engine over UCI

## Purpose and inputs

`UciEngine` reads line-oriented UCI commands and flushes responses to
standard output. A `position` command supplies either `startpos` or six
FEN fields, then an optional list of coordinate moves. Replaying the moves
preserves the history used by the repetition rules.

## Invariants and steps

```mermaid
sequenceDiagram
    participant GUI
    participant Commands as Command reader
    participant Search as Search worker
    GUI->>Commands: position and go
    Commands->>Search: Start with immutable path and limits
    Search-->>GUI: info for completed depth
    GUI->>Commands: isready
    Commands-->>GUI: readyok
    GUI->>Commands: stop
    Commands->>Search: Signal cancellation and join
    Search-->>GUI: bestmove
```

```text
parse a replacement history into a new list before accepting it
stop and join any active worker before publishing a new root or search
start one worker with the current path, limits and settings
report only completed search iterations
keep an infinite response pending until stop
emit one final bestmove from the worker
```

The previous worker emits its final line before the next request can emit
search output. A `stop` without an active worker has no effect. Output lines
are synchronized and flushed individually, so readiness remains responsive
during calculation.

## Worked example

After startup, send these commands. Wait for the best-move reply before
sending another position.

```text
uci
isready
position fen 7k/8/5KQ1/8/8/8/8/8 w - - 0 1
go depth 1
```

The engine supplies `uciok`, `readyok`, an info line containing
`score mate 1 pv g6g7`, then `bestmove g6g7`. Internally mate values count
half-moves. A winning distance of three half-moves becomes `mate 2` and a
losing distance of four half-moves becomes `mate -2`. Score bounds retain
their direction from the active player's perspective.

## Cost and limits

The adapter supports depth, nodes, movetime, per-side clocks, increments,
moves to go, and infinite search. Clock allocation divides remaining time by
moves to go or 30, then adds half the increment up to the available time.
The `Quiescence` option applies to the next search snapshot. Pondering,
root move filtering and mate-only searches are outside this adapter's
command subset. UCI has no draw-claim message. An announced legal move or
the legal fallback is sent if the library would claim a draw.

## Implementation and verification

[Console adapter](../../../chess/src/main/java/de/neitzel/chess/uci/UciEngine.java) ·
[Protocol conversions](../../../chess/src/main/java/de/neitzel/chess/uci/UciProtocol.java) ·
[Separate JVM tests](../../../chess/src/test/java/de/neitzel/chess/uci/UciEngineTest.java)

From a built checkout, run
`java -cp chess/target/classes de.neitzel.chess.uci.UciEngine`.

[April 2006 UCI specification](https://backscattering.de/chess/uci/)
