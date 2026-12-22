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

[TrainingGoals](../../../chess/src/main/java/de/neitzel/chess/analysis/TrainingGoals.java)
and [TrainingGoalsTest](../../../chess/src/test/java/de/neitzel/chess/analysis/TrainingGoalsTest.java)
verify the two mates, duplicate prefix and stalemate.

## Decisions from completed games

Use [DecisionReview](../../../chess/src/main/java/de/neitzel/chess/analysis/DecisionReview.java)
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
See [DecisionReviewTest](../../../chess/src/test/java/de/neitzel/chess/analysis/DecisionReviewTest.java).
