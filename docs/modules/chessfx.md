# Interactive chessboard

[Handbook](../README.md) · [Integration paths](../integration.md) · [Packages](../packages.md#chessfx) · [Build and diagnosis](../operations.md)

**`de.neitzel.lib:chessfx`** · [Module POM](../../chessfx/pom.xml)

The board is a JavaFX control over the [shared chess types](chess.md). Game history, timing and the decision to accept a move belong to the application.

## Integration
<!-- doc: id=chessfx.use kind=task audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 -->

1. Set a position and orientation on `ChessBoard`. Enable editing only when the current player can move. Register `setOnMoveRequested` before accepting input.
2. Process a request against the current game. On acceptance publish a new position snapshot. On rejection keep the current game and restore a clear selection state.
3. For annotation, enable the drawing property even on a read-only board. Keep personal drawings separate from program hints and clear them explicitly when appropriate. For reduced motion, keep the dragged piece in place.

## Functional specification

| ID | Starting state and action | Expected result |
| --- | --- | --- |
| BOARD-01 | Hit the unused area outside the fitted board. | No square is returned. |
| BOARD-02 | Select the same legal move with mouse and keyboard. | The control delivers the same move request. |
| BOARD-03 | Drag a pawn onto a promotion square. | The move waits for a piece choice. |
| BOARD-04 | Draw personal annotations alongside program hints. | The two annotation layers remain independent. |

## Implementation
<!-- doc: id=chessfx.structure kind=implementation audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 -->

`BoardGeometry` maps screen coordinates to squares for either orientation. `ChessBoardInput` selects legal moves, waits for a promotion choice and emits requests. `ChessBoard` owns display state and separate layers for temporary sketches and application markings.

Direct library dependencies · [chess](chess.md)

## Operations
<!-- doc: id=chessfx.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 -->

Rehearse a move by keyboard and pointer in both orientations. Resize the control to a wide rectangle and click the unused border. During a promotion, cancel before choosing and check the game state. Confirm real pointer and keyboard accessibility separately on a target desktop.

Run `./mvnw -pl chessfx -am test` from the repository root. Inspect [the run conditions](../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=chessfx.check kind=reference audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| BOARD-01 | [BoardGeometry](../../chessfx/src/main/java/de/neitzel/chessfx/BoardGeometry.java#L41) | [BoardGeometryTest](../../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java#L36-L44) | Test both orientations. |
| BOARD-02 | [ChessBoardInput](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java#L314) | [ChessBoardControlTest](../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L140-L177) | The application must still commit it. |
| BOARD-03 | [ChessBoardInput](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java#L294) | [ChessBoardControlTest](../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L302-L320) | Cover dialog behavior on the target platform. |
| BOARD-04 | [ChessBoard](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java#L255) | [ChessBoardControlTest](../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L51-L96) | Rendering is distinct from game persistence. |

## Further reading

[Module guide](../../chessfx/README.md) · [Laying out the JavaFX chessboard](../../chess/docs/javafx-board.md) · [Requesting legal moves from the JavaFX board](../../chess/docs/javafx-input.md) · [Displaying check, last move and analysis annotations](../../chess/docs/javafx-markings.md)
