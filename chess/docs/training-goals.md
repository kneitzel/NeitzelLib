# Checking short training tasks

## Purpose and inputs

An authored exercise supplies a legal board, an optional opponent prefix
and the objective. Validate a whole course before offering any decision.
The learner sees only the board after the prefix.

## Invariants and steps

```mermaid
flowchart TD
    Start[Validate original position] --> Prefix[Replay opponent prefix once]
    Prefix --> Goal{Mate in one?}
    Goal -->|Yes| All[Try every legal move]
    All --> Check[Keep checks without evasions]
    Goal -->|No| Line[Replay each authored line]
    Check --> Verify{Complete and consistent?}
    Line --> Verify
    Verify -->|Yes| Teach[Offer decision]
    Verify -->|No| Reject[Reject deck]
```

```text
reject a board with the non-moving king in check
play every prefix move under the ordinary rules
for each candidate giving check, collect it if no legal defense remains
for a mate goal require the reviewed set to equal this complete set
```

## Worked example

After `6k1/8/6K1/5Q2/8/8/8/8 b - - 0 1` and `g8h8`, both
`f5c8` and `f5f8` are checkmates. A second application of `g8h8`
would move the wrong side. A stalemate is never a solution.

## Cost and limits

At most one reply layer is examined per candidate. With a branching bound
of b this considers O(b²) moves. Legality alone cannot establish that a
longer tactic wins. The authored motif is a specific teaching goal.
Uncovered alternatives remain unreviewed.

## Implementation and verification

[TrainingGoals](../src/main/java/de/neitzel/chess/analysis/TrainingGoals.java)
and [TrainingGoalsTest](../src/test/java/de/neitzel/chess/analysis/TrainingGoalsTest.java)
verify the two mates, duplicate prefix and stalemate.

## Mirrored endgame tasks

The NChess deck stores separate positions for both learning colors.
Reflection changes rank r to 9 − r, swaps colors and keeps the file.
For example, the Lucena move c2–c4 becomes c7–c5. Each side is validated
independently. For the Philidor defense, first advance the pawn and let
the defender move. Preserve the path to the exact reference board.

```mermaid
flowchart TD
    Board[Initial board with counters] --> Reference{Evidence for this exact rook position?}
    Reference -->|No| Reject[Do not certify the outcome]
    Reference -->|Yes| Replay[Match prefix and proposed continuation to evidence]
    Replay --> Decision[Offer the decision after the prefix]
    Decision --> Probe[Optional local probe on explicit request]
    Probe --> Version{Still the same displayed step?}
    Version -->|Yes| Show[Show clock and probe result separately]
    Version -->|No| Ignore[Discard stale answer]
```

```text
match the normalized reference, including its half-move clock
require the defender's prefix, expected move and example reply to agree
display claim information using the current position
allow local table queries only if both paths were configured
```

Cost is linear in the short reference line plus legal move generation.
Changing a rook square may preserve a pattern while invalidating the proof.
See [RookEndgame](../src/main/java/de/neitzel/chess/endgame/RookEndgame.java),
[RookEndgameTest](../src/test/java/de/neitzel/chess/endgame/RookEndgameTest.java),
[local probing](syzygy.md) and NChess `EndingExerciseTest`. The latter
checks every card, both colors, a shifted rook and 99, 100 and 150 plies.

## Decisions from completed games

Use [DecisionReview](../src/main/java/de/neitzel/chess/analysis/DecisionReview.java)
only after the user selected a legal candidate. Supply the entire history up
to the choice. Keep the candidate separate from the actual game.

```mermaid
flowchart TD
    Pick[Freeze candidate and played move] --> Search[Search each child with identical limits]
    Search --> Mate{Immediate mate available?}
    Mate -->|Yes| All[Accept all mates]
    Mate -->|No| Defense{Played move allowed avoidable mate?}
    Defense -->|Yes| Safe[Accept every safe move for this horizon]
    Defense -->|No| Depth{Comparable completed search?}
    Depth -->|Yes| Suggest[Rehearse a suggestion]
    Depth -->|No| Idea[Recall the original candidate without a verdict]
```

```text
reject a terminal root or an illegal candidate
search up to two reply plies per move with 4000 nodes and two seconds
enumerate mates and test each legal child for immediate mating replies
stop at automatic game endings, discard cancelled searches
compare only exact lines at equal full depth without a draw claim
```

For `6k1/5ppp/8/8/8/8/4BPPP/r5K1 w - - 0 1` the move Bd1
allows Rxd1# while Bf1 permits a recapture. This demonstrates survival
for one reply only. Scores are from the learner's side. An incomplete
iteration never proves a move bad. For b legal moves per ply and search
budget N, candidate search visits at most bN nodes. The independent
tactical check examines up to b³ moves including evasions. History
comparison also depends on the number of earlier positions.
See [DecisionReviewTest](../src/test/java/de/neitzel/chess/analysis/DecisionReviewTest.java).

## Local scheduling in the desktop client

The client owns the calendar and private files. A progress key includes
the rule position, learner, objective revision and sorted answer set.
Course prose and move order do not affect it.

```mermaid
flowchart TD
    Start[Select active unique objectives due today] --> Hint{First event}
    Hint -->|Help or missed objective| Reset[Stage zero and tomorrow]
    Hint -->|Independent match| Due{Already due?}
    Due -->|Yes| Step[Advance to 3 then 7 then 21 days]
    Due -->|No| Keep[Keep scheduled date]
    Step --> Persist[Atomically replace profile]
    Reset --> Persist
```

```text
for each unique active key read the local due date or today
leave a paused key untouched until resumed
count only the first scored event in one attempt
after a failed or assisted attempt set stage zero and add one calendar day
otherwise advance a due key one stage up to three
```

A free solution on 14 December is due on 17 December. Another free
solution on that day is due on 24 December. Help on the 24th schedules
25 December. The calendar uses local dates even across daylight saving
changes. A deck pass takes linear time in the number of bounded-size
cards and storage proportional to distinct keys. No cross-device
synchronization is assumed. The desktop implementation is in
`de.neitzel.nchess.PracticePlan` and `TrainingSession`, tested by
`PracticePlanTest` with injected clocks.
