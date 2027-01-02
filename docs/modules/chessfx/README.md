# Interactive chessboard

[Handbook](../../README.md) · [Integration paths](../../integration.md) · [Packages](../../packages.md#chessfx) · [Build and diagnosis](../../operations.md)

**`de.neitzel.lib:chessfx`** · [Module POM](../../../chessfx/pom.xml)

The board is a JavaFX control over the [shared chess types](../chess/README.md). Game history, timing and the decision to accept a move belong to the application.

## Integration
<!-- doc: id=chessfx.use kind=task audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 BOARD-05 -->

1. Set a position and orientation on `ChessBoard`. Enable editing only when the current player can move. Register `setOnMoveRequested` before accepting input.
2. Process a request against the current game. On acceptance publish a new position snapshot. On rejection keep the current game and restore a clear selection state.
3. For annotation, enable the drawing property even on a read-only board. Keep personal drawings separate from program hints and clear them explicitly when appropriate. For reduced motion, keep the dragged piece in place.

## Functional specification

[BOARD-01 – BOARD-05](../../SPECIFICATION.md#chessfx) · [Assessed outcomes](../../VERIFICATION.md#chessfx)

## Implementation
<!-- doc: id=chessfx.structure kind=implementation audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 BOARD-05 -->

`BoardGeometry` maps screen coordinates to squares for either orientation. `ChessBoardInput` selects legal moves, waits for a promotion choice and emits requests. `ChessBoard` owns display state and separate layers for temporary sketches and application markings.

Direct library dependencies · [chess](../chess/README.md)

## Operations
<!-- doc: id=chessfx.operate kind=troubleshooting audience=operator,developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 BOARD-05 -->

Rehearse a move by keyboard and pointer in both orientations. Resize the control to a wide rectangle and click the unused border. During a promotion, cancel before choosing and check the game state. Confirm real pointer and keyboard accessibility separately on a target desktop.

Run `./mvnw -pl chessfx -am test` from the repository root. Inspect [the run conditions](../../operations.md#read-the-evidence) before comparing results.

## Verification by rule
<!-- doc: id=chessfx.check kind=reference audience=developer -->
<!-- relates: BOARD-01 BOARD-02 BOARD-03 BOARD-04 BOARD-05 -->

| Rule | Code | Assertion | Scope or additional check |
| --- | --- | --- | --- |
| BOARD-01 | [BoardGeometry](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardGeometry.java#L41) | [BoardGeometryTest](../../../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java#L38-L46) | Test both orientations. |
| BOARD-02 | [ChessBoardInput](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java#L314) | [ChessBoardControlTest](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L143-L180) | The application must still commit it. |
| BOARD-03 | [ChessBoardInput](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoardInput.java#L294) | [ChessBoardControlTest](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L306-L324) | Cover dialog behavior on the target platform. |
| BOARD-04 | [ChessBoard](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java#L255) | [ChessBoardControlTest](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java#L53-L98) | Rendering is distinct from game persistence. |
| BOARD-05 | [BoardOrientation](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardOrientation.java#L20) | [BoardGeometryTest](../../../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java#L49) and [OpenJML](../../../scripts/check-chess-openjml.py) | Both mappings apply to valid integer board cells and model squares. |

### Verify orientation and coordinate round trips

From the repository root on Linux x86_64, run the three source proofs, the
reverse composition proof and the Black-axis counterexample with OpenJML
21.0.30.

```bash
python3 scripts/check-chess-openjml.py /path/to/openjml --orientation
```

The proof uses the Square source contract and checks feasibility at the
preconditions and exits. Hit testing, floating-point layout and gestures
are covered by the chessfx tests on JDK 25.

## Further reading

[Module guide](../../../chessfx/README.md) · [Laying out the JavaFX chessboard](board.md) · [Requesting legal moves from the JavaFX board](input.md) · [Displaying check, last move and analysis annotations](markings.md)
