# Requesting legal moves from the JavaFX board

## Purpose and inputs

The board sends a move request through `setOnMoveRequested` when its input is
enabled and the user completes a legal gesture. The caller owns the game and
publishes the next snapshot. An unchanged snapshot stays unchanged during
selection, drag, cancellation or promotion choice.

## Invariants and steps

```mermaid
flowchart TD
    Click[Click a square] --> Activate[Select origin or try destination]
    Keyboard[Arrow keys and Enter or Space] --> Activate
    Drag[Press source and release at destination] --> Match[Match legal moves from source]
    Activate --> Match
    Match --> Count{Legal matches}
    Count -->|None| NoMove[Keep the original position]
    Count -->|One| Request[Emit the legal move]
    Count -->|Promotion choices| Dialog[Ask for the new piece]
    Dialog -->|Choose| Request
    Dialog -->|Cancel| NoMove
```

```text
map screen input through the current board orientation
generate the legal endpoint choices in the displayed position
choose the matching move or show available promotion pieces
recheck the snapshot when promotion finishes
notify the caller so it can play the move and publish a new snapshot
```

The cursor, selected origin and destination markers use logical squares.
Dashed focus borders, solid selection borders and destination dots make the
states distinguishable by shape. The focused square's accessible text names
its coordinate, occupant and input state wherever applicable.

## Worked example

Load `7k/P7/8/8/8/8/8/4K3 w - - 0 1` from White's side. Focus the board,
press Home and navigate up to `a7`. Press Space to select the pawn, Up to
reach `a8`, then Enter. Press N to request `a7a8n`, or Escape to cancel.
The same four promotion options are available after clicking or dragging.

## Cost and limits

A selection computes the core's legal moves and keeps the ones from the
selected origin. Input works with the board's screen orientation while all
move requests use logical model coordinates. A replacement snapshot or a
locked board clears the transient selection and closes an open promotion
dialog.

## Implementation and verification

[ChessBoard public API](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java) ·
[Input handling](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java) ·
[Promotion dialog](../../chessfx/src/main/java/de/neitzel/chessfx/PromotionDialog.java) ·
[JavaFX smoke example](../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardDemo.java)
