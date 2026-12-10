# Timing a local chess game

## Purpose and inputs

`GameClock` uses an injectable monotonic nanosecond source. Both players get
the configured initial time. A zero initial time disables the clock. A
nonzero increment applies Fischer timing. The session owns rules, clock and
move validation together.

## Invariants and steps

```mermaid
flowchart TD
    Start[Starting time and active player] --> Running[Charge active side]
    Running -->|Pause| Paused[Freeze both time balances]
    Paused -->|Resume| Running
    Running -->|Legal move ready to commit| Gate{Time remains}
    Running -->|Sample reaches zero| Flag[Adjudicate flag]
    Gate -->|No| Flag
    Gate -->|Yes| Play[Commit the move and award one increment]
    Play -->|Game continues| Running
    Play -->|Game ended| Frozen[Freeze final times]
    Paused --> Save[Write game history and two relative balances]
    Running --> Save
    Save --> Restore[Replay history and restore paused]
```

```text
time remaining = stored active time minus elapsed monotonic time
validate the proposed move
read the clock once, and commit only if the player has time left
award the increment once and switch the active side
freeze clocks on termination or manual pause
save durations and the active side, then restore at a new time origin
```

## Worked example

With ten seconds plus a two-second increment, White plays after three
seconds and retains nine seconds. Black plays after one second and retains
eleven seconds. If the game is saved during White's turn, the checkpoint
contains both current remaining durations. Opening the file restores the
clock paused, so time spent outside the program has no effect.

The rules adjudicate a flag as a loss when the other side can mate. Against a
bare opposing king the result is a draw. See the [game history chapter](game-history.md)
for the scope of the no-possible-mate proofs.

## Cost and limits

Clock reads and transitions take constant time. The UI samples them for
display and flag adjudication. Move commitment also checks time directly,
independent of how recently the display was refreshed. The saved checkpoint
contains a legal game line, result, clock settings and two relative durations.
Cursor navigation operates on immutable positions. It does not update the clock.

## Implementation and verification

[Game clock](../src/main/java/de/neitzel/chess/game/GameClock.java) ·
[Clock tests](../src/test/java/de/neitzel/chess/game/GameClockTest.java) ·
[Game replay](../src/main/java/de/neitzel/chess/game/Game.java)

NChess tests use a fake time source to check an illegal move, one increment
per legal move, a saved game's two balances and flag adjudication.
