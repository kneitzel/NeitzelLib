# Fixed-depth Negamax with alpha-beta pruning

A score is positive for the active side. The two sides have opposite
perspectives, so a child search uses a negated window and its returned
score is negated. Mate is far outside the static evaluation range.
Adding the root distance to a losing mate score prefers a shorter mate
for the winning side and a longer defense for the losing side.

Automatic results precede evaluation. A claim is an optional zero-valued
choice. The search represents it separately from a legal board move
and checks both immediate and announced claims against the known path.

```text
if terminal: return draw 0 or losing mate -MATE + ply
best = 0 if draw claim available, else -INFINITY
if at depth zero: return max(best, static estimate)
for each legal move while best < beta:
    alpha = max(alpha, best)
    make the move and record the next snapshot
    value = -visit(child, remainingDepth - 1, -beta, -alpha)
    restore the original state
    if value improves best: save its score and line
return best
```

```mermaid
flowchart TD
    Node[Position, history, depth and window] --> Terminal{Automatic result?}
    Terminal -->|Yes| End[Return terminal score]
    Terminal -->|No| Claim[Seed best with a draw claim when available]
    Claim --> Leaf{Depth exhausted?}
    Leaf -->|Yes| Eval[Compare static score and claim]
    Leaf -->|No| Moves[Explore legal children in order]
    Moves --> Value[Negate child score and retain improvement]
    Value --> Cutoff{Reached beta?}
    Cutoff -->|Yes| Bound[Return lower bound]
    Cutoff -->|No| Remaining{Moves remain?}
    Remaining -->|Yes| Moves
    Remaining -->|No| Return[Return score and principal variation]
```

With a window from 20 to 50 and examined values 10, 35, and 63, raising
alpha to 35 narrows the next search. The third move crosses beta. The
fail-soft search reports 63 as a lower bound. If every result stays at
or below incoming alpha, the returned score is an upper bound. A score
inside the original window is exact at the requested depth.

The worst-case tree grows exponentially with depth. Alpha-beta avoids
searching branches whose result cannot change the parent choice.
The reference currently explores moves in deterministic generation order
and has a static horizon. The test oracle uses separate explicit max
and min steps from White's perspective.

See [Negamax.java](../../../chess/src/main/java/de/neitzel/chess/search/Negamax.java)
and its [minimax and mate tests](../../../chess/src/test/java/de/neitzel/chess/search/NegamaxTest.java).
