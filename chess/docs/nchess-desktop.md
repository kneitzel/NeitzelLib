# Connecting the NChess desktop workspace to the library

## Purpose and inputs

NChess is an independent Maven and JavaFX application. Its view model exposes
an immutable position and a display orientation. The view binds the reusable
board to those values and provides adjacent panes for notation and analysis.

## Invariants and steps

```mermaid
flowchart LR
    Model[chess position and rules] --> ViewModel[NChess view model]
    ViewModel --> Board[chessfx board control]
    ViewModel --> View[NChess workspace views]
    View --> Action[Flip board]
    Action --> ViewModel
```

```text
build the app against the installed chess and chessfx snapshots
create the view model with the library's standard initial position
bind the board to the position and orientation properties
allow the display orientation to change independently of the position
package the launcher together with its Java runtime and dependencies
```

## Worked example

On launch, the board displays the initial chess position and “Weiß am Zug”.
“Brett drehen” puts Black's side at the bottom. The same position remains
active, and the turn indicator is unchanged.

## Cost and limits

The view model publishes existing immutable snapshots. No search runs on
startup. JDK 25 and the pinned JavaFX version match the library baseline. The
local build produces the native application image for the host platform.

## Implementation and verification

In the NChess checkout, `GameViewModelTest` verifies that the board flip
does not replace the position. Run the native launcher with `--smoke-test`
to verify that the packaged runtime opens and renders the 64 cells.

[Reusable board](../../chessfx/src/main/java/de/neitzel/chessfx/ChessBoard.java)
