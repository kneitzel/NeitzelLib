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

## Restoring a human decision

The time shown when a player asks to undo a move can include part of a
later turn. Subtracting the increment cannot recover the thinking time.
Keep two readings for different purposes. Capture `transitionSnapshot()`
immediately after starting the game and after each committed move. This
reads the balances at the transition even if the UI takes time to refresh.
Use `snapshot()` when undo is requested to record the exact time to restore
on redo. Store paused copies of both readings.

The session needs the initial position, legal moves, human color and the
earliest ply with reliable times. A ply is one move by one side. The
decision boundary follows the side to move even if Black started.

```mermaid
flowchart TD
    Action[Undo or redo in a live computer game] --> Flag{Active clock expired?}
    Flag -->|Yes| End[Keep the moves and score the flag]
    Flag -->|No| Request{Action}
    Request -->|Undo| Target{Whose turn?}
    Target -->|Computer| One[Go back one ply]
    Target -->|Human| Two[Go back two plies]
    One --> Known{Turn start known?}
    Two --> Known
    Known -->|No| Keep[Leave game unchanged]
    Known -->|Yes| Push[Save removed moves and current balances]
    Request -->|Redo| Pending{Saved decision available?}
    Pending -->|No| Keep
    Pending -->|Yes| Pop[Append saved moves and use saved balances]
    Push --> Start[Read balances at the target turn start]
    Start --> Replay[Replay legal line and retire old search]
    Pop --> Replay
    Replay --> Pause[Restore both clocks paused]
```

```text
undo:
    target = played plies - (1 if computer to move else 2)
    require target at or after earliest known ply
    read both balances once and adjudicate an expired clock first
    push (moves after target, paused reading)
    rebuild game through target and install the saved turn start
redo:
    adjudicate an expired clock first
    pop the most recently removed decision
    rebuild game with its moves and install its paused reading
on a new legal move:
    discard unused decisions and their turn starts
    record the new turn start including the single increment
```

Replaying the line reconstructs repetition counts, castling rights and
en passant without charging time. Only the active line counts for draws.
The session ignores late search results, even for an identical position.
If a reply is still missing, a new search starts when play is allowed.

### Example with five minutes and a two-second increment

After 1. e4 e5 the clocks show 4:50 and 4:55. White spends eight seconds
on 2. Nf3 and gets two back. Black spends three seconds on 2... Nc6 and
also gets two back. White thinks for another four seconds.

| Action | White | Black | Last move |
|---|---:|---:|---|
| Before undo | 4:40 | 4:54 | Nc6 |
| Undo | 4:50 | 4:55 | e5 |
| Undo again | 5:00 | 5:00 | None |
| Save, load and redo once | 4:50 | 4:55 | e5 |
| Redo again | 4:40 | 4:54 | Nc6 |

Undo once more, resume and play 2. Bc4 after five seconds. White has
4:47 and Black 4:55. The earlier knight moves are no longer available.
If White had taken back Nf3 while Black was still thinking after two
seconds, redo would have restored 4:44 and 4:53 with Black to move.

## Automatic review and move numbers

A player can replay earlier positions while a computer reply is pending.
Keep the display cursor separate from the live game. The cursor is either
live or an index into the played positions, with zero at the root. The
playback delay runs on the JavaFX thread independently of the game clock.

```mermaid
flowchart TD
    Play[Start with a nonempty line] --> Live{Following live game?}
    Live -->|Yes| Root[Show root]
    Live -->|No| Wait[Schedule one delay]
    Root --> Wait
    Wait -->|New speed| Wait
    Wait -->|Pause| Stop[Cancel timer and keep cursor]
    Wait -->|Manual navigation| Seek[Cancel timer and visit target]
    Wait -->|Delay elapsed| Next{Next ply is live?}
    Next -->|No| Step[Show next position]
    Step --> Wait
    Next -->|Yes| End[Stop and follow live play]
```

```text
on start from live: display the root
on start or resume: arm one delay for the chosen interval
on tick while playing: advance by one ply and rearm only if still reviewing
on jump: stop playback and match the fullmove number and optional side
         against each position before its move, then show the position after it
on pause, game replacement or departure from notation: cancel the delay
```

For a game starting with Black to move on turn 42, entering `42...`
displays the first recorded move. Entering `42.` leaves the cursor in
place because White's move is absent. A bare `42` selects the first
recorded move of that turn. At two seconds per half-move, the following
tick after resuming shows White's 43rd move. Reviewing never grants
increments, calls the move handler or changes the PGN.

## Cost and limits

Clock reads and transitions take constant time. The UI samples them for
display and flag adjudication. Move commitment also checks time directly,
independent of how recently the display was refreshed. The saved checkpoint
contains a legal game line, result, clock settings and relative durations.
Cursor navigation operates on immutable positions. It does not update the clock.

For n recorded plies, including redo, the timeline needs O(n) space.
Copying a prefix takes O(n) time. Restoring a line also incurs one game
replay, including the rule checks for each move. A format 1 timed save
provides only its current reading. That ply becomes the earliest boundary
even after a new save. Untimed games can reconstruct sides from the start.
Finished games and two-player games permit review and practice only.
Numbered jumps scan at most n positions. The timer keeps a single pending
callback. Each display update also reads the session's immutable snapshots.
Review speed is a display preference, independent of recorded thinking time.

## Implementation and verification

[Game clock](../src/main/java/de/neitzel/chess/game/GameClock.java) ·
[Clock tests](../src/test/java/de/neitzel/chess/game/GameClockTest.java) ·
[Game replay](../src/main/java/de/neitzel/chess/game/Game.java)

NChess tests use a fake time source to check an illegal move, one increment
per legal move, a saved game's two balances and flag adjudication.
In NChess, `LocalGameSession` owns the decision rules and `TurnHistory`
validates the timeline. `TakebackTest.exactTimedRoundTripAndBranch` and
`TakebackTest.partialTurnDoesNotReviveTheOldWorker` exercise both examples.
NChess uses `GamePlayback` and `GameViewModel.jump` for review.
`NavigationTest` verifies the black-start example and unchanged PGN.
`DesktopChecks.verifyPlayback` exercises the packaged controls.
