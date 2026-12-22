# Displaying check, last move and analysis annotations

## Purpose and inputs

A node can display the move that reached it, labeled squares and labeled
arrows. The application supplies these as immutable `BoardMarkings` in
logical board coordinates. The board computes the checked king from the
position. Input focus, selected piece and legal destinations are separate
layers.

## Invariants and steps

```mermaid
flowchart TD
    Node[Position and annotations for selected node] --> Check[Ask core whether active king is in check]
    Node --> Marks[Store last move, labeled squares and labeled arrows]
    Control[Selection and keyboard cursor] --> Cells[Decorate each displayed square]
    Check --> Cells
    Marks --> Cells
    Orientation[Orientation and cell size] --> Cells
    Marks --> Arrows[Draw directional arrows over the cells]
    Orientation --> Arrows
    Cells --> Text[Update accessible descriptions]
    Arrows --> Text
```

```text
replace the previous annotations when displaying a new node
identify a checked king from the core position
map each cell and both endpoints of every arrow through the current orientation
draw strip, dotted border, badge and arrow as separate overlays
append the text alternatives to the relevant square or board description
```

## Worked example
<!-- doc: id=chessfx.example-markings kind=example audience=developer -->
<!-- relates: BOARD-04 -->

The FEN `4k3/8/8/8/8/8/4R3/K7 b - - 0 1` puts Black in check on `e8`.
An application may show `e1e2` as the last move, add a badge to `e7` with
the label “approach square” and draw the arrow `e2 → e7`. After rotation the
arrow points down on screen. Its endpoints still refer to the same squares.
Selecting another node with the same FEN calls `showPosition` with that
node's own annotations.

## Personal drawings

A player may want to mark the same square as an engine suggestion. A
second immutable layer lets the player erase a sketch without changing
that suggestion. Drawing requires an enabled control with drawing turned
on. It works during review, even when move entry is locked.

```mermaid
flowchart TD
    Press[Secondary press or first A] --> Anchor[Remember logical square]
    Anchor -->|Escape or focus loss| Cancel[Forget unfinished gesture]
    Anchor -->|Release outside| Cancel
    Anchor -->|Release on board or second A| Target{Same square?}
    Target -->|No| Arrow[Toggle directed dashed arrow]
    Target -->|Secondary click| Ring[Toggle ring]
    Target -->|Second A on start| Cancel
    Key[M on keyboard cursor] --> Ring
    Ring --> Draw[Redraw personal layer]
    Arrow --> Draw
    Rotate[Rotate board] --> Draw
    Erase[Delete or position change] --> Clear[Empty personal layer]
    Clear --> Draw
```

```text
convert pointer or cursor endpoints to logical squares
copy the personal squares and directed arrows
remove an existing matching mark or insert the new one
publish the new sketch separately from the supplied annotations
render both layers in the current orientation
```

For example, right-click e4, then draw from e2 to e4. Rotate the board.
The ring stays on e4 and the arrow now points down. Delete clears both
personal marks. An engine arrow from e2 to e4 remains visible. Repeating
a gesture toggles only that mark. A reversed arrow is a separate mark.

## Cost and limits

The skin visits the 64 cells and the supplied arrows. Orientation and size
changes recalculate display coordinates from the model. The checked-king
border, last-move strips, square badges and directional arrows are distinct
shapes. The explanation attached to an arrow is supplied by its caller.
Copying a sketch and checking for a matching arrow take linear time in
the number of personal marks. A sketch belongs only to the displayed
position. It has no effect on game history or document serialization.

## Implementation and verification

[Immutable markings](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardMarkings.java) ·
[Personal sketch](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardSketch.java) ·
[Input and rotation tests](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardControlTest.java) ·
[Arrow rendering](../../../chessfx/src/main/java/de/neitzel/chessfx/BoardArrowLayer.java) ·
[Live JavaFX checks](../../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardDemo.java)
