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
    Drag[Drag beyond click tolerance] --> Legal{Legal moves from source?}
    Legal -->|Yes| Preview[Mark destinations and optionally move preview]
    Legal -->|No| NoMove
    Preview -->|Release on board| Match[Match legal moves from source]
    Preview -->|Cancel or drop outside| NoMove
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
on drag, keep the source and show a preview unless motion is reduced
on cancellation, discard the preview, press and legal choices
on release, remove the preview and test the actual release square
choose the matching move or show available promotion pieces
recheck the snapshot when promotion finishes
notify the caller so it can play the move and publish a new snapshot
```

The cursor, selected origin and destination markers use logical squares.
Dashed focus borders, solid selection borders and destination dots make the
states distinguishable by shape. The focused square's accessible text names
its coordinate, occupant and input state wherever applicable.

## Dragging a piece

Hold the primary button over a movable piece and move beyond the platform's
click tolerance. The origin remains outlined with a dimmed piece. A
mouse-transparent copy follows the pointer above any annotations. The dots
show legal targets, including captures. The source cell still names the
occupant and reports that it is being dragged. A destination cell reports
whether it is legal. The board uses local coordinates for both the preview
and the drop, including after a scale transform or a change in cell size.

Escape, loss of focus during the gesture, a new position, reversing the
board or disabling input cancels the drag. Dropping on an illegal square,
the source, or the margin sends no request. Moving outside and returning
before release is allowed. A promotion waits for an explicit choice.

## Worked example
<!-- doc: id=chessfx.example-input kind=example audience=developer -->
<!-- relates: BOARD-02 BOARD-03 -->

Load `7k/P7/8/8/8/8/8/4K3 w - - 0 1` from White's side. Focus the board,
press Home and navigate up to `a7`. Press Space to select the pawn, Up to
reach `a8`, then Enter. Press N to request `a7a8n`, or Escape to cancel.
Alternatively, drag the pawn from `a7` to `a8`. The pawn stays on `a7` in
the model while the dialog is open. Choosing N requests the same move once.
The application decides whether to publish a new position.

With reduced motion enabled, the pointer still selects a legal destination.
The original piece stays opaque and the floating copy is omitted. Right
button gestures use the separate [drawing layer](markings.md#personal-drawings).

## Cost and limits

A selection computes the core's legal moves and keeps the ones from the
selected origin. Each pointer movement relocates one graphic in constant
time. Crossing a square boundary also refreshes the 64 cell labels and
overlays, without generating the legal moves again. Input works with the board's screen orientation while all
move requests use logical model coordinates. A replacement snapshot or a
locked board clears the transient selection and closes an open promotion
dialog.

## Implementation and verification

[ChessBoard public API](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java) ·
[Input handling](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java) ·
[Promotion dialog](../../../chessfx/src/main/java/de/neitzel/chessfx/PromotionDialog.java) ·
[Preview rendering](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardSkin.java) ·
[Drag and promotion tests](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java) ·
[JavaFX smoke example](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardDemo.java)
