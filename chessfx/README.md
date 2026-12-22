# chessfx

[Product handbook](../docs/README.md) · [Integration and rules](../docs/modules/chessfx/README.md) · [Code and checks](../docs/modules/chessfx/README.md#verification-by-rule)

Use `de.neitzel.lib:chessfx` for JavaFX chess components. The module depends on
[chess](../chess/README.md) and uses its value types directly. Presentation APIs
belong under `de.neitzel.chessfx`. Applications can call the chess API
independently of JavaFX.

Use `new ChessBoard()` in any JavaFX container and set its position snapshot
and orientation as needed. See the [JavaFX board chapter](../docs/modules/chessfx/board.md)
for layout, styling and the standalone demo.

For move input, enable editing and register a handler with
`setOnMoveRequested`. Dragging, clicking and keyboard selection share the
same legal move choices. The handler owns the next position. See the
[input guide](../docs/modules/chessfx/input.md) for cancellation, promotion
and accessible square labels.

Enable `drawingEnabledProperty()` to allow temporary rings and arrows,
including on a read-only board. Observe `drawingsProperty()` separately
from application markings and use `clearDrawings()` to erase the sketch.
Set `reducedMotionProperty()` to keep dragged pieces stationary. See
[personal drawings](../docs/modules/chessfx/markings.md#personal-drawings).

[MIT notice for chess and chessfx (1.0.11 release and affected snapshots)](../chess/NOTICE-1.0.11.md)
