# Playing a local game in NChess

## Purpose and inputs

NChess uses the library's `Game` to play a standard game from the initial
position or a validated FEN. Two local players can share the board. Against the
built-in engine, the human chooses a color and a search level. The level
defines a maximum depth and node budget for repeatable computer turns.
In the archived unkernel browser experiment, each built-in move search
also had a four-second time budget. A shorter remaining game clock took
precedence.

## Invariants and steps

```mermaid
sequenceDiagram
    participant UI as JavaFX owner
    participant Game as Local game and history
    participant Worker as Search worker
    UI->>Game: Request a legal human move
    Game-->>UI: Publish position, notation and result
    opt Live computer turn
        UI->>Game: Retain a unique request with the position path
        UI->>Worker: Search the immutable request within budget
        loop While searching
            Worker-->>UI: Publish the latest completed depth, nodes and variation
            UI->>UI: Sample the latest update and elapsed time for the status line
        end
        Worker-->>UI: Queue search report on the FX thread
        UI->>Game: Apply only if this exact request is still current
        Game-->>UI: Publish the accepted move or draw action
    end
```

```text
validate a move for the current player using the core game
stop accepting moves after adjudication
if the computer is to move, freeze the path and its search limits
search on a worker and post the report back to the game owner
check request identity and play its legal result or valid draw claim
publish the new position and append new notation rows
```

Resignation, draw agreement and draw claims use the game's existing rule
methods. An announced move that justifies a claim is checked against the
known history and remains outside the recorded move sequence.

## Worked example

In hotseat mode, `1. f3 e5 2. g4 Qh4#` ends the game with Black winning
by checkmate and locks board input. In the FEN
`7k/8/5KQ1/8/8/8/8/8 w - - 0 1`, selecting Black as the human lets the
computer finish with `Qg7#`. Restarting during calculation creates a new
request even if the new game starts with the same FEN.

## Cost and limits

The UI reuses the known position history and notation. Search runs independently
of JavaFX. Restart and resignation interrupt the worker and invalidate its
request before any queued result can enter the new game. Current presets
use depth 2 with 1,500 nodes, depth 4 with 12,000 nodes, or depth 6 with
48,000 nodes. Draw agreement is available for two local players.
When the time budget expires, the engine uses the last completed
iteration. Before the first completed depth, it uses the legal reserve move.
The status line reports the limit that ended the search and the total nodes
in the final report.

## Implementation and verification

[Game history and rules](game-history.md) · [Search budgets](iterative-search.md) ·
[Board move requests](javafx-input.md)

The NChess headless session tests cover both playing modes, automatic and
claimed results, reproducible node limits and a late reply from an identical
starting position. A simulated browser time limit verifies that the
session accepts a legal reply even without a game clock. The packaged desktop smoke check plays `1. e4` using
the application view model and checks both notation and the last-move mark.
