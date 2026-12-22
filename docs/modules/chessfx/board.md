# Laying out the JavaFX chessboard

## Purpose and inputs

`ChessBoard` accepts a complete immutable position and a display orientation.
A JavaFX skin renders the squares, pieces and coordinate labels and reuses the
same pixel geometry for rendering and hit testing. The board belongs on the
JavaFX application thread. The position itself belongs to the calling
application and can be evaluated without JavaFX.

## Invariants and steps

```mermaid
flowchart TD
    Layout[Read the control content bounds] --> Fit[Center a square using the smaller side]
    Fit --> Grid[Divide its width and height into eight]
    Grid --> Cells[Lay out the displayed cells]
    Grid --> Hit[Map a local pointer to row and column]
    Cells --> Render[Map each cell through the orientation]
    Hit --> Square[Map through the same orientation]
    Render --> Snapshot[Look up the occupant and position labels]
```

```text
side = min(content width, content height)
cell = side / 8
center the side-length board inside the content box
render each cell using the current orientation and position snapshot
for a local pointer, subtract the board origin and divide by cell
reject coordinates outside the half-open board rectangle
map the resulting visible column and row to a model square
```

## Worked example
<!-- doc: id=chessfx.example-board kind=example audience=developer -->
<!-- relates: BOARD-01 -->

A 600 by 400 content area leaves 100 units of unused horizontal space on each
side. Each cell has side length 50. Relative to the content area's origin, the
point (125, 25) is the top-left cell. It identifies `a8` with White below and
`h1` with Black below. The visible rank and file labels follow the same mapping.

## Cost and limits

A layout visits 64 cells, and a hit test needs constant time. The skin uses
its own JavaFX shape artwork for the six pieces. The artwork is original to
NeitzelLib and follows the repository license. Coordinate labels use the
JavaFX/system font and ASCII letters and digits. The module bundles no font.

Applications can set their own looked-up CSS colors on the board, such as
`-chess-light`, `-chess-dark` or `-chess-black-piece`. Square text includes
its algebraic coordinate and the occupant for assistive technology.

## Implementation and verification

[ChessBoard](../../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java) ·
[Board geometry](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardGeometry.java) ·
[Geometry tests](../../../chessfx/src/test/java/de/neitzel/chessfx/BoardGeometryTest.java) ·
[Standalone JavaFX demo](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardDemo.java)

Run the demo with `javafx.controls` on the module path and the built
`chess` and `chessfx` classes, including `chessfx` test classes, on the
class path. Pass `--verify` to check the real control in a rectangular window
and close it after checking the two orientations.

## Screen coordinates

The presentation module maps screen cells to the same squares. With White
at the bottom, the top-left cell is a8. Turning the board places h1 at
that cell. The shared square constructor validates the resulting coordinates.

```mermaid
flowchart TD
    Cell[Column from left and row from top] --> Orientation{Side at bottom}
    Orientation -->|White| White[File is column and rank is 7 minus row]
    Orientation -->|Black| Black[File is 7 minus column and rank is row]
    White --> Square[Construct and validate shared square]
    Black --> Square
```
