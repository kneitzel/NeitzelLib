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

The FEN `4k3/8/8/8/8/8/4R3/K7 b - - 0 1` puts Black in check on `e8`.
An application may show `e1e2` as the last move, add a badge to `e7` with
the label “approach square” and draw the arrow `e2 → e7`. After rotation the
arrow points down on screen. Its endpoints still refer to the same squares.
Selecting another node with the same FEN calls `showPosition` with that
node's own annotations.

## Cost and limits

The skin visits the 64 cells and the supplied arrows. Orientation and size
changes recalculate display coordinates from the model. The checked-king
border, last-move strips, square badges and directional arrows are distinct
shapes. The explanation attached to an arrow is supplied by its caller.

## Implementation and verification

[Immutable markings](../../chessfx/src/main/java/de/neitzel/chessfx/BoardMarkings.java) ·
[Arrow rendering](../../chessfx/src/main/java/de/neitzel/chessfx/BoardArrowLayer.java) ·
[Live JavaFX checks](../../chessfx/src/test/java/de/neitzel/chessfx/ChessBoardDemo.java)
