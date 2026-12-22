# Policy and value search with PUCT

## Purpose and inputs

In a policy/value tree search, a policy supplies a prior over legal moves
and a value estimates a leaf from its side-to-move perspective. Each edge
stores its visit count and average value from its parent's perspective.
PUCT combines that average with an exploration bonus based on the prior.

## Invariants and steps

```mermaid
sequenceDiagram
    participant Root as Root edge statistics
    participant Tree as Legal move tree
    participant Model as Policy and value model
    Root->>Tree: Select the edge with highest Q plus exploration
    Tree->>Model: Expand the unvisited leaf
    Model-->>Tree: Legal move priors and leaf-side value
    Tree-->>Root: Back up signed value, reversing sign at every ply
    Root->>Root: Increase visits and recompute the mean
```

```text
select the move maximizing Q + c * prior * sqrt(parentVisits) / (1 + edgeVisits)
expand the first unvisited node and evaluate it
on each step towards the root, negate the child-side value
add that value to the parent edge's cumulative total
increase its visits and compute its new average
```

Terminal positions use the game result directly. Initializing a completely
unvisited root may require a prior-based tie rule. The worked example
starts from an already expanded root.

## Worked example

Let the root have five visits and let the exploration constant be 1.
Move A has prior 0.65, three visits and mean 0.20. Its selection score
is about 0.56336. Move B has prior 0.35, two visits and mean 0.32.
Its selection score is about 0.58087, so the search expands B.

The new leaf, one ply below the root, has value +0.60 for its active
side. The root edge receives -0.60. B's cumulative value changes from
0.64 to 0.04, visits rise from two to three, and its mean is now about
0.01333. At a leaf two plies from the starting player, the sign would
flip twice.

## Cost and limits

Each simulation selects a path, expands at most one new node and backs up
that path. Network evaluation can dominate work, and training a useful
policy/value model requires a data and compute pipeline. Policy priors
can omit or underrate tactics even when legality is enforced. Search
quality depends on the network, visit budget, legal expansion, and correct
perspective changes. This educational calculation supplies its own priors
and values.

## Implementation and verification

[Executable policy/value example](../../../chess/src/test/java/de/neitzel/chess/LearningExamplesTest.java) ·
[Reference search for comparison](negamax.md)

[AlphaZero primary paper](https://arxiv.org/abs/1712.01815) ·
[Policy/value MCTS and PUCT formulation](https://proceedings.mlr.press/v162/zhao22h/zhao22h.pdf#page=5)
